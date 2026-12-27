package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "audit_events",
    indices = [
        Index(value = ["event_id"], unique = true),
        Index(value = ["occurred_at"]),
        Index(value = ["entity_type", "entity_id"]),
    ],
)
data class AuditEventEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "event_id")
    val eventId: String,
    @ColumnInfo(name = "actor_type")
    val actorType: AuditActorType,
    @ColumnInfo(name = "actor_id")
    val actorId: String?,
    @ColumnInfo(name = "action")
    val action: String,
    @ColumnInfo(name = "entity_type")
    val entityType: String,
    @ColumnInfo(name = "entity_id")
    val entityId: String?,
    @ColumnInfo(name = "outcome")
    val outcome: AuditOutcome,
    @ColumnInfo(name = "reason")
    val reason: String?,
    @ColumnInfo(name = "metadata_json", defaultValue = "'{}'")
    val metadataJson: String = "{}",
    @ColumnInfo(name = "occurred_at")
    val occurredAt: Long,
    @ColumnInfo(name = "previous_event_digest")
    val previousEventDigest: String?,
    @ColumnInfo(name = "event_digest")
    val eventDigest: String,
)
