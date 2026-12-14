package com.pulseguard.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.pulseguard.core.database.dao.SecurityAlertDao
import com.pulseguard.core.database.dao.TransactionDao
import com.pulseguard.core.database.dao.WalletDao
import com.pulseguard.core.database.entity.SecurityAlertEntity
import com.pulseguard.core.database.entity.TransactionEntity
import com.pulseguard.core.database.entity.WalletEntity

@Database(
    entities = [
        WalletEntity::class,
        TransactionEntity::class,
        SecurityAlertEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class PulseGuardDatabase : RoomDatabase() {
    abstract fun walletDao(): WalletDao
    abstract fun transactionDao(): TransactionDao
    abstract fun securityAlertDao(): SecurityAlertDao

    companion object {
        const val DATABASE_NAME = "pulseguard.db"

        /**
         * Migrates schema v1 -> v2:
         * - Adds nullable `localNote` column to `transactions`
         * - Creates composite index on `(status, createdAtIso)` for filtered history queries
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN localNote TEXT")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_status_createdAtIso " +
                        "ON transactions(status, createdAtIso)",
                )
            }
        }
    }
}
