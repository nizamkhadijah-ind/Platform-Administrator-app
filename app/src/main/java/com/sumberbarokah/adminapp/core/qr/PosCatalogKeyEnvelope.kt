package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.core.security.CatalogKeyProvider
import com.sumberbarokah.adminapp.core.security.CatalogKeyValidator
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Parameter request untuk pembungkusan kunci katalog AES-256 terikat perangkat POS
 * sesuai Addendum P2 / P2-A pada `docs/05-API-CONTRACT.md`.
 */
data class PosCatalogEnvelopeIssuanceParams(
    val recipientEcdhPublicKeySpkiB64Url: String,
    val deviceSigningKeyFingerprintSha256: String,
    val catalogVersion: String,
    val catalogAssetSha256: String,
    val expectedCatalogKeyFingerprintSha256: String? = null,
) {
    override fun toString(): String =
        "PosCatalogEnvelopeIssuanceParams(catalogVersion=$catalogVersion, catalogAssetSha256=$catalogAssetSha256, " +
            "recipientEcdhPublicKeySpkiB64Url=[REDACTED], deviceSigningKeyFingerprintSha256=[REDACTED], " +
            "expectedCatalogKeyFingerprintSha256=$expectedCatalogKeyFingerprintSha256)"
}

/**
 * Konteks / AAD kanonis berurutan 9 field untuk HKDF-SHA256 `info` suffix dan AES-256-GCM AAD.
 * Urutan wajib sesuai `docs/05-API-CONTRACT.md` §Profil kriptografi normatif v2:
 * envelope_version, product_id, tenant_id, device_id, request_id, challenge_id,
 * device_signing_key_fingerprint_sha256, catalog_version, catalog_asset_sha256.
 */
data class PosCatalogKeyEnvelopeContext(
    val envelopeVersion: String = PosCatalogKeyEnvelopeCodec.ENVELOPE_VERSION,
    val wireProductId: String = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
    val tenantId: String,
    val deviceId: String,
    val requestId: String,
    val challengeId: String,
    val deviceSigningKeyFingerprintSha256: String,
    val catalogVersion: String,
    val catalogAssetSha256: String,
) {
    fun validate(): DomainResult<PosCatalogKeyEnvelopeContext> {
        if (envelopeVersion != PosCatalogKeyEnvelopeCodec.ENVELOPE_VERSION) {
            return err(
                DomainErrorCode.VALIDATION_ERROR,
                "envelope_version wajib '${PosCatalogKeyEnvelopeCodec.ENVELOPE_VERSION}'.",
                "envelopeVersion",
            )
        }
        if (wireProductId != PosLegacyQrParser.POS_WIRE_PRODUCT_ID) {
            return err(
                DomainErrorCode.BINDING_MISMATCH,
                "product_id konteks envelope wajib '${PosLegacyQrParser.POS_WIRE_PRODUCT_ID}'.",
                "productId",
            )
        }
        if (!LaundryQrParser.isStrictUuid(tenantId)) {
            return err(DomainErrorCode.VALIDATION_ERROR, "tenant_id wajib UUID valid.", "tenantId")
        }
        if (deviceId.isBlank() || deviceId.any { it.isWhitespace() || it.isISOControl() }) {
            return err(DomainErrorCode.VALIDATION_ERROR, "device_id tidak valid.", "deviceId")
        }
        if (!LaundryQrParser.isStrictUuid(requestId)) {
            return err(DomainErrorCode.VALIDATION_ERROR, "request_id wajib UUID valid.", "requestId")
        }
        val challengeDecoded = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(challengeId, 64)
        if (challengeDecoded !is LengthPrefixedUtf8Codec.CodecResult.Success ||
            challengeDecoded.value.size != LaundryQrParser.CHALLENGE_BYTE_LENGTH
        ) {
            return err(
                DomainErrorCode.VALIDATION_ERROR,
                "challenge_id wajib Base64URL tanpa padding 32 byte.",
                "challengeId",
            )
        }
        val normalizedDeviceFp = deviceSigningKeyFingerprintSha256.trim().lowercase()
        if (!CatalogKeyValidator.isValidSha256Hex(normalizedDeviceFp)) {
            return err(
                DomainErrorCode.VALIDATION_ERROR,
                "device_signing_key_fingerprint_sha256 wajib 64 karakter hex SHA-256 lowercase.",
                "deviceSigningKeyFingerprintSha256",
            )
        }
        val validatedMeta = when (
            val meta = CatalogKeyValidator.validateCatalogMetadata(catalogVersion, catalogAssetSha256)
        ) {
            is DomainResult.Success -> meta.value
            is DomainResult.Failure -> return meta
        }
        return DomainResult.Success(
            copy(
                deviceSigningKeyFingerprintSha256 = normalizedDeviceFp,
                catalogVersion = validatedMeta.catalogVersion,
                catalogAssetSha256 = validatedMeta.catalogAssetSha256,
            ),
        )
    }

    fun toCanonicalBytes(): ByteArray = LengthPrefixedUtf8Codec.encodeOrderedFields(
        listOf(
            "envelope_version" to envelopeVersion,
            "product_id" to wireProductId,
            "tenant_id" to tenantId,
            "device_id" to deviceId,
            "request_id" to requestId,
            "challenge_id" to challengeId,
            "device_signing_key_fingerprint_sha256" to deviceSigningKeyFingerprintSha256,
            "catalog_version" to catalogVersion,
            "catalog_asset_sha256" to catalogAssetSha256,
        ),
    )

    override fun toString(): String =
        "PosCatalogKeyEnvelopeContext(envelopeVersion=$envelopeVersion, wireProductId=$wireProductId, " +
            "tenantId=$tenantId, deviceId=$deviceId, requestId=$requestId, " +
            "catalogVersion=$catalogVersion, catalogAssetSha256=$catalogAssetSha256, " +
            "challengeId=[REDACTED], deviceSigningKeyFingerprintSha256=[REDACTED])"

    private fun err(code: DomainErrorCode, message: String, field: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(code = code, message = message, field = field))
}

