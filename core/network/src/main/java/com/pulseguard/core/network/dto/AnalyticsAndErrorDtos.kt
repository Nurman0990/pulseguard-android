package com.pulseguard.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DailySpendingPointDto(
    val day: String,
    @SerialName("daily_total") val dailyTotal: String,
    @SerialName("tx_count") val txCount: Int = 0,
    @SerialName("moving_avg_7d") val movingAvg7d: String,
    @SerialName("delta_from_prev_day") val deltaFromPrevDay: String? = null,
)

@Serializable
data class TopRecipientDto(
    @SerialName("recipient_id") val recipientId: String? = null,
    @SerialName("recipient_email") val recipientEmail: String? = null,
    @SerialName("total_sent") val totalSent: String,
    @SerialName("tx_count") val txCount: Int = 0,
    val rank: Int = 0,
)

@Serializable
data class SpendingSummaryDto(
    val days: Int = 30,
    @SerialName("daily_series") val dailySeries: List<DailySpendingPointDto> = emptyList(),
    @SerialName("top_recipients") val topRecipients: List<TopRecipientDto> = emptyList(),
)

@Serializable
data class ErrorResponseDto(
    val detail: String? = null,
    val message: String? = null,
    val code: String? = null,
)
