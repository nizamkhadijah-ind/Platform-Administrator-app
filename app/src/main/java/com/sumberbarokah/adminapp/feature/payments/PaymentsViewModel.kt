package com.sumberbarokah.adminapp.feature.payments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.repository.CreditRepository
import com.sumberbarokah.adminapp.domain.usecase.payment.AllocatePaymentRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.AllocatePaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.AttachPaymentProofRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.AttachPaymentProofUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.GetPaymentDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.ObservePaymentsUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentPolicy
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentVerificationDecision
import com.sumberbarokah.adminapp.domain.usecase.payment.RecordPaymentRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.RecordPaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.VerifyOrRejectPaymentRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.VerifyOrRejectPaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ObserveSubscriptionsUseCase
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
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class PaymentsViewModel @Inject constructor(
    private val observePaymentsUseCase: ObservePaymentsUseCase,
    private val observeProductsUseCase: ObserveProductsUseCase,
    private val observeTenantsUseCase: ObserveTenantsUseCase,
    private val observeSubscriptionsUseCase: ObserveSubscriptionsUseCase,
    private val creditRepository: CreditRepository,
    private val getPaymentDetailUseCase: GetPaymentDetailUseCase,
    private val recordPaymentUseCase: RecordPaymentUseCase,
    private val attachPaymentProofUseCase: AttachPaymentProofUseCase,
    private val verifyOrRejectPaymentUseCase: VerifyOrRejectPaymentUseCase,
    private val allocatePaymentUseCase: AllocatePaymentUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PaymentsUiState())
    val uiState: StateFlow<PaymentsUiState> = _uiState.asStateFlow()

    init {
        observeAllData()
    }

    private fun observeAllData() {
        viewModelScope.launch {
            combine(
                observePaymentsUseCase(),
                observeProductsUseCase(),
                observeTenantsUseCase(),
                observeSubscriptionsUseCase(),
                creditRepository.observeAllLots(),
            ) { payments, products, tenants, subscriptions, creditLots ->
                DataSnapshot(payments, products, tenants, subscriptions, creditLots)
            }
                .catch { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            listError = "Gagal memuat data pembayaran dari penyimpanan lokal.",
                        )
                    }
                }
                .collect { snapshot ->
                    _uiState.update { state ->
                        val filtered = applyFilters(
                            payments = snapshot.payments,
                            tenants = snapshot.tenants,
                            query = state.searchQuery,
                            productFilter = state.selectedProductFilter,
                            statusFilter = state.selectedStatusFilter,
                        )
                        state.copy(
                            isLoading = false,
                            allPayments = snapshot.payments,
                            filteredPayments = filtered,
                            products = snapshot.products,
                            tenants = snapshot.tenants,
                            subscriptions = snapshot.subscriptions,
                            creditLots = snapshot.creditLots,
                            listError = null,
                        )
                    }
                    val selectedId = _uiState.value.selectedPaymentId
                    if (selectedId != null) {
                        loadDetail(selectedId)
                    }
                }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                filteredPayments = applyFilters(
                    payments = state.allPayments,
                    tenants = state.tenants,
                    query = query,
                    productFilter = state.selectedProductFilter,
                    statusFilter = state.selectedStatusFilter,
                ),
            )
        }
    }

    fun onProductFilterSelected(productId: String?) {
        _uiState.update { state ->
            state.copy(
                selectedProductFilter = productId,
                filteredPayments = applyFilters(
                    payments = state.allPayments,
                    tenants = state.tenants,
                    query = state.searchQuery,
                    productFilter = productId,
                    statusFilter = state.selectedStatusFilter,
                ),
            )
        }
    }

    fun onStatusFilterSelected(status: PaymentStatus?) {
        _uiState.update { state ->
            state.copy(
                selectedStatusFilter = status,
                filteredPayments = applyFilters(
                    payments = state.allPayments,
                    tenants = state.tenants,
                    query = state.searchQuery,
                    productFilter = state.selectedProductFilter,
                    statusFilter = status,
                ),
            )
        }
    }

    fun clearFilters() {
        _uiState.update { state ->
            state.copy(
                searchQuery = "",
                selectedProductFilter = null,
                selectedStatusFilter = null,
                filteredPayments = state.allPayments,
            )
        }
    }

    fun selectPayment(paymentInternalId: String) {
        _uiState.update { it.copy(selectedPaymentId = paymentInternalId, detailError = null) }
        loadDetail(paymentInternalId)
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(
                selectedPaymentId = null,
                selectedDetail = null,
                proofAccessStatus = ProofAccessStatus.NoProof,
                detailError = null,
            )
        }
    }

    fun refreshSelectedDetail() {
        val selectedId = _uiState.value.selectedPaymentId ?: return
        loadDetail(selectedId)
    }

    private fun loadDetail(paymentInternalId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDetail = true, detailError = null) }
            when (val res = getPaymentDetailUseCase(paymentInternalId)) {
                is DomainResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            selectedDetail = res.value,
                            detailError = null,
                        )
                    }
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            detailError = res.error.message,
                        )
                    }
                }
            }
        }
    }

    fun updateProofAccessStatus(status: ProofAccessStatus) {
        _uiState.update { it.copy(proofAccessStatus = status) }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun showFeedback(message: String) {
        _uiState.update { it.copy(feedbackMessage = message) }
    }

    // --- Record Payment Dialog ---

    fun openRecordDialog() {
        val state = _uiState.value
        val defaultProductId = state.selectedProductFilter
            ?: state.products.firstOrNull()?.productId.orEmpty()
        val defaultTenantId = state.tenants
            .firstOrNull { it.productId == defaultProductId }
            ?.tenantId.orEmpty()
        _uiState.update {
            it.copy(
                recordDialog = RecordPaymentFormState(
                    productId = defaultProductId,
                    tenantId = defaultTenantId,
                    currency = PaymentPolicy.DEFAULT_CURRENCY,
                    method = PaymentMethod.BANK_TRANSFER,
                    initialStatus = PaymentStatus.PENDING_VERIFICATION,
                    paidNow = true,
                ),
            )
        }
    }

    fun dismissRecordDialog() {
        _uiState.update { it.copy(recordDialog = null) }
    }

    fun updateRecordForm(transform: (RecordPaymentFormState) -> RecordPaymentFormState) {
        _uiState.update { state ->
            val current = state.recordDialog ?: return@update state
            state.copy(recordDialog = transform(current).copy(errorMessage = null))
        }
    }

    fun onRecordProductSelected(productId: String) {
        val matchingTenant = _uiState.value.tenants.firstOrNull { it.productId == productId }?.tenantId.orEmpty()
        updateRecordForm { it.copy(productId = productId, tenantId = matchingTenant) }
    }

    fun onRecordProofPicked(uriString: String, displayName: String) {
        updateRecordForm { it.copy(proofUri = uriString, proofDisplayName = displayName) }
    }

    fun onRecordProofCleared() {
        updateRecordForm { it.copy(proofUri = null, proofDisplayName = null) }
    }

    fun onRecordProofRejected(message: String) {
        _uiState.update { state ->
            val current = state.recordDialog ?: return@update state
            state.copy(recordDialog = current.copy(errorMessage = message))
        }
    }

    fun submitRecordPayment() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val form = state.recordDialog ?: return

        val parsedAmount = form.amountInput
            .trim()
            .replace(".", "")
            .replace(",", "")
            .toLongOrNull()
        if (parsedAmount == null || parsedAmount <= 0L) {
            _uiState.update {
                it.copy(
                    recordDialog = form.copy(
                        errorMessage = "Nominal pembayaran wajib berupa angka bulat lebih besar dari 0.",
                    ),
                )
            }
            return
        }

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = recordPaymentUseCase(
                RecordPaymentRequest(
                    paymentId = form.paymentId.trim().takeIf { it.isNotEmpty() },
                    productId = form.productId,
                    tenantId = form.tenantId,
                    amount = parsedAmount,
                    currency = form.currency,
                    method = form.method,
                    referenceNumber = form.referenceNumber.trim().takeIf { it.isNotEmpty() },
                    proofUri = form.proofUri,
                    paidAt = if (form.paidNow) System.currentTimeMillis() else null,
                    initialStatus = form.initialStatus,
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    val saved = result.value
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            recordDialog = null,
                            selectedPaymentId = saved.id,
                            feedbackMessage = "Pembayaran ${saved.paymentId} berhasil dicatat (${saved.status.name}).",
                        )
                    }
                    loadDetail(saved.id)
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            recordDialog = form.copy(errorMessage = result.error.message),
                        )
                    }
                }
            }
        }
    }

    // --- Attach / Replace Proof on Detail ---

    fun attachProofToSelected(uriString: String) {
        val state = _uiState.value
        if (state.isSubmitting) return
        val paymentId = state.selectedPaymentId ?: return

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = attachPaymentProofUseCase(
                AttachPaymentProofRequest(
                    paymentInternalId = paymentId,
                    proofUri = uriString,
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            feedbackMessage = "Bukti pembayaran berhasil diperbarui melalui SAF.",
                        )
                    }
                    loadDetail(paymentId)
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            feedbackMessage = result.error.message,
                        )
                    }
                }
            }
        }
    }

    // --- Verify / Reject / Void Dialog (with PIN re-auth) ---

    fun openVerifyDialog(payment: Payment, decision: PaymentVerificationDecision) {
        _uiState.update {
            it.copy(
                verifyDialog = VerifyPaymentDialogState(
                    payment = payment,
                    decision = decision,
                ),
            )
        }
    }

    fun dismissVerifyDialog() {
        _uiState.update { it.copy(verifyDialog = null) }
    }

    fun updateVerifyNote(note: String) {
        _uiState.update { state ->
            val current = state.verifyDialog ?: return@update state
            state.copy(verifyDialog = current.copy(note = note, errorMessage = null))
        }
    }

    fun updateVerifyPin(pin: String) {
        val digitsOnly = pin.filter { it.isDigit() }.take(12)
        _uiState.update { state ->
            val current = state.verifyDialog ?: return@update state
            state.copy(verifyDialog = current.copy(pinInput = digitsOnly, errorMessage = null))
        }
    }

    fun submitVerifyDecision() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val dialog = state.verifyDialog ?: return

        if (dialog.pinInput.isBlank()) {
            _uiState.update {
                it.copy(
                    verifyDialog = dialog.copy(
                        errorMessage = "PIN administrator wajib dimasukkan untuk autentikasi ulang.",
                    ),
                )
            }
            return
        }

        val pinChars = dialog.pinInput.toCharArray()
        _uiState.update {
            it.copy(
                isSubmitting = true,
                verifyDialog = dialog.copy(pinInput = "", errorMessage = null),
            )
        }
        viewModelScope.launch {
            val result = verifyOrRejectPaymentUseCase(
                VerifyOrRejectPaymentRequest(
                    paymentInternalId = dialog.payment.id,
                    decision = dialog.decision,
                    note = dialog.note.trim().takeIf { it.isNotEmpty() },
                    adminPin = pinChars,
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    val outcome = result.value
                    val label = if (outcome.idempotentReplay) {
                        "Pembayaran ${outcome.payment.paymentId} sudah berstatus ${outcome.payment.status.name} (tidak ada duplikasi)."
                    } else {
                        "Status pembayaran ${outcome.payment.paymentId} diperbarui menjadi ${outcome.payment.status.name}."
                    }
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            verifyDialog = null,
                            feedbackMessage = label,
                        )
                    }
                    loadDetail(outcome.payment.id)
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            verifyDialog = dialog.copy(
                                pinInput = "",
                                errorMessage = result.error.message,
                            ),
                        )
                    }
                }
            }
        }
    }

    // --- Allocate Payment Dialog ---

    fun openAllocateDialog(payment: Payment, remainingAmount: Long) {
        val tenant = _uiState.value.tenants.firstOrNull { it.tenantId == payment.tenantId }
        val defaultTargetType = if (tenant?.customerModel == CustomerModel.PERFUME_PARTNER_CREDIT) {
            PaymentAllocationTargetType.CREDIT_LOT
        } else {
            PaymentAllocationTargetType.SUBSCRIPTION
        }
        val firstTargetId = findEligibleTargetIds(
            payment = payment,
            targetType = defaultTargetType,
            subscriptions = _uiState.value.subscriptions,
            creditLots = _uiState.value.creditLots,
        ).firstOrNull().orEmpty()

        _uiState.update {
            it.copy(
                allocateDialog = AllocatePaymentDialogState(
                    payment = payment,
                    remainingAmount = remainingAmount,
                    operationId = "ALLOC-${UUID.randomUUID().toString().take(8).uppercase()}",
                    targetType = defaultTargetType,
                    selectedTargetId = firstTargetId,
                    amountInput = if (remainingAmount > 0L) remainingAmount.toString() else "",
                ),
            )
        }
    }

    fun dismissAllocateDialog() {
        _uiState.update { it.copy(allocateDialog = null) }
    }

    fun updateAllocateTargetType(targetType: PaymentAllocationTargetType) {
        _uiState.update { state ->
            val current = state.allocateDialog ?: return@update state
            val firstTargetId = findEligibleTargetIds(
                payment = current.payment,
                targetType = targetType,
                subscriptions = state.subscriptions,
                creditLots = state.creditLots,
            ).firstOrNull().orEmpty()
            state.copy(
                allocateDialog = current.copy(
                    targetType = targetType,
                    selectedTargetId = firstTargetId,
                    errorMessage = null,
                ),
            )
        }
    }

    fun updateAllocateTargetId(targetId: String) {
        _uiState.update { state ->
            val current = state.allocateDialog ?: return@update state
            state.copy(
                allocateDialog = current.copy(selectedTargetId = targetId, errorMessage = null),
            )
        }
    }

    fun updateAllocateAmount(rawAmount: String) {
        val cleaned = rawAmount.filter { it.isDigit() }
        _uiState.update { state ->
            val current = state.allocateDialog ?: return@update state
            state.copy(
                allocateDialog = current.copy(amountInput = cleaned, errorMessage = null),
            )
        }
    }

    fun submitAllocation() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val dialog = state.allocateDialog ?: return

        val parsedAmount = dialog.amountInput.trim().toLongOrNull()
        if (parsedAmount == null || parsedAmount <= 0L) {
            _uiState.update {
                it.copy(
                    allocateDialog = dialog.copy(
                        errorMessage = "Nominal alokasi wajib berupa angka bulat lebih besar dari 0.",
                    ),
                )
            }
            return
        }
        if (dialog.selectedTargetId.isBlank()) {
            _uiState.update {
                it.copy(
                    allocateDialog = dialog.copy(
                        errorMessage = "Pilih target alokasi yang sudah tersedia.",
                    ),
                )
            }
            return
        }

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = allocatePaymentUseCase(
                AllocatePaymentRequest(
                    operationId = dialog.operationId,
                    paymentInternalId = dialog.payment.id,
                    targetType = dialog.targetType,
                    targetId = dialog.selectedTargetId,
                    allocatedAmount = parsedAmount,
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    val outcome = result.value
                    val message = if (outcome.idempotentReplay) {
                        "Alokasi sudah tercatat sebelumnya (idempotent replay)."
                    } else {
                        "Alokasi pembayaran berhasil disimpan dan tercatat dalam audit."
                    }
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            allocateDialog = null,
                            feedbackMessage = message,
                        )
                    }
                    loadDetail(dialog.payment.id)
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            allocateDialog = dialog.copy(errorMessage = result.error.message),
                        )
                    }
                }
            }
        }
    }

    private fun findEligibleTargetIds(
        payment: Payment,
        targetType: PaymentAllocationTargetType,
        subscriptions: List<Subscription>,
        creditLots: List<CreditLot>,
    ): List<String> = when (targetType) {
        PaymentAllocationTargetType.SUBSCRIPTION -> subscriptions
            .filter { it.productId == payment.productId && it.tenantId == payment.tenantId }
            .map { it.id }
        PaymentAllocationTargetType.CREDIT_LOT -> creditLots
            .filter { it.productId == payment.productId && it.tenantId == payment.tenantId }
            .map { it.id }
    }

    private fun applyFilters(
        payments: List<Payment>,
        tenants: List<Tenant>,
        query: String,
        productFilter: String?,
        statusFilter: PaymentStatus?,
    ): List<Payment> {
        val normalizedQuery = query.trim().lowercase()
        val tenantNameMap = tenants.associate { it.tenantId to it.displayName }
        return payments.filter { payment ->
            val matchesProduct = productFilter == null || payment.productId == productFilter
            val matchesStatus = statusFilter == null || payment.status == statusFilter
            val tenantName = tenantNameMap[payment.tenantId].orEmpty()
            val matchesQuery = normalizedQuery.isEmpty() ||
                payment.paymentId.lowercase().contains(normalizedQuery) ||
                payment.tenantId.lowercase().contains(normalizedQuery) ||
                tenantName.lowercase().contains(normalizedQuery) ||
                payment.referenceNumber.orEmpty().lowercase().contains(normalizedQuery)
            matchesProduct && matchesStatus && matchesQuery
        }
    }

    private data class DataSnapshot(
        val payments: List<Payment>,
        val products: List<Product>,
        val tenants: List<Tenant>,
        val subscriptions: List<Subscription>,
        val creditLots: List<CreditLot>,
    )
}
