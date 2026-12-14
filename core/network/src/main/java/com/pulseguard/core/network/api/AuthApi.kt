package com.pulseguard.core.network.api

import com.pulseguard.core.network.dto.LoginRequest
import com.pulseguard.core.network.dto.LogoutRequest
import com.pulseguard.core.network.dto.RefreshRequest
import com.pulseguard.core.network.dto.RegisterRequest
import com.pulseguard.core.network.dto.RegisterResponse
import com.pulseguard.core.network.dto.TokenResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface AuthApi {
    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequest): RegisterResponse

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): TokenResponse

    @POST("auth/refresh")
    suspend fun refresh(@Body request: RefreshRequest): Response<TokenResponse>

    @POST("auth/logout")
    suspend fun logout(@Body request: LogoutRequest): Response<Unit>
}
