package com.sumberbarokah.adminapp.core.security

import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.security.auth.Destroyable

/**
 * Single source of truth untuk identitas deterministik Administrator Signing Key.
 *
 * Kontrak:
 * - ECDSA P-256 (`secp256r1`), signature `SHA256withECDSA` format DER Base64URL tanpa padding.
 * - Public key dalam format `X.509 SPKI`.
 * - Fingerprint adalah SHA-256 lowercase (64 karakter hex) dari byte DER X.509 SPKI.
 * - `key_id` deterministik: `"adm-" + 12 karakter pertama fingerprint SHA-256 lowercase`.
 */
object AdminKeyIdentity {

    const val ALGORITHM = "SHA256withECDSA"
    const val CURVE_LABEL = "ECDSA_P256"
    const val JCA_CURVE_NAME = "secp256r1"
    const val KEY_FORMAT = "X.509 SPKI"
    const val KEY_ID_PREFIX = "adm-"
    const val KEY_ID_HEX_LENGTH = 12
    const val LEGACY_ALIAS_PREFIX = "admin_signing_"
    const val RECOVERABLE_ALIAS_PREFIX = "recoverable_admin_signing_"

    private const val EC_ALGORITHM = "EC"
    private const val EXPECTED_ORDER_BITS = 256
    private const val CHALLENGE_BYTES = 32

    val DETERMINISTIC_KEY_ID_REGEX: Regex = Regex("^adm-[0-9a-f]{12}$")
    val FINGERPRINT_SHA256_REGEX: Regex = Regex("^[0-9a-f]{64}$")

    private val secureRandom = SecureRandom()

    fun recoverableAliasFor(keyId: String): String = "$RECOVERABLE_ALIAS_PREFIX${keyId.trim()}"

    fun legacyAliasFor(keyId: String): String = "$LEGACY_ALIAS_PREFIX${keyId.trim()}"

    fun isRecoverableAlias(alias: String?): Boolean =
        !alias.isNullOrBlank() && alias.startsWith(RECOVERABLE_ALIAS_PREFIX)

    fun isLegacyAlias(alias: String?): Boolean =
        !alias.isNullOrBlank() && alias.startsWith(LEGACY_ALIAS_PREFIX)

    fun isManagedAlias(alias: String?): Boolean =
        isRecoverableAlias(alias) || isLegacyAlias(alias)

    fun computeFingerprintSha256Hex(spkiBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(spkiBytes)
        return digest.joinToString(separator = "") { b -> "%02x".format(b) }
    }

    fun deriveKeyId(fingerprintSha256Hex: String): String {
        val normalized = fingerprintSha256Hex.trim().lowercase()
        require(FINGERPRINT_SHA256_REGEX.matches(normalized)) {
            "Fingerprint SHA-256 harus tepat 64 karakter hex lowercase."
        }
        return "$KEY_ID_PREFIX${normalized.take(KEY_ID_HEX_LENGTH)}"
    }

    fun encodePublicKeyPem(spkiBytes: ByteArray): String {
        val base64 = Base64.getEncoder().encodeToString(spkiBytes)
        val lines = base64.chunked(64).joinToString("\n")
        return "-----BEGIN PUBLIC KEY-----\n$lines\n-----END PUBLIC KEY-----"
    }

    fun normalizeSpkiBase64(pemOrBase64: String): String =
        PosTrustedKeyProvisioningContract.normalizeSpkiBase64(pemOrBase64)

    fun decodeEcP256Spki(spkiBytes: ByteArray): ECPublicKey? {
        if (spkiBytes.isEmpty()) return null
        return try {
            val key = KeyFactory.getInstance(EC_ALGORITHM).generatePublic(X509EncodedKeySpec(spkiBytes))
            val ecKey = key as? ECPublicKey ?: return null
            if (ecKey.params.order.bitLength() != EXPECTED_ORDER_BITS) null else ecKey
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeEcP256SpkiPemOrBase64(pemOrBase64: String): Pair<ECPublicKey, ByteArray>? {
        val cleaned = normalizeSpkiBase64(pemOrBase64)
        if (cleaned.isEmpty()) return null
        return try {
            val decodedBytes = Base64.getDecoder().decode(cleaned)
            val key = decodeEcP256Spki(decodedBytes) ?: return null
            key to key.encoded
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeEcP256Pkcs8(pkcs8Bytes: ByteArray): ECPrivateKey? {
        if (pkcs8Bytes.isEmpty()) return null
        return try {
            val key = KeyFactory.getInstance(EC_ALGORITHM).generatePrivate(PKCS8EncodedKeySpec(pkcs8Bytes))
            val ecKey = key as? ECPrivateKey ?: return null
            if (ecKey.params.order.bitLength() != EXPECTED_ORDER_BITS) null else ecKey
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Membuktikan pasangan private/public key benar-benar cocok menggunakan random challenge,
     * signature `SHA256withECDSA`, dan verifikasi DER terhadap public key.
     */
    fun verifyKeyPairMatch(privateKey: PrivateKey, publicKey: PublicKey): Boolean {
        val ecPub = publicKey as? ECPublicKey ?: return false
        if (ecPub.params.order.bitLength() != EXPECTED_ORDER_BITS) return false
        val challenge = ByteArray(CHALLENGE_BYTES)
        secureRandom.nextBytes(challenge)
        return try {
            val signer = Signature.getInstance(ALGORITHM)
            signer.initSign(privateKey)
            signer.update(challenge)
            val signature = signer.sign()
            if (signature.isEmpty()) return false

            PosQrSignatureVerifier.verifyCanonicalPayload(
                canonicalPayloadBytes = challenge,
                signatureDerBytes = signature,
                publicKey = publicKey,
            )
        } catch (_: Throwable) {
            false
        } finally {
            challenge.fill(0)
        }
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean =
        MessageDigest.isEqual(a, b)

    fun constantTimeHexEquals(a: String, b: String): Boolean {
        val bytesA = a.trim().lowercase().toByteArray(Charsets.UTF_8)
        val bytesB = b.trim().lowercase().toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(bytesA, bytesB)
    }

    fun bestEffortDestroyPrivateKey(privateKey: PrivateKey?) {
        if (privateKey is Destroyable) {
            try {
                if (!privateKey.isDestroyed) {
                    privateKey.destroy()
                }
            } catch (_: Throwable) {
                // Sebagian provider JCA ECPrivateKey tidak mendukung destroy(); buffer PKCS#8 tetap di-zeroize.
            }
        }
    }
}
