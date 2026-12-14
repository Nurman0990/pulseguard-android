package com.pulseguard.feature.wallet.presentation

import app.cash.turbine.test
import com.pulseguard.core.common.result.AppError
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.database.entity.TransactionEntity
import com.pulseguard.core.database.entity.WalletEntity
import com.pulseguard.core.network.dto.DailySpendingPointDto
import com.pulseguard.core.network.dto.SpendingSummaryDto
import com.pulseguard.feature.wallet.MainDispatcherRule
import com.pulseguard.feature.wallet.domain.WalletRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WalletViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var walletRepository: WalletRepository
    private val walletFlow = MutableStateFlow<WalletEntity?>(null)
    private val allTxFlow = MutableStateFlow<List<TransactionEntity>>(emptyList())
    private val completedTxFlow = MutableStateFlow<List<TransactionEntity>>(emptyList())

    @Before
    fun setUp() {
        walletRepository = mockk(relaxed = true)
        every { walletRepository.observeWallet() } returns walletFlow
        every { walletRepository.observeTransactions(null) } returns allTxFlow
        every { walletRepository.observeTransactions("COMPLETED") } returns completedTxFlow
        every { walletRepository.observePaymentCompletedEvents() } returns emptyFlow()

        val testWallet = WalletEntity(
            userId = "u-1",
            email = "user@pulseguard.io",
            balance = "1200.00",
            heldBalance = "150.00",
            currency = "USD",
            updatedAtEpochMs = 1L,
        )
        coEvery { walletRepository.refreshWallet() } coAnswers {
            walletFlow.value = testWallet
            AppResult.Success(testWallet)
        }
        coEvery { walletRepository.loadTransactionsPage(any(), any(), any()) } returns AppResult.Success(emptyList())
        coEvery { walletRepository.getSpendingSummary(30) } returns AppResult.Success(
            SpendingSummaryDto(
                days = 30,
                dailySeries = listOf(
                    DailySpendingPointDto(
                        day = "2026-12-14",
                        dailyTotal = "350.00",
                        txCount = 4,
                        movingAvg7d = "120.00",
                    ),
                ),
            ),
        )
    }

    @Test
    fun `initial load populates wallet balance and spending summary`() = runTest {
        val viewModel = WalletViewModel(walletRepository)
        advanceUntilIdle()

        assertEquals("1200.00", viewModel.state.value.wallet?.balance)
        assertEquals("150.00", viewModel.state.value.wallet?.heldBalance)
        assertEquals("350.00", viewModel.state.value.spendingSummary?.dailySeries?.firstOrNull()?.dailyTotal)
    }

    @Test
    fun `retry after network error reuses exact same Idempotency-Key and resets on success`() = runTest {
        val capturedKeys = mutableListOf<String>()
        val createdTx = TransactionEntity(
            id = "tx-1",
            senderId = "u-1",
            recipientId = "bob@pulseguard.io",
            amount = "50.00",
            currency = "USD",
            status = "COMPLETED",
            riskScore = 0.1,
            aiSummary = null,
            createdAtIso = "2026-12-14T12:00:00Z",
            isLocalOnly = false,
        )

        coEvery {
            walletRepository.createPayment(capture(capturedKeys), "bob@pulseguard.io", "50.00", "USD")
        } returnsMany listOf(
            AppResult.Error(AppError.Network(message = "Timeout")),
            AppResult.Success(createdTx),
        )

        val viewModel = WalletViewModel(walletRepository)
        advanceUntilIdle()

        viewModel.onIntent(WalletUiIntent.OpenTransferSheet)
        viewModel.onIntent(WalletUiIntent.RecipientChanged("bob@pulseguard.io"))
        viewModel.onIntent(WalletUiIntent.AmountChanged("50.00"))

        // First attempt fails -> pendingIdempotencyKey must be preserved
        viewModel.onIntent(WalletUiIntent.SubmitTransfer)
        advanceUntilIdle()
        val firstKey = viewModel.state.value.pendingIdempotencyKey
        assertNotNull(firstKey)
        assertEquals("Timeout", viewModel.state.value.transferValidationError)

        // Retry -> must reuse the exact same key, then reset after success
        viewModel.effects.test {
            viewModel.onIntent(WalletUiIntent.SubmitTransfer)
            advanceUntilIdle()

            val effect = awaitItem()
            assertEquals(WalletUiEffect.ShowMessage("Перевод отправлен"), effect)
            assertEquals(2, capturedKeys.size)
            assertEquals(capturedKeys[0], capturedKeys[1])
            assertNull(viewModel.state.value.pendingIdempotencyKey)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `selecting status filter switches Room stream and fetches filtered page`() = runTest {
        val completedTx = TransactionEntity(
            id = "tx-done",
            senderId = "u-1",
            recipientId = "alice@pulseguard.io",
            amount = "25.00",
            currency = "USD",
            status = "COMPLETED",
            riskScore = 0.05,
            aiSummary = null,
            createdAtIso = "2026-12-14T13:00:00Z",
            isLocalOnly = false,
        )
        completedTxFlow.value = listOf(completedTx)

        val viewModel = WalletViewModel(walletRepository)
        advanceUntilIdle()

        viewModel.onIntent(WalletUiIntent.SelectFilter(TransactionStatusFilter.COMPLETED))
        advanceUntilIdle()

        assertEquals(TransactionStatusFilter.COMPLETED, viewModel.state.value.selectedFilter)
        assertEquals(listOf(completedTx), viewModel.state.value.transactions)
        coVerify { walletRepository.loadTransactionsPage(WalletViewModel.PAGE_SIZE, 0, "COMPLETED") }
    }
}
