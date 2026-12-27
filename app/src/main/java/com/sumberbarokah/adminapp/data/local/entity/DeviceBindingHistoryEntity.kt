package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "device_binding_history",
    foreignKeys = [
        ForeignKey(
            entity = DeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["device_id_ref"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = DeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["related_device_id_ref"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = AuditEventEntity::class,
            parentColumns = ["id"],
            childColumns = ["audit_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["device_id_ref"]),
        Index(value = ["related_device_id_ref"]),
        Index(value = ["audit_id"]),
    ],
)
data class DeviceBindingHistoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "device_id_ref")
    val deviceIdRef: String,
    @ColumnInfo(name = "related_device_id_ref")
    val relatedDeviceIdRef: String?,
    @ColumnInfo(name = "action")
    val action: DeviceBindingAction,
    @ColumnInfo(name = "previous_status")
    val previousStatus: DeviceStatus?,
    @ColumnInfo(name = "new_status")
    val newStatus: DeviceStatus,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "occurred_at")
    val occurredAt: Long,
    @ColumnInfo(name = "audit_id")
    val auditId: String?,
)
