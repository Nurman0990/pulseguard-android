package com.pulseguard.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SpendingSummaryDto(
    @SerialName("period_days") val periodDays: Int = 30,
    @SerialName("total_spent") val totalSpent: String,
    val currency: String = "USD",
    @SerialName("transaction_count") val transactionCount: Int = 0,
    @SerialName("average_amount") val averageAmount: String? = null,
)

@Serializable
data class ErrorResponseDto(
    val detail: String? = null,
    val message: String? = null,
    val code: String? = null,
)
