package com.pulseguard.core.crypto

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricPrompt
import com.pulseguard.core.common.result.AppError
import com.pulseguard.core.common.result.AppResult
import timber.log.Timber
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [DeviceCryptoManager] backed by hardware AndroidKeyStore ECDSA (secp256r1 / P-256).
 *
 * Every signature operation requires per-use strong biometric authentication via
 * [BiometricPrompt.CryptoObject], and keys are automatically invalidated if new
 * biometrics are enrolled on the device.
 */
@Singleton
class AndroidKeyStoreCryptoManager @Inject constructor() : DeviceCryptoManager {

    override fun ensureKeyPairAndGetPublicKeyPem(): AppResult<String> {
        return try {
            val existingPem = getPublicKeyPem()
            if (existingPem != null) {
                return AppResult.Success(existingPem)
            }

            val specBuilder = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN,
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec(EC_CURVE))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                specBuilder.setUserAuthenticationParameters(
                    0,
                    KeyProperties.AUTH_BIOMETRIC_STRONG,
                )
            } else {
                @Suppress("DEPRECATION")
                specBuilder.setUserAuthenticationValidityDurationSeconds(-1)
            }

            val keyPairGenerator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC,
                ANDROID_KEYSTORE,
            )
            keyPairGenerator.initialize(specBuilder.build())
            val keyPair = keyPairGenerator.generateKeyPair()
            AppResult.Success(PemCodec.encodePublicKey(keyPair.public))
        } catch (t: Throwable) {
            Timber.e(t, "Failed to generate ECDSA P-256 key pair in AndroidKeyStore")
            AppResult.Error(
                AppError.Unknown(
                    cause = t,
                    message = t.localizedMessage ?: "Biometric hardware key generation failed",
                ),
            )
        }
    }

    override fun getPublicKeyPem(): String? {
        return try {
            val keyStore = loadKeyStore()
            val certificate = keyStore.getCertificate(KEY_ALIAS) ?: return null
            PemCodec.encodePublicKey(certificate.publicKey)
        } catch (t: Throwable) {
            Timber.w(t, "Failed to read public key from AndroidKeyStore")
            null
        }
    }

    override fun hasSigningKey(): Boolean {
        return try {
            loadKeyStore().containsAlias(KEY_ALIAS)
        } catch (_: Throwable) {
            false
        }
    }

    override fun deleteSigningKey() {
        try {
            val keyStore = loadKeyStore()
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        } catch (t: Throwable) {
            Timber.w(t, "Failed to delete signing key from AndroidKeyStore")
        }
    }

    override fun prepareSigningCryptoObject(): CryptoPreparationResult {
        return try {
            val keyStore = loadKeyStore()
            val privateKey = keyStore.getKey(KEY_ALIAS, null) as? PrivateKey
                ?: return CryptoPreparationResult.KeyNotFound

            val signature = Signature.getInstance(SIGNATURE_ALGORITHM)
            signature.initSign(privateKey)
            CryptoPreparationResult.Ready(BiometricPrompt.CryptoObject(signature))
        } catch (_: KeyPermanentlyInvalidatedException) {
            Timber.w("Signing key permanently invalidated by biometric enrollment change")
            deleteSigningKey()
            CryptoPreparationResult.KeyInvalidated
        } catch (t: Throwable) {
            Timber.e(t, "Failed to prepare signing CryptoObject")
            CryptoPreparationResult.Error(t)
        }
    }

    override fun signPayload(
        cryptoObject: BiometricPrompt.CryptoObject,
        canonicalPayload: String,
    ): String {
        val signature = requireNotNull(cryptoObject.signature) {
            "BiometricPrompt.CryptoObject does not contain a Signature instance"
        }
        signature.update(canonicalPayload.toByteArray(Charsets.UTF_8))
        val derSignature = signature.sign()
        return Base64.getEncoder().encodeToString(derSignature)
    }

    private fun loadKeyStore(): KeyStore =
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    companion object {
        const val KEY_ALIAS = "pulseguard_tx_signing_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val EC_CURVE = "secp256r1"
        const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
    }
}
