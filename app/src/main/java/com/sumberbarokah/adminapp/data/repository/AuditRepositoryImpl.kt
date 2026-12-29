package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.AuditEventDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditMetadataValidator
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Implementasi append-only AuditRepository menggunakan Room DAO.
 * Tidak menyediakan operasi update atau delete.
 */
class AuditRepositoryImpl @Inject constructor(
    private val auditEventDao: AuditEventDao,
) : AuditRepository {

    override suspend fun append(event: AuditEvent): DomainResult<Unit> {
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
        val actorCheck = AuditMetadataValidator.validateActorId(event.actorId)
        if (actorCheck is DomainResult.Failure) return actorCheck

        val reasonCheck = AuditMetadataValidator.validateReason(event.reason)
        if (reasonCheck is DomainResult.Failure) return reasonCheck

        val metadataCheck = AuditMetadataValidator.validateMetadataJson(event.metadataJson)
        if (metadataCheck is DomainResult.Failure) return metadataCheck

        return runStorageOperation("mencatat audit event") {
            auditEventDao.insert(event.toEntity())
        }
    }

    override suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?> =
        runStorageOperation("membaca audit event") {
            auditEventDao.getByEventId(eventId)?.toDomain()
        }

    override suspend fun getLatestEvent(): DomainResult<AuditEvent?> =
        runStorageOperation("membaca audit event terakhir") {
            auditEventDao.getLatestEvent()?.toDomain()
        }

    override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> {
        if (filter.page < 0 || filter.pageSize !in 1..AuditQueryFilter.MAX_PAGE_SIZE) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Parameter pagination audit tidak valid."),
            )
        }
        if (filter.fromEpochMs != null && filter.toEpochMs != null && filter.fromEpochMs > filter.toEpochMs) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Rentang waktu audit tidak valid."),
            )
        }
        val normalizedQuery = filter.queryText?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val escaped = raw
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
            "%$escaped%"
        }
        val offset = try {
            Math.multiplyExact(filter.page, filter.pageSize)
        } catch (_: ArithmeticException) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Offset pagination audit melebihi batas aman.", "page"),
            )
        }

        return runStorageOperation("menelusuri histori audit") {
            val entityType = filter.entityType?.trim()?.takeIf { it.isNotEmpty() }
            val entityId = filter.entityId?.trim()?.takeIf { it.isNotEmpty() }
            val action = filter.action?.trim()?.takeIf { it.isNotEmpty() }
            val outcome = filter.outcome?.toEntity()

            val total = auditEventDao.countFiltered(
                entityType = entityType,
                entityId = entityId,
                action = action,
                outcome = outcome,
                fromEpochMs = filter.fromEpochMs,
                toEpochMs = filter.toEpochMs,
                escapedQuery = normalizedQuery,
            )
            val rows = auditEventDao.queryFiltered(
                entityType = entityType,
                entityId = entityId,
                action = action,
                outcome = outcome,
                fromEpochMs = filter.fromEpochMs,
                toEpochMs = filter.toEpochMs,
                escapedQuery = normalizedQuery,
                limit = filter.pageSize,
                offset = offset,
            ).map { it.toDomain() }

            AuditQueryPage(
                items = rows,
                totalCount = total,
                page = filter.page,
                pageSize = filter.pageSize,
            )
        }
    }

    override fun observeAll(): Flow<List<AuditEvent>> =
        auditEventDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung audit event") { auditEventDao.count() }

    override suspend fun getDistinctEntityTypes(): DomainResult<List<String>> =
        runStorageOperation("membaca daftar entity type audit") { auditEventDao.getDistinctEntityTypes() }

    override suspend fun getDistinctActions(): DomainResult<List<String>> =
        runStorageOperation("membaca daftar aksi audit") { auditEventDao.getDistinctActions() }
}
