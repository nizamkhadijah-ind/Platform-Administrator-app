package com.sumberbarokah.adminapp.domain.usecase.common

import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.Tenant

private val PRODUCT_ID_REGEX = Regex("^[A-Z][A-Z0-9_]{2,63}$")
private val FORBIDDEN_HARDWARE_ID_PREFIXES = listOf("imei:", "serial:", "meid:")

private fun validationFailure(message: String, field: String? = null): DomainResult.Failure =
    DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))

/**
 * Validasi terpusat untuk Product sesuai docs/03-DATABASE-SCHEMA.md & docs/06-AI-CODING-RULES.md.
 */
object ProductValidator {

    fun validateForCreate(product: Product): DomainResult<Unit> {
        if (product.id.isBlank()) {
            return validationFailure("ID internal produk wajib diisi.", "id")
        }
        if (!PRODUCT_ID_REGEX.matches(product.productId)) {
            return validationFailure(
                "product_id harus huruf kapital, angka, atau underscore (3-64 karakter, diawali huruf).",
                "productId",
            )
        }
        if (product.name.isBlank()) {
            return validationFailure("Nama produk wajib diisi.", "name")
        }
        if (product.currentContractVersion.isBlank()) {
            return validationFailure("Versi kontrak produk wajib diisi.", "currentContractVersion")
        }
        if (product.adapterKey.isBlank()) {
            return validationFailure("Adapter key produk wajib diisi.", "adapterKey")
        }
        if (product.productId == PlatformProductIds.LAUNDRY_MANAGEMENT &&
            product.integrationStatus == IntegrationStatus.ENABLED
        ) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Adapter LAUNDRY_MANAGEMENT tetap DISABLED_PENDING_CONTRACT hingga kontrak diverifikasi.",
                    field = "integrationStatus",
                ),
            )
        }
        return DomainResult.Success(Unit)
    }

    fun validateProductIdChange(
        currentProductId: String,
        requestedProductId: String,
        hasRelatedHistory: Boolean,
    ): DomainResult<Unit> {
        if (hasRelatedHistory && currentProductId != requestedProductId) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "product_id tidak boleh diubah setelah memiliki histori tenant atau issuance.",
                    field = "productId",
                ),
            )
        }
        if (!PRODUCT_ID_REGEX.matches(requestedProductId)) {
            return validationFailure(
                "product_id baru tidak memenuhi format stabil yang diwajibkan.",
                "productId",
            )
        }
        return DomainResult.Success(Unit)
    }

    fun validateUsableForQrIssuance(product: Product): DomainResult<Unit> {
        if (product.status != ProductStatus.ACTIVE) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.PRODUCT_DISABLED,
                    message = "Produk ${product.productId} sedang nonaktif.",
                    field = "status",
                ),
            )
        }
        if (product.integrationStatus != IntegrationStatus.ENABLED) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Adapter produk ${product.productId} belum aktif (${product.integrationStatus}).",
                    field = "integrationStatus",
                ),
            )
        }
        return DomainResult.Success(Unit)
    }
}

/**
 * Validasi terpusat untuk Tenant dan kompatibilitas customerModel terhadap produk.
 */
object TenantValidator {

