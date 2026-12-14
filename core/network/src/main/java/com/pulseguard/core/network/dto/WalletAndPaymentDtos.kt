package com.pulseguard.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Monetary fields (balance, heldBalance) are strictly represented as String
 * to preserve exact decimal precision from pulseguard-api.
 */
@Serializable
data class WalletDto(
    val id: String,
    val email: String,
    val balance: String,
    @SerialName("held_balance") val heldBalance: String,
    val currency: String,
)

@Serializable
data class CreatePaymentRequest(
    @SerialName("recipient_email") val recipientEmail: String? = null,
    @SerialName("recipient_id") val recipientId: String? = null,
    val amount: String,
    val currency: String = "USD",
)

@Serializable
data class PaymentDto(
    val id: String,
    @SerialName("idempotency_key") val idempotencyKey: String? = null,
    @SerialName("sender_id") val senderId: String? = null,
    @SerialName("recipient_id") val recipientId: String? = null,
    @SerialName("recipient_email") val recipientEmail: String? = null,
    val amount: String,
    val currency: String,
    val status: String,
    @SerialName("risk_score") val riskScore: Double? = null,
    @SerialName("ai_verdict") val aiVerdict: AIVerdictDto? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class TransactionListResponseDto(
    val items: List<PaymentDto> = emptyList(),
    val total: Int = 0,
    val limit: Int = 20,
    val offset: Int = 0,
)
