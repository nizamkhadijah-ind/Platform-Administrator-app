package com.sumberbarokah.adminapp.domain.usecase.product

import com.sumberbarokah.adminapp.domain.model.Product

/**
 * Konstanta aksi audit dan pembentuk snapshot before/after aman untuk Product Registry (T05).
 * Seluruh kunci aman terhadap aturan AuditMetadataValidator (tanpa secret/PIN/token/private key).
 */
object ProductAuditActions {
    const val ENTITY_PRODUCTS = "products"
    const val ADMIN_ACTOR_ID = "local_admin"

    const val PRODUCT_CREATED = "PRODUCT_CREATED"
    const val PRODUCT_UPDATED = "PRODUCT_UPDATED"
    const val PRODUCT_ACTIVATED = "PRODUCT_ACTIVATED"
    const val PRODUCT_DEACTIVATED = "PRODUCT_DEACTIVATED"
    const val PRODUCT_DELETED = "PRODUCT_DELETED"

    fun snapshotJson(product: Product): String = jsonObject(
        "productId" to product.productId,
        "name" to product.name,
        "applicationId" to product.applicationId,
        "androidNamespace" to product.androidNamespace,
        "currentContractVersion" to product.currentContractVersion,
        "adapterKey" to product.adapterKey,
        "integrationStatus" to product.integrationStatus.name,
        "status" to product.status.name,
        "metadataSummary" to product.metadataJson,
    )

    fun createMetadataJson(after: Product): String =
        "{\"after\":${snapshotJson(after)}}"

    fun updateMetadataJson(before: Product, after: Product, productIdChanged: Boolean): String =
        "{\"before\":${snapshotJson(before)},\"after\":${snapshotJson(after)},\"productIdChanged\":$productIdChanged}"

    fun statusChangeMetadataJson(before: Product, after: Product): String =
        "{\"before\":${jsonObject(
            "productId" to before.productId,
            "status" to before.status.name,
            "integrationStatus" to before.integrationStatus.name,
        )},\"after\":${jsonObject(
            "productId" to after.productId,
            "status" to after.status.name,
            "integrationStatus" to after.integrationStatus.name,
        )}}"

    fun deleteMetadataJson(before: Product): String =
        "{\"before\":${snapshotJson(before)}}"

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