    fun validateForCreate(
        tenant: Tenant,
        product: Product?,
    ): DomainResult<Unit> {
        if (tenant.id.isBlank()) {
            return validationFailure("ID internal tenant wajib diisi.", "id")
        }
        if (tenant.tenantId.isBlank()) {
            return validationFailure("tenant_id wajib diisi.", "tenantId")
        }
        if (tenant.displayName.isBlank()) {
            return validationFailure("Nama tampilan tenant wajib diisi.", "displayName")
        }
        if (product == null) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.NOT_FOUND,
                    message = "Produk ${tenant.productId} tidak ditemukan.",
                    field = "productId",
                ),
            )
        }
        if (product.productId != tenant.productId) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.BINDING_MISMATCH,
                    message = "product_id tenant tidak cocok dengan produk yang dirujuk.",
                    field = "productId",
                ),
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
        if (!EntitlementBoundary.isCustomerModelAllowed(product.productId, tenant.customerModel)) {
            return validationFailure(
                "Model pelanggan ${tenant.customerModel} tidak valid untuk produk ${product.productId}.",
                "customerModel",
            )
        }
        return DomainResult.Success(Unit)
    }

    fun validateCustomerModelChange(
        productId: String,
        currentModel: CustomerModel,
        newModel: CustomerModel,
        hasLifecycleHistory: Boolean,
    ): DomainResult<Unit> {
        if (hasLifecycleHistory && currentModel != newModel) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "Model pelanggan tidak boleh diubah setelah memiliki histori subscription, kredit, atau issuance.",
                    field = "customerModel",
                ),
            )
        }
        if (!EntitlementBoundary.isCustomerModelAllowed(productId, newModel)) {
            return validationFailure(
                "Model pelanggan $newModel tidak valid untuk produk $productId.",
                "customerModel",
            )
        }
        return DomainResult.Success(Unit)
    }
}

/**
 * Validasi terpusat untuk Device dan binding product/tenant.
 */
object DeviceValidator {

    fun validateForCreate(
        device: Device,
        product: Product?,
        tenant: Tenant?,
    ): DomainResult<Unit> {
        if (device.id.isBlank()) {
            return validationFailure("ID internal perangkat wajib diisi.", "id")
        }
        if (device.deviceId.isBlank() || device.deviceId.any { it.isWhitespace() || it.isISOControl() }) {
            return validationFailure("device_id wajib berupa identitas instalasi valid tanpa spasi/karakter kontrol.", "deviceId")
        }
        val normalizedId = device.deviceId.lowercase()
        if (FORBIDDEN_HARDWARE_ID_PREFIXES.any { normalizedId.startsWith(it) }) {
            return validationFailure("device_id tidak boleh menggunakan IMEI atau nomor serial hardware.", "deviceId")
        }
        if (product == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Produk ${device.productId} tidak ditemukan.", "productId"),
            )
        }
        if (tenant == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Tenant ${device.tenantId} tidak ditemukan.", "tenantId"),
            )
        }
        if (tenant.productId != product.productId) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BINDING_MISMATCH,
                    "product_id tenant tidak cocok dengan produk yang diminta.",
                    "productId",
                ),
            )
        }
        if (device.productId != product.productId || device.productId != tenant.productId) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BINDING_MISMATCH,
                    "product_id perangkat tidak cocok dengan tenant/produk.",
                    "productId",
                ),
            )
        }
        if (device.tenantId != tenant.tenantId) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BINDING_MISMATCH,
                    "tenant_id perangkat tidak cocok dengan tenant yang dirujuk.",
                    "tenantId",
                ),
            )
        }
        return DomainResult.Success(Unit)
    }

    fun validateEligibleForAuthorization(device: Device): DomainResult<Unit> = when (device.status) {
        DeviceStatus.REVOKED -> DomainResult.Failure(
            DomainError(
                code = DomainErrorCode.DEVICE_NOT_AUTHORIZED,
                message = "Perangkat yang telah dicabut (REVOKED) tidak boleh diotorisasi ulang otomatis.",
                field = "status",
            ),
        )
        DeviceStatus.SUSPENDED -> DomainResult.Failure(
            DomainError(
                code = DomainErrorCode.DEVICE_NOT_AUTHORIZED,
                message = "Perangkat sedang ditangguhkan (SUSPENDED) dan tidak boleh diotorisasi otomatis.",
                field = "status",
            ),
        )
        DeviceStatus.REJECTED -> DomainResult.Failure(
            DomainError(
                code = DomainErrorCode.DEVICE_NOT_AUTHORIZED,
                message = "Perangkat berstatus REJECTED dan tidak boleh diotorisasi.",
                field = "status",
            ),
        )
        DeviceStatus.PENDING, DeviceStatus.ACTIVE -> DomainResult.Success(Unit)
    }
}

/**
 * Validasi relasi lintas entitas untuk plan, subscription, payment, allocation, dan license.
 */
