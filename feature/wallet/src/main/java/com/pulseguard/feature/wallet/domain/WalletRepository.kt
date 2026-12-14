package com.pulseguard.feature.wallet.domain

import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.database.entity.TransactionEntity
import com.pulseguard.core.database.entity.WalletEntity
import com.pulseguard.core.network.dto.SpendingSummaryDto
import com.pulseguard.core.network.ws.WsEvent
import kotlinx.coroutines.flow.Flow

interface WalletRepository {
    fun observeWallet(): Flow<WalletEntity?>
    suspend fun refreshWallet(): AppResult<WalletEntity>

    fun observeTransactions(statusFilter: String?): Flow<List<TransactionEntity>>
    suspend fun loadTransactionsPage(
        limit: Int,
        offset: Int,
        status: String?,
    ): AppResult<List<TransactionEntity>>

    suspend fun createPayment(
        idempotencyKey: String,
        recipientEmail: String,
        amount: String,
        currency: String,
    ): AppResult<TransactionEntity>

    suspend fun getSpendingSummary(days: Int = 30): AppResult<SpendingSummaryDto>

    fun observePaymentCompletedEvents(): Flow<WsEvent.PaymentCompleted>
}
