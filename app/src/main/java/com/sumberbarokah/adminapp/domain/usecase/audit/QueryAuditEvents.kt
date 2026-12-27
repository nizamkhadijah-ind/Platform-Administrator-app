package com.sumberbarokah.adminapp.domain.usecase.audit

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import javax.inject.Inject

/**
 * Filter read-only untuk QueryAuditEvents sesuai docs/05-API-CONTRACT.md (§3.9).
 * Pencarian teks hanya diterapkan pada field aman (action, entityType, entityId, reason).
 */
data class AuditQueryFilter(
    val entityType: String? = null,
    val entityId: String? = null,
    val action: String? = null,
    val outcome: AuditOutcome? = null,
    val fromEpochMs: Long? = null,
    val toEpochMs: Long? = null,
    val queryText: String? = null,
    val page: Int = 0,
    val pageSize: Int = DEFAULT_PAGE_SIZE,
) {
    companion object {
        const val DEFAULT_PAGE_SIZE = 50
        const val MAX_PAGE_SIZE = 200
    }
}

data class AuditQueryPage(
    val items: List<AuditEvent>,
    val totalCount: Int,
    val page: Int,
    val pageSize: Int,
)

/**
 * Use case read-only untuk menelusuri histori audit tanpa kemampuan edit atau hapus.
 */
class QueryAuditEvents @Inject constructor(
    private val auditRepository: AuditRepository,
) {
    suspend operator fun invoke(filter: AuditQueryFilter = AuditQueryFilter()): DomainResult<AuditQueryPage> {
        if (filter.page < 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Nomor halaman tidak boleh negatif.", "page"),
            )
        }
        if (filter.pageSize !in 1..AuditQueryFilter.MAX_PAGE_SIZE) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Ukuran halaman harus di antara 1 sampai ${AuditQueryFilter.MAX_PAGE_SIZE}.",
                    "pageSize",
                ),
            )
        }
        if (filter.fromEpochMs != null && filter.toEpochMs != null && filter.fromEpochMs > filter.toEpochMs) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Batas waktu awal tidak boleh melebihi batas waktu akhir.",
                    "fromEpochMs",
                ),
            )
        }
        return auditRepository.query(filter)
    }
}
