package com.pulseguard.feature.wallet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulseguard.core.database.entity.TransactionEntity
import com.pulseguard.core.database.entity.WalletEntity
import com.pulseguard.core.network.dto.SpendingSummaryDto
import com.pulseguard.feature.wallet.presentation.TransactionStatusFilter
import com.pulseguard.feature.wallet.presentation.WalletUiEffect
import com.pulseguard.feature.wallet.presentation.WalletUiIntent
import com.pulseguard.feature.wallet.presentation.WalletUiState
import com.pulseguard.feature.wallet.presentation.WalletViewModel
import java.math.BigDecimal

@Composable
fun WalletRoute(
    viewModel: WalletViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is WalletUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    WalletScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onIntent = viewModel::onIntent,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(
    state: WalletUiState,
    snackbarHostState: SnackbarHostState,
    onIntent: (WalletUiIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Кошелёк",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = { onIntent(WalletUiIntent.Refresh) },
                        enabled = !state.isRefreshing,
                    ) {
                        Text("Обновить")
                    }
                }
                if (state.isRefreshing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (state.errorMessage != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.errorMessage,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onIntent(WalletUiIntent.DismissError) }) {
                                Text("OK")
                            }
                        }
                    }
                }
            }

            item {
                BalanceCard(
                    wallet = state.wallet,
                    onTransferClick = { onIntent(WalletUiIntent.OpenTransferSheet) },
                )
            }

            if (state.spendingSummary != null) {
                item {
                    SpendingSummaryCard(
                        summary = state.spendingSummary,
                        currency = state.wallet?.currency ?: state.transferCurrency,
                    )
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TransactionStatusFilter.entries) { filter ->
                        FilterChip(
                            selected = state.selectedFilter == filter,
                            onClick = { onIntent(WalletUiIntent.SelectFilter(filter)) },
                            label = { Text(filter.label) },
                        )
                    }
                }
            }

            if (state.transactions.isEmpty() && !state.isRefreshing) {
                item {
                    Text(
                        text = "Операций пока нет",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                items(state.transactions, key = { it.id }) { tx ->
                    TransactionRow(tx = tx)
                }
            }

            if (state.hasMorePages && state.transactions.isNotEmpty()) {
                item {
                    OutlinedButton(
                        onClick = { onIntent(WalletUiIntent.LoadMore) },
                        enabled = !state.isLoadingMore,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.isLoadingMore) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Загрузить ещё")
                        }
                    }
                }
            }
        }
    }

    if (state.isTransferSheetVisible) {
        ModalBottomSheet(
            onDismissRequest = { onIntent(WalletUiIntent.CloseTransferSheet) },
        ) {
            TransferSheetContent(
                state = state,
                onIntent = onIntent,
            )
        }
    }
}

@Composable
private fun BalanceCard(
    wallet: WalletEntity?,
    onTransferClick: () -> Unit,
) {
    val heldAmount = wallet?.heldBalance?.toBigDecimalOrNull() ?: BigDecimal.ZERO
    val hasHeld = heldAmount > BigDecimal.ZERO

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "Доступный баланс",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (wallet != null) "${wallet.balance} ${wallet.currency}" else "—",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )

            if (hasHeld && wallet != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = "Заморожено на проверке: ${wallet.heldBalance} ${wallet.currency}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onTransferClick,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Перевести")
            }
        }
    }
}

@Composable
private fun SpendingSummaryCard(
    summary: SpendingSummaryDto,
    currency: String,
) {
    val totalSpent = remember(summary.dailySeries) {
        summary.dailySeries
            .fold(BigDecimal.ZERO) { acc, point ->
                acc + (point.dailyTotal.toBigDecimalOrNull() ?: BigDecimal.ZERO)
            }
            .toPlainString()
    }
    val txCount = remember(summary.dailySeries) {
        summary.dailySeries.sumOf { it.txCount }
    }
    val latestMovingAvg = summary.dailySeries.lastOrNull()?.movingAvg7d ?: "—"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Аналитика трат за ${summary.days} дней",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Всего", style = MaterialTheme.typography.labelSmall)
                    Text(
                        text = "$totalSpent $currency",
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column {
                    Text("Операций", style = MaterialTheme.typography.labelSmall)
                    Text(
                        text = txCount.toString(),
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column {
                    Text("Скольз. ср. 7д", style = MaterialTheme.typography.labelSmall)
                    Text(
                        text = latestMovingAvg,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (summary.topRecipients.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text("Топ получателей:", style = MaterialTheme.typography.labelMedium)
                summary.topRecipients.take(3).forEach { top ->
                    Text(
                        text = "• ${top.recipientEmail ?: top.recipientId ?: "—"}: ${top.totalSent} $currency",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(tx: TransactionEntity) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tx.recipientId ?: "Перевод",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tx.createdAtIso.ifBlank { tx.id },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${tx.amount} ${tx.currency}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                AssistChip(
                    onClick = {},
                    label = { Text(tx.status, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
    }
}

@Composable
private fun TransferSheetContent(
    state: WalletUiState,
    onIntent: (WalletUiIntent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Text(
            text = "Новый перевод",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (state.transferValidationError != null) {
            Text(
                text = state.transferValidationError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        OutlinedTextField(
            value = state.recipientEmail,
            onValueChange = { onIntent(WalletUiIntent.RecipientChanged(it)) },
            label = { Text("Email получателя") },
            singleLine = true,
            enabled = !state.isSubmittingTransfer,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = state.transferAmount,
            onValueChange = { onIntent(WalletUiIntent.AmountChanged(it)) },
            label = { Text("Сумма (${state.transferCurrency})") },
            singleLine = true,
            enabled = !state.isSubmittingTransfer,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = { onIntent(WalletUiIntent.SubmitTransfer) },
            enabled = !state.isSubmittingTransfer,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
        ) {
            if (state.isSubmittingTransfer) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                val buttonText = if (state.pendingIdempotencyKey != null) "Повторить" else "Отправить"
                Text(buttonText)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}
