package com.sumberbarokah.adminapp.feature.products

import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.usecase.product.ProductDetail

enum class ProductStatusFilter {
    ALL,
    ACTIVE,
    INACTIVE,
}

sealed interface ProductFormMode {
    data object Create : ProductFormMode
    data class Edit(
        val internalId: String,
        val originalProductId: String,
        val canEditProductId: Boolean,
        val isLaundryCore: Boolean,
    ) : ProductFormMode
}

data class ProductFormState(
    val mode: ProductFormMode,
    val productId: String = "",
    val name: String = "",
    val applicationId: String = "",
    val androidNamespace: String = "",
    val currentContractVersion: String = "PENDING_CONTRACT",
    val adapterKey: String = "",
    val integrationStatus: IntegrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
    val metadataJson: String = "{}",
    val reason: String = "",
    val fieldError: String? = null,
    val errorField: String? = null,
)

data class ProductStatusConfirmState(
    val product: Product,
    val targetStatus: ProductStatus,
    val reason: String = "",
    val errorMessage: String? = null,
)

data class ProductDeleteConfirmState(
    val product: Product,
    val reason: String = "",
    val errorMessage: String? = null,
)

data class ProductsUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val allProducts: List<Product> = emptyList(),
    val searchQuery: String = "",
    val statusFilter: ProductStatusFilter = ProductStatusFilter.ALL,
    val selectedProductId: String? = null,
    val selectedDetail: ProductDetail? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val formState: ProductFormState? = null,
    val statusConfirmState: ProductStatusConfirmState? = null,
    val deleteConfirmState: ProductDeleteConfirmState? = null,
    val isSubmitting: Boolean = false,
    val feedbackMessage: String? = null,
    val isFeedbackError: Boolean = false,
) {
    val filteredProducts: List<Product>
        get() {
            val query = searchQuery.trim().lowercase()
            return allProducts.filter { product ->
                val matchesFilter = when (statusFilter) {
                    ProductStatusFilter.ALL -> true
                    ProductStatusFilter.ACTIVE -> product.status == ProductStatus.ACTIVE
                    ProductStatusFilter.INACTIVE -> product.status == ProductStatus.INACTIVE
                }
                val matchesQuery = query.isEmpty() ||
                    product.productId.lowercase().contains(query) ||
                    product.name.lowercase().contains(query) ||
                    product.adapterKey.lowercase().contains(query) ||
                    (product.applicationId?.lowercase()?.contains(query) == true)
                matchesFilter && matchesQuery
            }
        }
}
