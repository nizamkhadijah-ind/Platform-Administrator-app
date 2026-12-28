package com.sumberbarokah.adminapp.domain.usecase.tenant

import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Tenant

/**
 * Konstanta aksi audit dan pembentuk snapshot before/after aman untuk Tenant Registry (T06).
 * Tidak pernah memuat PIN, secret, token, private key, atau data autentikasi.
 */
object TenantAuditActions {
    const val ENTITY_TENANTS = "tenants"
    const val ADMIN_ACTOR_ID = "local_admin"
    const val SYSTEM_ACTOR_ID = "qr_product_request"

    const val TENANT_CREATED_FROM_PRODUCT_REQUEST = "TENANT_CREATED_FROM_PRODUCT_REQUEST"
    const val TENANT_IDENTITY_CONFLICT = "TENANT_IDENTITY_CONFLICT"
    const val TENANT_STATUS_CHANGED = "TENANT_STATUS_CHANGED"
    const val TENANT_METADATA_UPDATED = "TENANT_METADATA_UPDATED"
    const val TENANT_CUSTOMER_MODEL_CHANGED = "TENANT_CUSTOMER_MODEL_CHANGED"
    const val TENANT_CUSTOMER_MODEL_CHANGE_BLOCKED = "TENANT_CUSTOMER_MODEL_CHANGE_BLOCKED"

    fun identitySnapshotJson(tenant: Tenant): String = jsonObject(
        "centralBusinessId" to tenant.id,
        "tenantId" to tenant.tenantId,
        "productId" to tenant.productId,
        "customerModel" to tenant.customerModel.name,
        "displayName" to tenant.displayName,
        "businessReference" to tenant.businessReference,
        "status" to tenant.status.name,
    )

    fun createFromRequestMetadataJson(tenant: Tenant, validatedRequestId: String): String =
        "{\"validatedRequestId\":\"${escapeJson(validatedRequestId)}\",\"after\":${identitySnapshotJson(tenant)}}"

    fun conflictMetadataJson(
        tenantId: String,
        requestedProductId: String,
        requestedCustomerModel: CustomerModel,
        existing: Tenant,
        validatedRequestId: String,
        conflictType: String,
    ): String = jsonObject(
        "conflictType" to conflictType,
        "validatedRequestId" to validatedRequestId,
        "tenantId" to tenantId,
        "existingCentralBusinessId" to existing.id,
        "existingProductId" to existing.productId,
        "requestedProductId" to requestedProductId,
        "existingCustomerModel" to existing.customerModel.name,
        "requestedCustomerModel" to requestedCustomerModel.name,
    )

    fun statusChangeMetadataJson(before: Tenant, after: Tenant): String =
        "{\"before\":${jsonObject(
            "centralBusinessId" to before.id,
            "tenantId" to before.tenantId,
            "productId" to before.productId,
            "customerModel" to before.customerModel.name,
            "status" to before.status.name,
        )},\"after\":${jsonObject(
            "centralBusinessId" to after.id,
            "tenantId" to after.tenantId,
            "productId" to after.productId,
            "customerModel" to after.customerModel.name,
            "status" to after.status.name,
        )}}"

    fun metadataUpdateJson(before: Tenant, after: Tenant, changedFields: List<String>): String =
        "{\"before\":${safeMetadataSnapshot(before)},\"after\":${safeMetadataSnapshot(after)},\"changedFields\":[${
            changedFields.joinToString(",") { "\"${escapeJson(it)}\"" }
        }]}"

    fun customerModelChangeJson(
        before: Tenant,
        after: Tenant,
    ): String =
        "{\"before\":${jsonObject(
            "centralBusinessId" to before.id,
            "tenantId" to before.tenantId,
            "productId" to before.productId,
            "customerModel" to before.customerModel.name,
        )},\"after\":${jsonObject(
            "centralBusinessId" to after.id,
            "tenantId" to after.tenantId,
            "productId" to after.productId,
            "customerModel" to after.customerModel.name,
        )}}"

    fun customerModelBlockedJson(
        tenant: Tenant,
        requestedCustomerModel: CustomerModel,
        lifecycleHistoryCount: Int,
    ): String = jsonObject(
        "centralBusinessId" to tenant.id,
        "tenantId" to tenant.tenantId,
        "productId" to tenant.productId,
        "currentCustomerModel" to tenant.customerModel.name,
        "requestedCustomerModel" to requestedCustomerModel.name,
        "lifecycleHistoryCount" to lifecycleHistoryCount,
    )

    private fun safeMetadataSnapshot(tenant: Tenant): String = jsonObject(
        "centralBusinessId" to tenant.id,
        "tenantId" to tenant.tenantId,
        "productId" to tenant.productId,
        "displayName" to tenant.displayName,
        "businessReference" to tenant.businessReference,
        "hasOwnerName" to !tenant.ownerName.isNullOrBlank(),
        "hasContactPhone" to !tenant.contactPhone.isNullOrBlank(),
        "hasEmail" to !tenant.email.isNullOrBlank(),
        "hasNotes" to !tenant.notes.isNullOrBlank(),
    )

    private fun jsonObject(vararg fields: Pair<String, Any?>): String {
        val parts = fields.map { (key, value) ->
            "\"${escapeJson(key)}\":${encodeJsonValue(value)}"
        }
        return "{${parts.joinToString(",")}}"
    }

    private fun encodeJsonValue(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> value.toString()
        is Int, is Long -> value.toString()
        else -> "\"${escapeJson(value.toString())}\""
    }

    private fun escapeJson(raw: String): String = buildString(raw.length) {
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
