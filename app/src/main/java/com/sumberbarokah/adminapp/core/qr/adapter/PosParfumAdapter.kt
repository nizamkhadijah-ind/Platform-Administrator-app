package com.sumberbarokah.adminapp.core.qr.adapter

import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.PosCatalogKeyEnvelopeCodec
import com.sumberbarokah.adminapp.core.qr.PosCatalogKeyEnvelopeContext
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseDecodeOutcome
import com.sumberbarokah.adminapp.core.qr.PosQrResponsePayload
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.PosQrV2DecodeOutcome
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.security.CatalogKeyProvider
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.usecase.common.EntitlementBoundary
import com.sumberbarokah.adminapp.domain.usecase.common.RightDomain
import java.nio.charset.StandardCharsets

/**
 * Adapter resmi untuk produk `POS_PARFUM` (`pos-parfum-refill` <-> `POSQR-REQ|v1|` / `POSQR-RES|v1|`).
 *
 * Kontrak wire, canonical payload length-prefixed UTF-8 (16 field wajib + 3 field katalog opsional),
 * pemeliharaan persis `tenant_id` POS tanpa penggantian ke `centralBusinessId`, serta gerbang
 * fail-closed `PosTrustedKeyProvisioningGate` dipertahankan penuh dari M7-04B/C.
 */