/**
 * Envelope terenkripsi untuk mengirimkan kunci katalog AES-256 ke perangkat POS melalui
 * ECDH P-256 + HKDF-SHA256 + AES-256-GCM. Tidak pernah membawa `catalog_key_b64` plaintext.
 */
data class PosCatalogKeyEnvelope(
    val envelopeVersion: String = PosCatalogKeyEnvelopeCodec.ENVELOPE_VERSION,
    val adminEphemeralPublicKeySpkiB64Url: String,
    val saltB64Url: String,
    val ivB64Url: String,
    val ciphertextWithTagB64Url: String,
    val catalogVersion: String,
    val catalogAssetSha256: String,
    val keyFingerprintSha256: String,
) {
    fun toOrderedFields(): List<Pair<String, String>> = listOf(
        PosCatalogKeyEnvelopeCodec.FIELD_ENVELOPE_VERSION to envelopeVersion,
        PosCatalogKeyEnvelopeCodec.FIELD_ADMIN_EPHEMERAL_SPKI to adminEphemeralPublicKeySpkiB64Url,
        PosCatalogKeyEnvelopeCodec.FIELD_SALT to saltB64Url,
        PosCatalogKeyEnvelopeCodec.FIELD_IV to ivB64Url,
        PosCatalogKeyEnvelopeCodec.FIELD_CIPHERTEXT_WITH_TAG to ciphertextWithTagB64Url,
        PosCatalogKeyEnvelopeCodec.FIELD_CATALOG_VERSION to catalogVersion,
        PosCatalogKeyEnvelopeCodec.FIELD_CATALOG_ASSET_SHA256 to catalogAssetSha256,
        PosCatalogKeyEnvelopeCodec.FIELD_KEY_FINGERPRINT_SHA256 to keyFingerprintSha256,
    )

    override fun toString(): String =
        "PosCatalogKeyEnvelope(envelopeVersion=$envelopeVersion, catalogVersion=$catalogVersion, " +
            "catalogAssetSha256=$catalogAssetSha256, keyFingerprintSha256=$keyFingerprintSha256, " +
            "adminEphemeralPublicKeySpkiB64Url=[REDACTED], saltB64Url=[REDACTED], " +
            "ivB64Url=[REDACTED], ciphertextWithTagB64Url=[REDACTED])"
}

/**
 * Hasil dekode ketat wire response `POSQR-RES|v2|<payload>|<signature>`.
 * Tidak memuat field `catalog_key_b64`.
 */
data class DecodedPosQrV2EnvelopeResponse(
    val basePayload: PosQrResponsePayload,
    val envelope: PosCatalogKeyEnvelope,
    val canonicalPayloadBytes: ByteArray,
    val signatureDerBytes: ByteArray,
    val signatureBase64Url: String,
) {
    override fun toString(): String =
        "DecodedPosQrV2EnvelopeResponse(responseId=${basePayload.responseId}, requestId=${basePayload.requestId}, " +
            "tenantId=${basePayload.tenantId}, deviceId=${basePayload.deviceId}, " +
            "sequenceNumber=${basePayload.sequenceNumber}, keyId=${basePayload.keyId}, " +
            "envelope=$envelope, signature=[REDACTED])"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DecodedPosQrV2EnvelopeResponse) return false
        return basePayload == other.basePayload &&
            envelope == other.envelope &&
            canonicalPayloadBytes.contentEquals(other.canonicalPayloadBytes) &&
            signatureDerBytes.contentEquals(other.signatureDerBytes) &&
            signatureBase64Url == other.signatureBase64Url
    }

    override fun hashCode(): Int {
        var result = basePayload.hashCode()
        result = 31 * result + envelope.hashCode()
        result = 31 * result + canonicalPayloadBytes.contentHashCode()
        result = 31 * result + signatureDerBytes.contentHashCode()
        result = 31 * result + signatureBase64Url.hashCode()
        return result
    }
}

sealed interface PosQrV2DecodeOutcome {
    data class Valid(val decoded: DecodedPosQrV2EnvelopeResponse) : PosQrV2DecodeOutcome
    data class Invalid(
        val errorCode: DomainErrorCode,
        val message: String,
    ) : PosQrV2DecodeOutcome
}

/**
 * Implementasi normatif P2 / P2-A:
 * - Kurva: NIST P-256 / `secp256r1`, X.509 SPKI DER (Base64URL tanpa padding).
 * - Key derivation: RFC 5869 HKDF-SHA256 (`HmacSHA256`), salt 32 byte acak,
 *   `info = "POS-CATALOG-KEY-WRAP-V2\n" + canonicalContextBytes`, output 32 byte.
 * - Encryption: `AES/GCM/NoPadding`, IV 12 byte acak, tag 128 bit, AAD = `canonicalContextBytes`.
 * - Wire format v2: `POSQR-RES|v2|<base64url-payload>|<base64url-signature>`,
 *   menolak keras field plaintext `catalog_key_b64`.
 */
