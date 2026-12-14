package com.pulseguard.core.network.ws

import com.pulseguard.core.common.storage.TokenStorage
import com.pulseguard.core.network.auth.AuthInterceptor
import com.pulseguard.core.network.di.WsClient
import com.pulseguard.core.network.di.WsUrl
import com.pulseguard.core.network.dto.SecurityAlertDto
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

sealed interface WsEvent {
    data object Connected : WsEvent
    data object Reconnected : WsEvent
    data class AlertReceived(val alert: SecurityAlertDto) : WsEvent
    data class PaymentCompleted(val txId: String? = null) : WsEvent
    data class RawMessage(val text: String) : WsEvent
    data class Disconnected(val code: Int, val reason: String) : WsEvent
    data class Error(val throwable: Throwable) : WsEvent
}

/**
 * OkHttp WebSocket client for WS /ws/alerts with exponential-backoff reconnection
 * and ping/pong keep-alive configured on the underlying [OkHttpClient].
 */
@Singleton
class AlertsWebSocketClient @Inject constructor(
    @WsClient private val okHttpClient: OkHttpClient,
    @WsUrl private val wsUrl: String,
    private val tokenStorage: TokenStorage,
    private val json: Json,
) {

    fun observeAlerts(): Flow<WsEvent> = flow {
        var backoffMs = INITIAL_BACKOFF_MS
        var hasConnectedBefore = false

        while (currentCoroutineContext().isActive) {
            var connectedInSession = false

            connectOnce().collect { event ->
                if (event is WsEvent.Connected) {
                    connectedInSession = true
                    backoffMs = INITIAL_BACKOFF_MS
                    if (hasConnectedBefore) {
                        emit(WsEvent.Reconnected)
                    } else {
                        hasConnectedBefore = true
                        emit(WsEvent.Connected)
                    }
                } else {
                    emit(event)
                }
            }

            if (!currentCoroutineContext().isActive) break

            val delayMs = if (connectedInSession) INITIAL_BACKOFF_MS else backoffMs
            Timber.d("WebSocket disconnected; reconnecting in %d ms", delayMs)
            delay(delayMs)
            backoffMs = min(backoffMs * 2, MAX_BACKOFF_MS)
        }
    }

    private fun connectOnce(): Flow<WsEvent> = callbackFlow {
        val requestBuilder = Request.Builder().url(wsUrl)
        tokenStorage.getAccessToken()?.takeIf { it.isNotBlank() }?.let { token ->
            requestBuilder.header(
                AuthInterceptor.HEADER_AUTHORIZATION,
                "${AuthInterceptor.BEARER_PREFIX}$token",
            )
        }

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trySend(WsEvent.Connected)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val event = parseMessage(text)
                trySend(event)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(NORMAL_CLOSURE_CODE, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                trySend(WsEvent.Disconnected(code, reason))
                close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                trySend(WsEvent.Error(t))
                close()
            }
        }

        val webSocket = okHttpClient.newWebSocket(requestBuilder.build(), listener)
        awaitClose {
            webSocket.close(NORMAL_CLOSURE_CODE, "Flow cancelled")
        }
    }

    private fun parseMessage(text: String): WsEvent {
        return try {
            val root = json.parseToJsonElement(text).jsonObject
            val eventType = (root["event"] ?: root["type"])?.jsonPrimitive?.contentOrNull
            when (eventType) {
                "security.challenge" -> {
                    val payload: JsonObject = root["data"]?.jsonObject
                        ?: root["payload"]?.jsonObject
                        ?: root
                    WsEvent.AlertReceived(json.decodeFromJsonElement<SecurityAlertDto>(payload))
                }

                "payment.completed" -> {
                    val payload = root["data"]?.jsonObject ?: root["payload"]?.jsonObject ?: root
                    val txId = (payload["tx_id"] ?: payload["id"])?.jsonPrimitive?.contentOrNull
                    WsEvent.PaymentCompleted(txId)
                }

                else -> {
                    if (root.containsKey("tx_id") && root.containsKey("canonical_payload")) {
                        WsEvent.AlertReceived(json.decodeFromJsonElement<SecurityAlertDto>(root))
                    } else {
                        WsEvent.RawMessage(text)
                    }
                }
            }
        } catch (_: Throwable) {
            WsEvent.RawMessage(text)
        }
    }

    private companion object {
        const val INITIAL_BACKOFF_MS = 1_000L
        const val MAX_BACKOFF_MS = 60_000L
        const val NORMAL_CLOSURE_CODE = 1000
    }
}
