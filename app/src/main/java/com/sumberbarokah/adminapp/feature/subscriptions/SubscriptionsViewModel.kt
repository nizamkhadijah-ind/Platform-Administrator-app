package com.sumberbarokah.adminapp.feature.subscriptions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.usecase.plan.ObservePlansUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ActivateSubscriptionRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.ActivateSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ChangeSubscriptionPlanRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.ChangeSubscriptionPlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.EvaluateSubscriptionStatusesUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.GetSubscriptionDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ObserveSubscriptionsUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewSubscriptionRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionLifecyclePolicy
import com.sumberbarokah.adminapp.domain.usecase.subscription.TransitionSubscriptionStatusRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.TransitionSubscriptionStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.ObserveTenantsUseCase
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
class SubscriptionsViewModel @Inject constructor(
    private val observeSubscriptionsUseCase: ObserveSubscriptionsUseCase,
    private val observeProductsUseCase: ObserveProductsUseCase,
    private val observeTenantsUseCase: ObserveTenantsUseCase,
    private val observePlansUseCase: ObservePlansUseCase,
    private val getSubscriptionDetailUseCase: GetSubscriptionDetailUseCase,
    private val activateSubscriptionUseCase: ActivateSubscriptionUseCase,
    private val renewSubscriptionUseCase: RenewSubscriptionUseCase,
    private val changeSubscriptionPlanUseCase: ChangeSubscriptionPlanUseCase,
    private val transitionSubscriptionStatusUseCase: TransitionSubscriptionStatusUseCase,
    private val evaluateSubscriptionStatusesUseCase: EvaluateSubscriptionStatusesUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SubscriptionsUiState())
    val uiState: StateFlow<SubscriptionsUiState> = _uiState.asStateFlow()

    init {
        observeAllData()
    }

    private fun observeAllData() {
        viewModelScope.launch {
            combine(
                observeSubscriptionsUseCase(),
                observeProductsUseCase(),
                observeTenantsUseCase(),
                observePlansUseCase(),
            ) { subscriptions, products, tenants, plans ->
                DataSnapshot(subscriptions, products, tenants, plans)
            }
                .catch { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            listError = "Gagal memuat data subscription dari penyimpanan lokal.",
                        )
                    }
                }
                .collect { snapshot ->
                    _uiState.update { state ->
                        val filtered = applyFilters(
                            subscriptions = snapshot.subscriptions,
                            tenants = snapshot.tenants,
                            plans = snapshot.plans,
                            query = state.searchQuery,
                            productFilter = state.selectedProductFilter,
                            statusFilter = state.selectedStatusFilter,
                        )
                        state.copy(
                            isLoading = false,
                            allSubscriptions = snapshot.subscriptions,
                            filteredSubscriptions = filtered,
                            products = snapshot.products,
                            tenants = snapshot.tenants,
                            plans = snapshot.plans,
                            listError = null,
                        )
                    }
                    val selectedId = _uiState.value.selectedSubscriptionId
                    if (selectedId != null) {
                        if (snapshot.subscriptions.any { it.id == selectedId }) {
                            loadDetail(selectedId, showLoading = false)
                        } else {
                            clearSelection()
                        }
                    }
                }
        }
    }

    fun retryLoad() {
        _uiState.update { it.copy(isLoading = true, listError = null) }
        observeAllData()
    }

    fun evaluateTimeBasedStatuses() {
        if (_uiState.value.isEvaluating) return
        _uiState.update { it.copy(isEvaluating = true) }
        viewModelScope.launch {
            when (val res = evaluateSubscriptionStatusesUseCase()) {
                is DomainResult.Success -> {
                    val s = res.value
                    _uiState.update {
                        it.copy(
                            isEvaluating = false,
                            feedbackMessage = "Evaluasi selesai: ${s.transitionedToGraceCount} ke GRACE, ${s.transitionedToExpiredCount} ke EXPIRED, ${s.unchangedCount} tetap.",
                        )
                    }
                }
                is DomainResult.Failure -> _uiState.update {
                    it.copy(
                        isEvaluating = false,
                        feedbackMessage = res.error.message,
                    )
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                filteredSubscriptions = applyFilters(
                    state.allSubscriptions,
                    state.tenants,
                    state.plans,
                    query,
                    state.selectedProductFilter,
                    state.selectedStatusFilter,
                ),
            )
        }
    }

    fun updateProductFilter(productId: String?) {
        _uiState.update { state ->
            state.copy(
                selectedProductFilter = productId,
                filteredSubscriptions = applyFilters(
                    state.allSubscriptions,
                    state.tenants,
                    state.plans,
                    state.searchQuery,
                    productId,
                    state.selectedStatusFilter,
                ),
            )
        }
    }

    fun updateStatusFilter(status: SubscriptionStatus?) {
        _uiState.update { state ->
            state.copy(
                selectedStatusFilter = status,
                filteredSubscriptions = applyFilters(
                    state.allSubscriptions,
                    state.tenants,
                    state.plans,
                    state.searchQuery,
                    state.selectedProductFilter,
                    status,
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
                filteredSubscriptions = state.allSubscriptions,
            )
        }
    }

    fun selectSubscription(id: String) {
        _uiState.update {
            it.copy(
                selectedSubscriptionId = id,
                isDetailLoading = true,
                detailError = null,
            )
        }
        loadDetail(id, showLoading = true)
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(
                selectedSubscriptionId = null,
                selectedDetail = null,
                isDetailLoading = false,
                detailError = null,
            )
        }
    }

    fun refreshSelectedDetail() {
        val id = _uiState.value.selectedSubscriptionId ?: return
        loadDetail(id, showLoading = true)
    }

    private fun loadDetail(id: String, showLoading: Boolean) {
        viewModelScope.launch {
            if (showLoading) {
                _uiState.update { it.copy(isDetailLoading = true, detailError = null) }
            }
            when (val res = getSubscriptionDetailUseCase(id)) {
                is DomainResult.Success -> _uiState.update { state ->
                    if (state.selectedSubscriptionId != id) state
                    else state.copy(
                        selectedDetail = res.value,
                        isDetailLoading = false,
                        detailError = null,
                    )
                }
                is DomainResult.Failure -> _uiState.update { state ->
                    if (state.selectedSubscriptionId != id) state
                    else state.copy(
                        isDetailLoading = false,
                        detailError = res.error.message,
                    )
                }
            }
        }
    }

    fun openActivateDialog() {
        val eligibleTenant = _uiState.value.tenants.firstOrNull {
            it.customerModel == CustomerModel.STANDARD_SUBSCRIPTION
        }
        val initialPlan = eligibleTenant?.let { tenant ->
            _uiState.value.plans.firstOrNull {
                it.productId == tenant.productId && it.status == PlanStatus.ACTIVE
            }
        }
        val initialActivationType = if (initialPlan?.planType == com.sumberbarokah.adminapp.domain.model.PlanType.DEMO) {
            com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionActivationType.TRIAL
        } else {
            com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionActivationType.ADMIN_ADJUSTMENT
        }
        val preview = initialPlan?.let {
            (SubscriptionLifecyclePolicy.calculateInitialPeriod(it, System.currentTimeMillis()) as? DomainResult.Success)?.value
        }
        _uiState.update {
            it.copy(
                activateFormState = ActivateSubscriptionFormState(
                    selectedTenantId = eligibleTenant?.tenantId.orEmpty(),
                    selectedPlanIdRef = initialPlan?.id.orEmpty(),
                    activationType = initialActivationType,
                    preview = preview,
                ),
            )
        }
    }

    fun updateActivateForm(transform: (ActivateSubscriptionFormState) -> ActivateSubscriptionFormState) {
        _uiState.update { state ->
            val current = state.activateFormState ?: return@update state
            val updated = transform(current).copy(errorMessage = null)
            val selectedPlan = state.plans.firstOrNull { it.id == updated.selectedPlanIdRef }
            val preview = selectedPlan?.let {
                (SubscriptionLifecyclePolicy.calculateInitialPeriod(it, System.currentTimeMillis()) as? DomainResult.Success)?.value
            }
            state.copy(activateFormState = updated.copy(preview = preview))
        }
    }

    fun dismissActivateDialog() {
        _uiState.update { it.copy(activateFormState = null) }
    }

    fun submitActivateSubscription() {
        val form = _uiState.value.activateFormState ?: return
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = activateSubscriptionUseCase(
                ActivateSubscriptionRequest(
                    operationId = form.operationId,
                    tenantId = form.selectedTenantId,
                    planIdRef = form.selectedPlanIdRef,
                    activationType = form.activationType,
                    verifiedPaymentId = form.verifiedPaymentId,
                    reason = form.reason,
                    autoRenew = form.autoRenew,
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    val msg = if (result.value.idempotentReplay) {
                        "Aktivasi sudah pernah diproses (idempotent replay)."
                    } else {
                        "Subscription ${result.value.subscription.subscriptionId} berhasil diaktifkan."
                    }
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            activateFormState = null,
                            selectedSubscriptionId = result.value.subscription.id,
                            feedbackMessage = msg,
                        )
                    }
                    loadDetail(result.value.subscription.id, showLoading = false)
                }
                is DomainResult.Failure -> _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        activateFormState = form.copy(errorMessage = result.error.message),
                    )
                }
            }
        }
    }

    fun openRenewDialog(subscription: Subscription) {
        val plan = _uiState.value.plans.firstOrNull { it.id == subscription.planIdRef }
        val preview = plan?.let {
            (SubscriptionLifecyclePolicy.calculateRenewal(subscription, it, System.currentTimeMillis()) as? DomainResult.Success)?.value
        }
        _uiState.update {
            it.copy(
                renewDialogState = RenewSubscriptionDialogState(
                    subscription = subscription,
                    selectedPlanIdRef = subscription.planIdRef,
                    source = SubscriptionSource.ADMIN_ADJUSTMENT,
                    preview = preview,
                ),
            )
        }
    }

    fun updateRenewDialog(transform: (RenewSubscriptionDialogState) -> RenewSubscriptionDialogState) {
        _uiState.update { state ->
            val current = state.renewDialogState ?: return@update state
            val updated = transform(current).copy(errorMessage = null)
            val plan = state.plans.firstOrNull { it.id == updated.selectedPlanIdRef }
            val preview = plan?.let {
                (SubscriptionLifecyclePolicy.calculateRenewal(updated.subscription, it, System.currentTimeMillis()) as? DomainResult.Success)?.value
            }
            state.copy(renewDialogState = updated.copy(preview = preview))
        }
    }

    fun dismissRenewDialog() {
        _uiState.update { it.copy(renewDialogState = null) }
    }

    fun submitRenewSubscription() {
        val dialog = _uiState.value.renewDialogState ?: return
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = renewSubscriptionUseCase(
                RenewSubscriptionRequest(
                    operationId = dialog.operationId,
                    subscriptionInternalId = dialog.subscription.id,
                    planIdRef = dialog.selectedPlanIdRef,
                    source = dialog.source,
                    verifiedPaymentId = dialog.verifiedPaymentId,
                    reason = dialog.reason,
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    val msg = if (result.value.idempotentReplay) {
                        "Perpanjangan sudah pernah diproses (idempotent replay, durasi tidak digandakan)."
                    } else {
                        "Subscription ${result.value.subscription.subscriptionId} diperpanjang."
                    }
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            renewDialogState = null,
                            feedbackMessage = msg,
                        )
                    }
                    loadDetail(result.value.subscription.id, showLoading = false)
                }
                is DomainResult.Failure -> _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        renewDialogState = dialog.copy(errorMessage = result.error.message),
                    )
                }
            }
        }
    }

    fun openChangePlanDialog(subscription: Subscription, currentPlan: Plan?) {
        val candidate = _uiState.value.plans.firstOrNull {
            it.productId == subscription.productId &&
                it.status == PlanStatus.ACTIVE &&
                it.id != subscription.planIdRef
        }
        val state = ChangePlanDialogState(
            subscription = subscription,
            currentPlan = currentPlan,
            selectedNewPlanIdRef = candidate?.id.orEmpty(),
        )
        _uiState.update { it.copy(changePlanDialogState = computeChangePlanPreview(state, it.plans)) }
    }

    fun updateChangePlanDialog(transform: (ChangePlanDialogState) -> ChangePlanDialogState) {
        _uiState.update { state ->
            val current = state.changePlanDialogState ?: return@update state
            val updated = transform(current).copy(errorMessage = null)
            state.copy(changePlanDialogState = computeChangePlanPreview(updated, state.plans))
        }
    }

    fun dismissChangePlanDialog() {
        _uiState.update { it.copy(changePlanDialogState = null) }
    }

    fun submitChangePlan() {
        val dialog = _uiState.value.changePlanDialogState ?: return
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = changeSubscriptionPlanUseCase(
                ChangeSubscriptionPlanRequest(
                    subscriptionInternalId = dialog.subscription.id,
                    newPlanIdRef = dialog.selectedNewPlanIdRef,
                    recalculateExpiryFromStart = dialog.recalculateFromStart,
                    reason = dialog.reason,
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            changePlanDialogState = null,
                            feedbackMessage = "Paket subscription berhasil diubah (snapshot lisensi historis tidak berubah).",
                        )
                    }
                    loadDetail(result.value.id, showLoading = false)
                }
                is DomainResult.Failure -> _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        changePlanDialogState = dialog.copy(errorMessage = result.error.message),
                    )
                }
            }
        }
    }

    fun openTransitionDialog(subscription: Subscription, targetStatus: SubscriptionStatus) {
        _uiState.update {
            it.copy(
                transitionDialogState = TransitionStatusDialogState(
                    subscription = subscription,
                    targetStatus = targetStatus,
                ),
            )
        }
    }

    fun updateTransitionReason(reason: String) {
        _uiState.update { state ->
            val current = state.transitionDialogState ?: return@update state
            state.copy(transitionDialogState = current.copy(reason = reason, errorMessage = null))
        }
    }

    fun dismissTransitionDialog() {
        _uiState.update { it.copy(transitionDialogState = null) }
    }

    fun submitTransitionStatus() {
        val dialog = _uiState.value.transitionDialogState ?: return
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = transitionSubscriptionStatusUseCase(
                TransitionSubscriptionStatusRequest(
                    subscriptionInternalId = dialog.subscription.id,
                    targetStatus = dialog.targetStatus,
                    reason = dialog.reason,
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            transitionDialogState = null,
                            feedbackMessage = "Status subscription diubah menjadi ${result.value.status.name}.",
                        )
                    }
                    loadDetail(result.value.id, showLoading = false)
                }
                is DomainResult.Failure -> _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        transitionDialogState = dialog.copy(errorMessage = result.error.message),
                    )
                }
            }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    private fun computeChangePlanPreview(
        state: ChangePlanDialogState,
        plans: List<Plan>,
    ): ChangePlanDialogState {
        val newPlan = plans.firstOrNull { it.id == state.selectedNewPlanIdRef } ?: return state.copy(
            previewValidUntil = null,
            previewGraceUntil = null,
        )
        val validUntil = if (state.recalculateFromStart) {
            (SubscriptionLifecyclePolicy.calculateValidUntil(state.subscription.startedAt, newPlan) as? DomainResult.Success)?.value
        } else {
            state.subscription.validUntil
        }
        val graceUntil = validUntil?.let {
            (SubscriptionLifecyclePolicy.calculateGraceUntil(it, newPlan) as? DomainResult.Success)?.value
        }
        return state.copy(previewValidUntil = validUntil, previewGraceUntil = graceUntil)
    }

    private fun applyFilters(
        subscriptions: List<Subscription>,
        tenants: List<Tenant>,
        plans: List<Plan>,
        query: String,
        productFilter: String?,
        statusFilter: SubscriptionStatus?,
    ): List<Subscription> {
        val q = query.trim().lowercase()
        val tenantById = tenants.associateBy { it.tenantId }
        val planById = plans.associateBy { it.id }
        return subscriptions.filter { sub ->
            val matchProduct = productFilter == null || sub.productId == productFilter
            val matchStatus = statusFilter == null || sub.status == statusFilter
            val tenantName = tenantById[sub.tenantId]?.displayName.orEmpty().lowercase()
            val planCode = planById[sub.planIdRef]?.planId.orEmpty().lowercase()
            val matchQuery = q.isEmpty() ||
                sub.subscriptionId.lowercase().contains(q) ||
                sub.tenantId.lowercase().contains(q) ||
                sub.productId.lowercase().contains(q) ||
                tenantName.contains(q) ||
                planCode.contains(q)
            matchProduct && matchStatus && matchQuery
        }
    }

    private data class DataSnapshot(
        val subscriptions: List<Subscription>,
        val products: List<com.sumberbarokah.adminapp.domain.model.Product>,
        val tenants: List<Tenant>,
        val plans: List<Plan>,
    )
}
