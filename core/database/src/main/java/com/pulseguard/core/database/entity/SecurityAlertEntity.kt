package com.pulseguard.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "security_alerts")
data class SecurityAlertEntity(
    @PrimaryKey val txId: String,
    val amount: String,
    val currency: String,
    val recipientId: String,
    val riskScore: Double,
    val riskLevel: String,
    val aiSummary: String?,
    val triggeredRulesJson: String,
    val recommendation: String?,
    val deviceId: String?,
    val nonce: String,
    val canonicalPayload: String,
    val expiresAtIso: String,
    val dismissed: Boolean,
)
