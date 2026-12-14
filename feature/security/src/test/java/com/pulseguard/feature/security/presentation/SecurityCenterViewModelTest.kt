package com.pulseguard.feature.security.presentation

import androidx.biometric.BiometricPrompt
import app.cash.turbine.test
import com.pulseguard.core.common.result.AppError
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.crypto.CryptoPreparationResult
import com.pulseguard.core.crypto.DeviceCryptoManager
import com.pulseguard.core.database.entity.SecurityAlertEntity
import com.pulseguard.feature.security.MainDispatcherRule
import com.pulseguard.feature.security.domain.SecurityRealtimeEvent
import com.pulseguard.feature.security.domain.SecurityRepository
import com.pulseguard.feature.security.domain.WsConnectionState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityCenterViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var securityRepository: SecurityRepository
    private lateinit var deviceCryptoManager: DeviceCryptoManager
    private val alertsFlow = MutableStateFlow<List<SecurityAlertEntity>>(emptyList())
    private val realtimeEventsFlow = MutableSharedFlow<SecurityRealtimeEvent>(extraBufferCapacity = 8)

    private val sampleAlert = SecurityAlertEntity(
        txId = "tx-99",
        amount = "500.00",
        currency = "USD",
        recipientId = "suspicious@example.com",
        riskScore = 88.0,
        riskLevel = "CRITICAL",
        aiSummary = "High velocity transfer",
        triggeredRulesJson = """["velocity","new_device"]""",
        recommendation = "CONFIRM_BIOMETRIC",
        deviceId = "dev-1",
        nonce = "nonce-99",
        canonicalPayload = "tx-99|500.00|USD|nonce-99",
        expiresAtIso = "2026-12-15T12:00:00Z",
        dismissed = false,
    )

    @Before
    fun setUp() {
        securityRepository = mockk(relaxed = true)
        deviceCryptoManager = mockk(relaxed = true)

        every { securityRepository.observeAlerts() } returns alertsFlow
        every { securityRepository.observeRealtimeEvents() } returns realtimeEventsFlow
        every { securityRepository.hasSigningKey() } returns true
        every { securityRepository.getDeviceId() } returns "dev-1"
        coEvery { securityRepository.syncAlertsFromRest() } returns AppResult.Success(emptyList())
    }

    @Test
    fun `realtime challenge and reconnect events update WebSocket state and emit snackbar`() = runTest {
        val viewModel = SecurityCenterViewModel(securityRepository, deviceCryptoManager)
        advanceUntilIdle()

        viewModel.effects.test {
            realtimeEventsFlow.emit(SecurityRealtimeEvent.WebSocketStateChanged(WsConnectionState.CONNECTED))
            realtimeEventsFlow.emit(SecurityRealtimeEvent.ChallengeReceived(sampleAlert))
            advanceUntilIdle()

            assertEquals(WsConnectionState.CONNECTED, viewModel.state.value.wsState)
            val effect = awaitItem()
            assertTrue(effect is SecurityUiEffect.ShowSnackbar)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `full biometric signing flow confirms payment`() = runTest {
        val cryptoObject = mockk<BiometricPrompt.CryptoObject>()
        every { deviceCryptoManager.prepareSigningCryptoObject() } returns CryptoPreparationResult.Ready(cryptoObject)
        every { deviceCryptoManager.signPayload(cryptoObject, sampleAlert.canonicalPayload) } returns "DER_SIG_B64"
        coEvery {
            securityRepository.confirmPayment("tx-99", "dev-1", "nonce-99", "DER_SIG_B64")
        } returns AppResult.Success(Unit)

        val viewModel = SecurityCenterViewModel(securityRepository, deviceCryptoManager)
        advanceUntilIdle()

        viewModel.effects.test {
            viewModel.onIntent(SecurityUiIntent.ConfirmClicked(sampleAlert))
            val launchEffect = awaitItem()
            assertEquals(SecurityUiEffect.LaunchBiometricPrompt(sampleAlert, cryptoObject), launchEffect)
            assertEquals(SigningPhase.AwaitingBiometric("tx-99"), viewModel.state.value.signingPhase)

            viewModel.onIntent(SecurityUiIntent.BiometricSucceeded(sampleAlert, cryptoObject))
            advanceUntilIdle()

            val snackEffect = awaitItem()
            assertEquals(SecurityUiEffect.ShowSnackbar("Перевод подтверждён"), snackEffect)
            assertEquals(SigningPhase.Confirmed("tx-99"), viewModel.state.value.signingPhase)
            cancelAndIgnoreRemainingEvents()
        }

        coVerify(exactly = 1) {
            securityRepository.confirmPayment("tx-99", "dev-1", "nonce-99", "DER_SIG_B64")
        }
    }

    @Test
    fun `KeyInvalidated sets KeyInvalidated phase and shows re-enroll banner`() = runTest {
        every { deviceCryptoManager.prepareSigningCryptoObject() } returns CryptoPreparationResult.KeyInvalidated

        val viewModel = SecurityCenterViewModel(securityRepository, deviceCryptoManager)
        advanceUntilIdle()

        viewModel.onIntent(SecurityUiIntent.ConfirmClicked(sampleAlert))

        assertEquals(SigningPhase.KeyInvalidated, viewModel.state.value.signingPhase)
        assertFalse(viewModel.state.value.hasSigningKey)
        assertTrue(viewModel.state.value.bannerMessage?.contains("перепривяжите") == true)
    }

    @Test
    fun `409 Conflict and 410 Gone surface error phase, and rejectPayment transitions to Rejected`() = runTest {
        val cryptoObject = mockk<BiometricPrompt.CryptoObject>()
        every { deviceCryptoManager.signPayload(cryptoObject, any()) } returns "SIG"
        coEvery {
            securityRepository.confirmPayment(any(), any(), any(), any())
        } returnsMany listOf(
            AppResult.Error(AppError.Conflict("Челлендж уже использован")),
            AppResult.Error(AppError.Expired("Время подтверждения истекло")),
        )
        coEvery { securityRepository.rejectPayment("tx-99") } returns AppResult.Success(Unit)

        val viewModel = SecurityCenterViewModel(securityRepository, deviceCryptoManager)
        advanceUntilIdle()

        // 409 Conflict
        viewModel.onIntent(SecurityUiIntent.BiometricSucceeded(sampleAlert, cryptoObject))
        advanceUntilIdle()
        assertEquals(SigningPhase.Error("Челлендж уже использован"), viewModel.state.value.signingPhase)

        // 410 Gone
        viewModel.onIntent(SecurityUiIntent.BiometricSucceeded(sampleAlert, cryptoObject))
        advanceUntilIdle()
        assertEquals(SigningPhase.Error("Время подтверждения истекло"), viewModel.state.value.signingPhase)

        // Reject
        viewModel.onIntent(SecurityUiIntent.RejectClicked(sampleAlert))
        advanceUntilIdle()
        assertEquals(SigningPhase.Rejected("tx-99"), viewModel.state.value.signingPhase)
    }
}
