package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.flow.Flow

/**
 * Kontrak audit append-only: tidak menyediakan operasi edit atau hapus.
 */
interface AuditRepository {
    suspend fun append(event: AuditEvent): DomainResult<Unit>
    suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?>
    fun observeAll(): Flow<List<AuditEvent>>
    suspend fun count(): DomainResult<Int>
}
