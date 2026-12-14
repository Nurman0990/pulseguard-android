package com.pulseguard.feature.auth.domain

import com.pulseguard.core.common.result.AppResult

data class AuthSessionResult(
    val deviceEnrolled: Boolean,
    val enrollmentWarning: String? = null,
)

interface AuthRepository {
    suspend fun login(email: String, password: String): AppResult<AuthSessionResult>
    suspend fun register(email: String, password: String): AppResult<AuthSessionResult>
    suspend fun logout(): AppResult<Unit>
    fun isLoggedIn(): Boolean
}
