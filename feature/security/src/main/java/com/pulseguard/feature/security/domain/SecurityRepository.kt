package com.pulseguard.feature.security.domain

import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.database.entity.SecurityAlertEntity
import kotlinx.coroutines.flow.Flow

enum class WsConnectionState {
    CONNECTING,
    CONNECTED,
    RECONNECTING,
}

sealed interface SecurityRealtimeEvent {
    data class WebSocketStateChanged(val state: WsConnectionState) : SecurityRealtimeEvent
    data class ChallengeReceived(val alert: SecurityAlertEntity) : SecurityRealtimeEvent
}

interface SecurityRepository {
    fun observeAlerts(): Flow<List<SecurityAlertEntity>>
    suspend fun syncAlertsFromRest(): AppResult<List<SecurityAlertEntity>>
    fun observeRealtimeEvents(): Flow<SecurityRealtimeEvent>

    suspend fun confirmPayment(
        txId: String,
        deviceId: String,
        nonce: String,
        signatureB64: String,
    ): AppResult<Unit>

    suspend fun rejectPayment(txId: String): AppResult<Unit>
    suspend fun reEnrollDevice(): AppResult<Unit>

    fun hasSigningKey(): Boolean
    fun getDeviceId(): String?
}
