package com.sumberbarokah.adminapp.domain.usecase.product

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditMetadataValidator
import com.sumberbarokah.adminapp.domain.usecase.common.ProductValidator

/**
 * Aturan domain tambahan Product Registry (T05):
 * - Memisahkan status produk (`ProductStatus`) dari kesiapan integrasi (`IntegrationStatus`).
 * - Mengunci `LAUNDRY_MANAGEMENT` tetap `DISABLED_PENDING_CONTRACT`.
 * - Melarang `ENABLED` pada `POS_PARFUM` maupun adapter lain di T05 sebelum kontrak &
 *   format kriptografi diverifikasi.
 */
object ProductRegistryPolicy {

    const val MAX_NAME_LENGTH = 120
    const val MAX_PACKAGE_LENGTH = 160
    const val MAX_CONTRACT_VERSION_LENGTH = 64
    const val MAX_ADAPTER_KEY_LENGTH = 64
    private val ADAPTER_KEY_REGEX = Regex("^[a-z][a-z0-9_]{2,63}$")
    private val PACKAGE_ID_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    val CORE_SEEDED_PRODUCT_IDS: Set<String> = setOf(
        PlatformProductIds.POS_PARFUM,
        PlatformProductIds.LAUNDRY_MANAGEMENT,
    )

    fun normalizeOptionalText(raw: String?): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() }

    fun validateProductDraft(product: Product): DomainResult<Product> {
        val normalized = product.copy(
            productId = product.productId.trim().uppercase(),
            name = product.name.trim(),
            applicationId = normalizeOptionalText(product.applicationId),
            androidNamespace = normalizeOptionalText(product.androidNamespace),
            currentContractVersion = product.currentContractVersion.trim(),
            adapterKey = product.adapterKey.trim().lowercase(),
            metadataJson = product.metadataJson.trim().ifEmpty { "{}" },
        )

        val baseValidation = ProductValidator.validateForCreate(normalized)
        if (baseValidation is DomainResult.Failure) return baseValidation

        if (normalized.name.length > MAX_NAME_LENGTH) {
            return validationFailure("Nama produk maksimal $MAX_NAME_LENGTH karakter.", "name")
        }
        if (normalized.currentContractVersion.length > MAX_CONTRACT_VERSION_LENGTH) {
            return validationFailure(
                "Versi kontrak maksimal $MAX_CONTRACT_VERSION_LENGTH karakter.",
                "currentContractVersion",
            )
        }
        if (normalized.adapterKey.length > MAX_ADAPTER_KEY_LENGTH || !ADAPTER_KEY_REGEX.matches(normalized.adapterKey)) {
            return validationFailure(
                "Adapter key harus huruf kecil, angka, atau underscore (3-64 karakter, diawali huruf).",
                "adapterKey",
            )
        }
        normalized.applicationId?.let { appId ->
            if (appId.length > MAX_PACKAGE_LENGTH || !PACKAGE_ID_REGEX.matches(appId)) {
                return validationFailure("applicationId tidak valid (format contoh: com.vendor.app).", "applicationId")
            }
        }
        normalized.androidNamespace?.let { ns ->
            if (ns.length > MAX_PACKAGE_LENGTH || !PACKAGE_ID_REGEX.matches(ns)) {
                return validationFailure("androidNamespace tidak valid (format contoh: com.vendor.module).", "androidNamespace")
            }
        }

        val integrationCheck = validateIntegrationStatus(
            productId = normalized.productId,
            requestedStatus = normalized.integrationStatus,
        )
        if (integrationCheck is DomainResult.Failure) return integrationCheck

        val metadataCheck = AuditMetadataValidator.validateMetadataJson(normalized.metadataJson)
        if (metadataCheck is DomainResult.Failure) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "metadata_json harus berupa objek JSON valid tanpa field sensitif.",
                    field = "metadataJson",
                ),
            )
        }

        return DomainResult.Success(
            normalized.copy(metadataJson = (metadataCheck as DomainResult.Success).value),
        )
    }

    fun validateIntegrationStatus(
        productId: String,
        requestedStatus: IntegrationStatus,
    ): DomainResult<Unit> {
        if (productId == PlatformProductIds.LAUNDRY_MANAGEMENT &&
            requestedStatus != IntegrationStatus.DISABLED_PENDING_CONTRACT
        ) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Adapter LAUNDRY_MANAGEMENT wajib tetap DISABLED_PENDING_CONTRACT hingga kontrak QR Laundry diverifikasi.",
                    field = "integrationStatus",
                ),
            )
        }
        if (productId == PlatformProductIds.POS_PARFUM &&
            requestedStatus == IntegrationStatus.ENABLED
        ) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Adapter POS_PARFUM belum dapat diaktifkan sebelum kontrak aktual dan format kriptografi diverifikasi.",
                    field = "integrationStatus",
                ),
            )
        }
        if (requestedStatus == IntegrationStatus.ENABLED) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Adapter produk belum dapat diaktifkan pada tahap ini karena verifikasi kontrak & signing belum selesai.",
                    field = "integrationStatus",
                ),
            )
        }
        return DomainResult.Success(Unit)
    }

    private fun validationFailure(message: String, field: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))
}
