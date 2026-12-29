package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/** Shared cryptographically valid POS v2 request fixture for Admin unit and UI tests. */
internal object PosV2QrTestFactory {
    private val signingPairsByDevice = mutableMapOf<String, KeyPair>()
    private val ecdhPairsByRequest = mutableMapOf<String, KeyPair>()

    fun create(
        requestId: String,
        challengeId: String,
        issuedAtEpochMs: Long,
        expiresAtEpochMs: Long,
        tenantId: String,
        deviceId: String,
        deviceFingerprint: String,
        requestType: String,
        currentSequence: Long,
        catalogVersion: String = "test-catalog-v2",
        catalogAssetSha256: String = "a".repeat(64),
    ): String {
        fun newP256Pair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }
        val signingPair = signingPairsByDevice.getOrPut(deviceId, ::newP256Pair)
        val ecdhPair = ecdhPairsByRequest.getOrPut(requestId, ::newP256Pair)
        fun b64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val signingFingerprint = MessageDigest.getInstance("SHA-256")
            .digest(signingPair.public.encoded)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val baseFields = listOf(
            "schema_version" to "v2",
            "request_id" to requestId,
            "challenge_id" to challengeId,
            "issued_at" to issuedAtEpochMs.toString(),
            "expires_at" to expiresAtEpochMs.toString(),
            "product_id" to PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            "tenant_id" to tenantId,
            "device_id" to deviceId,
            "device_fingerprint" to deviceFingerprint,
            "request_type" to requestType,
            "current_sequence" to currentSequence.toString(),
            "device_signing_public_key_spki_b64" to b64(signingPair.public.encoded),
            "device_signing_key_fingerprint_sha256" to signingFingerprint,
            "request_ecdh_public_key_spki_b64" to b64(ecdhPair.public.encoded),
            "catalog_version" to catalogVersion,
            "catalog_asset_sha256" to catalogAssetSha256,
        )
        val pairingDigest = MessageDigest.getInstance("SHA-256").digest(
            "POS-PARFUM-PAIRING-V2\n".toByteArray(Charsets.UTF_8) +
                LengthPrefixedUtf8Codec.encodeOrderedFields(baseFields),
        )
        val pairingNumber = (
            ((pairingDigest[0].toLong() and 0xffL) shl 24) or
                ((pairingDigest[1].toLong() and 0xffL) shl 16) or
                ((pairingDigest[2].toLong() and 0xffL) shl 8) or
                (pairingDigest[3].toLong() and 0xffL)
            ) % 100_000_000L
        val signedFields = baseFields + ("pairing_code" to pairingNumber.toString().padStart(8, '0'))
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(signingPair.private)
        signer.update(LengthPrefixedUtf8Codec.encodeOrderedFields(signedFields))
        val wireFields = signedFields + ("request_signature_b64url" to b64(signer.sign()))
        return "POSQR-REQ|v2|" + b64(LengthPrefixedUtf8Codec.encodeOrderedFields(wireFields))
    }
}
