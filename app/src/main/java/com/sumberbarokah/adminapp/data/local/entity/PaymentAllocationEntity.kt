package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "payment_allocations",
    foreignKeys = [
        ForeignKey(
            entity = PaymentEntity::class,
            parentColumns = ["id"],
            childColumns = ["payment_id_ref"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["payment_id_ref"]),
    ],
)
data class PaymentAllocationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "payment_id_ref")
    val paymentIdRef: String,
    @ColumnInfo(name = "target_type")
    val targetType: PaymentAllocationTargetType,
    @ColumnInfo(name = "target_id")
    val targetId: String,
    @ColumnInfo(name = "allocated_amount")
    val allocatedAmount: Long,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
