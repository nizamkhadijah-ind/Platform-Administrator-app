package com.sumberbarokah.adminapp.feature.dashboard

import com.sumberbarokah.adminapp.domain.model.DashboardSummary

data class DashboardUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val summary: DashboardSummary? = null,
)
