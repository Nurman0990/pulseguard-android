package com.pulseguard.core.common.session

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SessionEvent {
    data object SessionExpired : SessionEvent
}

/**
 * Application-wide event bus for session lifecycle events (e.g., refresh token failure).
 */
interface SessionEventBus {
    val events: SharedFlow<SessionEvent>
    suspend fun emit(event: SessionEvent)
    fun tryEmit(event: SessionEvent): Boolean
}

@Singleton
class DefaultSessionEventBus @Inject constructor() : SessionEventBus {
    private val _events = MutableSharedFlow<SessionEvent>(
        replay = 0,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    override suspend fun emit(event: SessionEvent) {
        _events.emit(event)
    }

    override fun tryEmit(event: SessionEvent): Boolean = _events.tryEmit(event)
}
