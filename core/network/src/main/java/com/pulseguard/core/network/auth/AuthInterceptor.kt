package com.pulseguard.core.network.auth

import com.pulseguard.core.common.storage.TokenStorage
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Attaches the Bearer access token to all protected API requests.
 * Public auth endpoints (/auth/login, /auth/register, /auth/refresh) are excluded.
 */
@Singleton
class AuthInterceptor @Inject constructor(
    private val tokenStorage: TokenStorage,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val path = original.url.encodedPath

        if (PUBLIC_AUTH_PATHS.any { path.endsWith(it) }) {
            return chain.proceed(original)
        }

        val accessToken = tokenStorage.getAccessToken()
        if (accessToken.isNullOrBlank()) {
            return chain.proceed(original)
        }

        val authenticated = original.newBuilder()
            .header(HEADER_AUTHORIZATION, "$BEARER_PREFIX$accessToken")
            .build()

        return chain.proceed(authenticated)
    }

    companion object {
        const val HEADER_AUTHORIZATION = "Authorization"
        const val BEARER_PREFIX = "Bearer "
        private val PUBLIC_AUTH_PATHS = setOf(
            "/auth/login",
            "/auth/register",
            "/auth/refresh",
        )
    }
}
