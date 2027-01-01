package com.sumberbarokah.adminapp.domain.usecase.product

import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningContract
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditMetadataValidator
import com.sumberbarokah.adminapp.domain.usecase.common.ProductValidator

data class PosActivationPrerequisites(
    val contractVerified: Boolean,
    val adapterRegisteredAndEnabled: Boolean,
    val activeSigningKeyAvailable: Boolean,
    val trustedKeyVerifiedForPos: Boolean,
    val blockerDetail: String? = null,
) {
    val allSatisfied: Boolean
        get() = contractVerified &&
            adapterRegisteredAndEnabled &&
            activeSigningKeyAvailable &&
            trustedKeyVerifiedForPos
}

data class PosReleaseContractStatus(
    val verified: Boolean,
    val contractVersion: String? = null,
    val blockerReason: String? = null,
)

fun interface PosReleaseContractVerifier {
    fun verify(product: Product): PosReleaseContractStatus

    fun verify(
        product: Product,
        activeSigningKey: com.sumberbarokah.adminapp.domain.model.SigningKey?,
    ): PosReleaseContractStatus = verify(product)
}

/**
 * Verifier default fail-closed: menahan aktivasi POS_PARFUM selama fixture/kode RELEASE
 * dari repository pasangan `nizamkhadijah-ind/Pos-parfum-refil` belum tersedia dan
 * belum terverifikasi interoperabilitasnya di repository/CI ini.
 */
class UnverifiedPosReleaseContractVerifier(
    private val blockerReason: String = DEFAULT_UNVERIFIED_REASON,
) : PosReleaseContractVerifier {
    override fun verify(product: Product): PosReleaseContractStatus =
        PosReleaseContractStatus(
            verified = false,
            contractVersion = null,
            blockerReason = blockerReason,
        )

    companion object {
        const val DEFAULT_UNVERIFIED_REASON =
            "Interoperabilitas kontrak QR RELEASE pada repository pasangan Pos-parfum-refil " +
                "(CreateQrLicenseRequestUseCase, PosQrDeviceKeyStore, catalogMetadataProvider, " +
                "dan pinning ${PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID}) belum diverifikasi."
    }
}

fun interface PosActivationPrerequisiteEvaluator {
    suspend fun evaluate(product: Product): PosActivationPrerequisites
}

/**
 * Aturan domain tambahan Product Registry (T05 / perbaikan gate POS):
 * - Memisahkan status produk (`ProductStatus`) dari kesiapan integrasi (`IntegrationStatus`).
 * - Mengunci `LAUNDRY_MANAGEMENT` tetap `DISABLED_PENDING_CONTRACT`.
 * - Mengizinkan `ENABLED` pada `POS_PARFUM` hanya bila seluruh prasyarat verifikasi terpenuhi
 *   (kontrak terverifikasi, adapter aktif, signing key aktif tersedia, trusted public key POS cocok).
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

    fun validateProductDraft(
        product: Product,
        posPrerequisites: PosActivationPrerequisites? = null,
    ): DomainResult<Product> {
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

        val integrationCheck = validateIntegrationStatusWithPrerequisites(
            productId = normalized.productId,
            requestedStatus = normalized.integrationStatus,
            posPrerequisites = posPrerequisites,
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
    ): DomainResult<Unit> = validateIntegrationStatusWithPrerequisites(
        productId = productId,
        requestedStatus = requestedStatus,
        posPrerequisites = null,
    )

    fun validateIntegrationStatusWithPrerequisites(
        productId: String,
        requestedStatus: IntegrationStatus,
        posPrerequisites: PosActivationPrerequisites?,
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
            val prereq = posPrerequisites
                ?: return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                        message = "Adapter POS_PARFUM belum dapat diaktifkan sebelum kontrak aktual, signing key aktif, dan trusted public key POS diverifikasi.",
                        field = "integrationStatus",
                    ),
                )
            if (!prereq.adapterRegisteredAndEnabled) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                        message = "Adapter pos_parfum belum terdaftar atau belum aktif pada runtime Admin App.",
                        field = "integrationStatus",
                    ),
                )
            }
            if (!prereq.activeSigningKeyAvailable) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                        message = prereq.blockerDetail
                            ?: "Signing key aktif Administrator belum tersedia di Android Keystore perangkat ini.",
                        field = "integrationStatus",
                    ),
                )
            }
            if (!prereq.trustedKeyVerifiedForPos) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                        message = prereq.blockerDetail
                            ?: "Trusted public key POS belum cocok dengan signing key aktif Administrator. Periksa pinning ${PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID} / rebuild POS.",
                        field = "integrationStatus",
                    ),
                )
            }
            if (!prereq.contractVerified) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                        message = prereq.blockerDetail
                            ?: "Kontrak QR POS belum terverifikasi terhadap jalur build RELEASE Pos-parfum-refil.",
                        field = "integrationStatus",
                    ),
                )
            }
            return DomainResult.Success(Unit)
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
