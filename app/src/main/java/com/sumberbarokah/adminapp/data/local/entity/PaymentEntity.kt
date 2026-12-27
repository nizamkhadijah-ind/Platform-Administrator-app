package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "payments",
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
        Index(value = ["payment_id"], unique = true),
        Index(value = ["tenant_id", "status"]),
        Index(value = ["paid_at"]),
        Index(value = ["product_id"]),
    ],
)
data class PaymentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "payment_id")
    val paymentId: String,
    @ColumnInfo(name = "product_id")
    val productId: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "amount")
    val amount: Long,
    @ColumnInfo(name = "currency", defaultValue = "'IDR'")
    val currency: String = "IDR",
    @ColumnInfo(name = "method")
    val method: PaymentMethod,
    @ColumnInfo(name = "reference_number")
    val referenceNumber: String?,
    @ColumnInfo(name = "proof_uri")
    val proofUri: String?,
    @ColumnInfo(name = "paid_at")
    val paidAt: Long?,
    @ColumnInfo(name = "status")
    val status: PaymentStatus,
    @ColumnInfo(name = "verified_at")
    val verifiedAt: Long?,
    @ColumnInfo(name = "verification_note")
    val verificationNote: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
