package com.pulseguard.feature.auth.data

import com.pulseguard.core.common.coroutines.DispatcherProvider
import com.pulseguard.core.common.result.AppError
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.common.storage.TokenStorage
import com.pulseguard.core.crypto.DeviceCryptoManager
import com.pulseguard.core.database.dao.SecurityAlertDao
import com.pulseguard.core.database.dao.TransactionDao
import com.pulseguard.core.database.dao.WalletDao
import com.pulseguard.core.network.api.AuthApi
import com.pulseguard.core.network.api.DevicesApi
import com.pulseguard.core.network.dto.EnrollDeviceRequest
import com.pulseguard.core.network.dto.LoginRequest
import com.pulseguard.core.network.dto.LogoutRequest
import com.pulseguard.core.network.dto.RegisterRequest
import com.pulseguard.feature.auth.domain.AuthRepository
import com.pulseguard.feature.auth.domain.AuthSessionResult
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import timber.log.Timber
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val authApi: AuthApi,
    private val devicesApi: DevicesApi,
    private val tokenStorage: TokenStorage,
    private val deviceCryptoManager: DeviceCryptoManager,
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val securityAlertDao: SecurityAlertDao,
    private val dispatchers: DispatcherProvider,
) : AuthRepository {

    override suspend fun login(email: String, password: String): AppResult<AuthSessionResult> =
        withContext(dispatchers.io) {
            try {
                val tokens = authApi.login(LoginRequest(email = email.trim(), password = password))
                tokenStorage.saveTokens(tokens.accessToken, tokens.refreshToken)
                val enrollResult = enrollDeviceBestEffort()
                AppResult.Success(enrollResult)
            } catch (t: Throwable) {
                AppResult.Error(mapThrowable(t))
            }
        }

    override suspend fun register(email: String, password: String): AppResult<AuthSessionResult> =
        withContext(dispatchers.io) {
            try {
                val trimmedEmail = email.trim()
                authApi.register(RegisterRequest(email = trimmedEmail, password = password))
                val tokens = authApi.login(LoginRequest(email = trimmedEmail, password = password))
                tokenStorage.saveTokens(tokens.accessToken, tokens.refreshToken)
                val enrollResult = enrollDeviceBestEffort()
                AppResult.Success(enrollResult)
            } catch (t: Throwable) {
                AppResult.Error(mapThrowable(t))
            }
        }

    override suspend fun logout(): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            val refreshToken = tokenStorage.getRefreshToken()
            if (!refreshToken.isNullOrBlank()) {
                runCatching { authApi.logout(LogoutRequest(refreshToken)) }
                    .onFailure { Timber.w(it, "Remote logout failed; clearing local session anyway") }
            }
        } finally {
            tokenStorage.clearTokens()
            walletDao.clearAll()
            transactionDao.clearAll()
            securityAlertDao.clearAll()
        }
        AppResult.Success(Unit)
    }

    override fun isLoggedIn(): Boolean = !tokenStorage.getAccessToken().isNullOrBlank()

    private suspend fun enrollDeviceBestEffort(): AuthSessionResult {
        val deviceId = tokenStorage.getDeviceId()
            ?: UUID.randomUUID().toString().also { tokenStorage.saveDeviceId(it) }

        return when (val keyResult = deviceCryptoManager.ensureKeyPairAndGetPublicKeyPem()) {
            is AppResult.Error -> {
                Timber.w(keyResult.error.message, "Biometric key generation unavailable")
                AuthSessionResult(
                    deviceEnrolled = false,
                    enrollmentWarning = "Биометрическая привязка недоступна на устройстве. Вы сможете завершить её в Центре безопасности.",
                )
            }

            is AppResult.Success -> {
                try {
                    devicesApi.enrollDevice(
                        EnrollDeviceRequest(
                            deviceId = deviceId,
                            publicKeyPem = keyResult.data,
                        ),
                    )
                    AuthSessionResult(deviceEnrolled = true)
                } catch (t: Throwable) {
                    Timber.w(t, "Device enrollment request failed")
                    AuthSessionResult(
                        deviceEnrolled = false,
                        enrollmentWarning = "Не удалось привязать устройство к серверу. Завершите привязку в Центре безопасности.",
                    )
                }
            }
        }
    }

    private fun mapThrowable(t: Throwable): AppError = when (t) {
        is HttpException -> when (t.code()) {
            401 -> AppError.Unauthorized("Неверный email или пароль")
            403 -> AppError.Forbidden("Доступ запрещён")
            409 -> AppError.Conflict("Пользователь с таким email уже существует")
            410 -> AppError.Expired("Срок действия запроса истёк")
            422 -> AppError.Validation("Проверьте корректность введённых данных")
            else -> AppError.Server(t.code(), "Ошибка сервера (${t.code()})")
        }

        is IOException -> AppError.Network(t, "Нет соединения с сервером")
        else -> AppError.Unknown(t, t.localizedMessage ?: "Неизвестная ошибка")
    }
}
