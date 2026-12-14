package com.pulseguard.core.network.api

import com.pulseguard.core.network.dto.WalletDto
import retrofit2.http.GET

interface WalletApi {
    @GET("wallet/me")
    suspend fun getWalletMe(): WalletDto
}
