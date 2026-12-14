package com.pulseguard.feature.security.presentation

import androidx.biometric.BiometricPrompt
import androidx.lifecycle.viewModelScope
import com.pulseguard.core.common.mvi.BaseMviViewModel
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.crypto.CryptoPreparationResult
import com.pulseguard.core.crypto.DeviceCryptoManager
import com.pulseguard.core.database.entity.SecurityAlertEntity
import com.pulseguard.feature.security.domain.SecurityRealtimeEvent
import com.pulseguard.feature.security.domain.SecurityRepository
import com.pulseguard.feature.security.domain.WsConnectionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SigningPhase {
    data object Idle : SigningPhase
    data class PreparingCrypto(val txId: String) : SigningPhase
    data class AwaitingBiometric(val txId: String) : SigningPhase
    data class SubmittingSignature(val txId: String) : SigningPhase
    data class Confirmed(val txId: String) : SigningPhase
    data class Rejected(val txId: String) : SigningPhase
    data object KeyInvalidated : SigningPhase
    data class Error(val message: String) : SigningPhase
}

data class SecurityUiState(
    val alerts: List<SecurityAlertEntity> = emptyList(),
    val wsState: WsConnectionState = WsConnectionState.CONNECTING,
    val signingPhase: SigningPhase = SigningPhase.Idle,
    val isSyncing: Boolean = false,
    val hasSigningKey: Boolean = false,
    val isReEnrolling: Boolean = false,
    val bannerMessage: String? = null,
)

sealed interface SecurityUiIntent {
    data object SyncAlerts : SecurityUiIntent
    data class ConfirmClicked(val alert: SecurityAlertEntity) : SecurityUiIntent
    data class BiometricSucceeded(
        val alert: SecurityAlertEntity,
        val cryptoObject: BiometricPrompt.CryptoObject,
    ) : SecurityUiIntent

    data class BiometricCancelledOrFailed(val message: String? = null) : SecurityUiIntent
    data class RejectClicked(val alert: SecurityAlertEntity) : SecurityUiIntent
    data object ReEnrollDeviceClicked : SecurityUiIntent
    data object DismissBanner : SecurityUiIntent
}

sealed interface SecurityUiEffect {
    data class LaunchBiometricPrompt(
        val alert: SecurityAlertEntity,
        val cryptoObject: BiometricPrompt.CryptoObject,
    ) : SecurityUiEffect

    data class ShowSnackbar(val message: String) : SecurityUiEffect
}

