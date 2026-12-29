package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import kotlinx.coroutines.flow.Flow

/**
 * Kontrak audit append-only: tidak menyediakan operasi edit atau hapus.
 */
interface AuditRepository {
    suspend fun append(event: AuditEvent): DomainResult<Unit>
    suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?>
    suspend fun getLatestEvent(): DomainResult<AuditEvent?>
    suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage>
    fun observeAll(): Flow<List<AuditEvent>>
    suspend fun count(): DomainResult<Int>
    suspend fun getDistinctEntityTypes(): DomainResult<List<String>> = DomainResult.Success(emptyList())
    suspend fun getDistinctActions(): DomainResult<List<String>> = DomainResult.Success(emptyList())
}
