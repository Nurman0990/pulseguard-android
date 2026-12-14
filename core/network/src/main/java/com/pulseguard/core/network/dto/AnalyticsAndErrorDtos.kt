package com.pulseguard.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TopRecipientDto(
    @SerialName("recipient_id") val recipientId: String? = null,
    @SerialName("recipient_email") val recipientEmail: String? = null,
    @SerialName("total_amount") val totalAmount: String,
    @SerialName("tx_count") val txCount: Int = 0,
)

@Serializable
data class SpendingSummaryDto(
    @SerialName("period_days") val periodDays: Int = 30,
    @SerialName("total_spent") val totalSpent: String,
    val currency: String = "USD",
    @SerialName("transaction_count") val transactionCount: Int = 0,
    @SerialName("average_amount") val averageAmount: String? = null,
    @SerialName("moving_average") val movingAverage: String? = null,
    @SerialName("top_recipients") val topRecipients: List<TopRecipientDto> = emptyList(),
)

@Serializable
data class ErrorResponseDto(
    val detail: String? = null,
    val message: String? = null,
    val code: String? = null,
)
