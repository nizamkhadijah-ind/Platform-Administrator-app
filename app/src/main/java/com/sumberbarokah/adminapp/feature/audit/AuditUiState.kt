package com.sumberbarokah.adminapp.feature.audit

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import kotlin.math.max

enum class AuditTimeRangePreset(val durationMs: Long?) {
    ALL(null),
    LAST_24_HOURS(24L * 60L * 60L * 1000L),
    LAST_7_DAYS(7L * 24L * 60L * 60L * 1000L),
    LAST_30_DAYS(30L * 24L * 60L * 60L * 1000L),
}

data class AuditUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val events: List<AuditEvent> = emptyList(),
    val totalCount: Int = 0,
    val page: Int = 0,
    val pageSize: Int = DEFAULT_PAGE_SIZE,
    val searchQuery: String = "",
    val entityTypeFilter: String? = null,
    val actionFilter: String? = null,
    val outcomeFilter: AuditOutcome? = null,
    val timeRangePreset: AuditTimeRangePreset = AuditTimeRangePreset.ALL,
    val customFromEpochMs: Long? = null,
    val customToEpochMs: Long? = null,
    val availableEntityTypes: List<String> = emptyList(),
    val availableActions: List<String> = emptyList(),
    val selectedEventId: String? = null,
) {
    val selectedEvent: AuditEvent?
        get() = selectedEventId?.let { id -> events.firstOrNull { it.id == id } }

    val totalPages: Int
        get() = if (totalCount == 0) 1 else ((totalCount - 1) / max(1, pageSize)) + 1

    val hasPreviousPage: Boolean
        get() = page > 0

    val hasNextPage: Boolean
        get() = (page + 1) * pageSize < totalCount

    val hasActiveFilters: Boolean
        get() = searchQuery.isNotBlank() ||
            entityTypeFilter != null ||
            actionFilter != null ||
            outcomeFilter != null ||
            timeRangePreset != AuditTimeRangePreset.ALL ||
            customFromEpochMs != null ||
            customToEpochMs != null

    companion object {
        const val DEFAULT_PAGE_SIZE = 20
    }
}
