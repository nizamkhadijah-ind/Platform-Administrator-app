package com.sumberbarokah.adminapp.feature.audit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.QueryAuditEvents
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel Audit UI (T13) — sepenuhnya READ-ONLY.
 *
 * Menggunakan QueryAuditEvents yang sudah tersedia dari T03 tanpa membuat layanan audit kedua.
 * Tidak menyediakan fungsi edit, hapus, atau manipulasi event audit.
 */
@HiltViewModel
class AuditViewModel @Inject constructor(
    private val queryAuditEvents: QueryAuditEvents,
    private val auditRepository: AuditRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuditUiState())
    val uiState: StateFlow<AuditUiState> = _uiState.asStateFlow()

    private var clockEpochMs: () -> Long = System::currentTimeMillis
    private var queryJob: Job? = null
    private var optionsJob: Job? = null

    init {
        refreshAll()
    }

    internal fun overrideClockForTesting(clock: () -> Long) {
        clockEpochMs = clock
    }

    fun refreshAll() {
        loadFilterOptions()
        executeQuery(pageOverride = _uiState.value.page)
    }

    fun retryLoad() {
        refreshAll()
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, page = 0) }
        executeQuery(pageOverride = 0)
    }

    fun updateEntityTypeFilter(entityType: String?) {
        _uiState.update { it.copy(entityTypeFilter = entityType, page = 0) }
        executeQuery(pageOverride = 0)
    }

    fun updateActionFilter(action: String?) {
        _uiState.update { it.copy(actionFilter = action, page = 0) }
        executeQuery(pageOverride = 0)
    }

    fun updateOutcomeFilter(outcome: AuditOutcome?) {
        _uiState.update { it.copy(outcomeFilter = outcome, page = 0) }
        executeQuery(pageOverride = 0)
    }

    fun updateTimeRangePreset(preset: AuditTimeRangePreset) {
        _uiState.update {
            it.copy(
                timeRangePreset = preset,
                customFromEpochMs = null,
                customToEpochMs = null,
                page = 0,
            )
        }
        executeQuery(pageOverride = 0)
    }

    fun updateCustomTimeRange(fromEpochMs: Long?, toEpochMs: Long?) {
        _uiState.update {
            it.copy(
                timeRangePreset = AuditTimeRangePreset.ALL,
                customFromEpochMs = fromEpochMs,
                customToEpochMs = toEpochMs,
                page = 0,
            )
        }
        executeQuery(pageOverride = 0)
    }

    fun clearAllFilters() {
        _uiState.update {
            it.copy(
                searchQuery = "",
                entityTypeFilter = null,
                actionFilter = null,
                outcomeFilter = null,
                timeRangePreset = AuditTimeRangePreset.ALL,
                customFromEpochMs = null,
                customToEpochMs = null,
                page = 0,
            )
        }
        executeQuery(pageOverride = 0)
    }

    fun nextPage() {
        val current = _uiState.value
        if (!current.hasNextPage || current.isLoading) return
        executeQuery(pageOverride = current.page + 1)
    }

    fun previousPage() {
        val current = _uiState.value
        if (!current.hasPreviousPage || current.isLoading) return
        executeQuery(pageOverride = current.page - 1)
    }

    fun selectEvent(eventId: String) {
        _uiState.update { it.copy(selectedEventId = eventId) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedEventId = null) }
    }

    private fun loadFilterOptions() {
        optionsJob?.cancel()
        optionsJob = viewModelScope.launch {
            try {
                val entityTypes = when (val res = auditRepository.getDistinctEntityTypes()) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> emptyList()
                }
                val actions = when (val res = auditRepository.getDistinctActions()) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> emptyList()
                }
                _uiState.update {
                    it.copy(
                        availableEntityTypes = entityTypes,
                        availableActions = actions,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    private fun executeQuery(pageOverride: Int) {
        queryJob?.cancel()
        val snapshot = _uiState.value
        val (fromEpochMs, toEpochMs) = resolveTimeBounds(snapshot)

        val filter = AuditQueryFilter(
            entityType = snapshot.entityTypeFilter,
            action = snapshot.actionFilter,
            outcome = snapshot.outcomeFilter,
            fromEpochMs = fromEpochMs,
            toEpochMs = toEpochMs,
            queryText = snapshot.searchQuery.trim().takeIf { it.isNotEmpty() },
            page = pageOverride,
            pageSize = snapshot.pageSize,
        )

        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        queryJob = viewModelScope.launch {
            try {
                when (val result = queryAuditEvents(filter)) {
                    is DomainResult.Success -> {
                        val pageResult = result.value
                        _uiState.update { current ->
                            val keepSelection = current.selectedEventId?.takeIf { id ->
                                pageResult.items.any { it.id == id }
                            }
                            current.copy(
                                isLoading = false,
                                errorMessage = null,
                                events = pageResult.items,
                                totalCount = pageResult.totalCount,
                                page = pageResult.page,
                                pageSize = pageResult.pageSize,
                                selectedEventId = keepSelection,
                            )
                        }
                    }
                    is DomainResult.Failure -> _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = result.error.message,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    private fun resolveTimeBounds(state: AuditUiState): Pair<Long?, Long?> {
        if (state.customFromEpochMs != null || state.customToEpochMs != null) {
            return state.customFromEpochMs to state.customToEpochMs
        }
        val duration = state.timeRangePreset.durationMs ?: return null to null
        val now = clockEpochMs()
        return (now - duration).coerceAtLeast(0L) to now
    }
}
