package com.pulseguard.core.common.mvi

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Base MVI contract for unidirectional data flow across all feature ViewModels.
 */
interface MviViewModel<State, Intent, Effect> {
    val state: StateFlow<State>
    val effects: SharedFlow<Effect>
    fun onIntent(intent: Intent)
}

/**
 * Base ViewModel implementing [MviViewModel] with thread-safe state updates and buffered effects.
 */
abstract class BaseMviViewModel<State, Intent, Effect>(
    initialState: State,
) : ViewModel(), MviViewModel<State, Intent, Effect> {

    private val _state = MutableStateFlow(initialState)
    override val state: StateFlow<State> = _state.asStateFlow()

    private val _effects = MutableSharedFlow<Effect>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val effects: SharedFlow<Effect> = _effects.asSharedFlow()

    protected val currentState: State
        get() = _state.value

    protected fun updateState(reducer: State.() -> State) {
        _state.update { it.reducer() }
    }

    protected fun sendEffect(effect: Effect) {
        viewModelScope.launch {
            _effects.emit(effect)
        }
    }
}
