package com.sumberbarokah.adminapp.feature.payments

import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentDetail
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentPolicy
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentVerificationDecision

sealed interface ProofAccessStatus {
    data object NoProof : ProofAccessStatus
    data class Accessible(
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long?,
    ) : ProofAccessStatus
    data object AccessRevoked : ProofAccessStatus
    data object MissingOrDeleted : ProofAccessStatus
    data class UnsupportedFormat(val mimeType: String?) : ProofAccessStatus
}

data class RecordPaymentFormState(
    val paymentId: String = "",
    val productId: String = "",
    val tenantId: String = "",
    val amountInput: String = "",
    val currency: String = PaymentPolicy.DEFAULT_CURRENCY,
    val method: PaymentMethod = PaymentMethod.BANK_TRANSFER,
    val referenceNumber: String = "",
    val proofUri: String? = null,
    val proofDisplayName: String? = null,
    val initialStatus: PaymentStatus = PaymentStatus.PENDING_VERIFICATION,
    val paidNow: Boolean = true,
    val errorMessage: String? = null,
)

data class VerifyPaymentDialogState(
    val payment: Payment,
    val decision: PaymentVerificationDecision,
    val note: String = "",
    val pinInput: String = "",
    val errorMessage: String? = null,
)

data class AllocatePaymentDialogState(
    val payment: Payment,
    val remainingAmount: Long,
    val operationId: String,
    val targetType: PaymentAllocationTargetType,
    val selectedTargetId: String = "",
    val amountInput: String = "",
    val errorMessage: String? = null,
)

data class PaymentsUiState(
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val isLoadingDetail: Boolean = false,
    val allPayments: List<Payment> = emptyList(),
    val filteredPayments: List<Payment> = emptyList(),
    val products: List<Product> = emptyList(),
    val tenants: List<Tenant> = emptyList(),
    val subscriptions: List<Subscription> = emptyList(),
    val creditLots: List<CreditLot> = emptyList(),
    val searchQuery: String = "",
    val selectedProductFilter: String? = null,
    val selectedStatusFilter: PaymentStatus? = null,
    val selectedPaymentId: String? = null,
    val selectedDetail: PaymentDetail? = null,
    val proofAccessStatus: ProofAccessStatus = ProofAccessStatus.NoProof,
    val listError: String? = null,
    val detailError: String? = null,
    val feedbackMessage: String? = null,
    val recordDialog: RecordPaymentFormState? = null,
    val verifyDialog: VerifyPaymentDialogState? = null,
    val allocateDialog: AllocatePaymentDialogState? = null,
) {
    val hasActiveFilters: Boolean
        get() = searchQuery.isNotBlank() ||
            selectedProductFilter != null ||
            selectedStatusFilter != null
}
