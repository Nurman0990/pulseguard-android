package com.pulseguard.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.pulseguard.core.database.entity.SecurityAlertEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SecurityAlertDao {
    @Query("SELECT * FROM security_alerts WHERE dismissed = 0 ORDER BY expiresAtIso ASC")
    fun observeActiveAlerts(): Flow<List<SecurityAlertEntity>>

    @Upsert
    suspend fun upsertAll(alerts: List<SecurityAlertEntity>)

    @Query("UPDATE security_alerts SET dismissed = 1 WHERE txId = :txId")
    suspend fun markDismissed(txId: String)

    @Query("DELETE FROM security_alerts")
    suspend fun clearAll()
}
