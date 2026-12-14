package com.pulseguard.feature.security.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulseguard.core.crypto.BiometricSigningPrompt
import com.pulseguard.core.database.entity.SecurityAlertEntity
import com.pulseguard.feature.security.domain.WsConnectionState
import com.pulseguard.feature.security.presentation.SecurityCenterViewModel
import com.pulseguard.feature.security.presentation.SecurityUiEffect
import com.pulseguard.feature.security.presentation.SecurityUiIntent
import com.pulseguard.feature.security.presentation.SecurityUiState
import com.pulseguard.feature.security.presentation.SigningPhase
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

@Composable
fun SecurityCenterRoute(
    viewModel: SecurityCenterViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SecurityUiEffect.LaunchBiometricPrompt -> {
                    val activity = context as? FragmentActivity
                    if (activity == null) {
                        viewModel.onIntent(
                            SecurityUiIntent.BiometricCancelledOrFailed("Требуется FragmentActivity для биометрии"),
                        )
                    } else {
                        BiometricSigningPrompt.authenticate(
                            activity = activity,
                            cryptoObject = effect.cryptoObject,
                            title = "Подпись транзакции",
                            subtitle = "Подтвердите перевод ${effect.alert.amount} ${effect.alert.currency}",
                            negativeButtonText = "Отмена",
                            onSuccess = { unlockedCrypto ->
                                viewModel.onIntent(
                                    SecurityUiIntent.BiometricSucceeded(effect.alert, unlockedCrypto),
                                )
                            },
                            onError = { _, errString ->
                                viewModel.onIntent(
                                    SecurityUiIntent.BiometricCancelledOrFailed(errString.toString()),
                                )
                            },
                        )
                    }
                }

                is SecurityUiEffect.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(effect.message)
                }
            }
        }
    }

    SecurityCenterScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onIntent = viewModel::onIntent,
    )
}

@Composable
fun SecurityCenterScreen(
    state: SecurityUiState,
    snackbarHostState: SnackbarHostState,
    onIntent: (SecurityUiIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var nowEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowEpochMs = System.currentTimeMillis()
        }
    }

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
                    Column {
                        Text(
                            text = "Центр безопасности",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        WsStatusBadge(wsState = state.wsState)
                    }
                    TextButton(
                        onClick = { onIntent(SecurityUiIntent.SyncAlerts) },
                        enabled = !state.isSyncing,
                    ) {
                        Text("Обновить")
                    }
                }
                if (state.isSyncing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            item {
                DeviceKeyStatusCard(
                    hasSigningKey = state.hasSigningKey,
                    isKeyInvalidated = state.signingPhase is SigningPhase.KeyInvalidated,
                    isReEnrolling = state.isReEnrolling,
                    onReEnroll = { onIntent(SecurityUiIntent.ReEnrollDeviceClicked) },
                )
            }

            if (state.bannerMessage != null) {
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
                                text = state.bannerMessage,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onIntent(SecurityUiIntent.DismissBanner) }) {
                                Text("OK")
                            }
                        }
                    }
                }
            }

            if (state.alerts.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(
                            text = "Активных подозрительных операций нет. Антифрод-щит активен.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(state.alerts, key = { it.txId }) { alert ->
                    val isBusy = (state.signingPhase as? SigningPhase.PreparingCrypto)?.txId == alert.txId ||
                        (state.signingPhase as? SigningPhase.AwaitingBiometric)?.txId == alert.txId ||
                        (state.signingPhase as? SigningPhase.SubmittingSignature)?.txId == alert.txId

                    SecurityAlertCard(
                        alert = alert,
                        nowEpochMs = nowEpochMs,
                        isBusy = isBusy,
                        onConfirm = { onIntent(SecurityUiIntent.ConfirmClicked(alert)) },
                        onReject = { onIntent(SecurityUiIntent.RejectClicked(alert)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun WsStatusBadge(wsState: WsConnectionState) {
    val (label, color) = when (wsState) {
        WsConnectionState.CONNECTED -> "WebSocket: Подключён" to Color(0xFF1B8A3E)
        WsConnectionState.CONNECTING -> "WebSocket: Подключение..." to MaterialTheme.colorScheme.secondary
        WsConnectionState.RECONNECTING -> "WebSocket: Переподключение..." to MaterialTheme.colorScheme.error
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = color,
    )
}

@Composable
private fun DeviceKeyStatusCard(
    hasSigningKey: Boolean,
    isKeyInvalidated: Boolean,
    isReEnrolling: Boolean,
    onReEnroll: () -> Unit,
) {
    val containerColor = if (hasSigningKey && !isKeyInvalidated) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = when {
                    isKeyInvalidated -> "Ключ безопасности аннулирован (изменилась биометрия)"
                    hasSigningKey -> "Аппаратный ключ ECDSA P-256 активен"
                    else -> "Устройство не привязано к криптоподписи"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (!hasSigningKey || isKeyInvalidated) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onReEnroll,
                    enabled = !isReEnrolling,
                ) {
                    if (isReEnrolling) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Перепривязать устройство")
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityAlertCard(
    alert: SecurityAlertEntity,
    nowEpochMs: Long,
    isBusy: Boolean,
    onConfirm: () -> Unit,
    onReject: () -> Unit,
) {
    val riskColor = when (alert.riskLevel.uppercase()) {
        "CRITICAL" -> Color(0xFFB71C1C)
        "HIGH" -> Color(0xFFE65100)
        else -> Color(0xFFF9A825)
    }
    val triggeredRules = remember(alert.triggeredRulesJson) {
        runCatching { Json.decodeFromString<List<String>>(alert.triggeredRulesJson) }
            .getOrDefault(emptyList())
    }
    val remainingLabel = remember(alert.expiresAtIso, nowEpochMs) {
        formatRemaining(alert.expiresAtIso, nowEpochMs)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = riskColor, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = "${alert.riskLevel} • ${alert.riskScore.roundToInt()}/100",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = remainingLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "${alert.amount} ${alert.currency}",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Получатель: ${alert.recipientId}",
                style = MaterialTheme.typography.bodyMedium,
            )

            if (!alert.aiSummary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "AI-вердикт: ${alert.aiSummary}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            if (triggeredRules.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                triggeredRules.forEach { rule ->
                    Text(
                        text = "• $rule",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!alert.recommendation.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Рекомендация: ${alert.recommendation}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onReject,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Отклонить")
                }
                Button(
                    onClick = onConfirm,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text("Подтвердить")
                    }
                }
            }
        }
    }
}

private fun formatRemaining(expiresAtIso: String, nowEpochMs: Long): String {
    return runCatching {
        val expires = Instant.parse(expiresAtIso)
        val diffSec = Duration.between(Instant.ofEpochMilli(nowEpochMs), expires).seconds
        if (diffSec <= 0) {
            "Истёк"
        } else {
            val min = diffSec / 60
            val sec = diffSec % 60
            "Осталось %02d:%02d".format(min, sec)
        }
    }.getOrDefault(expiresAtIso)
}
