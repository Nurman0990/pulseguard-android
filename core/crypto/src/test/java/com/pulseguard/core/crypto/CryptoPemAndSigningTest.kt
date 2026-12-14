package com.pulseguard.core.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class CryptoPemAndSigningTest {

    @Test
    fun `encodePublicKey produces valid X509 PEM and decodes back to secp256r1 ECPublicKey`() {
        val keyPair = generateEcP256KeyPair()

        val pem = PemCodec.encodePublicKey(keyPair.public)
        val lines = pem.lines()

        assertEquals("-----BEGIN PUBLIC KEY-----", lines.first())
        assertEquals("-----END PUBLIC KEY-----", lines.last())
        assertTrue(lines.drop(1).dropLast(1).all { it.length <= 64 })

        val decoded: ECPublicKey = PemCodec.decodeEcPublicKey(pem)
        assertEquals(256, decoded.params.curve.field.fieldSize)
        assertArrayEquals(keyPair.public.encoded, decoded.encoded)
    }

    @Test
    fun `sign canonical payload produces ASN1 DER Base64 verifiable with decoded PEM public key`() {
        val keyPair = generateEcP256KeyPair()
        val pem = PemCodec.encodePublicKey(keyPair.public)
        val decodedPublicKey = PemCodec.decodeEcPublicKey(pem)

        val canonicalPayload = "tx_id=tx-99|amount=250.00|currency=USD|recipient_id=user-2|nonce=abc123"

        val signer = Signature.getInstance("SHA256withECDSA").apply {
            initSign(keyPair.private)
            update(canonicalPayload.toByteArray(Charsets.UTF_8))
        }
        val derBytes = signer.sign()
        val signatureB64 = Base64.getEncoder().encodeToString(derBytes)

        // Verify ASN.1 DER sequence tag (0x30)
        val decodedDer = Base64.getDecoder().decode(signatureB64)
        assertEquals(0x30.toByte(), decodedDer[0])

        // Verify valid payload succeeds
        val verifier = Signature.getInstance("SHA256withECDSA").apply {
            initVerify(decodedPublicKey)
            update(canonicalPayload.toByteArray(Charsets.UTF_8))
        }
        assertTrue(verifier.verify(decodedDer))

        // Verify tampered payload fails
        val tamperedVerifier = Signature.getInstance("SHA256withECDSA").apply {
            initVerify(decodedPublicKey)
            update("tx_id=tx-99|amount=999.00|currency=USD|recipient_id=user-2|nonce=abc123".toByteArray(Charsets.UTF_8))
        }
        assertFalse(tamperedVerifier.verify(decodedDer))
    }

    private fun generateEcP256KeyPair() =
        KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
}
