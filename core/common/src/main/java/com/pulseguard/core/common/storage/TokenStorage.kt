package com.pulseguard.core.common.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.locks.ReentrantReadWriteLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Thread-safe storage abstraction for JWT tokens and enrolled device identifier.
 */
interface TokenStorage {
    fun getAccessToken(): String?
    fun getRefreshToken(): String?
    fun getDeviceId(): String?
    fun saveTokens(accessToken: String, refreshToken: String)
    fun saveDeviceId(deviceId: String)
    fun clearTokens()
    fun clearAll()
}

/**
 * EncryptedSharedPreferences-backed [TokenStorage] protected by Android Keystore MasterKey.
 */
@Singleton
class EncryptedTokenStorage @Inject constructor(
    @ApplicationContext context: Context,
) : TokenStorage {

    private val lock = ReentrantReadWriteLock()

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override fun getAccessToken(): String? = lock.read {
        prefs.getString(KEY_ACCESS_TOKEN, null)
    }

    override fun getRefreshToken(): String? = lock.read {
        prefs.getString(KEY_REFRESH_TOKEN, null)
    }

    override fun getDeviceId(): String? = lock.read {
        prefs.getString(KEY_DEVICE_ID, null)
    }

    override fun saveTokens(accessToken: String, refreshToken: String) {
        lock.write {
            prefs.edit()
                .putString(KEY_ACCESS_TOKEN, accessToken)
                .putString(KEY_REFRESH_TOKEN, refreshToken)
                .commit()
        }
    }

    override fun saveDeviceId(deviceId: String) {
        lock.write {
            prefs.edit()
                .putString(KEY_DEVICE_ID, deviceId)
                .commit()
        }
    }

    override fun clearTokens() {
        lock.write {
            prefs.edit()
                .remove(KEY_ACCESS_TOKEN)
                .remove(KEY_REFRESH_TOKEN)
                .commit()
        }
    }

    override fun clearAll() {
        lock.write {
            prefs.edit().clear().commit()
        }
    }

    private companion object {
        const val PREFS_NAME = "pulseguard_secure_tokens"
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_DEVICE_ID = "device_id"
    }
}

/**
 * Thread-safe in-memory [TokenStorage] suitable for JVM unit tests.
 */
class InMemoryTokenStorage(
    initialAccessToken: String? = null,
    initialRefreshToken: String? = null,
    initialDeviceId: String? = null,
) : TokenStorage {

    private val lock = ReentrantReadWriteLock()
    private var accessToken: String? = initialAccessToken
    private var refreshToken: String? = initialRefreshToken
    private var deviceId: String? = initialDeviceId

    override fun getAccessToken(): String? = lock.read { accessToken }

    override fun getRefreshToken(): String? = lock.read { refreshToken }

    override fun getDeviceId(): String? = lock.read { deviceId }

    override fun saveTokens(accessToken: String, refreshToken: String) {
        lock.write {
            this.accessToken = accessToken
            this.refreshToken = refreshToken
        }
    }

    override fun saveDeviceId(deviceId: String) {
        lock.write {
            this.deviceId = deviceId
        }
    }

    override fun clearTokens() {
        lock.write {
            this.accessToken = null
            this.refreshToken = null
        }
    }

    override fun clearAll() {
        lock.write {
            this.accessToken = null
            this.refreshToken = null
            this.deviceId = null
        }
    }
}
