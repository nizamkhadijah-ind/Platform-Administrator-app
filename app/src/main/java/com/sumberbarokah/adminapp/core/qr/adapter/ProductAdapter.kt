package com.sumberbarokah.adminapp.core.qr.adapter

import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.PosCatalogEnvelopeIssuanceParams
import com.sumberbarokah.adminapp.core.qr.PosCatalogKeyEnvelope
import com.sumberbarokah.adminapp.core.qr.PosCatalogMetadata
import com.sumberbarokah.adminapp.core.qr.PosQrResponsePayload
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.Tenant

/**
 * Konteks terverifikasi di dalam transaksi sebelum adapter membentuk payload kanonis lisensi.
 */
data class AdapterIssuanceContext(
    val request: ParsedQrRequest,
    val responseId: String,
    val licenseId: String,
    val product: Product,
    val tenant: Tenant,
    val device: Device,
    val subscription: Subscription,
    val plan: Plan,
    val normalizedEntitlements: List<String>,
    val issuedAtEpochMs: Long,
    val validFromEpochMs: Long,
    val validUntilEpochMs: Long,
    val sequenceNumber: Long,
    val keyId: String,
    val catalogMetadata: PosCatalogMetadata? = null,
    val catalogEnvelopeParams: PosCatalogEnvelopeIssuanceParams? = null,
)

data class AdapterCanonicalPayload(
    val canonicalPayloadBytes: ByteArray,
    val payloadDigest: String,
    val entitlementSnapshotJson: String,
    val contractVersion: String,
    val schemaVersion: Int,
    val posPayload: PosQrResponsePayload? = null,
    val catalogEnvelope: PosCatalogKeyEnvelope? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AdapterCanonicalPayload) return false
        return canonicalPayloadBytes.contentEquals(other.canonicalPayloadBytes) &&
            payloadDigest == other.payloadDigest &&
            entitlementSnapshotJson == other.entitlementSnapshotJson &&
            contractVersion == other.contractVersion &&
            schemaVersion == other.schemaVersion &&
            posPayload == other.posPayload &&
            catalogEnvelope == other.catalogEnvelope
    }

    override fun hashCode(): Int {
        var result = canonicalPayloadBytes.contentHashCode()
        result = 31 * result + payloadDigest.hashCode()
        result = 31 * result + entitlementSnapshotJson.hashCode()
        result = 31 * result + contractVersion.hashCode()
        result = 31 * result + schemaVersion
        result = 31 * result + (posPayload?.hashCode() ?: 0)
        result = 31 * result + (catalogEnvelope?.hashCode() ?: 0)
        return result
    }
}

data class AdapterSignedWireResponse(
    val wireResponse: String,
    val signatureBase64Url: String,
    val responseDigest: String,
)

data class AdapterReconstructedWireResponse(
    val wireResponse: String,
    val canonicalPayloadBytes: ByteArray,
    val signatureBase64Url: String,
    val payloadDigest: String,
    val posPayload: PosQrResponsePayload? = null,
    val catalogEnvelope: PosCatalogKeyEnvelope? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AdapterReconstructedWireResponse) return false
        return wireResponse == other.wireResponse &&
            canonicalPayloadBytes.contentEquals(other.canonicalPayloadBytes) &&
            signatureBase64Url == other.signatureBase64Url &&
            payloadDigest == other.payloadDigest &&
            posPayload == other.posPayload &&
            catalogEnvelope == other.catalogEnvelope
    }

    override fun hashCode(): Int {
        var result = wireResponse.hashCode()
        result = 31 * result + canonicalPayloadBytes.contentHashCode()
        result = 31 * result + signatureBase64Url.hashCode()
        result = 31 * result + payloadDigest.hashCode()
        result = 31 * result + (posPayload?.hashCode() ?: 0)
        result = 31 * result + (catalogEnvelope?.hashCode() ?: 0)
        return result
    }
}

/**
 * Kontrak batas adapter per produk pada Admin App (T11).
 *
 * Setiap produk terikat pada protokol wire, aturan tenant model, canonical payload, dan mekanisme
 * verifikasi key kepercayaannya sendiri tanpa mencampur kebijakan POS dengan produk lain.
 */
interface ProductAdapter {
    val productId: String
    val adapterKey: String
    val protocol: QrProtocol
    val supportedProtocols: Set<QrProtocol> get() = setOf(protocol)
    val integrationStatus: IntegrationStatus

    fun isEnabled(): Boolean = integrationStatus == IntegrationStatus.ENABLED

    fun validateProductBinding(product: Product, tenant: Tenant): DomainResult<Unit>

    fun verifyTrustedKeyProvisioning(signingKey: SigningKey): DomainResult<Unit>

    fun computeRequestDigest(request: ParsedQrRequest): String

    fun computeChallengeDigest(challengeId: String): String

    fun buildCanonicalResponsePayload(context: AdapterIssuanceContext): DomainResult<AdapterCanonicalPayload>

    fun signCanonicalResponse(
        signingService: SigningService,
        keyId: String,
        keystoreAlias: String,
        canonicalPayloadBytes: ByteArray,
    ): DomainResult<SigningPayloadResult>

    fun encodeAndVerifyWireResponse(
        canonicalPayloadBytes: ByteArray,
        signatureBase64Url: String,
        publicKeyPem: String?,
    ): DomainResult<AdapterSignedWireResponse>

    fun reconstructWireResponseFromStoredLicense(
        request: ParsedQrRequest,
        licenseRecord: LicenseRecord,
        deviceId: String,
    ): DomainResult<AdapterReconstructedWireResponse>
}

class ProductAdapterRegistry(
    adapters: List<ProductAdapter>,
) {
    private val byProductId: Map<String, ProductAdapter> = adapters.associateBy { it.productId }

    constructor(
        posParfumAdapter: PosParfumAdapter,
        laundryAdapter: LaundryAdapter,
    ) : this(listOf(posParfumAdapter, laundryAdapter))

    fun resolveByProductId(productId: String): ProductAdapter? = byProductId[productId]

    fun allAdapters(): List<ProductAdapter> = byProductId.values.toList()

    fun resolveForRequest(request: ParsedQrRequest): DomainResult<ProductAdapter> {
        val adapter = byProductId[request.canonicalProductId]
            ?: return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Adapter untuk produk ${request.canonicalProductId} tidak terdaftar.",
                    field = "productId",
                ),
            )
        if (request.protocol !in adapter.supportedProtocols) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.BINDING_MISMATCH,
                    message = "Protokol QR ${request.protocol.name} tidak cocok dengan adapter produk ${adapter.productId}.",
                    field = "protocol",
                ),
            )
        }
        if (!adapter.isEnabled()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Adapter produk ${adapter.productId} berstatus ${adapter.integrationStatus.name}; penerbitan QR tetap diblokir.",
                    field = "productId",
                ),
            )
        }
        return DomainResult.Success(adapter)
    }
}
