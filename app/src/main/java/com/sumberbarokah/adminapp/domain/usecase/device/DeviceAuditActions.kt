package com.sumberbarokah.adminapp.domain.usecase.device

import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus

/**
 * Konstanta aksi audit dan pembentuk JSON metadata aman untuk Device Registry (T07).
 * Tidak pernah memuat PIN, secret, token, private key, atau bukti autentikasi.
 */
object DeviceAuditActions {
    const val ENTITY_DEVICES = "devices"
    const val ADMIN_ACTOR_ID = "local_admin"
    const val SYSTEM_ACTOR_ID = "qr_product_request"

    const val DEVICE_REGISTERED_FROM_PRODUCT_REQUEST = "DEVICE_REGISTERED_FROM_PRODUCT_REQUEST"
    const val DEVICE_BINDING_CONFLICT = "DEVICE_BINDING_CONFLICT"
    const val DEVICE_AUTHORIZED = "DEVICE_AUTHORIZED"
    const val DEVICE_SUSPENDED = "DEVICE_SUSPENDED"
    const val DEVICE_REVOKED = "DEVICE_REVOKED"
    const val DEVICE_RECOVERED = "DEVICE_RECOVERED"
    const val DEVICE_REJECTED = "DEVICE_REJECTED"
    const val DEVICE_DELETED = "DEVICE_DELETED"
    const val DEVICE_TRANSFERRED = "DEVICE_TRANSFERRED"

    fun registerMetadataJson(device: Device, validatedRequestId: String): String =
        "{\"validatedRequestId\":\"${escapeJson(validatedRequestId)}\",\"after\":${deviceSnapshot(device)}}"

    fun bindingConflictMetadataJson(
        requestedProductId: String,
        requestedTenantId: String,
        requestedDeviceId: String,
        existing: Device,
        validatedRequestId: String?,
        conflictType: String,
    ): String = jsonObject(
        "conflictType" to conflictType,
        "validatedRequestId" to validatedRequestId,
        "deviceId" to requestedDeviceId,
        "requestedProductId" to requestedProductId,
        "requestedTenantId" to requestedTenantId,
        "existingDeviceInternalId" to existing.id,
        "existingProductId" to existing.productId,
        "existingTenantId" to existing.tenantId,
        "existingStatus" to existing.status.name,
    )

    fun statusChangeMetadataJson(
        before: Device,
        after: Device,
        reauthenticated: Boolean,
        activeCount: Int? = null,
        maxDevices: Int? = null,
    ): String =
        "{\"reauthenticated\":$reauthenticated,\"activeCount\":${encodeJsonValue(activeCount)},\"maxDevices\":${encodeJsonValue(maxDevices)},\"before\":${deviceSnapshot(before)},\"after\":${deviceSnapshot(after)}}"

    fun deletedMetadataJson(
        device: Device,
        reason: String,
    ): String =
        "{\"reauthenticated\":true,\"previousStatus\":${encodeJsonValue(device.status.name)},\"reason\":${encodeJsonValue(reason)},\"deletedSnapshot\":${deviceSnapshot(device)}}"

    fun transferMetadataJson(
        sourceBefore: Device,
        sourceAfter: Device,
        targetBeforeStatus: DeviceStatus?,
        targetAfter: Device,
        activeCountAfter: Int,
        maxDevices: Int,
    ): String =
        "{\"reauthenticated\":true,\"activeCountAfter\":$activeCountAfter,\"maxDevices\":$maxDevices,\"sourceBefore\":${deviceSnapshot(sourceBefore)},\"sourceAfter\":${deviceSnapshot(sourceAfter)},\"targetPreviousStatus\":${encodeJsonValue(targetBeforeStatus?.name)},\"targetAfter\":${deviceSnapshot(targetAfter)}}"

    private fun deviceSnapshot(device: Device): String = jsonObject(
        "deviceInternalId" to device.id,
        "deviceId" to device.deviceId,
        "productId" to device.productId,
        "tenantId" to device.tenantId,
        "deviceLabel" to device.deviceLabel,
        "appVersion" to device.appVersion,
        "contractVersion" to device.contractVersion,
        "status" to device.status.name,
    )

    private fun jsonObject(vararg fields: Pair<String, Any?>): String =
        "{${fields.joinToString(",") { (k, v) -> "\"${escapeJson(k)}\":${encodeJsonValue(v)}" }}}"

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
