package com.sumberbarokah.adminapp.domain.service

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditDigestCalculator
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditMetadataValidator
import kotlinx.coroutines.CancellationException
import java.util.UUID

/**
 * Permintaan pencatatan audit event baru. ID internal UUID, event_id UUID, waktu UTC,
 * previous_event_digest, dan event_digest dikelola terpusat oleh AuditService.
 */
data class AuditRecordRequest(
    val actorType: AuditActorType,
    val actorId: String? = null,
    val action: String,
    val entityType: String,
    val entityId: String? = null,
    val outcome: AuditOutcome,
    val reason: String? = null,
    val metadataJson: String = "{}",
)

/**
 * Hasil mutasi domain kritis yang commit bersamaan dengan audit event dalam satu transaksi.
 */
data class AuditedTransactionResult<out T>(
    val value: T,
    val auditEvent: AuditEvent,
)

/**
 * Jalur terpusat append-only untuk mencatat audit event dan menjalankan mutasi kritis
 * bersama audit dalam satu transaksi atomik. Tidak menyediakan operasi edit atau hapus.
 */
interface AuditService {
    suspend fun record(request: AuditRecordRequest): DomainResult<AuditEvent>

    suspend fun <T> executeWithAudit(
        mutation: suspend () -> DomainResult<T>,
        auditRequestBuilder: (T) -> AuditRecordRequest,
    ): DomainResult<AuditedTransactionResult<T>>
}

class DefaultAuditService(
    private val auditRepository: AuditRepository,
    private val transactionRunner: TransactionRunner,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : AuditService {

    override suspend fun record(request: AuditRecordRequest): DomainResult<AuditEvent> =
        transactionRunner.runInTransaction {
            appendValidatedEvent(request)
        }

    override suspend fun <T> executeWithAudit(
        mutation: suspend () -> DomainResult<T>,
        auditRequestBuilder: (T) -> AuditRecordRequest,
    ): DomainResult<AuditedTransactionResult<T>> = transactionRunner.runInTransaction {
        val mutationResult = mutation()
        if (mutationResult is DomainResult.Failure) {
            return@runInTransaction mutationResult
        }
        val value = (mutationResult as DomainResult.Success).value
        val auditRequest = try {
            auditRequestBuilder(value)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            return@runInTransaction DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Gagal membentuk metadata audit untuk mutasi kritis.",
                ),
            )
        }
        when (val auditResult = appendValidatedEvent(auditRequest)) {
            is DomainResult.Success -> DomainResult.Success(
                AuditedTransactionResult(
                    value = value,
                    auditEvent = auditResult.value,
                ),
            )
            is DomainResult.Failure -> auditResult
        }
    }

    private suspend fun appendValidatedEvent(request: AuditRecordRequest): DomainResult<AuditEvent> {
        val trimmedAction = request.action.trim()
        val trimmedEntityType = request.entityType.trim()
        if (trimmedAction.isEmpty()) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "action audit wajib diisi.", "action"),
            )
        }
        if (trimmedEntityType.isEmpty()) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "entity_type audit wajib diisi.", "entityType"),
            )
        }
        val actorCheck = AuditMetadataValidator.validateActorId(request.actorId)
        if (actorCheck is DomainResult.Failure) return actorCheck

        val reasonCheck = AuditMetadataValidator.validateReason(request.reason)
        if (reasonCheck is DomainResult.Failure) return reasonCheck

        val sanitizedMetadata = when (val metadataResult = AuditMetadataValidator.validateMetadataJson(request.metadataJson)) {
            is DomainResult.Success -> metadataResult.value
            is DomainResult.Failure -> return metadataResult
        }

        val previousDigest = when (val latestResult = auditRepository.getLatestEvent()) {
            is DomainResult.Success -> latestResult.value?.eventDigest
            is DomainResult.Failure -> return latestResult
        }

        val id = idGenerator()
        val eventId = idGenerator()
        val occurredAt = clockEpochMs()
        val eventDigest = AuditDigestCalculator.computeDigest(
            id = id,
            eventId = eventId,
            actorType = request.actorType,
            actorId = request.actorId?.trim(),
            action = trimmedAction,
            entityType = trimmedEntityType,
            entityId = request.entityId?.trim(),
            outcome = request.outcome,
            reason = request.reason?.trim(),
            metadataJson = sanitizedMetadata,
            occurredAt = occurredAt,
            previousEventDigest = previousDigest,
        )

        val event = AuditEvent(
            id = id,
            eventId = eventId,
            actorType = request.actorType,
            actorId = request.actorId?.trim(),
            action = trimmedAction,
            entityType = trimmedEntityType,
            entityId = request.entityId?.trim(),
            outcome = request.outcome,
            reason = request.reason?.trim(),
            metadataJson = sanitizedMetadata,
            occurredAt = occurredAt,
            previousEventDigest = previousDigest,
            eventDigest = eventDigest,
        )

        return when (val appendResult = auditRepository.append(event)) {
            is DomainResult.Success -> DomainResult.Success(event)
            is DomainResult.Failure -> appendResult
        }
    }
}
