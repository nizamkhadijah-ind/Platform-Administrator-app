package com.sumberbarokah.adminapp.feature.tenants

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.ChangeTenantStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.GetTenantDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.ObserveTenantsUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.UpdateTenantMetadataRequest
import com.sumberbarokah.adminapp.domain.usecase.tenant.UpdateTenantMetadataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel Tenant Registry (T06).
 *
 * Sengaja TIDAK menyuntikkan atau mengekspos `CreateOrResolveTenantFromProductRequestUseCase`:
 * pembuatan/resolve tenant hanya boleh dipanggil oleh alur QR Request tervalidasi pada T12.
 */
@HiltViewModel
class TenantsViewModel @Inject constructor(
    private val observeTenantsUseCase: ObserveTenantsUseCase,
    private val observeProductsUseCase: ObserveProductsUseCase,
    private val getTenantDetailUseCase: GetTenantDetailUseCase,
    private val changeTenantStatusUseCase: ChangeTenantStatusUseCase,
    private val updateTenantMetadataUseCase: UpdateTenantMetadataUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TenantsUiState())
    val uiState: StateFlow<TenantsUiState> = _uiState.asStateFlow()

    private var observeJob: Job? = null
    private var detailJob: Job? = null

    init {
        startObserving()
    }

    fun retryLoad() {
        startObserving()
    }

    private fun startObserving() {
        observeJob?.cancel()
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        observeJob = viewModelScope.launch {
            combine(
                observeTenantsUseCase(),
                observeProductsUseCase(),
            ) { tenants, products -> tenants to products }
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadError = "Gagal memuat daftar tenant dari penyimpanan lokal.",
                        )
                    }
                }
                .collect { (tenants, products) ->
                    val currentSelectedId = _uiState.value.selectedCentralBusinessId
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadError = null,
                            allTenants = tenants,
                            availableProducts = products,
                        )
                    }
                    if (currentSelectedId != null) {
                        if (tenants.any { it.id == currentSelectedId }) {
                            loadTenantDetail(currentSelectedId)
                        } else {
                            clearSelection()
                        }
                    }
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun updateProductFilter(productId: String?) {
        _uiState.update { it.copy(productFilter = productId) }
    }

    fun updateCustomerModelFilter(model: CustomerModel?) {
        _uiState.update { it.copy(customerModelFilter = model) }
    }

    fun updateStatusFilter(status: TenantStatus?) {
        _uiState.update { it.copy(statusFilter = status) }
    }

    fun clearAllFilters() {
        _uiState.update {
            it.copy(
                searchQuery = "",
                productFilter = null,
                customerModelFilter = null,
                statusFilter = null,
            )
        }
    }

    fun selectTenant(centralBusinessId: String) {
        _uiState.update {
            it.copy(
                selectedCentralBusinessId = centralBusinessId,
                isDetailLoading = true,
                detailError = null,
            )
        }
        loadTenantDetail(centralBusinessId)
    }

    fun clearSelection() {
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedCentralBusinessId = null,
                selectedDetail = null,
                isDetailLoading = false,
                detailError = null,
            )
        }
    }

    fun refreshSelectedDetail() {
        val selectedId = _uiState.value.selectedCentralBusinessId ?: return
        loadTenantDetail(selectedId)
    }

    private fun loadTenantDetail(centralBusinessId: String) {
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            _uiState.update { it.copy(isDetailLoading = true, detailError = null) }
            try {
                when (val result = getTenantDetailUseCase(centralBusinessId)) {
                    is DomainResult.Success -> _uiState.update {
                        it.copy(
                            selectedCentralBusinessId = result.value.tenant.id,
                            selectedDetail = result.value,
                            isDetailLoading = false,
                            detailError = null,
                        )
                    }
                    is DomainResult.Failure -> _uiState.update {
                        it.copy(
                            isDetailLoading = false,
                            detailError = result.error.message,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    fun requestStatusChange(tenant: Tenant, targetStatus: TenantStatus) {
        _uiState.update {
            it.copy(
                statusConfirmState = TenantStatusConfirmState(
                    tenant = tenant,
                    targetStatus = targetStatus,
                ),
            )
        }
    }

    fun updateStatusReason(reason: String) {
        _uiState.update { state ->
            state.copy(
                statusConfirmState = state.statusConfirmState?.copy(
                    reason = reason,
                    errorMessage = null,
                ),
            )
        }
    }

    fun dismissStatusDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(statusConfirmState = null) }
    }

    fun confirmStatusChange() {
        val currentState = _uiState.value
        val confirm = currentState.statusConfirmState ?: return
        if (currentState.isSubmitting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            try {
                when (
                    val result = changeTenantStatusUseCase(
                        centralBusinessId = confirm.tenant.id,
                        targetStatus = confirm.targetStatus,
                        reason = confirm.reason,
                    )
                ) {
                    is DomainResult.Success -> {
                        _uiState.update {
                            it.copy(
                                statusConfirmState = null,
                                feedbackMessage = "Status tenant ${result.value.displayName} diubah ke ${result.value.status.name}.",
                            )
                        }
                        loadTenantDetail(result.value.id)
                    }
                    is DomainResult.Failure -> _uiState.update { state ->
                        state.copy(
                            statusConfirmState = state.statusConfirmState?.copy(
                                errorMessage = result.error.message,
                            ),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                _uiState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun openEditMetadata() {
        val tenant = _uiState.value.selectedDetail?.tenant ?: return
        _uiState.update {
            it.copy(
                editMetadataState = TenantMetadataEditState(
                    centralBusinessId = tenant.id,
                    tenantIdReadOnly = tenant.tenantId,
                    productIdReadOnly = tenant.productId,
                    displayName = tenant.displayName,
                    ownerName = tenant.ownerName.orEmpty(),
                    contactPhone = tenant.contactPhone.orEmpty(),
                    email = tenant.email.orEmpty(),
                    businessReference = tenant.businessReference.orEmpty(),
                    notes = tenant.notes.orEmpty(),
                ),
            )
        }
    }

    fun updateEditMetadata(transform: (TenantMetadataEditState) -> TenantMetadataEditState) {
        _uiState.update { state ->
            val current = state.editMetadataState ?: return@update state
            state.copy(
                editMetadataState = transform(current).copy(fieldError = null, errorField = null),
            )
        }
    }

    fun dismissEditMetadata() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(editMetadataState = null) }
    }

    fun submitEditMetadata() {
        val currentState = _uiState.value
        val edit = currentState.editMetadataState ?: return
        if (currentState.isSubmitting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            try {
                when (
                    val result = updateTenantMetadataUseCase(
                        UpdateTenantMetadataRequest(
                            centralBusinessId = edit.centralBusinessId,
                            displayName = edit.displayName,
                            ownerName = edit.ownerName,
                            contactPhone = edit.contactPhone,
                            email = edit.email,
                            businessReference = edit.businessReference,
                            notes = edit.notes,
                            reason = edit.reason,
                        ),
                    )
                ) {
                    is DomainResult.Success -> {
                        _uiState.update {
                            it.copy(
                                editMetadataState = null,
                                feedbackMessage = "Metadata tenant ${result.value.displayName} berhasil diperbarui.",
                            )
                        }
                        loadTenantDetail(result.value.id)
                    }
                    is DomainResult.Failure -> _uiState.update { state ->
                        state.copy(
                            editMetadataState = state.editMetadataState?.copy(
                                fieldError = result.error.message,
                                errorField = result.error.field,
                            ),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                _uiState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }
}
