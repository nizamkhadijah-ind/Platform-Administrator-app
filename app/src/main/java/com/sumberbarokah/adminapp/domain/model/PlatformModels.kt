package com.sumberbarokah.adminapp.domain.model

object PlatformProductIds {
    const val POS_PARFUM = "POS_PARFUM"
    const val LAUNDRY_MANAGEMENT = "LAUNDRY_MANAGEMENT"
}

data class Product(
    val id: String,
    val productId: String,
    val name: String,
    val applicationId: String?,
    val androidNamespace: String?,
    val currentContractVersion: String,
    val adapterKey: String,
    val integrationStatus: IntegrationStatus,
    val status: ProductStatus,
    val metadataJson: String = "{}",
    val createdAt: Long,
    val updatedAt: Long,
)

data class ProductRelatedCounts(
    val tenantsCount: Int = 0,
    val devicesCount: Int = 0,
    val plansCount: Int = 0,
    val subscriptionsCount: Int = 0,
    val paymentsCount: Int = 0,
    val licenseRecordsCount: Int = 0,
    val issuanceRequestsCount: Int = 0,
    val creditLotsCount: Int = 0,
) {
    val totalCount: Int
        get() = tenantsCount + devicesCount + plansCount + subscriptionsCount +
            paymentsCount + licenseRecordsCount + issuanceRequestsCount + creditLotsCount

    val hasRelatedHistory: Boolean
        get() = totalCount > 0
}

data class Tenant(
    val id: String,
    val tenantId: String,
    val productId: String,
    val customerModel: CustomerModel,
    val displayName: String,
    val ownerName: String?,
    val contactPhone: String?,
    val email: String?,
    val businessReference: String?,
    val status: TenantStatus,
    val notes: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

data class TenantRelatedCounts(
    val devicesCount: Int = 0,
    val subscriptionsCount: Int = 0,
    val paymentsCount: Int = 0,
    val licenseRecordsCount: Int = 0,
    val issuanceRequestsCount: Int = 0,
    val creditLotsCount: Int = 0,
    val creditLedgerCount: Int = 0,
) {
    val lifecycleHistoryCount: Int
        get() = subscriptionsCount + licenseRecordsCount + issuanceRequestsCount +
            creditLotsCount + creditLedgerCount

    val hasLifecycleHistory: Boolean
        get() = lifecycleHistoryCount > 0

    val totalCount: Int
        get() = devicesCount + paymentsCount + lifecycleHistoryCount

    val hasAnyHistory: Boolean
        get() = totalCount > 0
}

data class Device(
    val id: String,
    val deviceId: String,
    val productId: String,
    val tenantId: String,
    val deviceLabel: String?,
    val appVersion: String?,
    val contractVersion: String?,
    val status: DeviceStatus,
    val firstSeenAt: Long?,
    val authorizedAt: Long?,
    val revokedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val signingPublicKeySpkiB64: String? = null,
)

data class DeviceBindingHistory(
    val id: String,
    val deviceIdRef: String,
    val relatedDeviceIdRef: String?,
    val action: DeviceBindingAction,
    val previousStatus: DeviceStatus?,
    val newStatus: DeviceStatus,
    val reason: String,
    val occurredAt: Long,
    val auditId: String?,
)
