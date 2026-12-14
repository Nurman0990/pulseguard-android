package com.pulseguard.core.network.auth

import com.pulseguard.core.common.storage.InMemoryTokenStorage
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class AuthInterceptorTest {

    private lateinit var server: MockWebServer
    private lateinit var tokenStorage: InMemoryTokenStorage
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tokenStorage = InMemoryTokenStorage(
            initialAccessToken = "test-access-token",
            initialRefreshToken = "test-refresh-token",
        )
        client = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStorage))
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `adds Authorization header to protected endpoints`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val request = Request.Builder()
            .url(server.url("/api/v1/wallet/me"))
            .build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
        }

        val recorded = server.takeRequest()
        assertEquals("Bearer test-access-token", recorded.getHeader("Authorization"))
    }

    @Test
    fun `does not add Authorization header to login, register, or refresh`() {
        val publicPaths = listOf("/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/refresh")
        publicPaths.forEach { path ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            val request = Request.Builder()
                .url(server.url(path))
                .build()

            client.newCall(request).execute().use { response ->
                assertEquals(200, response.code)
            }

            val recorded = server.takeRequest()
            assertNull("Expected no Authorization header for $path", recorded.getHeader("Authorization"))
        }
    }
}
