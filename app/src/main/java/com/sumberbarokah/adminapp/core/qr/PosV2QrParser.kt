package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import java.nio.charset.StandardCharsets
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Strict POS request v2/v3 canonical parser: validates the device proof before any binding or issuance. */
class PosV2QrParser(private val clock: QrClock) {
    fun parse(rawWire: String): QrParseOutcome {
        if (!rawWire.startsWith(QrProtocol.POS_V2.wirePrefix)) {
            return invalid("Prefix atau versi QR POS v2 tidak dikenal.")
        }
        val encoded = rawWire.removePrefix(QrProtocol.POS_V2.wirePrefix)
        val payload = when (val decoded = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(encoded)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> decoded.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return invalid(decoded.reason)
        }
        return parseCanonicalPayload(payload = payload, protocol = QrProtocol.POS_V2)
    }

    fun parseCanonicalPayload(
        payload: ByteArray,
        protocol: QrProtocol = QrProtocol.POS_V2,
    ): QrParseOutcome {
        if (protocol != QrProtocol.POS_V2 && protocol != QrProtocol.POS_V3) {
            return invalid("Protokol target parser POS tidak valid.")
        }
        val fields = when (val decoded = LengthPrefixedUtf8Codec.decodeOrderedFields(payload)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> decoded.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return invalid(decoded.reason)
        }
        if (fields.size != EXPECTED_FIELD_ORDER.size || fields.map { it.key } != EXPECTED_FIELD_ORDER) {
            return invalid("Urutan atau jumlah field QR POS v2 tidak sesuai kontrak.")
        }
        val values = fields.associate { it.key to it.value }
        fun required(key: String): String = values[key]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Field $key kosong.")
        return try {
            val schema = required("schema_version")
            val requestId = required("request_id")
            val challengeId = required("challenge_id")
            val issuedAtRaw = required("issued_at")
            val expiresAtRaw = required("expires_at")
            val productId = required("product_id")
            val tenantId = required("tenant_id")
            val deviceId = required("device_id")
            val deviceFingerprint = required("device_fingerprint")
            val requestType = required("request_type")
            val sequenceRaw = required("current_sequence")
            val signingSpkiText = required("device_signing_public_key_spki_b64")
            val signingFingerprint = required("device_signing_key_fingerprint_sha256")
            val ecdhSpkiText = required("request_ecdh_public_key_spki_b64")
            val catalogVersion = required("catalog_version")
            val catalogAssetSha256 = required("catalog_asset_sha256")
            val pairingCode = required("pairing_code")
            val signatureText = required("request_signature_b64url")

            if (schema != "v2") return invalid("Versi schema QR POS tidak didukung.")
            if (!LaundryQrParser.isStrictUuid(requestId) || !LaundryQrParser.isStrictUuid(tenantId)) {
                return invalid("request_id atau tenant_id bukan UUID valid.")
            }
            if (productId != PosLegacyQrParser.POS_WIRE_PRODUCT_ID &&
                productId != PlatformProductIds.POS_PARFUM
            ) return invalid("Produk pada QR POS tidak dikenal.", QrValidationStatus.UNKNOWN_PRODUCT, DomainErrorCode.NOT_FOUND)
            val challenge = decodeB64(challengeId, 64)
            if (challenge.size != LaundryQrParser.CHALLENGE_BYTE_LENGTH) return invalid("challenge_id harus 32 byte.")
            if (deviceId.isBlank() || deviceId.any { it.isWhitespace() || it.isISOControl() } || deviceFingerprint.isBlank()) {
                return invalid("Identitas perangkat POS tidak valid.", QrValidationStatus.IDENTITY_MISMATCH, DomainErrorCode.BINDING_MISMATCH)
            }
            val issuedAt = LaundryQrParser.parseStrictNonNegativeEpochMs(issuedAtRaw)
                ?: return invalid("issued_at tidak valid.")
            val expiresAt = LaundryQrParser.parseStrictNonNegativeEpochMs(expiresAtRaw)
                ?: return invalid("expires_at tidak valid.")
            val sequence = LaundryQrParser.parseStrictNonNegativeLong(sequenceRaw)
                ?: return invalid("current_sequence tidak valid.")
            if (expiresAt <= issuedAt || expiresAt - issuedAt > LaundryQrParser.MAX_TTL_MS) {
                return invalid("Rentang masa berlaku QR POS tidak valid.")
            }

            val signingSpki = decodeB64(signingSpkiText, 1024)
            val ecdhSpki = decodeB64(ecdhSpkiText, 1024)
            val signingKey = parseP256PublicKey(signingSpki)
            parseP256PublicKey(ecdhSpki)
            val calculatedFingerprint = sha256Hex(signingSpki)
            if (!signingFingerprint.matches(Regex("[0-9a-f]{64}")) ||
                !MessageDigest.isEqual(
                    calculatedFingerprint.toByteArray(StandardCharsets.US_ASCII),
                    signingFingerprint.toByteArray(StandardCharsets.US_ASCII),
                )
            ) return invalid("Fingerprint kunci tanda tangan perangkat tidak cocok.", QrValidationStatus.IDENTITY_MISMATCH, DomainErrorCode.BINDING_MISMATCH)

            if (catalogVersion.length > 128 || catalogVersion.any { it.isWhitespace() || it.isISOControl() } ||
                !catalogAssetSha256.matches(Regex("[0-9a-f]{64}"))
            ) return invalid("Metadata katalog pada QR POS tidak valid.")
            val baseFields = fields.take(16).map { it.key to it.value }
            val pairingInput = PAIRING_DOMAIN.toByteArray(StandardCharsets.UTF_8) +
                LengthPrefixedUtf8Codec.encodeOrderedFields(baseFields)
            val digest = MessageDigest.getInstance("SHA-256").digest(pairingInput)
            val pairingNumber = (
                ((digest[0].toLong() and 0xffL) shl 24) or
                    ((digest[1].toLong() and 0xffL) shl 16) or
                    ((digest[2].toLong() and 0xffL) shl 8) or
                    (digest[3].toLong() and 0xffL)
                ) % 100_000_000L
            if (pairingCode != pairingNumber.toString().padStart(8, '0')) {
                return invalid("Kode pencocokan perangkat tidak valid.", QrValidationStatus.IDENTITY_MISMATCH, DomainErrorCode.BINDING_MISMATCH)
            }

            val signatureBytes = decodeB64(signatureText, 128)
            val signedBytes = LengthPrefixedUtf8Codec.encodeOrderedFields(fields.take(17).map { it.key to it.value })
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(signingKey)
            verifier.update(signedBytes)
            if (!verifier.verify(signatureBytes)) {
                return invalid("Bukti kepemilikan kunci perangkat tidak valid.", QrValidationStatus.IDENTITY_MISMATCH, DomainErrorCode.BINDING_MISMATCH)
            }

            val canonicalProductId = PlatformProductIds.POS_PARFUM
            val safeSummary = QrSafeSummary(
                protocol = protocol,
                schemaVersion = schema,
                wireProductId = productId,
                canonicalProductId = canonicalProductId,
                tenantId = tenantId,
                deviceId = deviceId,
                requestId = requestId,
                requestType = requestType,
                currentSequence = sequence,
                issuedAtEpochMs = issuedAt,
                expiresAtEpochMs = expiresAt,
                pairingCode = pairingCode,
            )
            if (clock.nowEpochMs() >= expiresAt) {
                return QrParseOutcome.Invalid(
                    status = QrValidationStatus.EXPIRED,
                    errorCode = DomainErrorCode.REQUEST_EXPIRED,
                    message = "QR Request POS telah kedaluwarsa.",
                    safeSummary = safeSummary,
                )
            }
            QrParseOutcome.Valid(
                ParsedQrRequest(
                    protocol = protocol,
                    schemaVersion = schema,
                    requestId = requestId,
                    challengeId = challengeId,
                    issuedAtEpochMs = issuedAt,
                    expiresAtEpochMs = expiresAt,
                    wireProductId = productId,
                    canonicalProductId = canonicalProductId,
                    tenantId = tenantId,
                    deviceId = deviceId,
                    deviceFingerprint = deviceFingerprint,
                    requestType = requestType,
                    currentSequence = sequence,
                    deviceSigningPublicKeySpkiB64 = signingSpkiText,
                    deviceSigningKeyFingerprintSha256 = signingFingerprint,
                    requestEcdhPublicKeySpkiB64 = ecdhSpkiText,
                    pairingCode = pairingCode,
                    requestSignature = signatureBytes,
                    catalogVersion = catalogVersion,
                    catalogAssetSha256 = catalogAssetSha256,
                ),
            )
        } catch (_: Exception) {
            invalid("Payload QR POS rusak atau tidak sesuai kontrak.")
        }
    }

