package com.sumberbarokah.adminapp.feature.tenants

import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.usecase.tenant.TenantDetail

data class TenantMetadataEditState(
    val centralBusinessId: String,
    val tenantIdReadOnly: String,
    val productIdReadOnly: String,
    val displayName: String,
    val ownerName: String,
    val contactPhone: String,
    val email: String,
    val businessReference: String,
    val notes: String,
    val reason: String = "",
    val fieldError: String? = null,
    val errorField: String? = null,
)

data class TenantStatusConfirmState(
    val tenant: Tenant,
    val targetStatus: TenantStatus,
    val reason: String = "",
    val errorMessage: String? = null,
)

data class TenantsUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val allTenants: List<Tenant> = emptyList(),
    val availableProducts: List<Product> = emptyList(),
    val searchQuery: String = "",
    val productFilter: String? = null,
    val customerModelFilter: CustomerModel? = null,
    val statusFilter: TenantStatus? = null,
    val selectedCentralBusinessId: String? = null,
    val selectedDetail: TenantDetail? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val editMetadataState: TenantMetadataEditState? = null,
    val statusConfirmState: TenantStatusConfirmState? = null,
    val isSubmitting: Boolean = false,
    val feedbackMessage: String? = null,
) {
    val filteredTenants: List<Tenant>
        get() {
            val query = searchQuery.trim().lowercase()
            return allTenants.filter { tenant ->
                val matchesProduct = productFilter == null || tenant.productId == productFilter
                val matchesModel = customerModelFilter == null || tenant.customerModel == customerModelFilter
                val matchesStatus = statusFilter == null || tenant.status == statusFilter
                val matchesQuery = query.isEmpty() ||
                    tenant.displayName.lowercase().contains(query) ||
                    tenant.tenantId.lowercase().contains(query) ||
                    tenant.id.lowercase().contains(query) ||
                    tenant.productId.lowercase().contains(query) ||
                    (tenant.ownerName?.lowercase()?.contains(query) == true) ||
                    (tenant.businessReference?.lowercase()?.contains(query) == true)
                matchesProduct && matchesModel && matchesStatus && matchesQuery
            }
        }
}