object PosCatalogKeyEnvelopeCodec {
    const val SCHEMA_VERSION_V2 = "v2"
    const val ENVELOPE_VERSION = "v2"
    const val WIRE_PREFIX_V2 = "${PosQrResponseCodec.PREFIX_TOKEN}|$SCHEMA_VERSION_V2|"

    const val HKDF_INFO_PREFIX = "POS-CATALOG-KEY-WRAP-V2\n"
    const val SALT_BYTES = 32
    const val IV_BYTES = 12
    const val TAG_BITS = 128
    const val TAG_BYTES = 16
    const val CATALOG_KEY_BYTES = CatalogKeyValidator.CATALOG_KEY_BYTES
    const val CIPHERTEXT_WITH_TAG_BYTES = CATALOG_KEY_BYTES + TAG_BYTES
    const val MAX_SPKI_BYTES = 256

    const val FIELD_ENVELOPE_VERSION = "envelope_version"
    const val FIELD_ADMIN_EPHEMERAL_SPKI = "admin_ephemeral_public_key_spki_b64url"
    const val FIELD_SALT = "salt_b64url"
    const val FIELD_IV = "iv_b64url"
    const val FIELD_CIPHERTEXT_WITH_TAG = "ciphertext_with_tag_b64url"
    const val FIELD_CATALOG_VERSION = "catalog_version"
    const val FIELD_CATALOG_ASSET_SHA256 = "catalog_asset_sha256"
    const val FIELD_KEY_FINGERPRINT_SHA256 = "key_fingerprint_sha256"

    val V2_FIELD_ORDER: List<String> = PosQrResponseCodec.MANDATORY_FIELD_ORDER + listOf(
        FIELD_ENVELOPE_VERSION,
        FIELD_ADMIN_EPHEMERAL_SPKI,
        FIELD_SALT,
        FIELD_IV,
        FIELD_CIPHERTEXT_WITH_TAG,
        FIELD_CATALOG_VERSION,
        FIELD_CATALOG_ASSET_SHA256,
        FIELD_KEY_FINGERPRINT_SHA256,
    )

    private const val EC_ALGORITHM = "EC"
    private const val ECDH_ALGORITHM = "ECDH"
    private const val P256_CURVE_NAME = "secp256r1"
    private const val HMAC_SHA256 = "HmacSHA256"
    private const val AES_ALGORITHM = "AES"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"

    private val KEY_ID_REGEX = Regex("^[A-Za-z0-9._-]{4,64}$")

    private val P256_PARAMS: ECParameterSpec by lazy {
        val params = AlgorithmParameters.getInstance(EC_ALGORITHM)
        params.init(ECGenParameterSpec(P256_CURVE_NAME))
        params.getParameterSpec(ECParameterSpec::class.java)
    }

