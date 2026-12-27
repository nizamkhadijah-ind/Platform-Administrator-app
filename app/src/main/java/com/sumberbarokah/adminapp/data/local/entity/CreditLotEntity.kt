package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "credit_lots",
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
            entity = PaymentEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_payment_id_ref"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["lot_id"], unique = true),
        Index(value = ["tenant_id", "status", "expires_at"]),
        Index(value = ["product_id"]),
        Index(value = ["source_payment_id_ref"]),
    ],
)
data class CreditLotEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "lot_id")
    val lotId: String,
    @ColumnInfo(name = "product_id")
    val productId: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "granted_quantity")
    val grantedQuantity: Int,
    @ColumnInfo(name = "received_at")
    val receivedAt: Long,
    @ColumnInfo(name = "expires_at")
    val expiresAt: Long,
    @ColumnInfo(name = "source_payment_id_ref")
    val sourcePaymentIdRef: String?,
    @ColumnInfo(name = "status")
    val status: CreditLotStatus,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
