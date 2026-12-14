package com.pulseguard.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.pulseguard.core.common.session.SessionEvent
import com.pulseguard.core.common.session.SessionEventBus
import com.pulseguard.core.crypto.DeviceCryptoManager
import com.pulseguard.feature.auth.domain.AuthRepository
import com.pulseguard.feature.auth.ui.AuthRoute
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var authRepository: AuthRepository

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
    sessionEventBus: SessionEventBus,
    initialDeviceEnrolled: Boolean,
) {
    val scope = rememberCoroutineScope()
    var isLoggedIn by remember { mutableStateOf(authRepository.isLoggedIn()) }
    var deviceEnrolled by remember { mutableStateOf(initialDeviceEnrolled) }
    var enrollmentWarning by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(sessionEventBus) {
        sessionEventBus.events.collect { event ->
            if (event is SessionEvent.SessionExpired) {
                isLoggedIn = false
                deviceEnrolled = false
                enrollmentWarning = null
            }
        }
    }

    if (!isLoggedIn) {
        AuthRoute(
            onNavigateToHome = { enrolled, warning ->
                deviceEnrolled = enrolled
                enrollmentWarning = warning
                isLoggedIn = true
            },
        )
    } else {
        AuthenticatedHomeStub(
            deviceEnrolled = deviceEnrolled,
            enrollmentWarning = enrollmentWarning,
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

@Composable
private fun AuthenticatedHomeStub(
    deviceEnrolled: Boolean,
    enrollmentWarning: String?,
    onLogout: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "PulseGuard",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (deviceEnrolled) {
                    "Устройство привязано (ECDSA P-256)"
                } else {
                    "Устройство не привязано"
                },
                style = MaterialTheme.typography.titleMedium,
                color = if (deviceEnrolled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
            )

            if (enrollmentWarning != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Text(
                        text = enrollmentWarning,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Выйти (Logout)")
            }
        }
    }
}