    private fun parseP256PublicKey(spki: ByteArray): ECPublicKey {
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spki)) as? ECPublicKey
            ?: throw IllegalArgumentException("Not an EC public key.")
        val expectedParams = AlgorithmParameters.getInstance("EC").run {
            init(ECGenParameterSpec("secp256r1"))
            getParameterSpec(ECParameterSpec::class.java)
        }
        require(
            key.params.curve == expectedParams.curve &&
                key.params.generator == expectedParams.generator &&
                key.params.order == expectedParams.order &&
                key.params.cofactor == expectedParams.cofactor
        ) { "Only secp256r1 P-256 keys are accepted." }
        return key
    }

    private fun decodeB64(value: String, maxBytes: Int): ByteArray =
        when (val result = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(value, maxBytes)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> result.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> throw IllegalArgumentException(result.reason)
        }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it.toInt() and 0xff)
        }

    private fun invalid(
        message: String,
        status: QrValidationStatus = QrValidationStatus.INVALID_REQUEST,
        code: DomainErrorCode = DomainErrorCode.VALIDATION_ERROR,
    ) = QrParseOutcome.Invalid(status = status, errorCode = code, message = message)

    companion object {
        const val PAIRING_DOMAIN = "POS-PARFUM-PAIRING-V2\n"
        const val SIGNED_FIELD_COUNT = 17
        val EXPECTED_FIELD_ORDER: List<String> = listOf(
            "schema_version", "request_id", "challenge_id", "issued_at", "expires_at",
            "product_id", "tenant_id", "device_id", "device_fingerprint", "request_type",
            "current_sequence", "device_signing_public_key_spki_b64",
            "device_signing_key_fingerprint_sha256", "request_ecdh_public_key_spki_b64",
            "catalog_version", "catalog_asset_sha256", "pairing_code", "request_signature_b64url",
        )
    }
}