    /**
     * Mendekode dan memvalidasi public key X.509 SPKI DER ketat pada kurva NIST P-256 (`secp256r1`).
     */
    fun decodeP256SpkiBase64Url(spkiBase64Url: String): DomainResult<ECPublicKey> {
        val spkiBytes = when (
            val decoded = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(
                rawPayload = spkiBase64Url,
                maxDecodedBytes = MAX_SPKI_BYTES,
            )
        ) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> decoded.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> {
                return failure(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Public key SPKI Base64URL tidak valid: ${decoded.reason}",
                    "ephemeralPublicKeySpkiB64Url",
                )
            }
        }
        return decodeP256SpkiDer(spkiBytes)
    }

    fun decodeP256SpkiDer(spkiBytes: ByteArray): DomainResult<ECPublicKey> {
        if (spkiBytes.isEmpty() || spkiBytes.size > MAX_SPKI_BYTES) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Ukuran public key SPKI DER tidak valid.",
                "ephemeralPublicKeySpkiB64Url",
            )
        }
        val key = try {
            KeyFactory.getInstance(EC_ALGORITHM).generatePublic(X509EncodedKeySpec(spkiBytes))
        } catch (_: Throwable) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Public key X.509 SPKI tidak dapat diparse sebagai kunci EC.",
                "ephemeralPublicKeySpkiB64Url",
            )
        }
        val ecKey = key as? ECPublicKey
            ?: return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Public key wajib bertipe EC P-256.",
                "ephemeralPublicKeySpkiB64Url",
            )
        if (!isStrictNistP256(ecKey)) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Kurva public key wajib NIST P-256 (secp256r1).",
                "ephemeralPublicKeySpkiB64Url",
            )
        }
        return DomainResult.Success(ecKey)
    }

    fun isStrictNistP256(key: ECPublicKey): Boolean {
        val actual = key.params ?: return false
        val expected = P256_PARAMS
        return actual.curve == expected.curve &&
            actual.generator == expected.generator &&
            actual.order == expected.order &&
            actual.cofactor == expected.cofactor
    }

    /**
     * Derivasi kunci RFC 5869 HKDF-SHA256. Buffer perantara `prk` dan `t` dibersihkan best-effort.
     */
    fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        outputLength: Int = CATALOG_KEY_BYTES,
    ): ByteArray {
        require(ikm.isNotEmpty()) { "IKM HKDF tidak boleh kosong." }
        require(outputLength in 1..(255 * 32)) { "Panjang output HKDF tidak valid." }

        val effectiveSalt = if (salt.isEmpty()) ByteArray(32) else salt
        var prk: ByteArray? = null
        var previousT = ByteArray(0)
        val out = ByteArrayOutputStream(outputLength)
        try {
            val extractMac = Mac.getInstance(HMAC_SHA256)
            extractMac.init(SecretKeySpec(effectiveSalt, HMAC_SHA256))
            prk = extractMac.doFinal(ikm)

            val expandMac = Mac.getInstance(HMAC_SHA256)
            expandMac.init(SecretKeySpec(prk, HMAC_SHA256))

            var counter = 1
            while (out.size() < outputLength) {
                expandMac.reset()
                if (previousT.isNotEmpty()) {
                    expandMac.update(previousT)
                }
                expandMac.update(info)
                expandMac.update(counter.toByte())
                val nextT = expandMac.doFinal()
                CatalogKeyValidator.zeroize(previousT)
                previousT = nextT
                val toWrite = minOf(nextT.size, outputLength - out.size())
                out.write(nextT, 0, toWrite)
                counter++
            }
            return out.toByteArray()
        } finally {
            CatalogKeyValidator.zeroize(prk)
            CatalogKeyValidator.zeroize(previousT)
        }
    }

    /**
     * Membungkus 32 byte kunci katalog dari [catalogKeyProvider] ke dalam envelope terenkripsi
     * yang terikat identitas perangkat POS, request, challenge, dan metadata katalog.
     */
    fun sealEnvelope(
        catalogKeyProvider: CatalogKeyProvider,
        context: PosCatalogKeyEnvelopeContext,
        recipientEcdhPublicKeySpkiB64Url: String,
        expectedCatalogKeyFingerprintSha256: String? = null,
        nowEpochMs: Long,
        requestExpiresAtEpochMs: Long,
        secureRandom: SecureRandom = SecureRandom(),
    ): DomainResult<PosCatalogKeyEnvelope> {
        if (nowEpochMs >= requestExpiresAtEpochMs) {
            return failure(
                DomainErrorCode.REQUEST_EXPIRED,
                "QR Request telah kedaluwarsa; envelope katalog tidak dapat diterbitkan.",
                "expiresAt",
            )
        }
        val validatedContext = when (val ctx = context.validate()) {
            is DomainResult.Success -> ctx.value
            is DomainResult.Failure -> return ctx
        }
        val recipientPublicKey = when (
            val keyRes = decodeP256SpkiBase64Url(recipientEcdhPublicKeySpkiB64Url)
        ) {
            is DomainResult.Success -> keyRes.value
            is DomainResult.Failure -> return keyRes
        }

        val canonicalContextBytes = validatedContext.toCanonicalBytes()
        val infoBytes = HKDF_INFO_PREFIX.toByteArray(StandardCharsets.UTF_8) + canonicalContextBytes

        val ephemeralKeyPair = try {
            val kpg = KeyPairGenerator.getInstance(EC_ALGORITHM)
            kpg.initialize(ECGenParameterSpec(P256_CURVE_NAME), secureRandom)
            kpg.generateKeyPair()
        } catch (_: Throwable) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Gagal membuat pasangan kunci ECDH P-256 ephemeral.",
            )
        }

        var sharedSecret: ByteArray? = null
        var wrappingKey: ByteArray? = null
        val salt = ByteArray(SALT_BYTES)
        val iv = ByteArray(IV_BYTES)
        return try {
            sharedSecret = computeEcdhSharedSecret(ephemeralKeyPair.private, recipientPublicKey)
            secureRandom.nextBytes(salt)
            secureRandom.nextBytes(iv)
            wrappingKey = hkdfSha256(
                ikm = sharedSecret,
                salt = salt,
                info = infoBytes,
                outputLength = CATALOG_KEY_BYTES,
            )

            val wrappedResult = catalogKeyProvider.useCatalogKey(
                expectedFingerprintSha256 = expectedCatalogKeyFingerprintSha256,
            ) { catalogKeyBytes ->
                require(catalogKeyBytes.size == CATALOG_KEY_BYTES) {
                    "Panjang kunci katalog harus tepat $CATALOG_KEY_BYTES byte."
                }
                val fingerprint = CatalogKeyValidator.computeFingerprintSha256(catalogKeyBytes)
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                cipher.init(
                    Cipher.ENCRYPT_MODE,
                    SecretKeySpec(wrappingKey, AES_ALGORITHM),
                    GCMParameterSpec(TAG_BITS, iv),
                )
                cipher.updateAAD(canonicalContextBytes)
                val ciphertextWithTag = cipher.doFinal(catalogKeyBytes)
                require(ciphertextWithTag.size == CIPHERTEXT_WITH_TAG_BYTES) {
                    "Panjang ciphertext AES-256-GCM tidak sesuai kontrak."
                }
                fingerprint to ciphertextWithTag
            }

            when (wrappedResult) {
                is DomainResult.Failure -> wrappedResult
                is DomainResult.Success -> {
                    val (fingerprint, ciphertextWithTag) = wrappedResult.value
                    val adminSpkiBytes = ephemeralKeyPair.public.encoded
                    DomainResult.Success(
                        PosCatalogKeyEnvelope(
                            envelopeVersion = ENVELOPE_VERSION,
                            adminEphemeralPublicKeySpkiB64Url = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(
                                adminSpkiBytes,
                            ),
                            saltB64Url = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(salt),
                            ivB64Url = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(iv),
                            ciphertextWithTagB64Url = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(
                                ciphertextWithTag,
                            ),
                            catalogVersion = validatedContext.catalogVersion,
                            catalogAssetSha256 = validatedContext.catalogAssetSha256,
                            keyFingerprintSha256 = fingerprint,
                        ),
                    )
                }
            }
        } catch (_: Throwable) {
            failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Gagal membentuk envelope katalog terenkripsi.",
            )
        } finally {
            CatalogKeyValidator.zeroize(sharedSecret)
            CatalogKeyValidator.zeroize(wrappingKey)
            CatalogKeyValidator.zeroize(salt)
            CatalogKeyValidator.zeroize(iv)
        }
    }

    /**
     * Membuka envelope terenkripsi menggunakan ECDH private key request POS.
     * Pemanggil wajib membersihkan (`fill(0)`) array byte hasil dekripsi setelah dipakai.
     */
    fun openEnvelope(
        envelope: PosCatalogKeyEnvelope,
        context: PosCatalogKeyEnvelopeContext,
        recipientEcdhPrivateKey: PrivateKey,
        expectedCatalogKeyFingerprintSha256: String? = null,
        nowEpochMs: Long,
        requestExpiresAtEpochMs: Long,
    ): DomainResult<ByteArray> {
        if (nowEpochMs >= requestExpiresAtEpochMs) {
            return failure(
                DomainErrorCode.REQUEST_EXPIRED,
                "QR Request telah kedaluwarsa; envelope katalog ditolak.",
                "expiresAt",
            )
        }
        val validatedContext = when (val ctx = context.validate()) {
            is DomainResult.Success -> ctx.value
            is DomainResult.Failure -> return ctx
        }
        if (envelope.envelopeVersion != ENVELOPE_VERSION) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "envelope_version tidak didukung.",
                "envelopeVersion",
            )
        }
        if (envelope.catalogVersion != validatedContext.catalogVersion ||
            envelope.catalogAssetSha256.lowercase() != validatedContext.catalogAssetSha256
        ) {
            return failure(
                DomainErrorCode.CONFLICT,
                "Metadata katalog envelope tidak cocok dengan konteks request.",
                "catalogVersion",
            )
        }
        val normalizedEnvelopeFp = envelope.keyFingerprintSha256.trim().lowercase()
        if (!CatalogKeyValidator.isValidSha256Hex(normalizedEnvelopeFp)) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "key_fingerprint_sha256 pada envelope tidak valid.",
                "keyFingerprintSha256",
            )
        }
        if (expectedCatalogKeyFingerprintSha256 != null) {
            val expectedNorm = expectedCatalogKeyFingerprintSha256.trim().lowercase()
            if (!CatalogKeyValidator.isValidSha256Hex(expectedNorm) || normalizedEnvelopeFp != expectedNorm) {
                return failure(
                    DomainErrorCode.CONFLICT,
                    "Fingerprint kunci envelope tidak cocok dengan katalog yang diharapkan.",
                    "keyFingerprintSha256",
                )
            }
        }

        val adminEphemeralPubKey = when (
            val res = decodeP256SpkiBase64Url(envelope.adminEphemeralPublicKeySpkiB64Url)
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val salt = when (
            val res = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(envelope.saltB64Url, SALT_BYTES)
        ) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> {
                if (res.value.size != SALT_BYTES) {
                    return failure(DomainErrorCode.VALIDATION_ERROR, "Panjang salt envelope harus $SALT_BYTES byte.", "salt")
                }
                res.value
            }
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> {
                return failure(DomainErrorCode.VALIDATION_ERROR, "salt envelope tidak valid.", "salt")
            }
        }
        val iv = when (
            val res = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(envelope.ivB64Url, IV_BYTES)
        ) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> {
                if (res.value.size != IV_BYTES) {
                    return failure(DomainErrorCode.VALIDATION_ERROR, "Panjang IV envelope harus $IV_BYTES byte.", "iv")
                }
                res.value
            }
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> {
                return failure(DomainErrorCode.VALIDATION_ERROR, "IV envelope tidak valid.", "iv")
            }
        }
        val ciphertextWithTag = when (
            val res = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(
                envelope.ciphertextWithTagB64Url,
                CIPHERTEXT_WITH_TAG_BYTES,
            )
        ) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> {
                if (res.value.size != CIPHERTEXT_WITH_TAG_BYTES) {
                    return failure(
                        DomainErrorCode.VALIDATION_ERROR,
                        "Panjang ciphertext+tag envelope harus $CIPHERTEXT_WITH_TAG_BYTES byte.",
                        "ciphertext",
                    )
                }
                res.value
            }
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> {
                return failure(DomainErrorCode.VALIDATION_ERROR, "ciphertext envelope tidak valid.", "ciphertext")
            }
        }

        val canonicalContextBytes = validatedContext.toCanonicalBytes()
        val infoBytes = HKDF_INFO_PREFIX.toByteArray(StandardCharsets.UTF_8) + canonicalContextBytes

        var sharedSecret: ByteArray? = null
        var wrappingKey: ByteArray? = null
        var plaintext: ByteArray? = null
        return try {
            sharedSecret = computeEcdhSharedSecret(recipientEcdhPrivateKey, adminEphemeralPubKey)
            wrappingKey = hkdfSha256(
                ikm = sharedSecret,
                salt = salt,
                info = infoBytes,
                outputLength = CATALOG_KEY_BYTES,
            )
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(wrappingKey, AES_ALGORITHM),
                GCMParameterSpec(TAG_BITS, iv),
            )
            cipher.updateAAD(canonicalContextBytes)
            plaintext = cipher.doFinal(ciphertextWithTag)
            if (plaintext.size != CATALOG_KEY_BYTES) {
                CatalogKeyValidator.zeroize(plaintext)
                return failure(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Ukuran kunci hasil dekripsi envelope tidak valid.",
                )
            }
            if (!CatalogKeyValidator.verifyFingerprintSha256(plaintext, normalizedEnvelopeFp)) {
                CatalogKeyValidator.zeroize(plaintext)
                return failure(
                    DomainErrorCode.CONFLICT,
                    "Fingerprint kunci hasil dekripsi tidak cocok dengan metadata envelope.",
                )
            }
            if (expectedCatalogKeyFingerprintSha256 != null &&
                !CatalogKeyValidator.verifyFingerprintSha256(plaintext, expectedCatalogKeyFingerprintSha256)
            ) {
                CatalogKeyValidator.zeroize(plaintext)
                return failure(
                    DomainErrorCode.CONFLICT,
                    "Fingerprint kunci hasil dekripsi tidak cocok dengan katalog yang diharapkan.",
                )
            }
            val result = plaintext
            plaintext = null // kepemilikan berpindah ke pemanggil
            DomainResult.Success(result)
        } catch (_: Throwable) {
            CatalogKeyValidator.zeroize(plaintext)
            failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Autentikasi atau dekripsi AES-256-GCM envelope katalog gagal.",
            )
        } finally {
            CatalogKeyValidator.zeroize(sharedSecret)
            CatalogKeyValidator.zeroize(wrappingKey)
        }
    }

    /**
     * Membentuk canonical payload bytes untuk `POSQR-RES|v2|`.
     * Menolak keras keberadaan `catalog_key_b64` plaintext pada objek [basePayload].
     */
    fun encodeV2EnvelopeCanonicalPayload(
        basePayload: PosQrResponsePayload,
        envelope: PosCatalogKeyEnvelope,
    ): ByteArray {
        require(basePayload.catalogKeyB64 == null) {
            "Plaintext catalog_key_b64 dilarang pada response envelope terenkripsi v2."
        }
        require(envelope.envelopeVersion == ENVELOPE_VERSION) {
            "envelope_version wajib '$ENVELOPE_VERSION'."
        }
        require(LaundryQrParser.isStrictUuid(basePayload.responseId)) { "response_id wajib UUID valid." }
        require(LaundryQrParser.isStrictUuid(basePayload.requestId)) { "request_id wajib UUID valid." }
        val challengeDecoded = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(basePayload.challengeId, 64)
        require(
            challengeDecoded is LengthPrefixedUtf8Codec.CodecResult.Success &&
                challengeDecoded.value.size == LaundryQrParser.CHALLENGE_BYTE_LENGTH,
        ) { "challenge_id wajib Base64URL tanpa padding 32 byte." }
        require(basePayload.wireProductId == PosLegacyQrParser.POS_WIRE_PRODUCT_ID) {
            "product_id wire POS wajib '${PosLegacyQrParser.POS_WIRE_PRODUCT_ID}'."
        }
        require(LaundryQrParser.isStrictUuid(basePayload.tenantId)) { "tenant_id wajib UUID valid." }
        require(basePayload.deviceId.isNotBlank() && basePayload.deviceId.none { it.isWhitespace() || it.isISOControl() }) {
            "device_id tidak valid."
        }
        require(basePayload.licenseId.isNotBlank() && basePayload.licenseId.none { it.isWhitespace() || it.isISOControl() }) {
            "license_id tidak valid."
        }
        require(basePayload.planCode.isNotBlank() && basePayload.subscriptionStatus.isNotBlank()) {
            "plan_code dan subscription_status wajib diisi."
        }
        require(basePayload.issuedAtEpochMs >= 0L && basePayload.validFromEpochMs >= 0L) {
            "timestamp response tidak valid."
        }
        require(basePayload.validUntilEpochMs >= basePayload.validFromEpochMs) {
            "valid_until tidak boleh lebih kecil dari valid_from."
        }
        require(basePayload.sequenceNumber > 0L) { "sequence_number harus lebih besar dari 0." }
        require(KEY_ID_REGEX.matches(basePayload.keyId)) { "key_id tidak valid." }

        val fields = buildList {
            add(PosQrResponseCodec.FIELD_SCHEMA_VERSION to SCHEMA_VERSION_V2)
            add(PosQrResponseCodec.FIELD_RESPONSE_ID to basePayload.responseId)
            add(PosQrResponseCodec.FIELD_REQUEST_ID to basePayload.requestId)
            add(PosQrResponseCodec.FIELD_CHALLENGE_ID to basePayload.challengeId)
            add(PosQrResponseCodec.FIELD_PRODUCT_ID to basePayload.wireProductId)
            add(PosQrResponseCodec.FIELD_TENANT_ID to basePayload.tenantId)
            add(PosQrResponseCodec.FIELD_DEVICE_ID to basePayload.deviceId)
            add(PosQrResponseCodec.FIELD_LICENSE_ID to basePayload.licenseId)
            add(PosQrResponseCodec.FIELD_PLAN_CODE to basePayload.planCode.trim())
            add(PosQrResponseCodec.FIELD_SUBSCRIPTION_STATUS to basePayload.subscriptionStatus.trim())
            add(PosQrResponseCodec.FIELD_ENTITLEMENTS to basePayload.normalizedEntitlementsCsv)
            add(PosQrResponseCodec.FIELD_ISSUED_AT to basePayload.issuedAtEpochMs.toString())
            add(PosQrResponseCodec.FIELD_VALID_FROM to basePayload.validFromEpochMs.toString())
            add(PosQrResponseCodec.FIELD_VALID_UNTIL to basePayload.validUntilEpochMs.toString())
            add(PosQrResponseCodec.FIELD_SEQUENCE_NUMBER to basePayload.sequenceNumber.toString())
            add(PosQrResponseCodec.FIELD_KEY_ID to basePayload.keyId)
            addAll(envelope.toOrderedFields())
        }
        return LengthPrefixedUtf8Codec.encodeOrderedFields(fields)
    }

    fun encodeV2EnvelopeWire(
        canonicalPayloadBytes: ByteArray,
        signatureBase64Url: String,
    ): String {
        require(canonicalPayloadBytes.isNotEmpty()) { "Canonical payload v2 tidak boleh kosong." }
        val sigBytes = when (
            val res = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(
                rawPayload = signatureBase64Url,
                maxDecodedBytes = PosQrResponseCodec.MAX_SIGNATURE_DER_BYTES,
            )
        ) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> res.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> throw IllegalArgumentException(res.reason)
        }
        require(sigBytes.size in PosQrResponseCodec.MIN_SIGNATURE_DER_BYTES..PosQrResponseCodec.MAX_SIGNATURE_DER_BYTES) {
            "Ukuran signature DER tidak valid."
        }
        val payloadB64 = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(canonicalPayloadBytes)
        val wire = "$WIRE_PREFIX_V2$payloadB64|$signatureBase64Url"
        require(wire.length <= LengthPrefixedUtf8Codec.MAX_WIRE_LENGTH_CHARS) {
            "Panjang wire POSQR-RES v2 melebihi batas aman."
        }
        return wire
    }

    fun decodeV2EnvelopeWire(rawWire: String): PosQrV2DecodeOutcome {
        if (rawWire.length > LengthPrefixedUtf8Codec.MAX_WIRE_LENGTH_CHARS) {
            return invalid("Panjang wire QR Response v2 melebihi batas aman.")
        }
        if (!rawWire.startsWith(WIRE_PREFIX_V2)) {
            return invalid("Prefix wire QR Response v2 harus '$WIRE_PREFIX_V2'.")
        }
        val remainder = rawWire.substring(WIRE_PREFIX_V2.length)
        val pipeIndex = remainder.indexOf('|')
        if (pipeIndex <= 0 || pipeIndex == remainder.lastIndex || remainder.indexOf('|', pipeIndex + 1) != -1) {
            return invalid("Format wire QR Response v2 harus memuat tepat 4 segmen dipisah '|'.")
        }
        val payloadB64 = remainder.substring(0, pipeIndex)
        val signatureB64 = remainder.substring(pipeIndex + 1)

        val payloadBytes = when (val b64 = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(payloadB64)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> b64.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return invalid(b64.reason)
        }
        val signatureBytes = when (
            val sigB64 = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(
                rawPayload = signatureB64,
                maxDecodedBytes = PosQrResponseCodec.MAX_SIGNATURE_DER_BYTES,
            )
        ) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> sigB64.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return invalid("Signature v2 tidak valid: ${sigB64.reason}")
        }
        if (signatureBytes.size < PosQrResponseCodec.MIN_SIGNATURE_DER_BYTES) {
            return invalid("Panjang signature ECDSA DER terlalu pendek.")
        }

        val rawFields = when (val decoded = LengthPrefixedUtf8Codec.decodeOrderedFields(payloadBytes)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> decoded.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return invalid(decoded.reason)
        }
        if (rawFields.any { it.key == PosQrResponseCodec.FIELD_CATALOG_KEY_B64 }) {
            return invalid("Field plaintext catalog_key_b64 dilarang pada QR Response v2.")
        }
        if (rawFields.size != V2_FIELD_ORDER.size) {
            return invalid("Jumlah field payload QR Response v2 tidak sesuai kontrak.")
        }
        val seenKeys = HashSet<String>(rawFields.size)
        for (i in V2_FIELD_ORDER.indices) {
            val field = rawFields[i]
            if (!seenKeys.add(field.key)) {
                return invalid("Field duplikat pada payload QR Response v2: ${field.key}.")
            }
            if (field.key != V2_FIELD_ORDER[i]) {
                return invalid("Urutan field payload QR Response v2 tidak sesuai pada indeks $i.")
            }
        }

        val values = rawFields.associate { it.key to it.value }
        val schemaVersion = values.getValue(PosQrResponseCodec.FIELD_SCHEMA_VERSION)
        if (schemaVersion != SCHEMA_VERSION_V2) {
            return invalid("schema_version v2 tidak valid.")
        }
        val responseId = values.getValue(PosQrResponseCodec.FIELD_RESPONSE_ID)
        val requestId = values.getValue(PosQrResponseCodec.FIELD_REQUEST_ID)
        val challengeId = values.getValue(PosQrResponseCodec.FIELD_CHALLENGE_ID)
        val wireProductId = values.getValue(PosQrResponseCodec.FIELD_PRODUCT_ID)
        val tenantId = values.getValue(PosQrResponseCodec.FIELD_TENANT_ID)
        val deviceId = values.getValue(PosQrResponseCodec.FIELD_DEVICE_ID)
        val licenseId = values.getValue(PosQrResponseCodec.FIELD_LICENSE_ID)
        val planCode = values.getValue(PosQrResponseCodec.FIELD_PLAN_CODE)
        val subscriptionStatus = values.getValue(PosQrResponseCodec.FIELD_SUBSCRIPTION_STATUS)
        val entitlementsRaw = values.getValue(PosQrResponseCodec.FIELD_ENTITLEMENTS)
        val issuedAt = LaundryQrParser.parseStrictNonNegativeEpochMs(values.getValue(PosQrResponseCodec.FIELD_ISSUED_AT))
            ?: return invalid("issued_at tidak valid.")
        val validFrom = LaundryQrParser.parseStrictNonNegativeEpochMs(values.getValue(PosQrResponseCodec.FIELD_VALID_FROM))
            ?: return invalid("valid_from tidak valid.")
        val validUntil = LaundryQrParser.parseStrictNonNegativeEpochMs(values.getValue(PosQrResponseCodec.FIELD_VALID_UNTIL))
            ?: return invalid("valid_until tidak valid.")
        val sequenceNumber = LaundryQrParser.parseStrictNonNegativeLong(values.getValue(PosQrResponseCodec.FIELD_SEQUENCE_NUMBER))
            ?.takeIf { it > 0L }
            ?: return invalid("sequence_number tidak valid.")
        val keyId = values.getValue(PosQrResponseCodec.FIELD_KEY_ID)

        if (!LaundryQrParser.isStrictUuid(responseId) || !LaundryQrParser.isStrictUuid(requestId) || !LaundryQrParser.isStrictUuid(tenantId)) {
            return invalid("UUID pada response v2 tidak valid.")
        }
        if (wireProductId != PosLegacyQrParser.POS_WIRE_PRODUCT_ID) {
            return PosQrV2DecodeOutcome.Invalid(DomainErrorCode.BINDING_MISMATCH, "product_id response v2 tidak cocok.")
        }
        if (validUntil < validFrom || !KEY_ID_REGEX.matches(keyId)) {
            return invalid("Rentang validitas atau key_id response v2 tidak valid.")
        }

        val parsedEntitlements = if (entitlementsRaw.isEmpty()) {
            emptyList()
        } else {
            val parts = entitlementsRaw.split(",")
            val normalized = PosQrResponseCodec.normalizeEntitlements(parts)
            if (parts != normalized) return invalid("entitlements v2 tidak kanonis.")
            normalized
        }

        val envelopeVersion = values.getValue(FIELD_ENVELOPE_VERSION)
        val catalogVersion = values.getValue(FIELD_CATALOG_VERSION)
        val catalogAssetSha256 = values.getValue(FIELD_CATALOG_ASSET_SHA256)
        val keyFingerprintSha256 = values.getValue(FIELD_KEY_FINGERPRINT_SHA256)
        if (envelopeVersion != ENVELOPE_VERSION) {
            return invalid("envelope_version response v2 tidak didukung.")
        }
        if (CatalogKeyValidator.validateCatalogMetadata(catalogVersion, catalogAssetSha256) is DomainResult.Failure) {
            return invalid("Metadata katalog pada response v2 tidak valid.")
        }
        if (!CatalogKeyValidator.isValidSha256Hex(keyFingerprintSha256)) {
            return invalid("key_fingerprint_sha256 pada response v2 tidak valid.")
        }

        val envelope = PosCatalogKeyEnvelope(
            envelopeVersion = envelopeVersion,
            adminEphemeralPublicKeySpkiB64Url = values.getValue(FIELD_ADMIN_EPHEMERAL_SPKI),
            saltB64Url = values.getValue(FIELD_SALT),
            ivB64Url = values.getValue(FIELD_IV),
            ciphertextWithTagB64Url = values.getValue(FIELD_CIPHERTEXT_WITH_TAG),
            catalogVersion = catalogVersion,
            catalogAssetSha256 = catalogAssetSha256,
            keyFingerprintSha256 = keyFingerprintSha256,
        )

        val basePayload = PosQrResponsePayload(
            schemaVersion = SCHEMA_VERSION_V2,
            responseId = responseId,
            requestId = requestId,
            challengeId = challengeId,
            wireProductId = wireProductId,
            tenantId = tenantId,
            deviceId = deviceId,
            licenseId = licenseId,
            planCode = planCode,
            subscriptionStatus = subscriptionStatus,
            entitlements = parsedEntitlements,
            issuedAtEpochMs = issuedAt,
            validFromEpochMs = validFrom,
            validUntilEpochMs = validUntil,
            sequenceNumber = sequenceNumber,
            keyId = keyId,
            catalogVersion = catalogVersion,
            catalogAssetSha256 = catalogAssetSha256,
            catalogKeyB64 = null,
        )

        return PosQrV2DecodeOutcome.Valid(
            DecodedPosQrV2EnvelopeResponse(
                basePayload = basePayload,
                envelope = envelope,
                canonicalPayloadBytes = payloadBytes,
                signatureDerBytes = signatureBytes,
                signatureBase64Url = signatureB64,
            ),
        )
    }

    private fun computeEcdhSharedSecret(
        privateKey: PrivateKey,
        peerPublicKey: PublicKey,
    ): ByteArray {
        val agreement = KeyAgreement.getInstance(ECDH_ALGORITHM)
        agreement.init(privateKey)
        agreement.doPhase(peerPublicKey, true)
        return agreement.generateSecret()
    }

    private fun invalid(message: String): PosQrV2DecodeOutcome.Invalid =
        PosQrV2DecodeOutcome.Invalid(DomainErrorCode.VALIDATION_ERROR, message)

    private fun failure(
        code: DomainErrorCode,
        message: String,
        field: String? = null,
    ): DomainResult.Failure = DomainResult.Failure(
        DomainError(code = code, message = message, field = field),
    )
}
