package com.pulseguard.core.network.api

import com.pulseguard.core.network.dto.CreatePaymentRequest
import com.pulseguard.core.network.dto.PaymentDto
import com.pulseguard.core.network.dto.TransactionListResponseDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface PaymentsApi {
    @POST("payments")
    suspend fun createPayment(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: CreatePaymentRequest,
    ): PaymentDto

    @GET("payments")
    suspend fun getPayments(
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: Int = 0,
        @Query("status") status: String? = null,
    ): TransactionListResponseDto

    @GET("payments/{tx_id}")
    suspend fun getPayment(@Path("tx_id") txId: String): PaymentDto
}
