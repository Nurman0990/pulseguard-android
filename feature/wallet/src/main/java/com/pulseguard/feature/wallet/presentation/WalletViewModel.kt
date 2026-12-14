package com.pulseguard.feature.wallet.presentation

import androidx.lifecycle.viewModelScope
import com.pulseguard.core.common.mvi.BaseMviViewModel
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.database.entity.TransactionEntity
import com.pulseguard.core.database.entity.WalletEntity
import com.pulseguard.core.network.dto.SpendingSummaryDto
import com.pulseguard.feature.wallet.domain.WalletRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

enum class TransactionStatusFilter(val label: String, val apiValue: String?) {
    ALL("Все", null),
    PENDING_REVIEW("На проверке", "PENDING_REVIEW"),
    AWAITING_BIOMETRIC("Ждёт биометрии", "AWAITING_BIOMETRIC"),
    COMPLETED("Выполнен", "COMPLETED"),
    REJECTED("Отклонён", "REJECTED"),
}

data class WalletUiState(
    val wallet: WalletEntity? = null,
    val transactions: List<TransactionEntity> = emptyList(),
    val selectedFilter: TransactionStatusFilter = TransactionStatusFilter.ALL,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMorePages: Boolean = true,
    val spendingSummary: SpendingSummaryDto? = null,
    val isTransferSheetVisible: Boolean = false,
    val recipientEmail: String = "",
    val transferAmount: String = "",
    val transferCurrency: String = "USD",
    val pendingIdempotencyKey: String? = null,
    val transferValidationError: String? = null,
    val isSubmittingTransfer: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface WalletUiIntent {
    data object Refresh : WalletUiIntent
    data object LoadMore : WalletUiIntent
    data class SelectFilter(val filter: TransactionStatusFilter) : WalletUiIntent
    data object OpenTransferSheet : WalletUiIntent
    data object CloseTransferSheet : WalletUiIntent
    data class RecipientChanged(val email: String) : WalletUiIntent
    data class AmountChanged(val amount: String) : WalletUiIntent
    data object SubmitTransfer : WalletUiIntent
    data object DismissError : WalletUiIntent
}

sealed interface WalletUiEffect {
    data class ShowMessage(val message: String) : WalletUiEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WalletViewModel @Inject constructor(
    private val walletRepository: WalletRepository,
) : BaseMviViewModel<WalletUiState, WalletUiIntent, WalletUiEffect>(WalletUiState()) {

    private val filterFlow = MutableStateFlow(TransactionStatusFilter.ALL)

    init {
        observeWalletAndTransactions()
        observeRealtimeCompletions()
        refreshAll()
    }

    override fun onIntent(intent: WalletUiIntent) {
        when (intent) {
            WalletUiIntent.Refresh -> refreshAll()
            WalletUiIntent.LoadMore -> loadNextPage()
            is WalletUiIntent.SelectFilter -> selectFilter(intent.filter)
            WalletUiIntent.OpenTransferSheet -> updateState {
                copy(isTransferSheetVisible = true, transferValidationError = null)
            }

            WalletUiIntent.CloseTransferSheet -> updateState {
                copy(isTransferSheetVisible = false, transferValidationError = null)
            }

            is WalletUiIntent.RecipientChanged -> updateState {
                copy(
                    recipientEmail = intent.email,
                    pendingIdempotencyKey = null,
                    transferValidationError = null,
                )
            }

            is WalletUiIntent.AmountChanged -> updateState {
                copy(
                    transferAmount = intent.amount,
                    pendingIdempotencyKey = null,
                    transferValidationError = null,
                )
            }

            WalletUiIntent.SubmitTransfer -> submitTransfer()
            WalletUiIntent.DismissError -> updateState { copy(errorMessage = null) }
        }
    }

    private fun observeWalletAndTransactions() {
        viewModelScope.launch {
            walletRepository.observeWallet().collect { wallet ->
                updateState {
                    copy(
                        wallet = wallet,
                        transferCurrency = wallet?.currency ?: transferCurrency,
                    )
                }
            }
        }

        viewModelScope.launch {
            filterFlow
                .flatMapLatest { filter -> walletRepository.observeTransactions(filter.apiValue) }
                .collect { txs ->
                    updateState { copy(transactions = txs) }
                }
        }
    }

    private fun observeRealtimeCompletions() {
        viewModelScope.launch {
            walletRepository.observePaymentCompletedEvents().collect {
                refreshAll()
            }
        }
    }

    private fun selectFilter(filter: TransactionStatusFilter) {
        updateState { copy(selectedFilter = filter, hasMorePages = true) }
        filterFlow.value = filter
        viewModelScope.launch {
            when (val page = walletRepository.loadTransactionsPage(PAGE_SIZE, 0, filter.apiValue)) {
                is AppResult.Success -> updateState {
                    copy(hasMorePages = page.data.size >= PAGE_SIZE)
                }

                is AppResult.Error -> updateState {
                    copy(errorMessage = page.error.message)
                }
            }
        }
    }

    private fun refreshAll() {
        if (currentState.isRefreshing) return
        updateState { copy(isRefreshing = true, errorMessage = null) }

        viewModelScope.launch {
            val walletRes = walletRepository.refreshWallet()
            val txRes = walletRepository.loadTransactionsPage(
                limit = PAGE_SIZE,
                offset = 0,
                status = currentState.selectedFilter.apiValue,
            )
            val summaryRes = walletRepository.getSpendingSummary(days = 30)

            val firstError = (walletRes as? AppResult.Error)?.error
                ?: (txRes as? AppResult.Error)?.error

            updateState {
                copy(
                    isRefreshing = false,
                    hasMorePages = (txRes as? AppResult.Success)?.data?.size?.let { it >= PAGE_SIZE } ?: hasMorePages,
                    spendingSummary = (summaryRes as? AppResult.Success)?.data ?: spendingSummary,
                    errorMessage = firstError?.message,
                )
            }
        }
    }

    private fun loadNextPage() {
        val snapshot = currentState
        if (snapshot.isLoadingMore || !snapshot.hasMorePages) return
        updateState { copy(isLoadingMore = true) }

        viewModelScope.launch {
            val res = walletRepository.loadTransactionsPage(
                limit = PAGE_SIZE,
                offset = snapshot.transactions.size,
                status = snapshot.selectedFilter.apiValue,
            )
            when (res) {
                is AppResult.Success -> updateState {
                    copy(
                        isLoadingMore = false,
                        hasMorePages = res.data.size >= PAGE_SIZE,
                    )
                }

                is AppResult.Error -> updateState {
                    copy(isLoadingMore = false, errorMessage = res.error.message)
                }
            }
        }
    }

    private fun submitTransfer() {
        val snapshot = currentState
        if (snapshot.isSubmittingTransfer) return

        val validationError = validateTransfer(snapshot.recipientEmail, snapshot.transferAmount)
        if (validationError != null) {
            updateState { copy(transferValidationError = validationError) }
            return
        }

        // Reuse existing idempotency key on retry; generate only once per attempt
        val idempotencyKey = snapshot.pendingIdempotencyKey ?: UUID.randomUUID().toString()
        updateState {
            copy(
                pendingIdempotencyKey = idempotencyKey,
                isSubmittingTransfer = true,
                transferValidationError = null,
            )
        }

        viewModelScope.launch {
            val res = walletRepository.createPayment(
                idempotencyKey = idempotencyKey,
                recipientEmail = snapshot.recipientEmail,
                amount = snapshot.transferAmount,
                currency = snapshot.transferCurrency,
            )
            when (res) {
                is AppResult.Success -> {
                    updateState {
                        copy(
                            isSubmittingTransfer = false,
                            isTransferSheetVisible = false,
                            recipientEmail = "",
                            transferAmount = "",
                            pendingIdempotencyKey = null,
                            transferValidationError = null,
                        )
                    }
                    sendEffect(WalletUiEffect.ShowMessage("Перевод отправлен"))
                    refreshAll()
                }

                is AppResult.Error -> {
                    // Keep pendingIdempotencyKey so the user can safely retry
                    updateState {
                        copy(
                            isSubmittingTransfer = false,
                            transferValidationError = res.error.message,
                        )
                    }
                }
            }
        }
    }

    private fun validateTransfer(email: String, amountRaw: String): String? {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || !EMAIL_REGEX.matches(trimmedEmail)) {
            return "Введите корректный email получателя"
        }
        val parsedAmount = amountRaw.trim().toBigDecimalOrNull()
            ?: return "Введите корректную сумму"
        if (parsedAmount <= BigDecimal.ZERO) {
            return "Сумма должна быть больше нуля"
        }
        return null
    }

    companion object {
        const val PAGE_SIZE = 20
        private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    }
}
