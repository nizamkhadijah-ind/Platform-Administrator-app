package com.sumberbarokah.adminapp.domain.model

data class Plan(
    val id: String,
    val planId: String,
    val productId: String,
    val name: String,
    val priceAmount: Long,
    val currency: String = "IDR",
    val durationDays: Int?,
    val planType: PlanType,
    val status: PlanStatus,
    val graceDays: Int,
    val maxDevices: Int?,
    val createdAt: Long,
    val updatedAt: Long,
)

data class PlanEntitlement(
    val id: String,
    val planIdRef: String,
    val entitlementKey: String,
    val entitlementValue: String,
    val createdAt: Long,
)

data class PlanRelatedCounts(
    val subscriptionsCount: Int = 0,
    val licenseRecordsCount: Int = 0,
    val entitlementsCount: Int = 0,
) {
    val usageHistoryCount: Int
        get() = subscriptionsCount + licenseRecordsCount

    val isInUse: Boolean
        get() = usageHistoryCount > 0
}

data class Subscription(
    val id: String,
    val subscriptionId: String,
    val productId: String,
    val tenantId: String,
    val planIdRef: String,
    val status: SubscriptionStatus,
    val startedAt: Long,
    val validUntil: Long,
    val graceUntil: Long?,
    val autoRenew: Boolean = false,
    val source: SubscriptionSource,
    val createdAt: Long,
    val updatedAt: Long,
)

data class Payment(
    val id: String,
    val paymentId: String,
    val productId: String,
    val tenantId: String,
    val amount: Long,
    val currency: String = "IDR",
    val method: PaymentMethod,
    val referenceNumber: String?,
    val proofUri: String?,
    val paidAt: Long?,
    val status: PaymentStatus,
    val verifiedAt: Long?,
    val verificationNote: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

data class PaymentAllocation(
    val id: String,
    val paymentIdRef: String,
    val targetType: PaymentAllocationTargetType,
    val targetId: String,
    val allocatedAmount: Long,
    val createdAt: Long,
)
