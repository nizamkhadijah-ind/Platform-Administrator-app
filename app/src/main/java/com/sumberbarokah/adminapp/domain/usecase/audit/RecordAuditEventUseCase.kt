package com.sumberbarokah.adminapp.domain.usecase.audit

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import javax.inject.Inject

/**
 * Use case terpusat untuk mencatat satu audit event baru melalui AuditService.
 */
class RecordAuditEventUseCase @Inject constructor(
    private val auditService: AuditService,
) {
    suspend operator fun invoke(request: AuditRecordRequest): DomainResult<AuditEvent> =
        auditService.record(request)
}
