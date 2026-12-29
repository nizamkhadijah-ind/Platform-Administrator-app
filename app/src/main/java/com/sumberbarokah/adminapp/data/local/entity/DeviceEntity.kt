package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "devices",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["product_id"],
            childColumns = ["product_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = TenantEntity::class,
            parentColumns = ["tenant_id"],
            childColumns = ["tenant_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["product_id", "tenant_id", "device_id"], unique = true),
        Index(value = ["product_id", "tenant_id", "status"]),
        Index(value = ["tenant_id"]),
    ],
)
data class DeviceEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "device_id")
    val deviceId: String,
    @ColumnInfo(name = "product_id")
    val productId: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "device_label")
    val deviceLabel: String?,
    @ColumnInfo(name = "app_version")
    val appVersion: String?,
    @ColumnInfo(name = "contract_version")
    val contractVersion: String?,
    @ColumnInfo(name = "status")
    val status: DeviceStatus,
    @ColumnInfo(name = "first_seen_at")
    val firstSeenAt: Long?,
    @ColumnInfo(name = "authorized_at")
    val authorizedAt: Long?,
    @ColumnInfo(name = "revoked_at")
    val revokedAt: Long?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "signing_public_key_spki_b64")
    val signingPublicKeySpkiB64: String? = null,
)
