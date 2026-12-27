package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "subscriptions",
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
            entity = PlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_id_ref"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["subscription_id"], unique = true),
        Index(value = ["tenant_id", "status"]),
        Index(value = ["product_id", "valid_until"]),
        Index(value = ["plan_id_ref"]),
    ],
)
data class SubscriptionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "subscription_id")
    val subscriptionId: String,
    @ColumnInfo(name = "product_id")
    val productId: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "plan_id_ref")
    val planIdRef: String,
    @ColumnInfo(name = "status")
    val status: SubscriptionStatus,
    @ColumnInfo(name = "started_at")
    val startedAt: Long,
    @ColumnInfo(name = "valid_until")
    val validUntil: Long,
    @ColumnInfo(name = "grace_until")
    val graceUntil: Long?,
    @ColumnInfo(name = "auto_renew", defaultValue = "0")
    val autoRenew: Boolean = false,
    @ColumnInfo(name = "source")
    val source: SubscriptionSource,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
