package com.sumberbarokah.adminapp.domain.usecase.tenant

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus

/**
 * Validasi domain murni untuk Tenant Registry (T06).
 */
object TenantRegistryPolicy {

    const val MAX_DISPLAY_NAME_LENGTH = 160
    const val MAX_OWNER_NAME_LENGTH = 120
    const val MAX_PHONE_LENGTH = 40
    const val MAX_EMAIL_LENGTH = 160
    const val MAX_REFERENCE_LENGTH = 120
    const val MAX_NOTES_LENGTH = 1_000
    const val MAX_REQUEST_ID_LENGTH = 128

    private val UUID_REGEX = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$",
    )
    private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun normalizeAndValidateTenantUuid(rawTenantId: String): DomainResult<String> {
        val trimmed = rawTenantId.trim()
        if (!UUID_REGEX.matches(trimmed)) {
            return validationFailure(
                "tenant_id harus berupa UUID valid yang diterbitkan aplikasi produk.",
                "tenantId",
            )
        }
        return DomainResult.Success(trimmed.lowercase())
    }

    fun normalizeOptionalText(raw: String?): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() }

    fun validateValidatedRequestId(raw: String): DomainResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_REQUEST_ID_LENGTH) {
            return validationFailure(
                "validatedRequestId wajib diisi dari alur QR Request tervalidasi.",
                "validatedRequestId",
            )
        }
        return DomainResult.Success(trimmed)
    }

    fun validateMetadataFields(
        displayName: String,
        ownerName: String?,
        contactPhone: String?,
        email: String?,
        businessReference: String?,
        notes: String?,
    ): DomainResult<ValidatedTenantMetadata> {
        val normalizedDisplay = displayName.trim()
        if (normalizedDisplay.isEmpty()) {
            return validationFailure("Nama usaha/tenant wajib diisi.", "displayName")
        }
        if (normalizedDisplay.length > MAX_DISPLAY_NAME_LENGTH) {
            return validationFailure("Nama usaha/tenant maksimal $MAX_DISPLAY_NAME_LENGTH karakter.", "displayName")
        }

        val normalizedOwner = normalizeOptionalText(ownerName)
        if (normalizedOwner != null && normalizedOwner.length > MAX_OWNER_NAME_LENGTH) {
            return validationFailure("Nama pemilik maksimal $MAX_OWNER_NAME_LENGTH karakter.", "ownerName")
        }

        val normalizedPhone = normalizeOptionalText(contactPhone)
        if (normalizedPhone != null && normalizedPhone.length > MAX_PHONE_LENGTH) {
            return validationFailure("Nomor kontak maksimal $MAX_PHONE_LENGTH karakter.", "contactPhone")
        }

        val normalizedEmail = normalizeOptionalText(email)
        if (normalizedEmail != null &&
            (normalizedEmail.length > MAX_EMAIL_LENGTH || !EMAIL_REGEX.matches(normalizedEmail))
        ) {
            return validationFailure("Format email tenant tidak valid.", "email")
        }

        val normalizedReference = normalizeOptionalText(businessReference)
        if (normalizedReference != null && normalizedReference.length > MAX_REFERENCE_LENGTH) {
            return validationFailure("Referensi usaha maksimal $MAX_REFERENCE_LENGTH karakter.", "businessReference")
        }

        val normalizedNotes = normalizeOptionalText(notes)
        if (normalizedNotes != null && normalizedNotes.length > MAX_NOTES_LENGTH) {
            return validationFailure("Catatan maksimal $MAX_NOTES_LENGTH karakter.", "notes")
        }

        return DomainResult.Success(
            ValidatedTenantMetadata(
                displayName = normalizedDisplay,
                ownerName = normalizedOwner,
                contactPhone = normalizedPhone,
                email = normalizedEmail,
                businessReference = normalizedReference,
                notes = normalizedNotes,
            ),
        )
    }

    fun validateProductEligibleForQrRegistration(product: Product?): DomainResult<Product> {
        if (product == null) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.NOT_FOUND,
                    message = "Produk tidak ditemukan dalam Product Registry.",
                    field = "productId",
                ),
            )
        }
        if (product.status != ProductStatus.ACTIVE) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.PRODUCT_DISABLED,
                    message = "Produk ${product.productId} sedang nonaktif dan tidak dapat menerima registrasi tenant melalui QR.",
                    field = "productId",
                ),
            )
        }
        if (product.integrationStatus != IntegrationStatus.ENABLED) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Adapter integrasi produk ${product.productId} belum siap (${product.integrationStatus.name}).",
                    field = "integrationStatus",
                ),
            )
        }
        return DomainResult.Success(product)
    }

    private fun validationFailure(message: String, field: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))
}

data class ValidatedTenantMetadata(
    val displayName: String,
    val ownerName: String?,
    val contactPhone: String?,
    val email: String?,
    val businessReference: String?,
    val notes: String?,
)