class PosParfumAdapter(
    private val posTrustedKeyProvisioningGate: PosTrustedKeyProvisioningGate,
    private val catalogKeyProvider: CatalogKeyProvider? = null,
) : ProductAdapter {

    override val productId: String = PlatformProductIds.POS_PARFUM
    override val adapterKey: String = ADAPTER_KEY
    override val protocol: QrProtocol = QrProtocol.POS_LEGACY_V1
    override val supportedProtocols: Set<QrProtocol> =
        setOf(QrProtocol.POS_LEGACY_V1, QrProtocol.POS_V2, QrProtocol.POS_V3)
    override val integrationStatus: IntegrationStatus = IntegrationStatus.ENABLED

    override fun validateProductBinding(product: Product, tenant: Tenant): DomainResult<Unit> {
        if (product.productId != PlatformProductIds.POS_PARFUM) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Produk ${product.productId} tidak cocok dengan adapter POS_PARFUM.",
                "productId",
            )
        }
        if (product.adapterKey != ADAPTER_KEY) {
            return failure(
                DomainErrorCode.ADAPTER_UNAVAILABLE,
                "adapter_key produk (${product.adapterKey}) tidak cocok dengan '$ADAPTER_KEY'.",
                "adapterKey",
            )
        }
        if (tenant.productId != PlatformProductIds.POS_PARFUM) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Tenant tidak terikat pada produk POS_PARFUM.",
                "tenantId",
            )
        }
        val rightCheck = EntitlementBoundary.validateRightDomainUsage(
            customerModel = tenant.customerModel,
            targetDomain = RightDomain.SUBSCRIPTION,
        )
        if (rightCheck is DomainResult.Failure) return rightCheck
        if (tenant.customerModel != CustomerModel.STANDARD_SUBSCRIPTION) {
            return failure(
                DomainErrorCode.ADAPTER_UNAVAILABLE,
                "POS_PARFUM hanya mendukung model STANDARD_SUBSCRIPTION.",
                "customerModel",
            )
        }
        return DomainResult.Success(Unit)
    }

    override fun verifyTrustedKeyProvisioning(signingKey: SigningKey): DomainResult<Unit> =
        posTrustedKeyProvisioningGate.verifyTrustedForPos(signingKey)

    override fun computeRequestDigest(request: ParsedQrRequest): String {
        val requestFields = mutableListOf(
            "schema_version" to request.schemaVersion,
            "request_id" to request.requestId,
            "challenge_id" to request.challengeId,
            "issued_at" to request.issuedAtEpochMs.toString(),
            "expires_at" to request.expiresAtEpochMs.toString(),
            "product_id" to request.wireProductId,
            "tenant_id" to request.tenantId,
            "device_id" to request.deviceId,
            "device_fingerprint" to request.deviceFingerprint,
            "request_type" to request.requestType,
            "current_sequence" to request.currentSequence.toString(),
        )
        if (request.protocol == QrProtocol.POS_V2 || request.protocol == QrProtocol.POS_V3) {
            requestFields += listOf(
                "device_signing_public_key_spki_b64" to requireNotNull(request.deviceSigningPublicKeySpkiB64),
                "device_signing_key_fingerprint_sha256" to requireNotNull(request.deviceSigningKeyFingerprintSha256),
                "request_ecdh_public_key_spki_b64" to requireNotNull(request.requestEcdhPublicKeySpkiB64),
                "catalog_version" to requireNotNull(request.catalogVersion),
                "catalog_asset_sha256" to requireNotNull(request.catalogAssetSha256),
                "pairing_code" to requireNotNull(request.pairingCode),
            )
        }
        val canonicalReqBytes = LengthPrefixedUtf8Codec.encodeOrderedFields(requestFields)
        return PosQrSignatureVerifier.sha256Hex(canonicalReqBytes)
    }

    override fun computeChallengeDigest(challengeId: String): String =
        PosQrSignatureVerifier.sha256Hex(challengeId.toByteArray(StandardCharsets.UTF_8))

    override fun buildCanonicalResponsePayload(context: AdapterIssuanceContext): DomainResult<AdapterCanonicalPayload> {
        if (context.request.protocol !in supportedProtocols ||
            context.request.wireProductId != PosLegacyQrParser.POS_WIRE_PRODUCT_ID ||
            context.request.canonicalProductId != PlatformProductIds.POS_PARFUM
        ) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "Request tidak memenuhi kontrak wire POS_PARFUM (`pos-parfum-refill`).",
                "productId",
            )
        }
        // Kontrak wajib: selalu kirim tenant_id POS asli (tenant.tenantId), jangan centralBusinessId (tenant.id).
        if (context.tenant.tenantId != context.request.tenantId) {
            return failure(
                DomainErrorCode.BINDING_MISMATCH,
                "tenant_id POS pada request tidak cocok dengan tenant terdaftar.",
                "tenantId",
            )
        }

        val hasCentralCatalogEntitlement = context.normalizedEntitlements.any {
            it.trim().equals("CENTRAL_CATALOG", ignoreCase = true)
        }
        val envelopeParams = context.catalogEnvelopeParams
        val plaintextCatalogKeyPresent = !context.catalogMetadata?.catalogKeyB64.isNullOrBlank()

        // Produksi tidak pernah mengirim catalog_key_b64 plaintext, termasuk jalur v1.
        if (plaintextCatalogKeyPresent) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Kunci katalog plaintext dilarang pada seluruh respons POS produksi.",
                "catalogKeyB64",
            )
        }
        if (hasCentralCatalogEntitlement && envelopeParams == null) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Hak katalog pusat aktif tetapi envelope terenkripsi belum tersedia; aktivasi dibatalkan.",
                "catalogEnvelope",
            )
        }
        if (hasCentralCatalogEntitlement && envelopeParams != null) {
            return buildV2EncryptedEnvelopePayload(context, envelopeParams)
        }

        val normalizedCatalogVersion = context.catalogMetadata?.catalogVersion?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedCatalogSha = context.catalogMetadata?.catalogAssetSha256?.trim()?.takeIf { it.isNotEmpty() }
        // Plaintext catalog_key_b64 sudah ditolak di atas; selalu kirim null.
        val normalizedCatalogKey: String? = null

        val payload = try {
            PosQrResponsePayload(
                schemaVersion = PosQrResponseCodec.SCHEMA_VERSION,
                responseId = context.responseId,
                requestId = context.request.requestId,
                challengeId = context.request.challengeId,
                wireProductId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
                tenantId = context.tenant.tenantId,
                deviceId = context.device.deviceId,
                licenseId = context.licenseId,
                planCode = context.plan.planId,
                subscriptionStatus = context.subscription.status.name,
                entitlements = PosQrResponseCodec.normalizeEntitlements(context.normalizedEntitlements),
                issuedAtEpochMs = context.issuedAtEpochMs,
                validFromEpochMs = context.validFromEpochMs,
                validUntilEpochMs = context.validUntilEpochMs,
                sequenceNumber = context.sequenceNumber,
                keyId = context.keyId,
                catalogVersion = normalizedCatalogVersion,
                catalogAssetSha256 = normalizedCatalogSha,
                catalogKeyB64 = normalizedCatalogKey,
            )
        } catch (ex: IllegalArgumentException) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                ex.message ?: "Payload response POS tidak memenuhi aturan field kanonis.",
            )
        }

        val canonicalBytes = try {
            PosQrResponseCodec.encodeCanonicalPayload(payload)
        } catch (ex: IllegalArgumentException) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                ex.message ?: "Canonical payload POS gagal di-encode.",
            )
        }
        val payloadDigest = PosQrSignatureVerifier.sha256Hex(canonicalBytes)
        val snapshotJson = PosEntitlementSnapshotCodec.encode(
            responseId = context.responseId,
            planCode = payload.planCode,
            subscriptionStatus = payload.subscriptionStatus,
            entitlements = payload.entitlements,
            catalogVersion = payload.catalogVersion,
            catalogAssetSha256 = payload.catalogAssetSha256,
            catalogKeyB64 = payload.catalogKeyB64,
        )

        return DomainResult.Success(
            AdapterCanonicalPayload(
                canonicalPayloadBytes = canonicalBytes,
                payloadDigest = payloadDigest,
                entitlementSnapshotJson = snapshotJson,
                contractVersion = PosQrResponseCodec.SCHEMA_VERSION,
                schemaVersion = 1,
                posPayload = payload,
            ),
        )
    }

    override fun signCanonicalResponse(
        signingService: SigningService,
        keyId: String,
        keystoreAlias: String,
        canonicalPayloadBytes: ByteArray,
    ): DomainResult<SigningPayloadResult> =
        signingService.signPosCanonicalResponse(
            keyId = keyId,
            keystoreAlias = keystoreAlias,
            canonicalPayload = canonicalPayloadBytes,
        )

    override fun encodeAndVerifyWireResponse(
        canonicalPayloadBytes: ByteArray,
        signatureBase64Url: String,
        publicKeyPem: String?,
    ): DomainResult<AdapterSignedWireResponse> {
        if (isV2CanonicalPayload(canonicalPayloadBytes)) {
            val wireResponse = try {
                PosCatalogKeyEnvelopeCodec.encodeV2EnvelopeWire(
                    canonicalPayloadBytes = canonicalPayloadBytes,
                    signatureBase64Url = signatureBase64Url,
                )
            } catch (_: Throwable) {
                return failure(
                    DomainErrorCode.SIGNING_UNAVAILABLE,
                    "Signature ECDSA P-256 tidak memenuhi format DER Base64URL yang valid.",
                )
            }
            val decodedVerify = PosCatalogKeyEnvelopeCodec.decodeV2EnvelopeWire(wireResponse)
            if (decodedVerify !is PosQrV2DecodeOutcome.Valid) {
                return failure(
                    DomainErrorCode.SIGNING_UNAVAILABLE,
                    "Verifikasi struktur POSQR-RES v2 gagal setelah penandatanganan.",
                )
            }
            if (!publicKeyPem.isNullOrBlank()) {
                val publicKey = PosQrSignatureVerifier.decodeX509SpkiPublicKey(publicKeyPem)
                val signatureOk = publicKey != null && PosQrSignatureVerifier.verifyCanonicalPayload(
                    canonicalPayloadBytes = decodedVerify.decoded.canonicalPayloadBytes,
                    signatureDerBytes = decodedVerify.decoded.signatureDerBytes,
                    publicKey = publicKey,
                )
                if (!signatureOk) {
                    return failure(
                        DomainErrorCode.SIGNING_UNAVAILABLE,
                        "Verifikasi signature ECDSA P-256 terhadap public key X.509 SPKI aktif gagal.",
                    )
                }
            }
            return DomainResult.Success(
                AdapterSignedWireResponse(
                    wireResponse = wireResponse,
                    signatureBase64Url = signatureBase64Url,
                    responseDigest = PosQrSignatureVerifier.sha256Hex(wireResponse.toByteArray(StandardCharsets.UTF_8)),
                ),
            )
        }

        val wireResponse = try {
            PosQrResponseCodec.encodeWireFromBase64UrlSignature(
                canonicalPayloadBytes = canonicalPayloadBytes,
                signatureBase64Url = signatureBase64Url,
            )
        } catch (_: Throwable) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Signature ECDSA P-256 tidak memenuhi format DER Base64URL yang valid.",
            )
        }

        val decodedVerify = PosQrResponseCodec.decodeWire(wireResponse)
        if (decodedVerify !is PosQrResponseDecodeOutcome.Valid) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Verifikasi struktur POSQR-RES gagal setelah penandatanganan.",
            )
        }

        if (!publicKeyPem.isNullOrBlank()) {
            val signatureOk = PosQrSignatureVerifier.verifyDecodedResponse(decodedVerify.decoded, publicKeyPem)
            if (!signatureOk) {
                return failure(
                    DomainErrorCode.SIGNING_UNAVAILABLE,
                    "Verifikasi signature ECDSA P-256 terhadap public key X.509 SPKI aktif gagal.",
                )
            }
        }

        return DomainResult.Success(
            AdapterSignedWireResponse(
                wireResponse = wireResponse,
                signatureBase64Url = signatureBase64Url,
                responseDigest = PosQrSignatureVerifier.sha256Hex(wireResponse.toByteArray(StandardCharsets.UTF_8)),
            ),
        )
    }

    override fun reconstructWireResponseFromStoredLicense(
        request: ParsedQrRequest,
        licenseRecord: LicenseRecord,
        deviceId: String,
    ): DomainResult<AdapterReconstructedWireResponse> {
        val snapshot = PosEntitlementSnapshotCodec.decode(licenseRecord.entitlementSnapshotJson)
            ?: return failure(
                DomainErrorCode.STORAGE_FAILURE,
                "Snapshot entitlement lisensi tersimpan rusak.",
            )

        if (licenseRecord.contractVersion == PosCatalogKeyEnvelopeCodec.SCHEMA_VERSION_V2 ||
            licenseRecord.schemaVersion >= 2
        ) {
            val canonicalPayloadB64 = snapshot.canonicalPayloadB64
                ?: return failure(
                    DomainErrorCode.CONFLICT,
                    "Canonical payload POS v2 tidak tersimpan untuk retry idempotent.",
                )
            val canonicalBytes = try {
                java.util.Base64.getUrlDecoder().decode(canonicalPayloadB64)
            } catch (_: IllegalArgumentException) {
                return failure(
                    DomainErrorCode.CONFLICT,
                    "Canonical payload POS v2 tersimpan tidak valid.",
                )
            }
            val digest = PosQrSignatureVerifier.sha256Hex(canonicalBytes)
            if (digest != licenseRecord.payloadDigest) {
                return failure(
                    DomainErrorCode.CONFLICT,
                    "Digest payload POS v2 tersimpan tidak cocok untuk retry idempotent.",
                )
            }
            val wireResponse = try {
                PosCatalogKeyEnvelopeCodec.encodeV2EnvelopeWire(
                    canonicalPayloadBytes = canonicalBytes,
                    signatureBase64Url = licenseRecord.signature,
                )
            } catch (_: Throwable) {
                return failure(
                    DomainErrorCode.SIGNING_UNAVAILABLE,
                    "Envelope POS v2 tersimpan tidak dapat dibentuk ulang.",
                )
            }
            val decodedV2 = PosCatalogKeyEnvelopeCodec.decodeV2EnvelopeWire(wireResponse)
            if (decodedV2 !is PosQrV2DecodeOutcome.Valid) {
                return failure(
                    DomainErrorCode.CONFLICT,
                    "Envelope POS v2 tersimpan gagal diverifikasi saat retry.",
                )
            }
            return DomainResult.Success(
                AdapterReconstructedWireResponse(
                    wireResponse = wireResponse,
                    canonicalPayloadBytes = canonicalBytes,
                    signatureBase64Url = licenseRecord.signature,
                    payloadDigest = digest,
                    posPayload = decodedV2.decoded.basePayload,
                    catalogEnvelope = decodedV2.decoded.envelope,
                ),
            )
        }

        val payload = try {
            PosQrResponsePayload(
                schemaVersion = PosQrResponseCodec.SCHEMA_VERSION,
                responseId = snapshot.responseId,
                requestId = request.requestId,
                challengeId = request.challengeId,
                wireProductId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
                tenantId = licenseRecord.tenantId,
                deviceId = deviceId,
                licenseId = licenseRecord.licenseId,
                planCode = snapshot.planCode,
                subscriptionStatus = snapshot.subscriptionStatus,
                entitlements = snapshot.entitlements,
                issuedAtEpochMs = licenseRecord.issuedAt,
                validFromEpochMs = licenseRecord.validFrom,
                validUntilEpochMs = licenseRecord.validUntil,
                sequenceNumber = licenseRecord.licenseSequence,
                keyId = licenseRecord.keyId,
                catalogVersion = snapshot.catalogVersion,
                catalogAssetSha256 = snapshot.catalogAssetSha256,
                catalogKeyB64 = snapshot.catalogKeyB64,
            )
        } catch (ex: IllegalArgumentException) {
            return failure(
                DomainErrorCode.CONFLICT,
                ex.message ?: "Snapshot lisensi tersimpan tidak konsisten dengan request POS.",
            )
        }

        val canonicalBytes = PosQrResponseCodec.encodeCanonicalPayload(payload)
        val digest = PosQrSignatureVerifier.sha256Hex(canonicalBytes)
        if (digest != licenseRecord.payloadDigest) {
            return failure(
                DomainErrorCode.CONFLICT,
                "Digest payload tersimpan tidak cocok untuk retry idempotent request ${request.requestId}.",
            )
        }

        val wireResponse = try {
            PosQrResponseCodec.encodeWireFromBase64UrlSignature(
                canonicalPayloadBytes = canonicalBytes,
                signatureBase64Url = licenseRecord.signature,
            )
        } catch (_: Throwable) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Signature tersimpan pada record lisensi tidak valid.",
            )
        }

        return DomainResult.Success(
            AdapterReconstructedWireResponse(
                wireResponse = wireResponse,
                canonicalPayloadBytes = canonicalBytes,
                signatureBase64Url = licenseRecord.signature,
                payloadDigest = digest,
                posPayload = payload,
            ),
        )
    }

    private fun buildV2EncryptedEnvelopePayload(
        context: AdapterIssuanceContext,
        envelopeParams: com.sumberbarokah.adminapp.core.qr.PosCatalogEnvelopeIssuanceParams,
    ): DomainResult<AdapterCanonicalPayload> {
        if (!context.catalogMetadata?.catalogKeyB64.isNullOrBlank()) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Plaintext catalog_key_b64 dilarang pada jalur envelope terenkripsi P2-A/v2.",
                "catalogKeyB64",
            )
        }
        val keyProvider = catalogKeyProvider
            ?: return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Penyedia kunci katalog tertanam P2-A tidak tersedia.",
                "catalogKey",
            )
        val metaVersion = context.catalogMetadata?.catalogVersion?.trim()?.takeIf { it.isNotEmpty() }
        if (metaVersion != null && metaVersion != envelopeParams.catalogVersion.trim()) {
            return failure(
                DomainErrorCode.CONFLICT,
                "catalog_version pada metadata tidak cocok dengan parameter envelope.",
                "catalogVersion",
            )
        }
        val metaAssetSha = context.catalogMetadata?.catalogAssetSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (metaAssetSha != null && metaAssetSha != envelopeParams.catalogAssetSha256.trim().lowercase()) {
            return failure(
                DomainErrorCode.CONFLICT,
                "catalog_asset_sha256 pada metadata tidak cocok dengan parameter envelope.",
                "catalogAssetSha256",
            )
        }

        val envContext = PosCatalogKeyEnvelopeContext(
            envelopeVersion = PosCatalogKeyEnvelopeCodec.ENVELOPE_VERSION,
            wireProductId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = context.tenant.tenantId,
            deviceId = context.device.deviceId,
            requestId = context.request.requestId,
            challengeId = context.request.challengeId,
            deviceSigningKeyFingerprintSha256 = envelopeParams.deviceSigningKeyFingerprintSha256,
            catalogVersion = envelopeParams.catalogVersion,
            catalogAssetSha256 = envelopeParams.catalogAssetSha256,
        )

        val envelope = when (
            val sealed = PosCatalogKeyEnvelopeCodec.sealEnvelope(
                catalogKeyProvider = keyProvider,
                context = envContext,
                recipientEcdhPublicKeySpkiB64Url = envelopeParams.recipientEcdhPublicKeySpkiB64Url,
                expectedCatalogKeyFingerprintSha256 = envelopeParams.expectedCatalogKeyFingerprintSha256,
                nowEpochMs = context.issuedAtEpochMs,
                requestExpiresAtEpochMs = context.request.expiresAtEpochMs,
            )
        ) {
            is DomainResult.Success -> sealed.value
            is DomainResult.Failure -> return sealed
        }

        val payload = try {
            PosQrResponsePayload(
                schemaVersion = PosCatalogKeyEnvelopeCodec.SCHEMA_VERSION_V2,
                responseId = context.responseId,
                requestId = context.request.requestId,
                challengeId = context.request.challengeId,
                wireProductId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
                tenantId = context.tenant.tenantId,
                deviceId = context.device.deviceId,
                licenseId = context.licenseId,
                planCode = context.plan.planId,
                subscriptionStatus = context.subscription.status.name,
                entitlements = PosQrResponseCodec.normalizeEntitlements(context.normalizedEntitlements),
                issuedAtEpochMs = context.issuedAtEpochMs,
                validFromEpochMs = context.validFromEpochMs,
                validUntilEpochMs = context.validUntilEpochMs,
                sequenceNumber = context.sequenceNumber,
                keyId = context.keyId,
                catalogVersion = envelope.catalogVersion,
                catalogAssetSha256 = envelope.catalogAssetSha256,
                catalogKeyB64 = null,
            )
        } catch (ex: IllegalArgumentException) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                ex.message ?: "Payload response POS v2 tidak valid.",
            )
        }

        val canonicalBytes = try {
            PosCatalogKeyEnvelopeCodec.encodeV2EnvelopeCanonicalPayload(payload, envelope)
        } catch (ex: IllegalArgumentException) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                ex.message ?: "Canonical payload POS v2 gagal di-encode.",
            )
        }
        val payloadDigest = PosQrSignatureVerifier.sha256Hex(canonicalBytes)
        val snapshotJson = PosEntitlementSnapshotCodec.encode(
            responseId = context.responseId,
            planCode = payload.planCode,
            subscriptionStatus = payload.subscriptionStatus,
            entitlements = payload.entitlements,
            catalogVersion = envelope.catalogVersion,
            catalogAssetSha256 = envelope.catalogAssetSha256,
            catalogKeyB64 = null,
            envelopeVersion = envelope.envelopeVersion,
            keyFingerprintSha256 = envelope.keyFingerprintSha256,
            canonicalPayloadB64 = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(canonicalBytes),
        )

        return DomainResult.Success(
            AdapterCanonicalPayload(
                canonicalPayloadBytes = canonicalBytes,
                payloadDigest = payloadDigest,
                entitlementSnapshotJson = snapshotJson,
                contractVersion = PosCatalogKeyEnvelopeCodec.SCHEMA_VERSION_V2,
                schemaVersion = 2,
                posPayload = payload,
                catalogEnvelope = envelope,
            ),
        )
    }

    private fun isV2CanonicalPayload(canonicalPayloadBytes: ByteArray): Boolean {
        val prefix = V2_CANONICAL_PREFIX_BYTES
        if (canonicalPayloadBytes.size < prefix.size) return false
        for (i in prefix.indices) {
            if (canonicalPayloadBytes[i] != prefix[i]) return false
        }
        return true
    }

    private fun failure(
        code: DomainErrorCode,
        message: String,
        field: String? = null,
    ): DomainResult.Failure = DomainResult.Failure(DomainError(code = code, message = message, field = field))

    companion object {
        const val ADAPTER_KEY = "pos_parfum"
        private val V2_CANONICAL_PREFIX_BYTES = "14:schema_version=2:v2\n".toByteArray(StandardCharsets.UTF_8)
    }
}

