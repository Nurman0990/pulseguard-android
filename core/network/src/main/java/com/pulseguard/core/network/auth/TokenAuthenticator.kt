package com.pulseguard.core.network.auth

import com.pulseguard.core.common.session.SessionEvent
import com.pulseguard.core.common.session.SessionEventBus
import com.pulseguard.core.common.storage.TokenStorage
import com.pulseguard.core.network.api.AuthApi
import com.pulseguard.core.network.di.RefreshAuthApi
import com.pulseguard.core.network.dto.RefreshRequest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OkHttp [Authenticator] that serializes concurrent 401 token refreshes with a [Mutex].
 *
 * When multiple parallel requests receive 401 Unauthorized simultaneously, only the first
 * caller executes POST /auth/refresh; subsequent callers observe the updated access token
 * in [TokenStorage] and retry immediately without triggering duplicate refresh calls
 * (critical because pulseguard-api revokes the previous refresh JTI in Redis).
 */
@Singleton
class TokenAuthenticator @Inject constructor(
    private val tokenStorage: TokenStorage,
    @RefreshAuthApi private val refreshAuthApi: AuthApi,
    private val sessionEventBus: SessionEventBus,
) : Authenticator {

    private val refreshMutex = Mutex()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= MAX_AUTH_ATTEMPTS) {
            Timber.w("Max auth retry attempts reached for %s", response.request.url)
            return null
        }

        if (response.request.url.encodedPath.endsWith("/auth/refresh")) {
            return null
        }

        val failedToken = response.request
            .header(AuthInterceptor.HEADER_AUTHORIZATION)
            ?.removePrefix(AuthInterceptor.BEARER_PREFIX)
            ?.trim()

        return runBlocking {
            refreshMutex.withLock {
                val currentToken = tokenStorage.getAccessToken()
                if (!currentToken.isNullOrBlank() && currentToken != failedToken) {
                    return@withLock response.request.newBuilder()
                        .header(
                            AuthInterceptor.HEADER_AUTHORIZATION,
                            "${AuthInterceptor.BEARER_PREFIX}$currentToken",
                        )
                        .build()
                }

                val refreshToken = tokenStorage.getRefreshToken()
                if (refreshToken.isNullOrBlank()) {
                    handleRefreshFailure()
                    return@withLock null
                }

                try {
                    val refreshResponse = refreshAuthApi.refresh(RefreshRequest(refreshToken))
                    val tokens = refreshResponse.body()
                    if (refreshResponse.isSuccessful && tokens != null) {
                        tokenStorage.saveTokens(tokens.accessToken, tokens.refreshToken)
                        response.request.newBuilder()
                            .header(
                                AuthInterceptor.HEADER_AUTHORIZATION,
                                "${AuthInterceptor.BEARER_PREFIX}${tokens.accessToken}",
                            )
                            .build()
                    } else {
                        Timber.w("Token refresh failed with HTTP %d", refreshResponse.code())
                        handleRefreshFailure()
                        null
                    }
                } catch (t: Throwable) {
                    Timber.e(t, "Token refresh threw exception")
                    handleRefreshFailure()
                    null
                }
            }
        }
    }

    private fun handleRefreshFailure() {
        tokenStorage.clearTokens()
        sessionEventBus.tryEmit(SessionEvent.SessionExpired)
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    private companion object {
        const val MAX_AUTH_ATTEMPTS = 2
    }
}
