package com.pulseguard.feature.auth.presentation

import app.cash.turbine.test
import com.pulseguard.core.common.result.AppError
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.feature.auth.MainDispatcherRule
import com.pulseguard.feature.auth.domain.AuthRepository
import com.pulseguard.feature.auth.domain.AuthSessionResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var authRepository: AuthRepository
    private lateinit var viewModel: AuthViewModel

    @Before
    fun setUp() {
        authRepository = mockk(relaxed = true)
        viewModel = AuthViewModel(authRepository)
    }

    @Test
    fun `successful login emits NavigateToHome effect and resets loading`() = runTest {
        coEvery {
            authRepository.login("user@pulseguard.io", "secret123")
        } returns AppResult.Success(AuthSessionResult(deviceEnrolled = true))

        viewModel.effects.test {
            viewModel.onIntent(AuthUiIntent.EmailChanged("user@pulseguard.io"))
            viewModel.onIntent(AuthUiIntent.PasswordChanged("secret123"))
            viewModel.onIntent(AuthUiIntent.SubmitClicked)

            advanceUntilIdle()

            val effect = awaitItem()
            assertEquals(
                AuthUiEffect.NavigateToHome(deviceEnrolled = true, enrollmentWarning = null),
                effect,
            )
            assertFalse(viewModel.state.value.isLoading)
            assertNull(viewModel.state.value.errorMessage)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `invalid email sets validation error in StateFlow without calling repository`() = runTest {
        viewModel.onIntent(AuthUiIntent.EmailChanged("not-an-email"))
        viewModel.onIntent(AuthUiIntent.PasswordChanged("secret123"))
        viewModel.onIntent(AuthUiIntent.SubmitClicked)

        advanceUntilIdle()

        assertNotNull(viewModel.state.value.errorMessage)
        assertFalse(viewModel.state.value.isLoading)
        coVerify(exactly = 0) { authRepository.login(any(), any()) }
    }

    @Test
    fun `server 401 Unauthorized updates StateFlow with errorMessage`() = runTest {
        coEvery {
            authRepository.login("user@pulseguard.io", "wrongpass")
        } returns AppResult.Error(AppError.Unauthorized("Неверный email или пароль"))

        viewModel.onIntent(AuthUiIntent.EmailChanged("user@pulseguard.io"))
        viewModel.onIntent(AuthUiIntent.PasswordChanged("wrongpass"))
        viewModel.onIntent(AuthUiIntent.SubmitClicked)

        advanceUntilIdle()

        assertFalse(viewModel.state.value.isLoading)
        assertEquals("Неверный email или пароль", viewModel.state.value.errorMessage)
    }
}
