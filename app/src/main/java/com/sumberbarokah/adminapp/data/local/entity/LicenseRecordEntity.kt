package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "license_records",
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
        ForeignKey(
            entity = DeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["device_id_ref"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SubscriptionEntity::class,
            parentColumns = ["id"],
            childColumns = ["subscription_id_ref"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = PlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_id_ref"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["license_id"], unique = true),
        Index(value = ["product_id", "tenant_id", "device_id_ref", "license_sequence"], unique = true),
        Index(value = ["tenant_id"]),
        Index(value = ["device_id_ref"]),
        Index(value = ["subscription_id_ref"]),
        Index(value = ["plan_id_ref"]),
    ],
)
data class LicenseRecordEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "license_id")
    val licenseId: String,
    @ColumnInfo(name = "product_id")
    val productId: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "device_id_ref")
    val deviceIdRef: String,
    @ColumnInfo(name = "subscription_id_ref")
    val subscriptionIdRef: String?,
    @ColumnInfo(name = "plan_id_ref")
    val planIdRef: String?,
    @ColumnInfo(name = "license_sequence")
    val licenseSequence: Long,
    @ColumnInfo(name = "status")
    val status: LicenseStatus,
    @ColumnInfo(name = "issued_at")
    val issuedAt: Long,
    @ColumnInfo(name = "valid_from")
    val validFrom: Long,
    @ColumnInfo(name = "valid_until")
    val validUntil: Long,
    @ColumnInfo(name = "entitlement_snapshot_json")
    val entitlementSnapshotJson: String,
    @ColumnInfo(name = "contract_version")
    val contractVersion: String,
    @ColumnInfo(name = "schema_version")
    val schemaVersion: Int,
    @ColumnInfo(name = "key_id")
    val keyId: String,
    @ColumnInfo(name = "payload_digest")
    val payloadDigest: String,
    @ColumnInfo(name = "signature")
    val signature: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
