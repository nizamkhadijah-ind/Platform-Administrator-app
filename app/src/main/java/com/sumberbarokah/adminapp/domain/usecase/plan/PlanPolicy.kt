package com.sumberbarokah.adminapp.domain.usecase.plan

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PlanType

/**
 * Validasi domain murni untuk CRUD paket dan entitlement (T08).
 * Tidak menanam kebijakan demo/grace/durasi milik POS ke produk lain.
 */
object PlanPolicy {

    const val MAX_NAME_LENGTH = 120
    const val MAX_ENTITLEMENT_KEY_LENGTH = 64
    const val MAX_ENTITLEMENT_VALUE_LENGTH = 256
    const val ENTITLEMENT_KEY_MAX_DEVICES = "max_devices"

    private val PLAN_ID_REGEX = Regex("^[A-Z][A-Z0-9_-]{2,63}$")
    private val CURRENCY_REGEX = Regex("^[A-Z]{3}$")
    private val ENTITLEMENT_KEY_REGEX = Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]{1,63}$")

    fun normalizeAndValidatePlanId(raw: String): DomainResult<String> {
        val normalized = raw.trim().uppercase()
        if (!PLAN_ID_REGEX.matches(normalized)) {
            return validationFailure(
                "plan_id harus huruf kapital, angka, underscore, atau strip (3-64 karakter, diawali huruf).",
                "planId",
            )
        }
        return DomainResult.Success(normalized)
    }

    fun normalizeAndValidateName(raw: String): DomainResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return validationFailure("Nama paket wajib diisi.", "name")
        }
        if (trimmed.length > MAX_NAME_LENGTH) {
            return validationFailure("Nama paket maksimal $MAX_NAME_LENGTH karakter.", "name")
        }
        return DomainResult.Success(trimmed)
    }

    fun normalizeAndValidateCurrency(raw: String): DomainResult<String> {
        val normalized = raw.trim().uppercase()
        if (!CURRENCY_REGEX.matches(normalized)) {
            return validationFailure("Mata uang harus kode ISO 3 huruf (misalnya IDR).", "currency")
        }
        return DomainResult.Success(normalized)
    }

    fun validatePricingAndLimits(
        priceAmount: Long,
        durationDays: Int?,
        planType: PlanType,
        graceDays: Int,
        maxDevices: Int?,
    ): DomainResult<Unit> {
        if (priceAmount < 0L) {
            return validationFailure("Harga paket tidak boleh negatif.", "priceAmount")
        }
        if (planType == PlanType.DEMO && priceAmount != 0L) {
            return validationFailure("Paket DEMO tidak boleh memiliki harga berbayar (demo bukan pembayaran).", "priceAmount")
        }
        if (graceDays < 0) {
            return validationFailure("Grace days tidak boleh negatif.", "graceDays")
        }
        if (maxDevices != null && maxDevices <= 0) {
            return validationFailure("Batas max_devices harus lebih besar dari 0 bila dibatasi.", "maxDevices")
        }
        when (planType) {
            PlanType.SUBSCRIPTION, PlanType.DEMO -> {
                if (durationDays == null || durationDays <= 0) {
                    return validationFailure(
                        "Durasi hari wajib diisi dan lebih dari 0 untuk paket ${planType.name}.",
                        "durationDays",
                    )
                }
            }
            PlanType.LIFETIME, PlanType.CUSTOM -> {
                if (durationDays != null && durationDays <= 0) {
                    return validationFailure(
                        "duration_days harus lebih besar dari 0 bila diisi.",
                        "durationDays",
                    )
                }
            }
        }
        return DomainResult.Success(Unit)
    }

    fun normalizeAndValidateEntitlement(
        rawKey: String,
        rawValue: String,
    ): DomainResult<Pair<String, String>> {
        val key = rawKey.trim()
        val value = rawValue.trim()
        if (key.isEmpty() || !ENTITLEMENT_KEY_REGEX.matches(key) || key.length > MAX_ENTITLEMENT_KEY_LENGTH) {
            return validationFailure(
                "Key entitlement harus 2-64 karakter (huruf, angka, titik, garis bawah, atau strip).",
                "entitlementKey",
            )
        }
        if (value.isEmpty() || value.length > MAX_ENTITLEMENT_VALUE_LENGTH) {
            return validationFailure(
                "Nilai entitlement wajib diisi (maksimal $MAX_ENTITLEMENT_VALUE_LENGTH karakter).",
                "entitlementValue",
            )
        }
        if (key.equals(ENTITLEMENT_KEY_MAX_DEVICES, ignoreCase = true)) {
            val parsed = value.toIntOrNull()
            if (parsed == null || parsed <= 0) {
                return validationFailure(
                    "Entitlement max_devices harus berupa bilangan bulat positif (> 0).",
                    "entitlementValue",
                )
            }
        }
        return DomainResult.Success(key to value)
    }

    fun requireReason(raw: String, actionLabel: String): DomainResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return validationFailure("Alasan $actionLabel wajib diisi untuk catatan audit.", "reason")
        }
        return DomainResult.Success(trimmed)
    }

    private fun validationFailure(message: String, field: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))
}
