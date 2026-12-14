package com.pulseguard.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.pulseguard.core.database.entity.TransactionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseMigrationAndDaoTest {

    private lateinit var context: Context
    private val dbName = "pulseguard_migration_test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun `migration 1 to 2 preserves existing data, adds localNote and status index`() = runTest {
        // 1. Create v1 database manually without localNote column and without status+createdAtIso index
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `wallets` (
                        `userId` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `balance` TEXT NOT NULL,
                        `heldBalance` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`userId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transactions` (
                        `id` TEXT NOT NULL,
                        `senderId` TEXT,
                        `recipientId` TEXT,
                        `amount` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `riskScore` REAL,
                        `aiSummary` TEXT,
                        `createdAtIso` TEXT NOT NULL,
                        `isLocalOnly` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `security_alerts` (
                        `txId` TEXT NOT NULL,
                        `amount` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `recipientId` TEXT NOT NULL,
                        `riskScore` REAL NOT NULL,
                        `riskLevel` TEXT NOT NULL,
                        `aiSummary` TEXT,
                        `triggeredRulesJson` TEXT NOT NULL,
                        `recommendation` TEXT,
                        `deviceId` TEXT,
                        `nonce` TEXT NOT NULL,
                        `canonicalPayload` TEXT NOT NULL,
                        `expiresAtIso` TEXT NOT NULL,
                        `dismissed` INTEGER NOT NULL,
                        PRIMARY KEY(`txId`)
                    )
                    """.trimIndent(),
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build(),
        )

        helper.writableDatabase.use { v1Db ->
            v1Db.execSQL(
                "INSERT INTO wallets (userId, email, balance, heldBalance, currency, updatedAtEpochMs) " +
                    "VALUES ('u-1', 'user@pulseguard.io', '2500.50', '150.00', 'USD', 1700000000000)",
            )
            v1Db.execSQL(
                "INSERT INTO transactions (id, senderId, recipientId, amount, currency, status, riskScore, aiSummary, createdAtIso, isLocalOnly) " +
                    "VALUES ('tx-1', 'u-1', 'u-2', '150.00', 'USD', 'PENDING_CHALLENGE', 0.87, 'Unusual amount', '2026-12-14T10:00:00Z', 0)",
            )
            v1Db.execSQL(
                "INSERT INTO security_alerts (txId, amount, currency, recipientId, riskScore, riskLevel, aiSummary, triggeredRulesJson, recommendation, deviceId, nonce, canonicalPayload, expiresAtIso, dismissed) " +
                    "VALUES ('tx-1', '150.00', 'USD', 'u-2', 0.87, 'HIGH', 'Unusual amount', '[\"velocity\"]', 'CONFIRM_BIOMETRIC', 'dev-1', 'nonce-1', 'tx-1|150.00', '2026-12-14T10:05:00Z', 0)",
            )
        }
        helper.close()

        // 2. Open Room database at version 2 with MIGRATION_1_2 (Room validates schema integrity)
        val roomDb = Room.databaseBuilder(context, PulseGuardDatabase::class.java, dbName)
            .addMigrations(PulseGuardDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        try {
            // Verify migrated wallet
            val wallet = roomDb.walletDao().observeCurrentWallet().first()
            assertNotNull(wallet)
            assertEquals("2500.50", wallet?.balance)
            assertEquals("150.00", wallet?.heldBalance)

            // Verify migrated transaction + null localNote
            val txs = roomDb.transactionDao().observeByStatus("PENDING_CHALLENGE").first()
            assertEquals(1, txs.size)
            assertEquals("tx-1", txs[0].id)
            assertNull(txs[0].localNote)

            // Verify new column localNote is writable in v2
            roomDb.transactionDao().upsertAll(
                listOf(
                    TransactionEntity(
                        id = "tx-2",
                        senderId = "u-1",
                        recipientId = "u-3",
                        amount = "42.00",
                        currency = "USD",
                        status = "COMPLETED",
                        riskScore = 0.05,
                        aiSummary = null,
                        createdAtIso = "2026-12-14T11:00:00Z",
                        isLocalOnly = false,
                        localNote = "Coffee",
                    ),
                ),
            )
            val completed = roomDb.transactionDao().observeByStatus("COMPLETED").first()
            assertEquals(1, completed.size)
            assertEquals("Coffee", completed[0].localNote)

            // Verify index exists in sqlite_master
            val cursor = roomDb.openHelper.readableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type='index' AND name='index_transactions_status_createdAtIso'",
            )
            cursor.use {
                assertTrue(it.moveToFirst())
            }

            // Verify security alerts DAO
            val alerts = roomDb.securityAlertDao().observeActiveAlerts().first()
            assertEquals(1, alerts.size)
            roomDb.securityAlertDao().markDismissed("tx-1")
            val afterDismiss = roomDb.securityAlertDao().observeActiveAlerts().first()
            assertTrue(afterDismiss.isEmpty())
        } finally {
            roomDb.close()
        }
    }
}
