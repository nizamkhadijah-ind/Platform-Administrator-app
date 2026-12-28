package com.sumberbarokah.adminapp.domain.usecase.subscription

import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.usecase.plan.PlanAuditActions

/**
 * Konstanta aksi audit dan serializer JSON aman untuk Subscription Lifecycle (T08).
 * Tidak pernah memuat PIN, secret, token, atau private key.
 */
object SubscriptionAuditActions {
    const val ENTITY_SUBSCRIPTIONS = "subscriptions"
    const val ADMIN_ACTOR_ID = "local_admin"
    const val SYSTEM_ACTOR_ID = "subscription_evaluator"

    const val SUBSCRIPTION_CREATED_PENDING = "SUBSCRIPTION_CREATED_PENDING"
    const val SUBSCRIPTION_ACTIVATED = "SUBSCRIPTION_ACTIVATED"
    const val SUBSCRIPTION_RENEWED = "SUBSCRIPTION_RENEWED"
    const val SUBSCRIPTION_PLAN_CHANGED = "SUBSCRIPTION_PLAN_CHANGED"
    const val SUBSCRIPTION_STATUS_CHANGED = "SUBSCRIPTION_STATUS_CHANGED"
    const val SUBSCRIPTION_GRACE_ENTERED = "SUBSCRIPTION_GRACE_ENTERED"
    const val SUBSCRIPTION_EXPIRED = "SUBSCRIPTION_EXPIRED"

    fun activatedMetadataJson(
        operationId: String,
        subscription: Subscription,
        plan: Plan,
        entitlements: List<PlanEntitlement>,
        verifiedPaymentId: String?,
    ): String =
        "{\"operationId\":\"${PlanAuditActions.escapeJson(operationId)}\"," +
            "\"verifiedPaymentId\":${PlanAuditActions.encodeJsonValue(verifiedPaymentId)}," +
            "\"planCode\":\"${PlanAuditActions.escapeJson(plan.planId)}\"," +
            "\"entitlementSnapshot\":${entitlementsJson(entitlements)}," +
            "\"before\":null,\"after\":${subscriptionSnapshot(subscription)}}"

    fun renewedMetadataJson(
        operationId: String,
        renewalMode: RenewalMode,
        baseEpochMs: Long,
        before: Subscription,
        after: Subscription,
        plan: Plan,
        verifiedPaymentId: String?,
    ): String =
        "{\"operationId\":\"${PlanAuditActions.escapeJson(operationId)}\"," +
            "\"renewalMode\":\"${renewalMode.name}\"," +
            "\"baseEpochMs\":$baseEpochMs," +
            "\"planCode\":\"${PlanAuditActions.escapeJson(plan.planId)}\"," +
            "\"verifiedPaymentId\":${PlanAuditActions.encodeJsonValue(verifiedPaymentId)}," +
            "\"before\":${subscriptionSnapshot(before)},\"after\":${subscriptionSnapshot(after)}}"

    fun planChangedMetadataJson(
        before: Subscription,
        after: Subscription,
        oldPlan: Plan,
        newPlan: Plan,
        oldEntitlements: List<PlanEntitlement>,
        newEntitlements: List<PlanEntitlement>,
    ): String =
        "{\"oldPlanCode\":\"${PlanAuditActions.escapeJson(oldPlan.planId)}\"," +
            "\"newPlanCode\":\"${PlanAuditActions.escapeJson(newPlan.planId)}\"," +
            "\"oldEntitlements\":${entitlementsJson(oldEntitlements)}," +
            "\"newEntitlements\":${entitlementsJson(newEntitlements)}," +
            "\"before\":${subscriptionSnapshot(before)},\"after\":${subscriptionSnapshot(after)}}"

    fun statusChangedMetadataJson(
        before: Subscription,
        after: Subscription,
        evaluatedAtEpochMs: Long? = null,
    ): String =
        "{\"evaluatedAtEpochMs\":${PlanAuditActions.encodeJsonValue(evaluatedAtEpochMs)}," +
            "\"before\":${subscriptionSnapshot(before)},\"after\":${subscriptionSnapshot(after)}}"

    fun subscriptionSnapshot(subscription: Subscription): String = PlanAuditActions.jsonObject(
        "id" to subscription.id,
        "subscriptionId" to subscription.subscriptionId,
        "productId" to subscription.productId,
        "tenantId" to subscription.tenantId,
        "planIdRef" to subscription.planIdRef,
        "status" to subscription.status.name,
        "startedAt" to subscription.startedAt,
        "validUntil" to subscription.validUntil,
        "graceUntil" to subscription.graceUntil,
        "autoRenew" to subscription.autoRenew,
        "source" to subscription.source.name,
    )

    private fun entitlementsJson(entitlements: List<PlanEntitlement>): String {
        val entries = entitlements.sortedBy { it.entitlementKey }.joinToString(",") { ent ->
            "\"${PlanAuditActions.escapeJson(ent.entitlementKey)}\":\"${PlanAuditActions.escapeJson(ent.entitlementValue)}\""
        }
        return "{$entries}"
    }
}
