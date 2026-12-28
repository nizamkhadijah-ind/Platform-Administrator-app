package com.sumberbarokah.adminapp.feature.plans

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.usecase.plan.AddPlanEntitlementRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.CreatePlanRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.CreatePlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.DeleteUnusedPlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.GetPlanDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.ManagePlanEntitlementsUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.ObservePlansUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.RemovePlanEntitlementRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.SetPlanStatusRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.SetPlanStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanEntitlementRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlansViewModel @Inject constructor(
    private val observePlansUseCase: ObservePlansUseCase,
    private val observeProductsUseCase: ObserveProductsUseCase,
    private val getPlanDetailUseCase: GetPlanDetailUseCase,
    private val createPlanUseCase: CreatePlanUseCase,
    private val updatePlanUseCase: UpdatePlanUseCase,
    private val setPlanStatusUseCase: SetPlanStatusUseCase,
    private val deleteUnusedPlanUseCase: DeleteUnusedPlanUseCase,
    private val managePlanEntitlementsUseCase: ManagePlanEntitlementsUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlansUiState())
    val uiState: StateFlow<PlansUiState> = _uiState.asStateFlow()

    init {
        observeCatalog()
    }

    private fun observeCatalog() {
        viewModelScope.launch {
            combine(
                observePlansUseCase(),
                observeProductsUseCase(),
            ) { plans, products -> plans to products }
                .catch { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            listError = "Gagal memuat daftar paket dari penyimpanan lokal.",
                        )
                    }
                }
                .collect { (plans, products) ->
                    _uiState.update { state ->
                        val filtered = applyFilters(
                            plans = plans,
                            query = state.searchQuery,
                            productFilter = state.selectedProductFilter,
                            statusFilter = state.selectedStatusFilter,
                        )
                        state.copy(
                            isLoading = false,
                            allPlans = plans,
                            filteredPlans = filtered,
                            products = products,
                            listError = null,
                        )
                    }
                    val currentSelected = _uiState.value.selectedPlanId
                    if (currentSelected != null) {
                        val stillExists = plans.any { it.id == currentSelected }
                        if (stillExists) {
                            loadDetail(currentSelected, showLoading = false)
                        } else {
                            clearSelection()
                        }
                    }
                }
        }
    }

    fun retryLoad() {
        _uiState.update { it.copy(isLoading = true, listError = null) }
        observeCatalog()
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                filteredPlans = applyFilters(
                    plans = state.allPlans,
                    query = query,
                    productFilter = state.selectedProductFilter,
                    statusFilter = state.selectedStatusFilter,
                ),
            )
        }
    }

    fun updateProductFilter(productId: String?) {
        _uiState.update { state ->
            state.copy(
                selectedProductFilter = productId,
                filteredPlans = applyFilters(
                    plans = state.allPlans,
                    query = state.searchQuery,
                    productFilter = productId,
                    statusFilter = state.selectedStatusFilter,
                ),
            )
        }
    }

    fun updateStatusFilter(status: PlanStatus?) {
        _uiState.update { state ->
            state.copy(
                selectedStatusFilter = status,
                filteredPlans = applyFilters(
                    plans = state.allPlans,
                    query = state.searchQuery,
                    productFilter = state.selectedProductFilter,
                    statusFilter = status,
                ),
            )
        }
    }

    fun clearAllFilters() {
        _uiState.update { state ->
            state.copy(
                searchQuery = "",
                selectedProductFilter = null,
                selectedStatusFilter = null,
                filteredPlans = state.allPlans,
            )
        }
    }

    fun selectPlan(id: String) {
        _uiState.update {
            it.copy(
                selectedPlanId = id,
                isDetailLoading = true,
                detailError = null,
            )
        }
        loadDetail(id, showLoading = true)
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(
                selectedPlanId = null,
                selectedDetail = null,
                isDetailLoading = false,
                detailError = null,
            )
        }
    }

    fun refreshSelectedDetail() {
        val id = _uiState.value.selectedPlanId ?: return
        loadDetail(id, showLoading = true)
    }

    private fun loadDetail(id: String, showLoading: Boolean) {
        viewModelScope.launch {
            if (showLoading) {
                _uiState.update { it.copy(isDetailLoading = true, detailError = null) }
            }
            when (val res = getPlanDetailUseCase(id)) {
                is DomainResult.Success -> _uiState.update { state ->
                    if (state.selectedPlanId != id) state
                    else state.copy(
                        selectedDetail = res.value,
                        isDetailLoading = false,
                        detailError = null,
                    )
                }
                is DomainResult.Failure -> _uiState.update { state ->
                    if (state.selectedPlanId != id) state
                    else state.copy(
                        isDetailLoading = false,
                        detailError = res.error.message,
                    )
                }
            }
        }
    }

    fun openCreatePlanDialog() {
        val defaultProduct = _uiState.value.selectedProductFilter
            ?: _uiState.value.products.firstOrNull()?.productId.orEmpty()
        _uiState.update {
            it.copy(
                planFormState = PlanFormState(
                    productId = defaultProduct,
                    currency = "IDR",
                    graceDaysText = "0",
                    planType = PlanType.SUBSCRIPTION,
                ),
            )
        }
    }

    fun openEditPlanDialog(plan: Plan) {
        _uiState.update {
            it.copy(
                planFormState = PlanFormState(
                    editingId = plan.id,
                    productId = plan.productId,
                    planId = plan.planId,
                    name = plan.name,
                    priceAmountText = plan.priceAmount.toString(),
                    currency = plan.currency,
                    durationDaysText = plan.durationDays?.toString().orEmpty(),
                    planType = plan.planType,
                    graceDaysText = plan.graceDays.toString(),
                    maxDevicesText = plan.maxDevices?.toString().orEmpty(),
                ),
            )
        }
    }

    fun updatePlanForm(transform: (PlanFormState) -> PlanFormState) {
        _uiState.update { state ->
            val form = state.planFormState ?: return@update state
            state.copy(planFormState = transform(form).copy(errorMessage = null))
        }
    }

    fun dismissPlanForm() {
        _uiState.update { it.copy(planFormState = null) }
    }

    fun submitPlanForm() {
        val form = _uiState.value.planFormState ?: return
        if (_uiState.value.isSubmitting) return

        val priceAmount = form.priceAmountText.trim().toLongOrNull()
        if (priceAmount == null) {
            _uiState.update {
                it.copy(planFormState = form.copy(errorMessage = "Harga paket harus berupa angka bulat Rupiah yang valid."))
            }
            return
        }
        val graceDays = form.graceDaysText.trim().toIntOrNull()
        if (graceDays == null) {
            _uiState.update {
                it.copy(planFormState = form.copy(errorMessage = "Grace days harus berupa angka bulat >= 0."))
            }
            return
        }
        val durationDaysText = form.durationDaysText.trim()
        val durationDays = if (durationDaysText.isEmpty()) {
            null
        } else {
            durationDaysText.toIntOrNull() ?: run {
                _uiState.update {
                    it.copy(planFormState = form.copy(errorMessage = "Durasi hari harus berupa angka bulat positif."))
                }
                return
            }
        }
        val maxDevicesText = form.maxDevicesText.trim()
        val maxDevices = if (maxDevicesText.isEmpty()) {
            null
        } else {
            maxDevicesText.toIntOrNull() ?: run {
                _uiState.update {
                    it.copy(planFormState = form.copy(errorMessage = "Batas max_devices harus berupa angka bulat positif."))
                }
                return
            }
        }

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = if (form.isEditing) {
                updatePlanUseCase(
                    UpdatePlanRequest(
                        id = form.editingId!!,
                        name = form.name,
                        priceAmount = priceAmount,
                        currency = form.currency,
                        durationDays = durationDays,
                        planType = form.planType,
                        graceDays = graceDays,
                        maxDevices = maxDevices,
                        reason = form.reason,
                    ),
                )
            } else {
                createPlanUseCase(
                    CreatePlanRequest(
                        productId = form.productId,
                        planId = form.planId,
                        name = form.name,
                        priceAmount = priceAmount,
                        currency = form.currency,
                        durationDays = durationDays,
                        planType = form.planType,
                        graceDays = graceDays,
                        maxDevices = maxDevices,
                    ),
                )
            }
            when (result) {
                is DomainResult.Success -> {
                    val savedPlan = result.value
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            planFormState = null,
                            selectedPlanId = savedPlan.id,
                            feedbackMessage = if (form.isEditing) {
                                "Paket ${savedPlan.planId} berhasil diperbarui (snapshot lisensi lama tetap immutable)."
                            } else {
                                "Paket ${savedPlan.planId} berhasil dibuat."
                            },
                        )
                    }
                    loadDetail(savedPlan.id, showLoading = false)
                }
                is DomainResult.Failure -> _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        planFormState = form.copy(errorMessage = result.error.message),
                    )
                }
            }
        }
    }

    fun openAddEntitlementDialog(planIdRef: String) {
        _uiState.update {
            it.copy(entitlementFormState = EntitlementFormState(planIdRef = planIdRef))
        }
    }

    fun openEditEntitlementDialog(entitlement: PlanEntitlement) {
        _uiState.update {
            it.copy(
                entitlementFormState = EntitlementFormState(
                    planIdRef = entitlement.planIdRef,
                    editingEntitlement = entitlement,
                    key = entitlement.entitlementKey,
                    value = entitlement.entitlementValue,
                ),
            )
        }
    }

    fun updateEntitlementForm(transform: (EntitlementFormState) -> EntitlementFormState) {
        _uiState.update { state ->
            val form = state.entitlementFormState ?: return@update state
            state.copy(entitlementFormState = transform(form).copy(errorMessage = null))
        }
    }

    fun dismissEntitlementForm() {
        _uiState.update { it.copy(entitlementFormState = null) }
    }

    fun submitEntitlementForm() {
        val form = _uiState.value.entitlementFormState ?: return
        if (_uiState.value.isSubmitting) return

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = if (form.isEditing) {
                managePlanEntitlementsUseCase.update(
                    UpdatePlanEntitlementRequest(
                        entitlementId = form.editingEntitlement!!.id,
                        entitlementValue = form.value,
                        reason = form.reason,
                    ),
                )
            } else {
                managePlanEntitlementsUseCase.add(
                    AddPlanEntitlementRequest(
                        planIdRef = form.planIdRef,
                        entitlementKey = form.key,
                        entitlementValue = form.value,
                        reason = form.reason,
                    ),
                )
            }
            when (result) {
                is DomainResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            entitlementFormState = null,
                            feedbackMessage = if (form.isEditing) {
                                "Entitlement '${result.value.entitlementKey}' diperbarui."
                            } else {
                                "Entitlement '${result.value.entitlementKey}' ditambahkan."
                            },
                        )
                    }
                    loadDetail(form.planIdRef, showLoading = false)
                }
                is DomainResult.Failure -> _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        entitlementFormState = form.copy(errorMessage = result.error.message),
                    )
                }
            }
        }
    }

    fun requestPlanStatusChange(plan: Plan, targetStatus: PlanStatus) {
        val type = if (targetStatus == PlanStatus.ACTIVE) {
            PlanConfirmActionType.ACTIVATE
        } else {
            PlanConfirmActionType.DEACTIVATE
        }
        _uiState.update {
            it.copy(
                confirmDialogState = PlanConfirmDialogState(
                    type = type,
                    targetId = plan.id,
                    targetLabel = plan.planId,
                ),
            )
        }
    }

    fun requestDeleteUnusedPlan(plan: Plan) {
        _uiState.update {
            it.copy(
                confirmDialogState = PlanConfirmDialogState(
                    type = PlanConfirmActionType.DELETE_UNUSED,
                    targetId = plan.id,
                    targetLabel = plan.planId,
                ),
            )
        }
    }

    fun requestRemoveEntitlement(entitlement: PlanEntitlement) {
        _uiState.update {
            it.copy(
                confirmDialogState = PlanConfirmDialogState(
                    type = PlanConfirmActionType.REMOVE_ENTITLEMENT,
                    targetId = entitlement.id,
                    targetLabel = entitlement.entitlementKey,
                ),
            )
        }
    }

    fun updateConfirmReason(reason: String) {
        _uiState.update { state ->
            val dialog = state.confirmDialogState ?: return@update state
            state.copy(confirmDialogState = dialog.copy(reason = reason, errorMessage = null))
        }
    }

    fun dismissConfirmDialog() {
        _uiState.update { it.copy(confirmDialogState = null) }
    }

    fun confirmDialogAction() {
        val dialog = _uiState.value.confirmDialogState ?: return
        if (_uiState.value.isSubmitting) return

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            when (dialog.type) {
                PlanConfirmActionType.ACTIVATE, PlanConfirmActionType.DEACTIVATE -> {
                    val newStatus = if (dialog.type == PlanConfirmActionType.ACTIVATE) {
                        PlanStatus.ACTIVE
                    } else {
                        PlanStatus.INACTIVE
                    }
                    when (val res = setPlanStatusUseCase(SetPlanStatusRequest(dialog.targetId, newStatus, dialog.reason))) {
                        is DomainResult.Success -> {
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    confirmDialogState = null,
                                    feedbackMessage = "Status paket ${res.value.planId} diubah menjadi ${res.value.status.name}.",
                                )
                            }
                            loadDetail(dialog.targetId, showLoading = false)
                        }
                        is DomainResult.Failure -> _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                confirmDialogState = dialog.copy(errorMessage = res.error.message),
                            )
                        }
                    }
                }
                PlanConfirmActionType.DELETE_UNUSED -> {
                    when (val res = deleteUnusedPlanUseCase(dialog.targetId, dialog.reason)) {
                        is DomainResult.Success -> {
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    confirmDialogState = null,
                                    selectedPlanId = null,
                                    selectedDetail = null,
                                    feedbackMessage = "Paket ${dialog.targetLabel} berhasil dihapus.",
                                )
                            }
                        }
                        is DomainResult.Failure -> _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                confirmDialogState = dialog.copy(errorMessage = res.error.message),
                            )
                        }
                    }
                }
                PlanConfirmActionType.REMOVE_ENTITLEMENT -> {
                    val activePlanId = _uiState.value.selectedPlanId
                    when (val res = managePlanEntitlementsUseCase.remove(RemovePlanEntitlementRequest(dialog.targetId, dialog.reason))) {
                        is DomainResult.Success -> {
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    confirmDialogState = null,
                                    feedbackMessage = "Entitlement '${dialog.targetLabel}' dihapus.",
                                )
                            }
                            if (activePlanId != null) loadDetail(activePlanId, showLoading = false)
                        }
                        is DomainResult.Failure -> _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                confirmDialogState = dialog.copy(errorMessage = res.error.message),
                            )
                        }
                    }
                }
            }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    private fun applyFilters(
        plans: List<Plan>,
        query: String,
        productFilter: String?,
        statusFilter: PlanStatus?,
    ): List<Plan> {
        val trimmedQuery = query.trim().lowercase()
        return plans.filter { plan ->
            val matchProduct = productFilter == null || plan.productId == productFilter
            val matchStatus = statusFilter == null || plan.status == statusFilter
            val matchQuery = trimmedQuery.isEmpty() ||
                plan.planId.lowercase().contains(trimmedQuery) ||
                plan.name.lowercase().contains(trimmedQuery) ||
                plan.productId.lowercase().contains(trimmedQuery)
            matchProduct && matchStatus && matchQuery
        }
    }
}
