package com.pulseguard.core.network.api

import com.pulseguard.core.network.dto.ConfirmPaymentRequest
import com.pulseguard.core.network.dto.PaymentActionResponse
import com.pulseguard.core.network.dto.SecurityAlertDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface SecurityApi {
    @GET("security/alerts")
    suspend fun getAlerts(): List<SecurityAlertDto>

    @POST("payments/{tx_id}/confirm")
    suspend fun confirmPayment(
        @Path("tx_id") txId: String,
        @Body request: ConfirmPaymentRequest,
    ): PaymentActionResponse

    @POST("payments/{tx_id}/reject")
    suspend fun rejectPayment(@Path("tx_id") txId: String): PaymentActionResponse
}
