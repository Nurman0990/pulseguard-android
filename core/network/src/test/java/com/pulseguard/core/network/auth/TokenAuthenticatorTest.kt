package com.pulseguard.core.network.auth

import com.pulseguard.core.common.session.DefaultSessionEventBus
import com.pulseguard.core.common.session.SessionEvent
import com.pulseguard.core.common.storage.InMemoryTokenStorage
import com.pulseguard.core.network.api.AuthApi
import com.pulseguard.core.network.api.PaymentsApi
import com.pulseguard.core.network.api.SecurityApi
import com.pulseguard.core.network.api.WalletApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.atomic.AtomicInteger

class TokenAuthenticatorTest {

    private lateinit var server: MockWebServer
    private lateinit var tokenStorage: InMemoryTokenStorage
    private lateinit var sessionEventBus: DefaultSessionEventBus
    private lateinit var json: Json

    private lateinit var walletApi: WalletApi
    private lateinit var securityApi: SecurityApi
    private lateinit var paymentsApi: PaymentsApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        tokenStorage = InMemoryTokenStorage(
            initialAccessToken = "expired-access-token",
            initialRefreshToken = "valid-refresh-token",
        )
        sessionEventBus = DefaultSessionEventBus()
        json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }

        val baseUrl = server.url("/api/v1/").toString()

        val refreshClient = OkHttpClient.Builder().build()
        val refreshAuthApi = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(refreshClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(AuthApi::class.java)

        val authenticator = TokenAuthenticator(
            tokenStorage = tokenStorage,
            refreshAuthApi = refreshAuthApi,
            sessionEventBus = sessionEventBus,
        )

        val mainClient = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStorage))
            .authenticator(authenticator)
            .build()

        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(mainClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        walletApi = retrofit.create(WalletApi::class.java)
        securityApi = retrofit.create(SecurityApi::class.java)
        paymentsApi = retrofit.create(PaymentsApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `3 concurrent 401 responses trigger refresh exactly once and all 3 succeed`() = runTest {
        val refreshCount = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val authHeader = request.getHeader("Authorization")

                return when {
                    path.endsWith("/auth/refresh") -> {
                        val count = refreshCount.incrementAndGet()
                        // Simulate small network delay to ensure parallel 401s overlap on the mutex
                        Thread.sleep(50)
                        if (count == 1) {
                            MockResponse()
                                .setResponseCode(200)
                                .setBody(
                                    """
                                    {
                                      "access_token": "fresh-access-token",
                                      "refresh_token": "fresh-refresh-token",
                                      "token_type": "bearer"
                                    }
                                    """.trimIndent(),
                                )
                        } else {
                            MockResponse().setResponseCode(401).setBody("""{"detail":"Refresh token revoked"}""")
                        }
                    }

                    authHeader != "Bearer fresh-access-token" -> {
                        MockResponse().setResponseCode(401).setBody("""{"detail":"Token expired"}""")
                    }

                    path.endsWith("/wallet/me") -> {
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(
                                """
                                {
                                  "id": "w-1",
                                  "email": "user@pulseguard.io",
                                  "balance": "1500.00",
                                  "held_balance": "100.00",
                                  "currency": "USD"
                                }
                                """.trimIndent(),
                            )
                    }

                    path.endsWith("/security/alerts") -> {
                        MockResponse().setResponseCode(200).setBody("[]")
                    }

                    path.contains("/payments") -> {
                        MockResponse()
                            .setResponseCode(200)
                            .setBody("""{"items":[],"total":0,"limit":20,"offset":0}""")
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val results = listOf(
            async { walletApi.getWalletMe() },
            async { securityApi.getAlerts() },
            async { paymentsApi.getPayments() },
        ).awaitAll()

        assertEquals(1, refreshCount.get())
        assertEquals("fresh-access-token", tokenStorage.getAccessToken())
        assertEquals("fresh-refresh-token", tokenStorage.getRefreshToken())
        assertEquals(3, results.size)
    }

    @Test
    fun `refresh 401 clears tokens and emits SessionExpired event`() = runTest {
        val collectedEvents = mutableListOf<SessionEvent>()
        val collectJob = launch {
            sessionEventBus.events.collect { collectedEvents.add(it) }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return MockResponse().setResponseCode(401).setBody("""{"detail":"Invalid token"}""")
            }
        }

        var caughtException: Throwable? = null
        try {
            walletApi.getWalletMe()
        } catch (t: Throwable) {
            caughtException = t
        }

        assertTrue(caughtException is HttpException)
        assertEquals(401, (caughtException as HttpException).code())
        assertNull(tokenStorage.getAccessToken())
        assertNull(tokenStorage.getRefreshToken())
        assertEquals(listOf(SessionEvent.SessionExpired), collectedEvents)

        collectJob.cancel()
    }
}
