package com.sumberbarokah.adminapp.feature.products

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.usecase.product.CreateProductRequest
import com.sumberbarokah.adminapp.domain.usecase.product.CreateProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.DeleteProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.GetProductDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.SetProductStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.UpdateProductRequest
import com.sumberbarokah.adminapp.domain.usecase.product.UpdateProductUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProductsViewModel @Inject constructor(
    private val observeProductsUseCase: ObserveProductsUseCase,
    private val getProductDetailUseCase: GetProductDetailUseCase,
    private val createProductUseCase: CreateProductUseCase,
    private val updateProductUseCase: UpdateProductUseCase,
    private val setProductStatusUseCase: SetProductStatusUseCase,
    private val deleteProductUseCase: DeleteProductUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProductsUiState())
    val uiState: StateFlow<ProductsUiState> = _uiState.asStateFlow()

    private var observeJob: Job? = null
    private var detailJob: Job? = null

    init {
        startObservingProducts()
    }

    fun retryLoad() {
        startObservingProducts()
    }

    private fun startObservingProducts() {
        observeJob?.cancel()
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        observeJob = viewModelScope.launch {
            observeProductsUseCase()
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadError = "Gagal memuat daftar produk dari penyimpanan lokal.",
                        )
                    }
                }
                .collect { products ->
                    val currentSelectedId = _uiState.value.selectedProductId
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadError = null,
                            allProducts = products,
                        )
                    }
                    if (currentSelectedId != null) {
                        val stillExists = products.any { it.productId == currentSelectedId }
                        if (stillExists) {
                            loadProductDetail(currentSelectedId)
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

    fun updateStatusFilter(filter: ProductStatusFilter) {
        _uiState.update { it.copy(statusFilter = filter) }
    }

    fun selectProduct(productId: String) {
        _uiState.update {
            it.copy(
                selectedProductId = productId,
                isDetailLoading = true,
                detailError = null,
            )
        }
        loadProductDetail(productId)
    }

    fun clearSelection() {
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedProductId = null,
                selectedDetail = null,
                isDetailLoading = false,
                detailError = null,
            )
        }
    }

    fun refreshSelectedDetail() {
        val selectedId = _uiState.value.selectedProductId ?: return
        loadProductDetail(selectedId)
    }

    private fun loadProductDetail(productId: String) {
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            _uiState.update { it.copy(isDetailLoading = true, detailError = null) }
            try {
                when (val result = getProductDetailUseCase(productId)) {
                    is DomainResult.Success -> _uiState.update {
                        it.copy(
                            selectedProductId = result.value.product.productId,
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

    fun openCreateForm() {
        _uiState.update {
            it.copy(
                formState = ProductFormState(mode = ProductFormMode.Create),
            )
        }
    }

    fun openEditForm(presetIntegrationStatus: IntegrationStatus? = null) {
        val detail = _uiState.value.selectedDetail ?: return
        val product = detail.product
        _uiState.update {
            it.copy(
                formState = ProductFormState(
                    mode = ProductFormMode.Edit(
                        internalId = product.id,
                        originalProductId = product.productId,
                        canEditProductId = detail.canEditProductId,
                        isLaundryCore = product.productId == PlatformProductIds.LAUNDRY_MANAGEMENT,
                    ),
                    productId = product.productId,
                    name = product.name,
                    applicationId = product.applicationId.orEmpty(),
                    androidNamespace = product.androidNamespace.orEmpty(),
                    currentContractVersion = product.currentContractVersion,
                    adapterKey = product.adapterKey,
                    integrationStatus = presetIntegrationStatus ?: product.integrationStatus,
                    metadataJson = product.metadataJson,
                ),
            )
        }
    }

    fun dismissForm() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(formState = null) }
    }

    fun updateForm(transform: (ProductFormState) -> ProductFormState) {
        _uiState.update { state ->
            val currentForm = state.formState ?: return@update state
            state.copy(
                formState = transform(currentForm).copy(fieldError = null, errorField = null),
            )
        }
    }

    fun submitForm() {
        val currentState = _uiState.value
        val form = currentState.formState ?: return
        if (currentState.isSubmitting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            try {
                when (val mode = form.mode) {
                    ProductFormMode.Create -> {
                        val result = createProductUseCase(
                            CreateProductRequest(
                                productId = form.productId,
                                name = form.name,
                                applicationId = form.applicationId,
                                androidNamespace = form.androidNamespace,
                                currentContractVersion = form.currentContractVersion,
                                adapterKey = form.adapterKey,
                                integrationStatus = form.integrationStatus,
                                metadataJson = form.metadataJson,
                            ),
                        )
                        handleFormMutationResult(
                            result = result,
                            successMessage = "Produk baru berhasil disimpan.",
                        )
                    }
                    is ProductFormMode.Edit -> {
                        val result = updateProductUseCase(
                            UpdateProductRequest(
                                internalId = mode.internalId,
                                productId = form.productId,
                                name = form.name,
                                applicationId = form.applicationId,
                                androidNamespace = form.androidNamespace,
                                currentContractVersion = form.currentContractVersion,
                                adapterKey = form.adapterKey,
                                integrationStatus = form.integrationStatus,
                                metadataJson = form.metadataJson,
                                reason = form.reason,
                            ),
                        )
                        handleFormMutationResult(
                            result = result,
                            successMessage = "Metadata produk berhasil diperbarui.",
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

    private fun handleFormMutationResult(
        result: DomainResult<Product>,
        successMessage: String,
    ) {
        when (result) {
            is DomainResult.Success -> {
                val savedProduct = result.value
                _uiState.update {
                    it.copy(
                        formState = null,
                        selectedProductId = savedProduct.productId,
                        feedbackMessage = "$successMessage (${savedProduct.productId})",
                        isFeedbackError = false,
                    )
                }
                loadProductDetail(savedProduct.productId)
            }
            is DomainResult.Failure -> {
                _uiState.update { state ->
                    state.copy(
                        formState = state.formState?.copy(
                            fieldError = result.error.message,
                            errorField = result.error.field,
                        ),
                    )
                }
            }
        }
    }

    fun requestStatusChange(product: Product, targetStatus: ProductStatus) {
        _uiState.update {
            it.copy(
                statusConfirmState = ProductStatusConfirmState(
                    product = product,
                    targetStatus = targetStatus,
                ),
            )
        }
    }

    fun updateStatusConfirmReason(reason: String) {
        _uiState.update { state ->
            state.copy(
                statusConfirmState = state.statusConfirmState?.copy(
                    reason = reason,
                    errorMessage = null,
                ),
            )
        }
    }

    fun dismissStatusConfirm() {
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
                    val result = setProductStatusUseCase(
                        productId = confirm.product.productId,
                        targetStatus = confirm.targetStatus,
                        reason = confirm.reason,
                    )
                ) {
                    is DomainResult.Success -> {
                        val actionLabel = if (result.value.status == ProductStatus.ACTIVE) {
                            "diaktifkan"
                        } else {
                            "dinonaktifkan"
                        }
                        _uiState.update {
                            it.copy(
                                statusConfirmState = null,
                                feedbackMessage = "Produk ${result.value.productId} berhasil $actionLabel. Histori tetap tersimpan.",
                                isFeedbackError = false,
                            )
                        }
                        loadProductDetail(result.value.productId)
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

    fun requestDeleteProduct(product: Product) {
        _uiState.update {
            it.copy(
                deleteConfirmState = ProductDeleteConfirmState(product = product),
            )
        }
    }

    fun updateDeleteConfirmReason(reason: String) {
        _uiState.update { state ->
            state.copy(
                deleteConfirmState = state.deleteConfirmState?.copy(
                    reason = reason,
                    errorMessage = null,
                ),
            )
        }
    }

    fun dismissDeleteConfirm() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(deleteConfirmState = null) }
    }

    fun confirmDeleteProduct() {
        val currentState = _uiState.value
        val confirm = currentState.deleteConfirmState ?: return
        if (currentState.isSubmitting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            try {
                when (
                    val result = deleteProductUseCase(
                        productId = confirm.product.productId,
                        reason = confirm.reason,
                    )
                ) {
                    is DomainResult.Success -> {
                        _uiState.update {
                            it.copy(
                                deleteConfirmState = null,
                                selectedProductId = null,
                                selectedDetail = null,
                                feedbackMessage = "Produk ${confirm.product.productId} dihapus.",
                                isFeedbackError = false,
                            )
                        }
                    }
                    is DomainResult.Failure -> _uiState.update { state ->
                        state.copy(
                            deleteConfirmState = state.deleteConfirmState?.copy(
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

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, isFeedbackError = false) }
    }

    fun selectableIntegrationStatuses(form: ProductFormState): List<IntegrationStatus> {
        val mode = form.mode
        return when {
            mode is ProductFormMode.Edit && mode.isLaundryCore ->
                listOf(IntegrationStatus.DISABLED_PENDING_CONTRACT)
            mode is ProductFormMode.Edit && mode.originalProductId == PlatformProductIds.POS_PARFUM ->
                listOf(
                    IntegrationStatus.DISABLED_PENDING_CONTRACT,
                    IntegrationStatus.DISABLED,
                    IntegrationStatus.ENABLED,
                )
            else ->
                listOf(
                    IntegrationStatus.DISABLED_PENDING_CONTRACT,
                    IntegrationStatus.DISABLED,
                )
        }
    }
}
