package com.sumberbarokah.adminapp.data.local.mapper

import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanEntitlementEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.Subscription

fun PlanEntity.toDomain(): Plan = Plan(
    id = id,
    planId = planId,
    productId = productId,
    name = name,
    priceAmount = priceAmount,
    currency = currency,
    durationDays = durationDays,
    planType = planType.toDomain(),
    status = status.toDomain(),
    graceDays = graceDays,
    maxDevices = maxDevices,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun Plan.toEntity(): PlanEntity = PlanEntity(
    id = id,
    planId = planId,
    productId = productId,
    name = name,
    priceAmount = priceAmount,
    currency = currency,
    durationDays = durationDays,
    planType = planType.toEntity(),
    status = status.toEntity(),
    graceDays = graceDays,
    maxDevices = maxDevices,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun PlanEntitlementEntity.toDomain(): PlanEntitlement = PlanEntitlement(
    id = id,
    planIdRef = planIdRef,
    entitlementKey = entitlementKey,
    entitlementValue = entitlementValue,
    createdAt = createdAt,
)

fun PlanEntitlement.toEntity(): PlanEntitlementEntity = PlanEntitlementEntity(
    id = id,
    planIdRef = planIdRef,
    entitlementKey = entitlementKey,
    entitlementValue = entitlementValue,
    createdAt = createdAt,
)

fun SubscriptionEntity.toDomain(): Subscription = Subscription(
    id = id,
    subscriptionId = subscriptionId,
    productId = productId,
    tenantId = tenantId,
    planIdRef = planIdRef,
    status = status.toDomain(),
    startedAt = startedAt,
    validUntil = validUntil,
    graceUntil = graceUntil,
    autoRenew = autoRenew,
    source = source.toDomain(),
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun Subscription.toEntity(): SubscriptionEntity = SubscriptionEntity(
    id = id,
    subscriptionId = subscriptionId,
    productId = productId,
    tenantId = tenantId,
    planIdRef = planIdRef,
    status = status.toEntity(),
    startedAt = startedAt,
    validUntil = validUntil,
    graceUntil = graceUntil,
    autoRenew = autoRenew,
    source = source.toEntity(),
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun PaymentEntity.toDomain(): Payment = Payment(
    id = id,
    paymentId = paymentId,
    productId = productId,
    tenantId = tenantId,
    amount = amount,
    currency = currency,
    method = method.toDomain(),
    referenceNumber = referenceNumber,
    proofUri = proofUri,
    paidAt = paidAt,
    status = status.toDomain(),
    verifiedAt = verifiedAt,
    verificationNote = verificationNote,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun Payment.toEntity(): PaymentEntity = PaymentEntity(
    id = id,
    paymentId = paymentId,
    productId = productId,
    tenantId = tenantId,
    amount = amount,
    currency = currency,
    method = method.toEntity(),
    referenceNumber = referenceNumber,
    proofUri = proofUri,
    paidAt = paidAt,
    status = status.toEntity(),
    verifiedAt = verifiedAt,
    verificationNote = verificationNote,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun PaymentAllocationEntity.toDomain(): PaymentAllocation = PaymentAllocation(
    id = id,
    paymentIdRef = paymentIdRef,
    targetType = targetType.toDomain(),
    targetId = targetId,
    allocatedAmount = allocatedAmount,
    createdAt = createdAt,
)

fun PaymentAllocation.toEntity(): PaymentAllocationEntity = PaymentAllocationEntity(
    id = id,
    paymentIdRef = paymentIdRef,
    targetType = targetType.toEntity(),
    targetId = targetId,
    allocatedAmount = allocatedAmount,
    createdAt = createdAt,
)
