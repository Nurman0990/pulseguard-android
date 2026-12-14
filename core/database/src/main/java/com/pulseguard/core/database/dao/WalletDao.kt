package com.pulseguard.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.pulseguard.core.database.entity.WalletEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WalletDao {
    @Query("SELECT * FROM wallets WHERE userId = :userId LIMIT 1")
    fun observeWallet(userId: String): Flow<WalletEntity?>

    @Query("SELECT * FROM wallets ORDER BY updatedAtEpochMs DESC LIMIT 1")
    fun observeCurrentWallet(): Flow<WalletEntity?>

    @Upsert
    suspend fun upsert(wallet: WalletEntity)

    @Upsert
    suspend fun upsertAll(wallets: List<WalletEntity>)

    @Query("DELETE FROM wallets")
    suspend fun clearAll()
}
