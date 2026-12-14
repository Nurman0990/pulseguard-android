package com.pulseguard.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.common.session.SessionEvent
import com.pulseguard.core.common.session.SessionEventBus
import com.pulseguard.core.crypto.DeviceCryptoManager
import com.pulseguard.feature.auth.domain.AuthRepository
import com.pulseguard.feature.auth.ui.AuthRoute
import com.pulseguard.feature.security.domain.SecurityRepository
import com.pulseguard.feature.security.ui.SecurityCenterRoute
import com.pulseguard.feature.wallet.ui.WalletRoute
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

private enum class HomeTab(val label: String, val icon: ImageVector) {
    WALLET("Кошелёк", Icons.Filled.AccountBalanceWallet),
    SECURITY("Щит", Icons.Filled.Security),
    PROFILE("Профиль", Icons.Filled.Person),
}

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var authRepository: AuthRepository

    @Inject
    lateinit var securityRepository: SecurityRepository

    @Inject
    lateinit var sessionEventBus: SessionEventBus

    @Inject
    lateinit var deviceCryptoManager: DeviceCryptoManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                PulseGuardRoot(
                    authRepository = authRepository,
                    securityRepository = securityRepository,
                    sessionEventBus = sessionEventBus,
                    initialDeviceEnrolled = deviceCryptoManager.hasSigningKey(),
                )
            }
        }
    }
}

@Composable
private fun PulseGuardRoot(
    authRepository: AuthRepository,
    securityRepository: SecurityRepository,
    sessionEventBus: SessionEventBus,
    initialDeviceEnrolled: Boolean,
) {
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var isLoggedIn by remember { mutableStateOf(authRepository.isLoggedIn()) }
    var deviceEnrolled by remember { mutableStateOf(initialDeviceEnrolled) }
    var enrollmentWarning by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableStateOf(HomeTab.WALLET) }

    val activeAlerts by securityRepository.observeAlerts()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    LaunchedEffect(sessionEventBus) {
        sessionEventBus.events.collect { event ->
            if (event is SessionEvent.SessionExpired) {
                isLoggedIn = false
                deviceEnrolled = false
                enrollmentWarning = null
            }
        }
    }

    DisposableEffect(lifecycleOwner, isLoggedIn) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && isLoggedIn) {
                scope.launch {
                    securityRepository.syncAlertsFromRest()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (!isLoggedIn) {
        AuthRoute(
            onNavigateToHome = { enrolled, warning ->
                deviceEnrolled = enrolled
                enrollmentWarning = warning
                selectedTab = HomeTab.WALLET
                isLoggedIn = true
            },
        )
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    HomeTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            label = { Text(tab.label) },
                            icon = {
                                if (tab == HomeTab.SECURITY && activeAlerts.isNotEmpty()) {
                                    BadgedBox(
                                        badge = {
                                            Badge { Text(activeAlerts.size.toString()) }
                                        },
                                    ) {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (selectedTab) {
                    HomeTab.WALLET -> WalletRoute()
                    HomeTab.SECURITY -> SecurityCenterRoute()
                    HomeTab.PROFILE -> ProfileTabScreen(
                        deviceEnrolled = deviceEnrolled,
                        deviceId = securityRepository.getDeviceId(),
                        enrollmentWarning = enrollmentWarning,
                        onReEnroll = {
                            scope.launch {
                                val res = securityRepository.reEnrollDevice()
                                if (res is AppResult.Success) {
                                    deviceEnrolled = true
                                    enrollmentWarning = null
                                } else if (res is AppResult.Error) {
                                    enrollmentWarning = res.error.message
                                }
                            }
                        },
                        onLogout = {
                            scope.launch {
                                authRepository.logout()
                                isLoggedIn = false
                                enrollmentWarning = null
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileTabScreen(
    deviceEnrolled: Boolean,
    deviceId: String?,
    enrollmentWarning: String?,
    onReEnroll: () -> Unit,
    onLogout: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Профиль и устройство",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (deviceEnrolled) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
            ),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = if (deviceEnrolled) {
                        "Аппаратный ключ ECDSA P-256 активен"
                    } else {
                        "Устройство не привязано"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!deviceId.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Device ID: $deviceId",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (!enrollmentWarning.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = enrollmentWarning,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        OutlinedButton(
            onClick = onReEnroll,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Перепривязать ключ устройства")
        }

        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Выйти (Logout)")
        }
    }
}
