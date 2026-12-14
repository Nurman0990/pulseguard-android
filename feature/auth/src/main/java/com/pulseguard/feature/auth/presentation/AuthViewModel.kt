package com.pulseguard.feature.auth.presentation

import androidx.lifecycle.viewModelScope
import com.pulseguard.core.common.mvi.BaseMviViewModel
import com.pulseguard.core.common.result.AppError
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.feature.auth.domain.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val isRegisterMode: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface AuthUiIntent {
    data class EmailChanged(val email: String) : AuthUiIntent
    data class PasswordChanged(val password: String) : AuthUiIntent
    data class ConfirmPasswordChanged(val confirmPassword: String) : AuthUiIntent
    data class SwitchMode(val isRegisterMode: Boolean) : AuthUiIntent
    data object SubmitClicked : AuthUiIntent
    data object DismissError : AuthUiIntent
}

sealed interface AuthUiEffect {
    data class NavigateToHome(
        val deviceEnrolled: Boolean,
        val enrollmentWarning: String? = null,
    ) : AuthUiEffect
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : BaseMviViewModel<AuthUiState, AuthUiIntent, AuthUiEffect>(AuthUiState()) {

    override fun onIntent(intent: AuthUiIntent) {
        when (intent) {
            is AuthUiIntent.EmailChanged -> updateState {
                copy(email = intent.email, errorMessage = null)
            }

            is AuthUiIntent.PasswordChanged -> updateState {
                copy(password = intent.password, errorMessage = null)
            }

            is AuthUiIntent.ConfirmPasswordChanged -> updateState {
                copy(confirmPassword = intent.confirmPassword, errorMessage = null)
            }

            is AuthUiIntent.SwitchMode -> updateState {
                copy(
                    isRegisterMode = intent.isRegisterMode,
                    errorMessage = null,
                )
            }

            AuthUiIntent.DismissError -> updateState { copy(errorMessage = null) }

            AuthUiIntent.SubmitClicked -> submit()
        }
    }

    private fun submit() {
        val snapshot = currentState
        if (snapshot.isLoading) return

        val validationError = validate(snapshot)
        if (validationError != null) {
            updateState { copy(errorMessage = validationError) }
            return
        }

        updateState { copy(isLoading = true, errorMessage = null) }

        viewModelScope.launch {
            val result = if (snapshot.isRegisterMode) {
                authRepository.register(snapshot.email, snapshot.password)
            } else {
                authRepository.login(snapshot.email, snapshot.password)
            }

            when (result) {
                is AppResult.Success -> {
                    updateState { copy(isLoading = false) }
                    sendEffect(
                        AuthUiEffect.NavigateToHome(
                            deviceEnrolled = result.data.deviceEnrolled,
                            enrollmentWarning = result.data.enrollmentWarning,
                        ),
                    )
                }

                is AppResult.Error -> {
                    updateState {
                        copy(
                            isLoading = false,
                            errorMessage = mapErrorMessage(result.error),
                        )
                    }
                }
            }
        }
    }

    private fun validate(state: AuthUiState): String? {
        val trimmedEmail = state.email.trim()
        if (trimmedEmail.isEmpty() || !EMAIL_REGEX.matches(trimmedEmail)) {
            return "Введите корректный email"
        }
        if (state.password.length < MIN_PASSWORD_LENGTH) {
            return "Пароль должен содержать минимум $MIN_PASSWORD_LENGTH символов"
        }
        if (state.isRegisterMode && state.password != state.confirmPassword) {
            return "Пароли не совпадают"
        }
        return null
    }

    private fun mapErrorMessage(error: AppError): String = when (error) {
        is AppError.Unauthorized -> error.message
        is AppError.Conflict -> error.message
        is AppError.Validation -> error.message
        is AppError.Network -> error.message
        is AppError.Forbidden -> error.message
        is AppError.Expired -> error.message
        is AppError.Server -> error.message
        is AppError.Unknown -> error.message
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 6
        val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    }
}
