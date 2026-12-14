package com.pulseguard.feature.security.data

import com.pulseguard.core.common.coroutines.DispatcherProvider
import com.pulseguard.core.common.result.AppError
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.common.storage.TokenStorage
import com.pulseguard.core.crypto.DeviceCryptoManager
import com.pulseguard.core.database.dao.SecurityAlertDao
import com.pulseguard.core.database.entity.SecurityAlertEntity
import com.pulseguard.core.network.api.DevicesApi
import com.pulseguard.core.network.api.SecurityApi
import com.pulseguard.core.network.dto.ConfirmPaymentRequest
import com.pulseguard.core.network.dto.EnrollDeviceRequest
import com.pulseguard.core.network.dto.SecurityAlertDto
import com.pulseguard.core.network.ws.AlertsWebSocketClient
import com.pulseguard.core.network.ws.WsEvent
import com.pulseguard.feature.security.domain.SecurityRealtimeEvent
import com.pulseguard.feature.security.domain.SecurityRepository
import com.pulseguard.feature.security.domain.WsConnectionState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SecurityRepositoryImpl @Inject constructor(
    private val securityApi: SecurityApi,
    private val devicesApi: DevicesApi,
    private val securityAlertDao: SecurityAlertDao,
    private val alertsWebSocketClient: AlertsWebSocketClient,
    private val deviceCryptoManager: DeviceCryptoManager,
    private val tokenStorage: TokenStorage,
    private val json: Json,
    private val dispatchers: DispatcherProvider,
) : SecurityRepository {

    override fun observeAlerts(): Flow<List<SecurityAlertEntity>> =
        securityAlertDao.observeActiveAlerts()

    override suspend fun syncAlertsFromRest(): AppResult<List<SecurityAlertEntity>> =
        withContext(dispatchers.io) {
            try {
                val entities = securityApi.getAlerts().map { it.toEntity() }
                securityAlertDao.clearAll()
                if (entities.isNotEmpty()) {
                    securityAlertDao.upsertAll(entities)
                }
                AppResult.Success(entities)
            } catch (t: Throwable) {
                AppResult.Error(mapThrowable(t))
            }
        }

    override fun observeRealtimeEvents(): Flow<SecurityRealtimeEvent> =
        alertsWebSocketClient.observeAlerts().mapNotNull { wsEvent ->
            when (wsEvent) {
                WsEvent.Connected -> {
                    SecurityRealtimeEvent.WebSocketStateChanged(WsConnectionState.CONNECTED)
                }

                WsEvent.Reconnected -> {
                    syncAlertsFromRest()
                    SecurityRealtimeEvent.WebSocketStateChanged(WsConnectionState.CONNECTED)
                }

                is WsEvent.AlertReceived -> {
                    val entity = wsEvent.alert.toEntity()
                    securityAlertDao.upsertAll(listOf(entity))
                    SecurityRealtimeEvent.ChallengeReceived(entity)
                }

                is WsEvent.Disconnected, is WsEvent.Error -> {
                    SecurityRealtimeEvent.WebSocketStateChanged(WsConnectionState.RECONNECTING)
                }

                is WsEvent.PaymentCompleted, is WsEvent.RawMessage -> null
            }
        }

    override suspend fun confirmPayment(
        txId: String,
        deviceId: String,
        nonce: String,
        signatureB64: String,
    ): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            securityApi.confirmPayment(
                txId = txId,
                request = ConfirmPaymentRequest(
                    deviceId = deviceId,
                    nonce = nonce,
                    signatureB64 = signatureB64,
                ),
            )
            securityAlertDao.markDismissed(txId)
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            AppResult.Error(mapThrowable(t))
        }
    }

    override suspend fun rejectPayment(txId: String): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            securityApi.rejectPayment(txId)
            securityAlertDao.markDismissed(txId)
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            AppResult.Error(mapThrowable(t))
        }
    }

    override suspend fun reEnrollDevice(): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            deviceCryptoManager.deleteSigningKey()
            when (val keyResult = deviceCryptoManager.ensureKeyPairAndGetPublicKeyPem()) {
                is AppResult.Error -> AppResult.Error(keyResult.error)
                is AppResult.Success -> {
                    val deviceId = tokenStorage.getDeviceId()
                        ?: UUID.randomUUID().toString().also { tokenStorage.saveDeviceId(it) }
                    devicesApi.enrollDevice(
                        EnrollDeviceRequest(
                            deviceId = deviceId,
                            publicKeyPem = keyResult.data,
                        ),
                    )
                    AppResult.Success(Unit)
                }
            }
        } catch (t: Throwable) {
            AppResult.Error(mapThrowable(t))
        }
    }

    override fun hasSigningKey(): Boolean = deviceCryptoManager.hasSigningKey()

    override fun getDeviceId(): String? = tokenStorage.getDeviceId()

    private fun SecurityAlertDto.toEntity(): SecurityAlertEntity {
        val verdict = aiVerdict
        val rules = verdict?.triggeredRules?.takeIf { it.isNotEmpty() }
            ?: verdict?.riskFactors
            ?: emptyList()
        val effectiveScore = riskScore ?: 0.0
        val computedRiskLevel = verdict?.riskLevel ?: when {
            effectiveScore >= 80.0 -> "CRITICAL"
            effectiveScore >= 50.0 -> "HIGH"
            else -> "MEDIUM"
        }
        return SecurityAlertEntity(
            txId = txId,
            amount = amount,
            currency = currency,
            recipientId = recipientId,
            riskScore = effectiveScore,
            riskLevel = computedRiskLevel,
            aiSummary = verdict?.summary ?: verdict?.reason,
            triggeredRulesJson = json.encodeToString(rules),
            recommendation = verdict?.recommendation ?: verdict?.decision,
            deviceId = deviceId,
            nonce = nonce,
            canonicalPayload = canonicalPayload,
            expiresAtIso = expiresAt,
            dismissed = false,
        )
    }

    private fun mapThrowable(t: Throwable): AppError = when (t) {
        is HttpException -> when (t.code()) {
            401 -> AppError.Unauthorized("Сессия истекла")
            403 -> AppError.Forbidden("Невалидная подпись устройства")
            409 -> AppError.Conflict("Челлендж уже использован")
            410 -> AppError.Expired("Время подтверждения истекло")
            422 -> AppError.Validation("Некорректные параметры подтверждения")
            else -> AppError.Server(t.code(), "Ошибка сервера (${t.code()})")
        }

        is IOException -> AppError.Network(t, "Нет соединения с сервером")
        else -> AppError.Unknown(t, t.localizedMessage ?: "Неизвестная ошибка")
    }
}
