package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "issuance_requests",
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
            entity = LicenseRecordEntity::class,
            parentColumns = ["id"],
            childColumns = ["license_record_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["product_id", "request_id"], unique = true),
        Index(value = ["tenant_id"]),
        Index(value = ["license_record_id"]),
    ],
)
data class IssuanceRequestEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "request_id")
    val requestId: String,
    @ColumnInfo(name = "product_id")
    val productId: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "device_id")
    val deviceId: String,
    @ColumnInfo(name = "challenge_digest")
    val challengeDigest: String,
    @ColumnInfo(name = "request_digest")
    val requestDigest: String,
    @ColumnInfo(name = "contract_version")
    val contractVersion: String,
    @ColumnInfo(name = "received_at")
    val receivedAt: Long,
    @ColumnInfo(name = "expires_at")
    val expiresAt: Long,
    @ColumnInfo(name = "status")
    val status: IssuanceRequestStatus,
    @ColumnInfo(name = "rejection_code")
    val rejectionCode: String?,
    @ColumnInfo(name = "license_record_id")
    val licenseRecordId: String?,
    @ColumnInfo(name = "response_digest")
    val responseDigest: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
