package com.sumberbarokah.adminapp.domain.usecase.plan

import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement

/**
 * Konstanta aksi audit dan serializer JSON aman untuk modul Plans & Entitlements (T08).
 * Tidak pernah memuat secret, PIN, token, atau private key.
 */
object PlanAuditActions {
    const val ENTITY_PLANS = "plans"
    const val ENTITY_PLAN_ENTITLEMENTS = "plan_entitlements"
    const val ADMIN_ACTOR_ID = "local_admin"

    const val PLAN_CREATED = "PLAN_CREATED"
    const val PLAN_UPDATED = "PLAN_UPDATED"
    const val PLAN_ACTIVATED = "PLAN_ACTIVATED"
    const val PLAN_DEACTIVATED = "PLAN_DEACTIVATED"
    const val PLAN_DELETED = "PLAN_DELETED"

    const val ENTITLEMENT_ADDED = "PLAN_ENTITLEMENT_ADDED"
    const val ENTITLEMENT_UPDATED = "PLAN_ENTITLEMENT_UPDATED"
    const val ENTITLEMENT_REMOVED = "PLAN_ENTITLEMENT_REMOVED"

    fun planCreatedMetadataJson(plan: Plan): String =
        "{\"after\":${planSnapshot(plan)}}"

    fun planUpdatedMetadataJson(before: Plan, after: Plan): String =
        "{\"before\":${planSnapshot(before)},\"after\":${planSnapshot(after)}}"

    fun planDeletedMetadataJson(deleted: Plan): String =
        "{\"before\":${planSnapshot(deleted)},\"after\":null}"

    fun entitlementAddedMetadataJson(planId: String, after: PlanEntitlement): String =
        "{\"planId\":\"${escapeJson(planId)}\",\"before\":null,\"after\":${entitlementSnapshot(after)}}"

    fun entitlementUpdatedMetadataJson(
        planId: String,
        before: PlanEntitlement,
        after: PlanEntitlement,
    ): String =
        "{\"planId\":\"${escapeJson(planId)}\",\"before\":${entitlementSnapshot(before)},\"after\":${entitlementSnapshot(after)}}"

    fun entitlementRemovedMetadataJson(planId: String, before: PlanEntitlement): String =
        "{\"planId\":\"${escapeJson(planId)}\",\"before\":${entitlementSnapshot(before)},\"after\":null}"

    fun planSnapshot(plan: Plan): String = jsonObject(
        "id" to plan.id,
        "planId" to plan.planId,
        "productId" to plan.productId,
        "name" to plan.name,
        "priceAmount" to plan.priceAmount,
        "currency" to plan.currency,
        "durationDays" to plan.durationDays,
        "planType" to plan.planType.name,
        "status" to plan.status.name,
        "graceDays" to plan.graceDays,
        "maxDevices" to plan.maxDevices,
    )

    fun entitlementSnapshot(entitlement: PlanEntitlement): String = jsonObject(
        "id" to entitlement.id,
        "planIdRef" to entitlement.planIdRef,
        "entitlementKey" to entitlement.entitlementKey,
        "entitlementValue" to entitlement.entitlementValue,
    )

    internal fun jsonObject(vararg fields: Pair<String, Any?>): String =
        "{${fields.joinToString(",") { (k, v) -> "\"${escapeJson(k)}\":${encodeJsonValue(v)}" }}}"

    internal fun encodeJsonValue(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> value.toString()
        is Int, is Long -> value.toString()
        else -> "\"${escapeJson(value.toString())}\""
    }

    internal fun escapeJson(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u")
                    append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
    }
}
