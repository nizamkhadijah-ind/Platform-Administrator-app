package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "plan_entitlements",
    foreignKeys = [
        ForeignKey(
            entity = PlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_id_ref"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["plan_id_ref", "entitlement_key"], unique = true),
    ],
)
data class PlanEntitlementEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "plan_id_ref")
    val planIdRef: String,
    @ColumnInfo(name = "entitlement_key")
    val entitlementKey: String,
    @ColumnInfo(name = "entitlement_value")
    val entitlementValue: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
