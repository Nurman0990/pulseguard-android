package com.pulseguard.core.crypto

import java.security.KeyFactory
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Encodes and decodes X.509 SubjectPublicKeyInfo keys in standard PEM format
 * compatible with Python `cryptography` in pulseguard-api.
 */
object PemCodec {
    private const val BEGIN_PUBLIC_KEY = "-----BEGIN PUBLIC KEY-----"
    private const val END_PUBLIC_KEY = "-----END PUBLIC KEY-----"
    private const val PEM_LINE_LENGTH = 64

    fun encodePublicKey(publicKey: PublicKey): String {
        val base64 = Base64.getEncoder().encodeToString(publicKey.encoded)
        val wrapped = base64.chunked(PEM_LINE_LENGTH).joinToString("\n")
        return "$BEGIN_PUBLIC_KEY\n$wrapped\n$END_PUBLIC_KEY"
    }

    fun decodeEcPublicKey(pem: String): ECPublicKey {
        val cleanBase64 = pem
            .replace(BEGIN_PUBLIC_KEY, "")
            .replace(END_PUBLIC_KEY, "")
            .replace("\\s".toRegex(), "")
        val derBytes = Base64.getDecoder().decode(cleanBase64)
        val spec = X509EncodedKeySpec(derBytes)
        return KeyFactory.getInstance("EC").generatePublic(spec) as ECPublicKey
    }
}
