package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tenants",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["product_id"],
            childColumns = ["product_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["tenant_id"], unique = true),
        Index(value = ["product_id", "status"]),
        Index(value = ["display_name"]),
    ],
)
data class TenantEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "product_id")
    val productId: String,
    @ColumnInfo(name = "customer_model")
    val customerModel: CustomerModel,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "owner_name")
    val ownerName: String?,
    @ColumnInfo(name = "contact_phone")
    val contactPhone: String?,
    @ColumnInfo(name = "email")
    val email: String?,
    @ColumnInfo(name = "business_reference")
    val businessReference: String?,
    @ColumnInfo(name = "status")
    val status: TenantStatus,
    @ColumnInfo(name = "notes")
    val notes: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