@HiltViewModel
class SecurityCenterViewModel @Inject constructor(
    private val securityRepository: SecurityRepository,
    private val deviceCryptoManager: DeviceCryptoManager,
) : BaseMviViewModel<SecurityUiState, SecurityUiIntent, SecurityUiEffect>(
    SecurityUiState(hasSigningKey = securityRepository.hasSigningKey()),
) {

    init {
        observeAlerts()
        observeRealtimeEvents()
        syncAlerts()
    }

    override fun onIntent(intent: SecurityUiIntent) {
        when (intent) {
            SecurityUiIntent.SyncAlerts -> syncAlerts()
            is SecurityUiIntent.ConfirmClicked -> startBiometricSigning(intent.alert)
            is SecurityUiIntent.BiometricSucceeded -> submitSignedChallenge(intent.alert, intent.cryptoObject)
            is SecurityUiIntent.BiometricCancelledOrFailed -> updateState {
                copy(
                    signingPhase = if (intent.message != null) {
                        SigningPhase.Error(intent.message)
                    } else {
                        SigningPhase.Idle
                    },
                    bannerMessage = intent.message,
                )
            }

            is SecurityUiIntent.RejectClicked -> rejectChallenge(intent.alert)
            SecurityUiIntent.ReEnrollDeviceClicked -> reEnrollDevice()
            SecurityUiIntent.DismissBanner -> updateState { copy(bannerMessage = null) }
        }
    }

    private fun observeAlerts() {
        viewModelScope.launch {
            securityRepository.observeAlerts().collect { alerts ->
                updateState { copy(alerts = alerts) }
            }
        }
    }

    private fun observeRealtimeEvents() {
        viewModelScope.launch {
            securityRepository.observeRealtimeEvents().collect { event ->
                when (event) {
                    is SecurityRealtimeEvent.WebSocketStateChanged -> {
                        updateState { copy(wsState = event.state) }
                    }

                    is SecurityRealtimeEvent.ChallengeReceived -> {
                        sendEffect(
                            SecurityUiEffect.ShowSnackbar(
                                "Новый запрос подтверждения: ${event.alert.amount} ${event.alert.currency}",
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun syncAlerts() {
        if (currentState.isSyncing) return
        updateState { copy(isSyncing = true) }

        viewModelScope.launch {
            val res = securityRepository.syncAlertsFromRest()
            updateState {
                copy(
                    isSyncing = false,
                    hasSigningKey = securityRepository.hasSigningKey(),
                    bannerMessage = (res as? AppResult.Error)?.error?.message ?: bannerMessage,
                )
            }
        }
    }

    private fun startBiometricSigning(alert: SecurityAlertEntity) {
        updateState { copy(signingPhase = SigningPhase.PreparingCrypto(alert.txId), bannerMessage = null) }

        when (val prep = deviceCryptoManager.prepareSigningCryptoObject()) {
            is CryptoPreparationResult.Ready -> {
                updateState { copy(signingPhase = SigningPhase.AwaitingBiometric(alert.txId)) }
                sendEffect(SecurityUiEffect.LaunchBiometricPrompt(alert, prep.cryptoObject))
            }

            CryptoPreparationResult.KeyInvalidated -> {
                updateState {
                    copy(
                        signingPhase = SigningPhase.KeyInvalidated,
                        hasSigningKey = false,
                        bannerMessage = "Ключ безопасности аннулирован из-за изменения биометрии — перепривяжите устройство",
                    )
                }
            }

            CryptoPreparationResult.KeyNotFound -> {
                updateState {
                    copy(
                        signingPhase = SigningPhase.KeyInvalidated,
                        hasSigningKey = false,
                        bannerMessage = "Ключ подписи не найден — привяжите устройство",
                    )
                }
            }

            is CryptoPreparationResult.Error -> {
                val msg = prep.cause.localizedMessage ?: "Ошибка подготовки криптоподписи"
                updateState {
                    copy(
                        signingPhase = SigningPhase.Error(msg),
                        bannerMessage = msg,
                    )
                }
            }
        }
    }

    private fun submitSignedChallenge(
        alert: SecurityAlertEntity,
        cryptoObject: BiometricPrompt.CryptoObject,
    ) {
        updateState { copy(signingPhase = SigningPhase.SubmittingSignature(alert.txId)) }

        viewModelScope.launch {
            val deviceId = alert.deviceId ?: securityRepository.getDeviceId()
            if (deviceId.isNullOrBlank()) {
                val msg = "Не найден идентификатор устройства — перепривяжите устройство"
                updateState { copy(signingPhase = SigningPhase.Error(msg), bannerMessage = msg) }
                return@launch
            }

            val signatureB64 = try {
                deviceCryptoManager.signPayload(cryptoObject, alert.canonicalPayload)
            } catch (t: Throwable) {
                val msg = t.localizedMessage ?: "Ошибка формирования подписи"
                updateState { copy(signingPhase = SigningPhase.Error(msg), bannerMessage = msg) }
                return@launch
            }

            when (
                val res = securityRepository.confirmPayment(
                    txId = alert.txId,
                    deviceId = deviceId,
                    nonce = alert.nonce,
                    signatureB64 = signatureB64,
                )
            ) {
                is AppResult.Success -> {
                    updateState { copy(signingPhase = SigningPhase.Confirmed(alert.txId)) }
                    sendEffect(SecurityUiEffect.ShowSnackbar("Перевод подтверждён"))
                }

                is AppResult.Error -> {
                    updateState {
                        copy(
                            signingPhase = SigningPhase.Error(res.error.message),
                            bannerMessage = res.error.message,
                        )
                    }
                }
            }
        }
    }

    private fun rejectChallenge(alert: SecurityAlertEntity) {
        updateState { copy(signingPhase = SigningPhase.SubmittingSignature(alert.txId)) }

        viewModelScope.launch {
            when (val res = securityRepository.rejectPayment(alert.txId)) {
                is AppResult.Success -> {
                    updateState { copy(signingPhase = SigningPhase.Rejected(alert.txId)) }
                    sendEffect(SecurityUiEffect.ShowSnackbar("Перевод отклонён"))
                }

                is AppResult.Error -> {
                    updateState {
                        copy(
                            signingPhase = SigningPhase.Error(res.error.message),
                            bannerMessage = res.error.message,
                        )
                    }
                }
            }
        }
    }

    private fun reEnrollDevice() {
        if (currentState.isReEnrolling) return
        updateState { copy(isReEnrolling = true, bannerMessage = null) }

        viewModelScope.launch {
            when (val res = securityRepository.reEnrollDevice()) {
                is AppResult.Success -> {
                    updateState {
                        copy(
                            isReEnrolling = false,
                            hasSigningKey = true,
                            signingPhase = SigningPhase.Idle,
                        )
                    }
                    sendEffect(SecurityUiEffect.ShowSnackbar("Устройство успешно перепривязано"))
                }

                is AppResult.Error -> {
                    updateState {
                        copy(
                            isReEnrolling = false,
                            bannerMessage = res.error.message,
                        )
                    }
                }
            }
        }
    }
}
