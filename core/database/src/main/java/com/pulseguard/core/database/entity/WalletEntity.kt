package com.pulseguard.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "wallets")
data class WalletEntity(
    @PrimaryKey val userId: String,
    val email: String,
    val balance: String,
    val heldBalance: String,
    val currency: String,
    val updatedAtEpochMs: Long,
)
