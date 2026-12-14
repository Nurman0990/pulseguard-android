package com.pulseguard.feature.wallet.data

import com.pulseguard.core.common.coroutines.DispatcherProvider
import com.pulseguard.core.common.result.AppError
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.database.dao.TransactionDao
import com.pulseguard.core.database.dao.WalletDao
import com.pulseguard.core.database.entity.TransactionEntity
import com.pulseguard.core.database.entity.WalletEntity
import com.pulseguard.core.network.api.AnalyticsApi
import com.pulseguard.core.network.api.PaymentsApi
import com.pulseguard.core.network.api.WalletApi
import com.pulseguard.core.network.dto.CreatePaymentRequest
import com.pulseguard.core.network.dto.PaymentDto
import com.pulseguard.core.network.dto.SpendingSummaryDto
import com.pulseguard.core.network.ws.AlertsWebSocketClient
import com.pulseguard.core.network.ws.WsEvent
import com.pulseguard.feature.wallet.domain.WalletRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WalletRepositoryImpl @Inject constructor(
    private val walletApi: WalletApi,
    private val paymentsApi: PaymentsApi,
    private val analyticsApi: AnalyticsApi,
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val alertsWebSocketClient: AlertsWebSocketClient,
    private val dispatchers: DispatcherProvider,
) : WalletRepository {

    override fun observeWallet(): Flow<WalletEntity?> = walletDao.observeCurrentWallet()

    override suspend fun refreshWallet(): AppResult<WalletEntity> = withContext(dispatchers.io) {
        try {
            val dto = walletApi.getWalletMe()
            val entity = WalletEntity(
                userId = dto.id,
                email = dto.email,
                balance = dto.balance,
                heldBalance = dto.heldBalance,
                currency = dto.currency,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            walletDao.upsert(entity)
            AppResult.Success(entity)
        } catch (t: Throwable) {
            AppResult.Error(mapThrowable(t))
        }
    }

    override fun observeTransactions(statusFilter: String?): Flow<List<TransactionEntity>> =
        if (statusFilter.isNullOrBlank()) {
            transactionDao.observeAll()
        } else {
            transactionDao.observeByStatus(statusFilter)
        }

    override suspend fun loadTransactionsPage(
        limit: Int,
        offset: Int,
        status: String?,
    ): AppResult<List<TransactionEntity>> = withContext(dispatchers.io) {
        try {
            val items = paymentsApi.getPayments(limit = limit, offset = offset, status = status)
                .items
                .map { it.toEntity() }
            transactionDao.upsertAll(items)
            AppResult.Success(items)
        } catch (t: Throwable) {
            AppResult.Error(mapThrowable(t))
        }
    }

    override suspend fun createPayment(
        idempotencyKey: String,
        recipientEmail: String,
        amount: String,
        currency: String,
    ): AppResult<TransactionEntity> = withContext(dispatchers.io) {
        try {
            val dto = paymentsApi.createPayment(
                idempotencyKey = idempotencyKey,
                request = CreatePaymentRequest(
                    recipientEmail = recipientEmail.trim(),
                    amount = amount.trim(),
                    currency = currency,
                ),
            )
            val entity = dto.toEntity()
            transactionDao.upsertAll(listOf(entity))
            AppResult.Success(entity)
        } catch (t: Throwable) {
            AppResult.Error(mapThrowable(t))
        }
    }

    override suspend fun getSpendingSummary(days: Int): AppResult<SpendingSummaryDto> =
        withContext(dispatchers.io) {
            try {
                AppResult.Success(analyticsApi.getSpendingSummary(days))
            } catch (t: Throwable) {
                AppResult.Error(mapThrowable(t))
            }
        }

    override fun observePaymentCompletedEvents(): Flow<WsEvent.PaymentCompleted> =
        alertsWebSocketClient.observeAlerts().filterIsInstance()

    private fun PaymentDto.toEntity(): TransactionEntity = TransactionEntity(
        id = id,
        senderId = senderId,
        recipientId = recipientId ?: recipientEmail,
        amount = amount,
        currency = currency,
        status = status,
        riskScore = riskScore,
        aiSummary = aiVerdict?.summary ?: aiVerdict?.reason,
        createdAtIso = createdAt.orEmpty(),
        isLocalOnly = false,
    )

    private fun mapThrowable(t: Throwable): AppError = when (t) {
        is HttpException -> when (t.code()) {
            401 -> AppError.Unauthorized("Сессия истекла")
            403 -> AppError.Forbidden("Операция запрещена")
            409 -> AppError.Conflict("Конфликт идемпотентности или дубликат операции")
            410 -> AppError.Expired("Срок операции истёк")
            422 -> AppError.Validation("Проверьте корректность суммы и получателя")
            else -> AppError.Server(t.code(), "Ошибка сервера (${t.code()})")
        }

        is IOException -> AppError.Network(t, "Нет соединения с сервером")
        else -> AppError.Unknown(t, t.localizedMessage ?: "Неизвестная ошибка")
    }
}
