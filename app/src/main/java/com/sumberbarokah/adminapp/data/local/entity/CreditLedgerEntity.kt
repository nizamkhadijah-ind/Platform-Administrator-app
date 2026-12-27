package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "credit_ledger",
    foreignKeys = [
        ForeignKey(
            entity = CreditLotEntity::class,
            parentColumns = ["id"],
            childColumns = ["lot_id_ref"],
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
        Index(value = ["entry_id"], unique = true),
        Index(value = ["lot_id_ref", "occurred_at"]),
        Index(value = ["tenant_id"]),
    ],
)
data class CreditLedgerEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "entry_id")
    val entryId: String,
    @ColumnInfo(name = "lot_id_ref")
    val lotIdRef: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "entry_type")
    val entryType: CreditLedgerEntryType,
    @ColumnInfo(name = "quantity_delta")
    val quantityDelta: Int,
    @ColumnInfo(name = "occurred_at")
    val occurredAt: Long,
    @ColumnInfo(name = "source_reference")
    val sourceReference: String?,
    @ColumnInfo(name = "evidence_digest")
    val evidenceDigest: String?,
    @ColumnInfo(name = "evidence_status")
    val evidenceStatus: CreditEvidenceStatus,
    @ColumnInfo(name = "note")
    val note: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
