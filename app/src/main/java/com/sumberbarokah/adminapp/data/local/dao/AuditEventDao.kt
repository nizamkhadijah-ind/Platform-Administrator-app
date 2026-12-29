package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.AuditEventEntity
import com.sumberbarokah.adminapp.data.local.entity.AuditOutcome
import kotlinx.coroutines.flow.Flow

@Dao
interface AuditEventDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: AuditEventEntity)

    @Query("SELECT * FROM audit_events WHERE event_id = :eventId LIMIT 1")
    suspend fun getByEventId(eventId: String): AuditEventEntity?

    /**
     * Mengambil event terakhir berdasarkan urutan penyisipan SQLite (`rowid DESC`)
     * agar rantai digest tetap konsisten walau dua event terjadi pada milidetik yang sama.
     */
    @Query("SELECT * FROM audit_events ORDER BY rowid DESC LIMIT 1")
    suspend fun getLatestEvent(): AuditEventEntity?

    @Query(
        """
        SELECT * FROM audit_events
        WHERE (:entityType IS NULL OR entity_type = :entityType)
          AND (:entityId IS NULL OR entity_id = :entityId)
          AND (:action IS NULL OR action = :action)
          AND (:outcome IS NULL OR outcome = :outcome)
          AND (:fromEpochMs IS NULL OR occurred_at >= :fromEpochMs)
          AND (:toEpochMs IS NULL OR occurred_at <= :toEpochMs)
          AND (
              :escapedQuery IS NULL
              OR action LIKE :escapedQuery ESCAPE '\'
              OR entity_type LIKE :escapedQuery ESCAPE '\'
              OR COALESCE(entity_id, '') LIKE :escapedQuery ESCAPE '\'
              OR COALESCE(reason, '') LIKE :escapedQuery ESCAPE '\'
          )
        ORDER BY occurred_at DESC, rowid DESC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun queryFiltered(
        entityType: String?,
        entityId: String?,
        action: String?,
        outcome: AuditOutcome?,
        fromEpochMs: Long?,
        toEpochMs: Long?,
        escapedQuery: String?,
        limit: Int,
        offset: Int,
    ): List<AuditEventEntity>

    @Query(
        """
        SELECT COUNT(*) FROM audit_events
        WHERE (:entityType IS NULL OR entity_type = :entityType)
          AND (:entityId IS NULL OR entity_id = :entityId)
          AND (:action IS NULL OR action = :action)
          AND (:outcome IS NULL OR outcome = :outcome)
          AND (:fromEpochMs IS NULL OR occurred_at >= :fromEpochMs)
          AND (:toEpochMs IS NULL OR occurred_at <= :toEpochMs)
          AND (
              :escapedQuery IS NULL
              OR action LIKE :escapedQuery ESCAPE '\'
              OR entity_type LIKE :escapedQuery ESCAPE '\'
              OR COALESCE(entity_id, '') LIKE :escapedQuery ESCAPE '\'
              OR COALESCE(reason, '') LIKE :escapedQuery ESCAPE '\'
          )
        """,
    )
    suspend fun countFiltered(
        entityType: String?,
        entityId: String?,
        action: String?,
        outcome: AuditOutcome?,
        fromEpochMs: Long?,
        toEpochMs: Long?,
        escapedQuery: String?,
    ): Int

    @Query("SELECT * FROM audit_events ORDER BY occurred_at DESC, id DESC")
    fun observeAll(): Flow<List<AuditEventEntity>>

    @Query("SELECT COUNT(*) FROM audit_events")
    suspend fun count(): Int

    @Query("SELECT DISTINCT entity_type FROM audit_events ORDER BY entity_type ASC")
    suspend fun getDistinctEntityTypes(): List<String>

    @Query("SELECT DISTINCT action FROM audit_events ORDER BY action ASC")
    suspend fun getDistinctActions(): List<String>
}
