package com.sumberbarokah.adminapp.core.qr

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Verifikator signature ECDSA P-256 (`SHA256withECDSA`, format DER) dan public key X.509 SPKI
 * yang kompatibel dengan `EcdsaQrSignatureVerifier` pada `nizamkhadijah-ind/Pos-parfum-refil`.
 */
object PosQrSignatureVerifier {

    private const val EC_ALGORITHM = "EC"
    private const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
    private const val EXPECTED_CURVE_FIELD_BITS = 256

    fun decodeX509SpkiPublicKey(publicKeyPemOrBase64: String): PublicKey? = try {
        val cleaned = publicKeyPemOrBase64
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\\s+".toRegex(), "")
        if (cleaned.isEmpty()) {
            null
        } else {
            val spkiBytes = Base64.getDecoder().decode(cleaned)
            val key = KeyFactory.getInstance(EC_ALGORITHM).generatePublic(X509EncodedKeySpec(spkiBytes))
            val ecKey = key as? ECPublicKey
            if (ecKey == null || ecKey.params.order.bitLength() != EXPECTED_CURVE_FIELD_BITS) {
                null
            } else {
                key
            }
        }
    } catch (_: Throwable) {
        null
    }

    fun verifyCanonicalPayload(
        canonicalPayloadBytes: ByteArray,
        signatureDerBytes: ByteArray,
        publicKey: PublicKey,
    ): Boolean {
        if (canonicalPayloadBytes.isEmpty() || signatureDerBytes.isEmpty()) return false
        val ecKey = publicKey as? ECPublicKey ?: return false
        if (ecKey.params.order.bitLength() != EXPECTED_CURVE_FIELD_BITS) return false
        return try {
            val verifier = Signature.getInstance(SIGNATURE_ALGORITHM)
            verifier.initVerify(publicKey)
            verifier.update(canonicalPayloadBytes)
            verifier.verify(signatureDerBytes)
        } catch (_: Throwable) {
            false
        }
    }

    fun verifyDecodedResponse(
        decoded: DecodedPosQrResponse,
        publicKeyPem: String,
    ): Boolean {
        val publicKey = decodeX509SpkiPublicKey(publicKeyPem) ?: return false
        return verifyCanonicalPayload(
            canonicalPayloadBytes = decoded.canonicalPayloadBytes,
            signatureDerBytes = decoded.signatureDerBytes,
            publicKey = publicKey,
        )
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(separator = "") { b -> "%02x".format(b) }
    }
}
