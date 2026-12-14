package com.pulseguard.core.crypto

import androidx.biometric.BiometricPrompt
import com.pulseguard.core.common.result.AppResult

sealed interface CryptoPreparationResult {
    data class Ready(val cryptoObject: BiometricPrompt.CryptoObject) : CryptoPreparationResult
    data object KeyNotFound : CryptoPreparationResult
    data object KeyInvalidated : CryptoPreparationResult
    data class Error(val cause: Throwable) : CryptoPreparationResult
}

/**
 * Hardware-backed ECDSA P-256 signing and key management contract.
 */
interface DeviceCryptoManager {
    fun ensureKeyPairAndGetPublicKeyPem(): AppResult<String>
    fun getPublicKeyPem(): String?
    fun hasSigningKey(): Boolean
    fun deleteSigningKey()
    fun prepareSigningCryptoObject(): CryptoPreparationResult
    fun signPayload(cryptoObject: BiometricPrompt.CryptoObject, canonicalPayload: String): String
}
