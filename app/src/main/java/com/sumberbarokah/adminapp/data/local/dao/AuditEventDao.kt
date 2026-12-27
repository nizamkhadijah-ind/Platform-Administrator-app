package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.AuditEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AuditEventDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: AuditEventEntity)

    @Query("SELECT * FROM audit_events WHERE event_id = :eventId LIMIT 1")
    suspend fun getByEventId(eventId: String): AuditEventEntity?

    @Query("SELECT * FROM audit_events ORDER BY occurred_at DESC, id DESC")
    fun observeAll(): Flow<List<AuditEventEntity>>

    @Query("SELECT COUNT(*) FROM audit_events")
    suspend fun count(): Int
}
