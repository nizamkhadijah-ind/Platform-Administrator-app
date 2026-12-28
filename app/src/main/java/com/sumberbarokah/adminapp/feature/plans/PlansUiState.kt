package com.sumberbarokah.adminapp.feature.plans

import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.usecase.plan.PlanDetail

data class PlanFormState(
    val editingId: String? = null,
    val productId: String = "",
    val planId: String = "",
    val name: String = "",
    val priceAmountText: String = "",
    val currency: String = "IDR",
    val durationDaysText: String = "",
    val planType: PlanType = PlanType.SUBSCRIPTION,
    val graceDaysText: String = "0",
    val maxDevicesText: String = "",
    val reason: String = "",
    val errorMessage: String? = null,
) {
    val isEditing: Boolean get() = editingId != null
}

data class EntitlementFormState(
    val planIdRef: String,
    val editingEntitlement: PlanEntitlement? = null,
    val key: String = "",
    val value: String = "",
    val reason: String = "",
    val errorMessage: String? = null,
) {
    val isEditing: Boolean get() = editingEntitlement != null
}

enum class PlanConfirmActionType {
    ACTIVATE,
    DEACTIVATE,
    DELETE_UNUSED,
    REMOVE_ENTITLEMENT,
}

data class PlanConfirmDialogState(
    val type: PlanConfirmActionType,
    val targetId: String,
    val targetLabel: String,
    val reason: String = "",
    val errorMessage: String? = null,
)

data class PlansUiState(
    val isLoading: Boolean = true,
    val allPlans: List<Plan> = emptyList(),
    val filteredPlans: List<Plan> = emptyList(),
    val products: List<Product> = emptyList(),
    val searchQuery: String = "",
    val selectedProductFilter: String? = null,
    val selectedStatusFilter: PlanStatus? = null,
    val selectedPlanId: String? = null,
    val selectedDetail: PlanDetail? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val listError: String? = null,
    val isSubmitting: Boolean = false,
    val feedbackMessage: String? = null,
    val planFormState: PlanFormState? = null,
    val entitlementFormState: EntitlementFormState? = null,
    val confirmDialogState: PlanConfirmDialogState? = null,
) {
    val hasActiveFilter: Boolean
        get() = searchQuery.isNotBlank() || selectedProductFilter != null || selectedStatusFilter != null
}
