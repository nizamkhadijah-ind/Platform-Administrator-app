package com.sumberbarokah.adminapp.domain.usecase.qr

import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.QrParseOutcome
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.QrSafeSummary
import com.sumberbarokah.adminapp.core.qr.QrValidationStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds

/**
 * Model pratinjau aman hasil pemindaian QR Request (M7-04A).
 *
 * Hanya berisi ringkasan identitas yang aman untuk ditampilkan di UI. Tidak pernah mengekspos
 * `challenge_id`, `device_fingerprint`, payload byte mentah, ataupun aksi penerbitan/signing.
 */
data class QrScanPreview(
    val status: QrValidationStatus,
    val statusMessage: String,
    val errorCode: DomainErrorCode? = null,
    val protocol: QrProtocol? = null,
    val schemaVersion: String? = null,
    val productDisplay: String? = null,
    val canonicalProductId: String? = null,
    val tenantId: String? = null,
    val deviceId: String? = null,
    val requestId: String? = null,
    val requestType: String? = null,
    val currentSequence: Long? = null,
    val issuedAtEpochMs: Long? = null,
    val expiresAtEpochMs: Long? = null,
    val pairingCode: String? = null,
    val deviceSigningKeyFingerprintSha256: String? = null,
    val requestEcdhPublicKeySpkiB64: String? = null,
    val catalogVersion: String? = null,
    val catalogAssetSha256: String? = null,
    val adapterBoundaryNote: String,
)

/**
 * Use case murni untuk mem-parse dan memvalidasi QR Request multi-produk menjadi pratinjau aman.
 * Tahap M7-04A TIDAK melakukan mutasi tenant, binding device, aktivasi adapter, maupun signing.
 */
class ParseQrRequestUseCase(
    private val multiProductQrParser: MultiProductQrParser,
) {
    operator fun invoke(rawQrString: String): QrScanPreview {
        return when (val outcome = multiProductQrParser.parse(rawQrString)) {
            is QrParseOutcome.Valid -> {
                val req = outcome.request
                val summary = req.toSafeSummary()
                QrScanPreview(
                    status = QrValidationStatus.VALID,
                    statusMessage = buildValidStatusMessage(req.canonicalProductId),
                    errorCode = null,
                    protocol = req.protocol,
                    schemaVersion = req.schemaVersion,
                    productDisplay = formatProductDisplay(summary),
                    canonicalProductId = req.canonicalProductId,
                    tenantId = req.tenantId,
                    deviceId = req.deviceId,
                    requestId = req.requestId,
                    requestType = req.requestType,
                    currentSequence = req.currentSequence,
                    issuedAtEpochMs = req.issuedAtEpochMs,
                    expiresAtEpochMs = req.expiresAtEpochMs,
                    pairingCode = req.pairingCode,
                    deviceSigningKeyFingerprintSha256 = req.deviceSigningKeyFingerprintSha256,
                    requestEcdhPublicKeySpkiB64 = req.requestEcdhPublicKeySpkiB64,
                    catalogVersion = req.catalogVersion,
                    catalogAssetSha256 = req.catalogAssetSha256,
                    adapterBoundaryNote = buildAdapterBoundaryNote(req.canonicalProductId),
                )
            }
            is QrParseOutcome.Invalid -> {
                val summary = outcome.safeSummary
                QrScanPreview(
                    status = outcome.status,
                    statusMessage = outcome.message,
                    errorCode = outcome.errorCode,
                    protocol = summary?.protocol,
                    schemaVersion = summary?.schemaVersion,
                    productDisplay = summary?.let(::formatProductDisplay),
                    canonicalProductId = summary?.canonicalProductId,
                    tenantId = summary?.tenantId,
                    deviceId = summary?.deviceId,
                    requestId = summary?.requestId,
                    requestType = summary?.requestType,
                    currentSequence = summary?.currentSequence,
                    issuedAtEpochMs = summary?.issuedAtEpochMs,
                    expiresAtEpochMs = summary?.expiresAtEpochMs,
                    pairingCode = summary?.pairingCode,
                    deviceSigningKeyFingerprintSha256 = null,
                    requestEcdhPublicKeySpkiB64 = null,
                    catalogVersion = null,
                    catalogAssetSha256 = null,
                    adapterBoundaryNote = buildAdapterBoundaryNote(summary?.canonicalProductId),
                )
            }
        }
    }

    private fun buildValidStatusMessage(canonicalProductId: String): String = when (canonicalProductId) {
        PlatformProductIds.POS_PARFUM ->
            "QR Request POS valid. Memeriksa kesiapan produk, trusted key, dan binding."
        PlatformProductIds.LAUNDRY_MANAGEMENT ->
            "QR Request Laundry terbaca (adapter DISABLED_PENDING_CONTRACT)."
        else ->
            "QR Request valid."
    }

    private fun formatProductDisplay(summary: QrSafeSummary): String =
        if (summary.wireProductId == summary.canonicalProductId) {
            summary.canonicalProductId
        } else {
            "${summary.canonicalProductId} (${summary.wireProductId})"
        }

    private fun buildAdapterBoundaryNote(canonicalProductId: String?): String = when (canonicalProductId) {
        PlatformProductIds.LAUNDRY_MANAGEMENT ->
            "Adapter LAUNDRY_MANAGEMENT tetap DISABLED_PENDING_CONTRACT dan signing tetap nonaktif. Belum ada mutasi tenant, device, atau QR Response."
        PlatformProductIds.POS_PARFUM ->
            "Protokol POS_PARFUM terdeteksi. Request v2/v3 harus lolos verifikasi tanda tangan perangkat, kesiapan produk, trusted key, dan kode pencocokan sebelum binding atau penerbitan respons."
        else ->
            "Validasi offline dijalankan secara bertahap dan fail-closed tanpa mengaktifkan adapter atau signing sebelum seluruh prasyarat lolos."
    }
}
