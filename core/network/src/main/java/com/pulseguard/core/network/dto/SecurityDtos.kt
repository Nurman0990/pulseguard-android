package com.pulseguard.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AIVerdictDto(
    val decision: String,
    val reason: String? = null,
    @SerialName("risk_factors") val riskFactors: List<String> = emptyList(),
    val confidence: Double? = null,
)

@Serializable
data class SecurityAlertDto(
    @SerialName("tx_id") val txId: String,
    val amount: String,
    val currency: String,
    @SerialName("recipient_id") val recipientId: String,
    @SerialName("risk_score") val riskScore: Double,
    @SerialName("ai_verdict") val aiVerdict: AIVerdictDto? = null,
    @SerialName("device_id") val deviceId: String? = null,
    val nonce: String,
    @SerialName("canonical_payload") val canonicalPayload: String,
    @SerialName("expires_at") val expiresAt: String,
)

@Serializable
data class ConfirmPaymentRequest(
    @SerialName("device_id") val deviceId: String,
    val nonce: String,
    @SerialName("signature_b64") val signatureB64: String,
)

@Serializable
data class PaymentActionResponse(
    @SerialName("tx_id") val txId: String? = null,
    val status: String? = null,
    val message: String? = null,
)
