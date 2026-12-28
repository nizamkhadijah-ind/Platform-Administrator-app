package com.sumberbarokah.adminapp.feature.credits

import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.CreditAllocationPlan
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.usecase.credit.CreditLotDetail

data class CreditLotSummary(
    val lot: CreditLot,
    val remainingBalance: Int,
    val tenantDisplayName: String,
    val isExpiredByClock: Boolean,
)

data class GrantCreditDialogState(
    val operationId: String,
    val lotId: String = "",
    val tenantId: String = "",
    val quantityInput: String = "",
    val receivedAtEpochMs: Long,
    val sourcePaymentId: String = "",
    val reason: String = "",
    val errorMessage: String? = null,
)

data class ConsumeFefoDialogState(
    val operationId: String,
    val tenantId: String = "",
    val quantityInput: String = "",
    val reason: String = "",
    val availableActiveBalance: Int = 0,
    val previewPlan: CreditAllocationPlan? = null,
    val previewError: String? = null,
    val errorMessage: String? = null,
)

data class AdjustCreditDialogState(
    val operationId: String,
    val lot: CreditLot,
    val currentBalance: Int,
    val isAddition: Boolean = true,
    val amountInput: String = "",
    val reason: String = "",
    val errorMessage: String? = null,
)

data class ReverseCreditDialogState(
    val operationId: String,
    val lot: CreditLot,
    val targetEntry: CreditLedgerEntry,
    val currentBalance: Int,
    val reason: String = "",
    val errorMessage: String? = null,
)

data class CreditsUiState(
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val isLoadingDetail: Boolean = false,
    val isEvaluatingExpiry: Boolean = false,
    val allLots: List<CreditLotSummary> = emptyList(),
    val filteredLots: List<CreditLotSummary> = emptyList(),
    val products: List<Product> = emptyList(),
    val tenants: List<Tenant> = emptyList(),
    val verifiedPayments: List<Payment> = emptyList(),
    val searchQuery: String = "",
    val selectedTenantFilter: String? = null,
    val selectedStatusFilter: CreditLotStatus? = null,
    val selectedLotId: String? = null,
    val selectedDetail: CreditLotDetail? = null,
    val listError: String? = null,
    val detailError: String? = null,
    val feedbackMessage: String? = null,
    val grantDialog: GrantCreditDialogState? = null,
    val consumeDialog: ConsumeFefoDialogState? = null,
    val adjustDialog: AdjustCreditDialogState? = null,
    val reverseDialog: ReverseCreditDialogState? = null,
) {
    /**
     * Hanya tenant PERFUME_PARTNER_CREDIT yang berhak menerima / mengonsumsi credit lot.
     * Tenant STANDARD_SUBSCRIPTION dikecualikan secara tegas dari kontrol kredit.
     */
    val eligiblePartnerTenants: List<Tenant>
        get() = tenants.filter { it.customerModel == CustomerModel.PERFUME_PARTNER_CREDIT }

    val hasActiveFilters: Boolean
        get() = searchQuery.isNotBlank() ||
            selectedTenantFilter != null ||
            selectedStatusFilter != null
}