internal data class DecodedPosEntitlementSnapshot(
    val responseId: String,
    val planCode: String,
    val subscriptionStatus: String,
    val entitlements: List<String>,
    val catalogVersion: String?,
    val catalogAssetSha256: String?,
    val catalogKeyB64: String?,
    val envelopeVersion: String? = null,
    val keyFingerprintSha256: String? = null,
    val canonicalPayloadB64: String? = null,
)

internal object PosEntitlementSnapshotCodec {

    fun encode(
        responseId: String,
        planCode: String,
        subscriptionStatus: String,
        entitlements: List<String>,
        catalogVersion: String?,
        catalogAssetSha256: String?,
        catalogKeyB64: String?,
        envelopeVersion: String? = null,
        keyFingerprintSha256: String? = null,
        canonicalPayloadB64: String? = null,
    ): String {
        val sb = StringBuilder()
        sb.append('{')
        appendPair(sb, "responseId", responseId, first = true)
        appendPair(sb, "planCode", planCode, first = false)
        appendPair(sb, "subscriptionStatus", subscriptionStatus, first = false)
        sb.append(",\"entitlements\":[")
        entitlements.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(',')
            appendJsonString(sb, item)
        }
        sb.append(']')
        if (catalogVersion != null) appendPair(sb, "catalogVersion", catalogVersion, first = false)
        if (catalogAssetSha256 != null) appendPair(sb, "catalogAssetSha256", catalogAssetSha256, first = false)
        if (catalogKeyB64 != null) appendPair(sb, "catalogKeyB64", catalogKeyB64, first = false)
        if (envelopeVersion != null) appendPair(sb, "envelopeVersion", envelopeVersion, first = false)
        if (keyFingerprintSha256 != null) appendPair(sb, "keyFingerprintSha256", keyFingerprintSha256, first = false)
        if (canonicalPayloadB64 != null) appendPair(sb, "canonicalPayloadB64", canonicalPayloadB64, first = false)
        sb.append('}')
        return sb.toString()
    }

    fun decode(json: String): DecodedPosEntitlementSnapshot? {
        return try {
            val parser = SimpleJsonParser(json)
            val obj = parser.parseObject() ?: return null
            val responseId = obj["responseId"] as? String ?: return null
            val planCode = obj["planCode"] as? String ?: return null
            val subscriptionStatus = obj["subscriptionStatus"] as? String ?: return null
            @Suppress("UNCHECKED_CAST")
            val entitlements = obj["entitlements"] as? List<String> ?: return null
            DecodedPosEntitlementSnapshot(
                responseId = responseId,
                planCode = planCode,
                subscriptionStatus = subscriptionStatus,
                entitlements = entitlements,
                catalogVersion = obj["catalogVersion"] as? String,
                catalogAssetSha256 = obj["catalogAssetSha256"] as? String,
                catalogKeyB64 = obj["catalogKeyB64"] as? String,
                envelopeVersion = obj["envelopeVersion"] as? String,
                keyFingerprintSha256 = obj["keyFingerprintSha256"] as? String,
                canonicalPayloadB64 = obj["canonicalPayloadB64"] as? String,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun appendPair(sb: StringBuilder, key: String, value: String, first: Boolean) {
        if (!first) sb.append(',')
        appendJsonString(sb, key)
        sb.append(':')
        appendJsonString(sb, value)
    }

    fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private class SimpleJsonParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any>? {
            skipWhitespace()
            if (peek() != '{') return null
            pos++
            val map = linkedMapOf<String, Any>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                skipWhitespace()
                return if (pos == src.length) map else null
            }
            while (pos < src.length) {
                skipWhitespace()
                val key = parseString() ?: return null
                skipWhitespace()
                if (peek() != ':') return null
                pos++
                skipWhitespace()
                val value: Any = when (peek()) {
                    '"' -> parseString() ?: return null
                    '[' -> parseStringArray() ?: return null
                    else -> return null
                }
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        skipWhitespace()
                        return if (pos == src.length) map else null
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseStringArray(): List<String>? {
            if (peek() != '[') return null
            pos++
            val list = mutableListOf<String>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                skipWhitespace()
                val item = parseString() ?: return null
                list += item
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseString(): String? {
            if (peek() != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) return null
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) return null
                                val code = src.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                                pos += 4
                                sb.append(code.toChar())
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char? = if (pos < src.length) src[pos] else null
    }
}
