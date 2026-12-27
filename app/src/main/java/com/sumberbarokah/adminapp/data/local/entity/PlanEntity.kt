package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "plans",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["product_id"],
            childColumns = ["product_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["plan_id"], unique = true),
        Index(value = ["product_id", "status"]),
    ],
)
data class PlanEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "plan_id")
    val planId: String,
    @ColumnInfo(name = "product_id")
    val productId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "price_amount")
    val priceAmount: Long,
    @ColumnInfo(name = "currency", defaultValue = "'IDR'")
    val currency: String = "IDR",
    @ColumnInfo(name = "duration_days")
    val durationDays: Int?,
    @ColumnInfo(name = "plan_type")
    val planType: PlanType,
    @ColumnInfo(name = "status")
    val status: PlanStatus,
    @ColumnInfo(name = "grace_days")
    val graceDays: Int,
    @ColumnInfo(name = "max_devices")
    val maxDevices: Int?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
