package com.sumberbarokah.adminapp.domain.usecase.device

import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.usecase.common.EntitlementBoundary
import com.sumberbarokah.adminapp.domain.usecase.common.RightDomain

/**
 * Validasi domain murni dan evaluasi kuota perangkat fail-closed untuk T07.
 * Tidak pernah mengarang nilai `max_devices` atau entitlement yang belum tersedia.
 */
object DeviceRegistryPolicy {

    const val MAX_DEVICE_ID_LENGTH = 128
    const val MAX_LABEL_LENGTH = 120
    const val MAX_VERSION_LENGTH = 64
    const val MAX_REQUEST_ID_LENGTH = 128
    const val ENTITLEMENT_KEY_MAX_DEVICES = "max_devices"

    private val FORBIDDEN_HARDWARE_ID_PREFIXES = listOf("imei:", "serial:", "meid:")
    private val ACTIVE_SUBSCRIPTION_STATUSES = setOf(
        SubscriptionStatus.ACTIVE,
        SubscriptionStatus.TRIAL,
        SubscriptionStatus.GRACE,
    )

    fun normalizeAndValidateDeviceId(raw: String): DomainResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return validationError("device_id wajib diisi dari QR Request produk tervalidasi.", "deviceId")
        }
        if (trimmed.length > MAX_DEVICE_ID_LENGTH) {
            return validationError("device_id maksimal $MAX_DEVICE_ID_LENGTH karakter.", "deviceId")
        }
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return validationError("device_id tidak boleh memuat spasi atau karakter kontrol.", "deviceId")
        }
        val lower = trimmed.lowercase()
        if (FORBIDDEN_HARDWARE_ID_PREFIXES.any { lower.startsWith(it) }) {
            return validationError("device_id tidak boleh menggunakan IMEI, MEID, atau serial hardware.", "deviceId")
        }
        return DomainResult.Success(trimmed)
    }

    fun normalizeOptionalField(raw: String?, maxLength: Int, fieldName: String): DomainResult<String?> {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return DomainResult.Success(null)
        if (trimmed.length > maxLength) {
            return validationError("$fieldName maksimal $maxLength karakter.", fieldName)
        }
        return DomainResult.Success(trimmed)
    }

    fun validateValidatedRequestId(raw: String): DomainResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_REQUEST_ID_LENGTH) {
            return validationError("validatedRequestId wajib diisi dari alur QR Request tervalidasi.", "validatedRequestId")
        }
        return DomainResult.Success(trimmed)
    }

    fun requireReason(raw: String, actionLabel: String): DomainResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return validationError("Alasan $actionLabel wajib diisi untuk histori dan audit.", "reason")
        }
        return DomainResult.Success(trimmed)
    }

    fun requireReauthentication(
        proof: ReauthenticationProof?,
        nowEpochMs: Long,
        actionLabel: String,
    ): DomainResult<ReauthenticationProof> {
        if (proof == null || !proof.isValidAt(nowEpochMs)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Autentikasi ulang administrator diperlukan sebelum $actionLabel.",
                    field = "reauthentication",
                ),
            )
        }
        return DomainResult.Success(proof)
    }

    fun validateActiveBindingContext(
        product: Product?,
        tenant: Tenant?,
        expectedProductId: String,
        expectedTenantId: String,
    ): DomainResult<Pair<Product, Tenant>> {
        if (product == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Produk $expectedProductId tidak ditemukan.", "productId"),
            )
        }
        if (product.status != ProductStatus.ACTIVE) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.PRODUCT_DISABLED,
                    message = "Produk ${product.productId} sedang nonaktif.",
                    field = "productId",
                ),
            )
        }
        if (tenant == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Tenant $expectedTenantId tidak ditemukan.", "tenantId"),
            )
        }
        if (tenant.productId != product.productId || tenant.productId != expectedProductId) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.BINDING_MISMATCH,
                    message = "Tenant tidak terikat pada produk ${product.productId}.",
                    field = "productId",
                ),
            )
        }
        if (tenant.tenantId != expectedTenantId) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.BINDING_MISMATCH,
                    message = "Identitas tenant tidak cocok dengan binding perangkat.",
                    field = "tenantId",
                ),
            )
        }
        if (tenant.status != TenantStatus.ACTIVE) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "Tenant sedang berstatus ${tenant.status.name}; operasi perangkat ditolak.",
                    field = "tenantStatus",
                ),
            )
        }
        return DomainResult.Success(product to tenant)
    }

    /**
     * Mengevaluasi kelayakan entitlement dan kuota `max_devices` secara fail-closed dari data aktual DB.
     */
    fun evaluateDeviceQuota(
        tenant: Tenant,
        subscriptions: List<Subscription>,
        plansById: Map<String, Plan>,
        entitlementsByPlanId: Map<String, List<PlanEntitlement>>,
        currentActiveDevices: Int,
        projectedActiveCount: Int,
        nowEpochMs: Long,
    ): DeviceQuotaDecision {
        // Model selain STANDARD_SUBSCRIPTION tidak boleh memakai subscription SaaS;
        // batas max_devices untuk kredit mitra parfum belum didefinisikan pada kontrak saat ini -> fail-closed.
        if (tenant.customerModel != CustomerModel.STANDARD_SUBSCRIPTION) {
            val message = when (tenant.customerModel) {
                CustomerModel.PERFUME_PARTNER_CREDIT ->
                    "Batas max_devices untuk model PERFUME_PARTNER_CREDIT belum tersedia pada kontrak saat ini (fail-closed)."
                CustomerModel.NOT_APPLICABLE ->
                    "Model pelanggan belum berlaku sehingga kuota perangkat tidak dapat divalidasi (fail-closed)."
                CustomerModel.STANDARD_SUBSCRIPTION -> ""
            }
            return DeviceQuotaDecision.Unavailable(
                error = DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = message,
                    field = "customerModel",
                ),
                currentActiveCount = currentActiveDevices,
            )
        }

        // Pastikan domain hak subscription valid untuk model ini.
        val rightCheck = EntitlementBoundary.validateRightDomainUsage(
            customerModel = tenant.customerModel,
            targetDomain = RightDomain.SUBSCRIPTION,
        )
        if (rightCheck is DomainResult.Failure) {
            return DeviceQuotaDecision.Unavailable(
                error = rightCheck.error,
                currentActiveCount = currentActiveDevices,
            )
        }

        val activeSub = subscriptions
            .filter { sub ->
                sub.productId == tenant.productId &&
                    sub.tenantId == tenant.tenantId &&
                    sub.status in ACTIVE_SUBSCRIPTION_STATUSES &&
                    isSubscriptionEntitledAt(sub, nowEpochMs)
            }
            .maxByOrNull { effectiveExpiry(it) }
            ?: return DeviceQuotaDecision.Unavailable(
                error = DomainError(
                    code = DomainErrorCode.SUBSCRIPTION_INACTIVE,
                    message = "Tenant tidak memiliki langganan aktif yang berlaku untuk memvalidasi otorisasi perangkat.",
                    field = "subscription",
                ),
                currentActiveCount = currentActiveDevices,
            )

        val plan = plansById[activeSub.planIdRef]
            ?: return DeviceQuotaDecision.Unavailable(
                error = DomainError(
                    code = DomainErrorCode.NOT_FOUND,
                    message = "Paket pada langganan aktif tidak ditemukan sehingga max_devices tidak dapat divalidasi.",
                    field = "planIdRef",
                ),
                currentActiveCount = currentActiveDevices,
            )

        if (plan.productId != tenant.productId) {
            return DeviceQuotaDecision.Unavailable(
                error = DomainError(
                    code = DomainErrorCode.BINDING_MISMATCH,
                    message = "Paket langganan aktif tidak cocok dengan produk tenant.",
                    field = "productId",
                ),
                currentActiveCount = currentActiveDevices,
            )
        }

        val maxDevices = resolveMaxDevices(plan, entitlementsByPlanId[plan.id].orEmpty())
            ?: return DeviceQuotaDecision.Unavailable(
                error = DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Batas max_devices belum dikonfigurasi pada paket '${plan.planId}' maupun entitlement (fail-closed).",
                    field = "maxDevices",
                ),
                currentActiveCount = currentActiveDevices,
            )

        if (projectedActiveCount > maxDevices) {
            return DeviceQuotaDecision.Exceeded(
                maxDevices = maxDevices,
                currentActiveCount = currentActiveDevices,
                projectedActiveCount = projectedActiveCount,
                error = DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "Jumlah perangkat aktif akan menjadi $projectedActiveCount dan melebihi batas max_devices ($maxDevices).",
                    field = "maxDevices",
                ),
            )
        }

        return DeviceQuotaDecision.Allowed(
            maxDevices = maxDevices,
            currentActiveCount = currentActiveDevices,
            projectedActiveCount = projectedActiveCount,
        )
    }

    private fun resolveMaxDevices(plan: Plan, entitlements: List<PlanEntitlement>): Int? {
        plan.maxDevices?.let { if (it > 0) return it else return null }
        val entitlementVal = entitlements
            .firstOrNull { it.entitlementKey.equals(ENTITLEMENT_KEY_MAX_DEVICES, ignoreCase = true) }
            ?.entitlementValue
            ?.trim()
            ?.toIntOrNull()
        return entitlementVal?.takeIf { it > 0 }
    }

    private fun isSubscriptionEntitledAt(subscription: Subscription, nowEpochMs: Long): Boolean = when (subscription.status) {
        SubscriptionStatus.GRACE -> (subscription.graceUntil ?: subscription.validUntil) >= nowEpochMs
        SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIAL -> subscription.validUntil >= nowEpochMs
        else -> false
    }

    private fun effectiveExpiry(subscription: Subscription): Long =
        if (subscription.status == SubscriptionStatus.GRACE) {
            subscription.graceUntil ?: subscription.validUntil
        } else {
            subscription.validUntil
        }

    private fun validationError(message: String, field: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))
}

sealed interface DeviceQuotaDecision {
    val currentActiveCount: Int

    data class Allowed(
        val maxDevices: Int,
        override val currentActiveCount: Int,
        val projectedActiveCount: Int,
    ) : DeviceQuotaDecision

    data class Exceeded(
        val maxDevices: Int,
        override val currentActiveCount: Int,
        val projectedActiveCount: Int,
        val error: DomainError,
    ) : DeviceQuotaDecision

    data class Unavailable(
        val error: DomainError,
        override val currentActiveCount: Int,
    ) : DeviceQuotaDecision
}
