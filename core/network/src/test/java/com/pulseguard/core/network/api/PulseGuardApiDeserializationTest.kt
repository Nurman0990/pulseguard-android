package com.pulseguard.core.network.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class PulseGuardApiDeserializationTest {

    private lateinit var server: MockWebServer
    private lateinit var paymentsApi: PaymentsApi
    private lateinit var analyticsApi: AnalyticsApi
    private lateinit var securityApi: SecurityApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        paymentsApi = retrofit.create(PaymentsApi::class.java)
        analyticsApi = retrofit.create(AnalyticsApi::class.java)
        securityApi = retrofit.create(SecurityApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `getPayments deserializes TransactionListResponse wrapper`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"items":[],"total":0,"limit":20,"offset":0}"""),
        )

        val response = paymentsApi.getPayments(limit = 20, offset = 0, status = null)

        assertEquals(0, response.total)
        assertEquals(20, response.limit)
        assertEquals(0, response.offset)
        assertEquals(0, response.items.size)
    }

    @Test
    fun `getSpendingSummary deserializes daily_series and top_recipients`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "days": 30,
                      "daily_series": [
                        {
                          "day": "2026-12-14",
                          "daily_total": "1500.00",
                          "tx_count": 2,
                          "moving_avg_7d": "500.00",
                          "delta_from_prev_day": "250.00"
                        }
                      ],
                      "top_recipients": [
                        {
                          "recipient_id": "11111111-1111-1111-1111-111111111111",
                          "recipient_email": "bob@pulseguard.io",
                          "total_sent": "1500.00",
                          "tx_count": 2,
                          "rank": 1
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val summary = analyticsApi.getSpendingSummary(days = 30)

        assertEquals(30, summary.days)
        assertEquals(1, summary.dailySeries.size)
        assertEquals("1500.00", summary.dailySeries[0].dailyTotal)
        assertEquals("500.00", summary.dailySeries[0].movingAvg7d)
        assertEquals(1, summary.topRecipients.size)
        assertEquals("1500.00", summary.topRecipients[0].totalSent)
    }

    @Test
    fun `getAlerts deserializes list of SecurityAlertResponse`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("[]"),
        )

        val alerts = securityApi.getAlerts()
        assertEquals(0, alerts.size)
    }
}
