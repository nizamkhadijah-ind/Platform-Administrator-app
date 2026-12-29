package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DashboardSummary
import com.sumberbarokah.adminapp.domain.model.DomainResult

/**
 * Kontrak agregasi read-only Dashboard dari database lokal.
 * Tidak menyediakan operasi mutasi data bisnis maupun sinkronisasi server.
 */
interface DashboardRepository {
    suspend fun getSummary(recentAuditLimit: Int = DEFAULT_RECENT_AUDIT_LIMIT): DomainResult<DashboardSummary>

    companion object {
        const val DEFAULT_RECENT_AUDIT_LIMIT: Int = 5
    }
}
