package com.sumberbarokah.adminapp.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.DashboardRepository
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
 * ViewModel Dashboard (T13) — sepenuhnya READ-ONLY.
 *
 * Seluruh metrik dihitung langsung dari agregasi database lokal Room melalui DashboardRepository.
 * Tidak melakukan mutasi data bisnis maupun menampilkan status sinkronisasi server.
 */
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val dashboardRepository: DashboardRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        loadJob = viewModelScope.launch {
            try {
                when (val result = dashboardRepository.getSummary(recentAuditLimit = RECENT_AUDIT_LIMIT)) {
                    is DomainResult.Success -> _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = null,
                            summary = result.value,
                        )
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

    companion object {
        const val RECENT_AUDIT_LIMIT = 3
    }
}
