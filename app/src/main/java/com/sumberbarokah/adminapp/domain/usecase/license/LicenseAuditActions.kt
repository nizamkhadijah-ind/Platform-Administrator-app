package com.sumberbarokah.adminapp.domain.usecase.license

import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus

/**
 * Konstanta aksi audit dan pembentuk metadata JSON aman untuk Shared License Core dan
 * License Lifecycle Management (T11).
 * Tidak pernah memuat secret, PIN, private key, atau raw challenge/fingerprint.
 */
object LicenseAuditActions {
    const val ENTITY_LICENSE_RECORD = "license_record"
    const val ADMIN_ACTOR_ID = "local_admin"

    const val LICENSE_ISSUED = "POS_QR_LICENSE_ISSUED"
    const val LICENSE_SUSPENDED = "LICENSE_SUSPENDED"
    const val LICENSE_REVOKED = "LICENSE_REVOKED"

    fun issuanceMetadataJson(
        licenseId: String,
        responseId: String,
        requestId: String,
        wireProductId: String,
        tenantId: String,
        deviceId: String,
        planCode: String,
        subscriptionStatus: String,
        sequenceNumber: Long,
        keyId: String,
        payloadDigest: String,
        verifiedPaymentId: String? = null,
    ): String {
        val sb = StringBuilder()
        sb.append('{')
        val pairs = buildList {
            add("licenseId" to licenseId)
            add("responseId" to responseId)
            add("requestId" to requestId)
            add("wireProductId" to wireProductId)
            add("tenantId" to tenantId)
            add("deviceId" to deviceId)
            add("planCode" to planCode)
            add("subscriptionStatus" to subscriptionStatus)
            add("keyId" to keyId)
            add("payloadDigest" to payloadDigest)
            if (!verifiedPaymentId.isNullOrBlank()) {
                add("verifiedPaymentId" to verifiedPaymentId)
            }
        }
        pairs.forEachIndexed { idx, (k, v) ->
            if (idx > 0) sb.append(',')
            appendJsonString(sb, k)
            sb.append(':')
            appendJsonString(sb, v)
        }
        sb.append(",\"sequenceNumber\":")
        sb.append(sequenceNumber)
        sb.append('}')
        return sb.toString()
    }

    fun statusChangedMetadataJson(
        before: LicenseRecord,
        after: LicenseRecord,
        previousStatus: LicenseStatus,
        newStatus: LicenseStatus,
        reauthenticated: Boolean,
    ): String = jsonObject(
        "reauthenticated" to reauthenticated,
        "licenseId" to after.licenseId,
        "licenseInternalId" to after.id,
        "productId" to after.productId,
        "tenantId" to after.tenantId,
        "deviceIdRef" to after.deviceIdRef,
        "licenseSequence" to after.licenseSequence,
        "beforeStatus" to previousStatus.name,
        "afterStatus" to newStatus.name,
        "keyId" to after.keyId,
        "payloadDigest" to after.payloadDigest,
        "beforeValidUntil" to before.validUntil,
        "afterValidUntil" to after.validUntil,
    )

    private fun jsonObject(vararg fields: Pair<String, Any?>): String =
        "{${fields.joinToString(",") { (k, v) -> "\"${escapeJson(k)}\":${encodeJsonValue(v)}" }}}"

    private fun encodeJsonValue(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> value.toString()
        is Int, is Long -> value.toString()
        else -> "\"${escapeJson(value.toString())}\""
    }

    private fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        sb.append(escapeJson(value))
        sb.append('"')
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
