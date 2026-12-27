package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.AuditEventDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class AuditRepositoryImpl @Inject constructor(
    private val auditEventDao: AuditEventDao,
) : AuditRepository {

    override suspend fun append(event: AuditEvent): DomainResult<Unit> =
        runStorageOperation("mencatat audit event") {
            if (event.id.isBlank() ||
                event.eventId.isBlank() ||
                event.action.isBlank() ||
                event.entityType.isBlank() ||
                event.eventDigest.isBlank()
            ) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.VALIDATION_ERROR, "Field wajib audit event tidak boleh kosong."),
                )
            }
            auditEventDao.insert(event.toEntity())
        }

    override suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?> =
        runStorageOperation("membaca audit event") {
            auditEventDao.getByEventId(eventId)?.toDomain()
        }

    override fun observeAll(): Flow<List<AuditEvent>> =
        auditEventDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung audit event") { auditEventDao.count() }
}
