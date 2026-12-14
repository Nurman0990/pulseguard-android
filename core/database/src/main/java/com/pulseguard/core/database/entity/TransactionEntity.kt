package com.pulseguard.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transactions",
    indices = [
        Index(
            value = ["status", "createdAtIso"],
            name = "index_transactions_status_createdAtIso",
        ),
    ],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val senderId: String?,
    val recipientId: String?,
    val amount: String,
    val currency: String,
    val status: String,
    val riskScore: Double?,
    val aiSummary: String?,
    val createdAtIso: String,
    val isLocalOnly: Boolean,
    val localNote: String? = null,
)
