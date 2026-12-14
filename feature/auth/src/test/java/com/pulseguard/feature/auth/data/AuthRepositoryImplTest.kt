package com.pulseguard.feature.auth.data

import com.pulseguard.core.common.coroutines.DispatcherProvider
import com.pulseguard.core.common.result.AppError
import com.pulseguard.core.common.result.AppResult
import com.pulseguard.core.common.storage.InMemoryTokenStorage
import com.pulseguard.core.crypto.DeviceCryptoManager
import com.pulseguard.core.database.dao.SecurityAlertDao
import com.pulseguard.core.database.dao.TransactionDao
import com.pulseguard.core.database.dao.WalletDao
import com.pulseguard.core.network.api.AuthApi
import com.pulseguard.core.network.api.DevicesApi
import com.pulseguard.core.network.dto.DeviceDto
import com.pulseguard.core.network.dto.LoginRequest
import com.pulseguard.core.network.dto.TokenResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthRepositoryImplTest {

    private lateinit var authApi: AuthApi
    private lateinit var devicesApi: DevicesApi
    private lateinit var tokenStorage: InMemoryTokenStorage
    private lateinit var deviceCryptoManager: DeviceCryptoManager
    private lateinit var walletDao: WalletDao
    private lateinit var transactionDao: TransactionDao
    private lateinit var securityAlertDao: SecurityAlertDao
    private lateinit var dispatchers: DispatcherProvider
    private lateinit var repository: AuthRepositoryImpl

    @Before
    fun setUp() {
        authApi = mockk()
        devicesApi = mockk()
        tokenStorage = InMemoryTokenStorage()
        deviceCryptoManager = mockk()
        walletDao = mockk(relaxed = true)
        transactionDao = mockk(relaxed = true)
        securityAlertDao = mockk(relaxed = true)
        val testDispatcher = UnconfinedTestDispatcher()
        dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = testDispatcher
            override val io: CoroutineDispatcher = testDispatcher
            override val default: CoroutineDispatcher = testDispatcher
        }
        repository = AuthRepositoryImpl(
            authApi = authApi,
            devicesApi = devicesApi,
            tokenStorage = tokenStorage,
            deviceCryptoManager = deviceCryptoManager,
            walletDao = walletDao,
            transactionDao = transactionDao,
            securityAlertDao = securityAlertDao,
            dispatchers = dispatchers,
        )
    }

    @Test
    fun `login saves tokens and enrolls device with PEM public key`() = runTest {
        coEvery { authApi.login(LoginRequest("user@pulseguard.io", "secret123")) } returns TokenResponse(
            accessToken = "acc-1",
            refreshToken = "ref-1",
        )
        every { deviceCryptoManager.ensureKeyPairAndGetPublicKeyPem() } returns AppResult.Success(
            "-----BEGIN PUBLIC KEY-----\nTEST\n-----END PUBLIC KEY-----",
        )
        coEvery { devicesApi.enrollDevice(any()) } returns DeviceDto(deviceId = "dev-1")

        val result = repository.login("user@pulseguard.io", "secret123")

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertTrue(data.deviceEnrolled)
        assertEquals("acc-1", tokenStorage.getAccessToken())
        assertEquals("ref-1", tokenStorage.getRefreshToken())
        assertNotNull(tokenStorage.getDeviceId())
        coVerify(exactly = 1) { devicesApi.enrollDevice(any()) }
    }

    @Test
    fun `login succeeds with deviceEnrolled false when biometric key generation fails`() = runTest {
        coEvery { authApi.login(any()) } returns TokenResponse(
            accessToken = "acc-2",
            refreshToken = "ref-2",
        )
        every { deviceCryptoManager.ensureKeyPairAndGetPublicKeyPem() } returns AppResult.Error(
            AppError.Unknown(message = "No biometrics enrolled"),
        )

        val result = repository.login("user@pulseguard.io", "secret123")

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertFalse(data.deviceEnrolled)
        assertNotNull(data.enrollmentWarning)
        assertEquals("acc-2", tokenStorage.getAccessToken())
        coVerify(exactly = 0) { devicesApi.enrollDevice(any()) }
    }
}