object RelationValidator {

    fun validatePlanForProduct(plan: Plan, product: Product?): DomainResult<Unit> {
        if (product == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Produk ${plan.productId} tidak ditemukan.", "productId"),
            )
        }
        if (plan.id.isBlank() || plan.planId.isBlank() || plan.name.isBlank()) {
            return validationFailure("id, plan_id, dan nama paket wajib diisi.")
        }
        if (plan.productId != product.productId) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "product_id paket tidak cocok dengan produk.", "productId"),
            )
        }
        if (plan.priceAmount < 0L) {
            return validationFailure("Harga paket tidak boleh negatif.", "priceAmount")
        }
        if (plan.currency.isBlank()) {
            return validationFailure("Mata uang paket wajib diisi.", "currency")
        }
        if (plan.graceDays < 0) {
            return validationFailure("Grace days tidak boleh negatif.", "graceDays")
        }
        if (plan.durationDays != null && plan.durationDays <= 0) {
            return validationFailure("duration_days harus lebih besar dari 0 bila diisi.", "durationDays")
        }
        if (plan.maxDevices != null && plan.maxDevices <= 0) {
            return validationFailure("max_devices harus lebih besar dari 0 bila dibatasi.", "maxDevices")
        }
        return DomainResult.Success(Unit)
    }

    fun validateSubscriptionBinding(
        subscription: Subscription,
        product: Product?,
        tenant: Tenant?,
        plan: Plan?,
    ): DomainResult<Unit> {
        if (product == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Produk ${subscription.productId} tidak ditemukan.", "productId"),
            )
        }
        if (tenant == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Tenant ${subscription.tenantId} tidak ditemukan.", "tenantId"),
            )
        }
        if (plan == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Paket ${subscription.planIdRef} tidak ditemukan.", "planIdRef"),
            )
        }
        if (subscription.productId != product.productId ||
            tenant.productId != product.productId ||
            plan.productId != product.productId
        ) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BINDING_MISMATCH,
                    "product_id subscription, tenant, dan paket harus identik.",
                    "productId",
                ),
            )
        }
        if (subscription.tenantId != tenant.tenantId) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "tenant_id subscription tidak cocok.", "tenantId"),
            )
        }
        if (subscription.planIdRef != plan.id) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "plan_id_ref subscription tidak cocok.", "planIdRef"),
            )
        }
        val rightCheck = EntitlementBoundary.validateRightDomainUsage(
            customerModel = tenant.customerModel,
            targetDomain = RightDomain.SUBSCRIPTION,
        )
        if (rightCheck is DomainResult.Failure) return rightCheck

        if (subscription.validUntil < subscription.startedAt) {
            return validationFailure("valid_until tidak boleh lebih awal dari started_at.", "validUntil")
        }
        if (subscription.graceUntil != null && subscription.graceUntil < subscription.validUntil) {
            return validationFailure("grace_until tidak boleh lebih awal dari valid_until.", "graceUntil")
        }
        return DomainResult.Success(Unit)
    }

    fun validatePaymentForRecord(
        payment: Payment,
        product: Product?,
        tenant: Tenant?,
    ): DomainResult<Unit> {
        if (product == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Produk ${payment.productId} tidak ditemukan.", "productId"),
            )
        }
        if (tenant == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Tenant ${payment.tenantId} tidak ditemukan.", "tenantId"),
            )
        }
        if (payment.productId != product.productId || tenant.productId != product.productId) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "product_id pembayaran dan tenant tidak cocok.", "productId"),
            )
        }
        if (payment.tenantId != tenant.tenantId) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "tenant_id pembayaran tidak cocok.", "tenantId"),
            )
        }
        if (payment.amount <= 0L) {
            return validationFailure("Nominal pembayaran harus lebih besar dari 0.", "amount")
        }
        if (payment.currency.isBlank()) {
            return validationFailure("Mata uang pembayaran wajib diisi.", "currency")
        }
        return DomainResult.Success(Unit)
    }

    fun validatePaymentAllocation(
        allocation: PaymentAllocation,
        payment: Payment?,
        existingAllocatedTotal: Long,
    ): DomainResult<Unit> {
        if (payment == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Pembayaran ${allocation.paymentIdRef} tidak ditemukan.", "paymentIdRef"),
            )
        }
        if (allocation.paymentIdRef != payment.id) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "payment_id_ref alokasi tidak cocok.", "paymentIdRef"),
            )
        }
        if (payment.status != PaymentStatus.VERIFIED) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.PAYMENT_NOT_VERIFIED,
                    "Pembayaran belum berstatus VERIFIED sehingga tidak boleh dialokasikan.",
                    "status",
                ),
            )
        }
        if (allocation.allocatedAmount <= 0L) {
            return validationFailure("allocated_amount harus lebih besar dari 0.", "allocatedAmount")
        }
        if (existingAllocatedTotal < 0L) {
            return validationFailure("Total alokasi sebelumnya tidak valid.", "existingAllocatedTotal")
        }
        val newTotal = try {
            Math.addExact(existingAllocatedTotal, allocation.allocatedAmount)
        } catch (_: ArithmeticException) {
            return validationFailure("Total alokasi melebihi batas integer aman.", "allocatedAmount")
        }
        if (newTotal > payment.amount) {
            return validationFailure(
                "Total alokasi ($newTotal) melebihi nominal pembayaran terverifikasi (${payment.amount}).",
                "allocatedAmount",
            )
        }
        return DomainResult.Success(Unit)
    }

    fun validateLicenseBinding(
        license: LicenseRecord,
        product: Product?,
        tenant: Tenant?,
        device: Device?,
        subscription: Subscription? = null,
        plan: Plan? = null,
    ): DomainResult<Unit> {
        if (product == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Produk ${license.productId} tidak ditemukan.", "productId"),
            )
        }
        val productUsable = ProductValidator.validateUsableForQrIssuance(product)
        if (productUsable is DomainResult.Failure) return productUsable

        if (tenant == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Tenant ${license.tenantId} tidak ditemukan.", "tenantId"),
            )
        }
        if (device == null) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.NOT_FOUND, "Perangkat ${license.deviceIdRef} tidak ditemukan.", "deviceIdRef"),
            )
        }
        if (license.productId != product.productId ||
            tenant.productId != product.productId ||
            device.productId != product.productId
        ) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "product_id lisensi, tenant, dan perangkat harus identik.", "productId"),
            )
        }
        if (license.tenantId != tenant.tenantId || device.tenantId != tenant.tenantId) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "tenant_id lisensi dan perangkat harus identik.", "tenantId"),
            )
        }
        if (license.deviceIdRef != device.id) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BINDING_MISMATCH, "device_id_ref lisensi tidak cocok.", "deviceIdRef"),
            )
        }
        if (license.subscriptionIdRef != null) {
            if (subscription == null) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Subscription ${license.subscriptionIdRef} tidak ditemukan.", "subscriptionIdRef"),
                )
            }
            if (subscription.id != license.subscriptionIdRef ||
                subscription.productId != license.productId ||
                subscription.tenantId != license.tenantId
            ) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.BINDING_MISMATCH, "Binding subscription pada lisensi tidak cocok.", "subscriptionIdRef"),
                )
            }
        }
        if (license.planIdRef != null) {
            if (plan == null) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Paket ${license.planIdRef} tidak ditemukan.", "planIdRef"),
                )
            }
            if (plan.id != license.planIdRef || plan.productId != license.productId) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.BINDING_MISMATCH, "Binding paket pada lisensi tidak cocok.", "planIdRef"),
                )
            }
        }
        if (license.licenseSequence <= 0L) {
            return validationFailure("license_sequence harus lebih besar dari 0.", "licenseSequence")
        }
        if (license.validUntil < license.validFrom) {
            return validationFailure("valid_until lisensi tidak boleh lebih awal dari valid_from.", "validUntil")
        }
        return DomainResult.Success(Unit)
    }
}
