package com.sumberbarokah.adminapp.feature.credits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotBalance
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.usecase.common.CreditPolicy
import com.sumberbarokah.adminapp.domain.usecase.credit.AdjustCreditLotRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.AdjustCreditLotUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ConsumeCreditsFefoRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.ConsumeCreditsFefoUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ExpireCreditLotsUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.GetCreditLotDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.GrantCreditLotRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.GrantCreditLotUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ObserveAllCreditLedgerUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ObserveCreditLotsUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ReverseCreditEntryRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.ReverseCreditEntryUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.ObservePaymentsUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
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
class CreditsViewModel @Inject constructor(
    private val observeCreditLotsUseCase: ObserveCreditLotsUseCase,
    private val observeAllCreditLedgerUseCase: ObserveAllCreditLedgerUseCase,
    private val observeProductsUseCase: ObserveProductsUseCase,
    private val observeTenantsUseCase: ObserveTenantsUseCase,
    private val observePaymentsUseCase: ObservePaymentsUseCase,
    private val getCreditLotDetailUseCase: GetCreditLotDetailUseCase,
    private val grantCreditLotUseCase: GrantCreditLotUseCase,
    private val consumeCreditsFefoUseCase: ConsumeCreditsFefoUseCase,
    private val adjustCreditLotUseCase: AdjustCreditLotUseCase,
    private val reverseCreditEntryUseCase: ReverseCreditEntryUseCase,
    private val expireCreditLotsUseCase: ExpireCreditLotsUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreditsUiState())
    val uiState: StateFlow<CreditsUiState> = _uiState.asStateFlow()

    private var latestSummaries: List<CreditLotSummary> = emptyList()
    private var latestTenants: List<Tenant> = emptyList()

    init {
        observeData()
    }

    private fun observeData() {
        viewModelScope.launch {
            combine(
                observeCreditLotsUseCase(),
                observeAllCreditLedgerUseCase(),
                observeProductsUseCase(),
                observeTenantsUseCase(),
                observePaymentsUseCase(),
            ) { lots, ledgerEntries, products, tenants, payments ->
                SnapshotData(
                    lots = lots,
                    ledgerEntries = ledgerEntries,
                    products = products,
                    tenants = tenants,
                    verifiedPayments = payments.filter { it.status == PaymentStatus.VERIFIED },
                )
            }
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            listError = throwable.message ?: "Gagal memuat data credit lot.",
                        )
                    }
                }
                .collect { snapshot ->
                    val now = System.currentTimeMillis()
                    val tenantMap = snapshot.tenants.associateBy { it.tenantId }
                    val entriesByLot = snapshot.ledgerEntries.groupBy { it.lotIdRef }
                    val summaries = snapshot.lots
                        .sortedWith(compareBy<CreditLot> { it.expiresAt }.thenBy { it.receivedAt }.thenBy { it.id })
                        .map { lot ->
                            val lotEntries = entriesByLot[lot.id].orEmpty()
                            val derivedBalance = when (val res = CreditPolicy.calculateLotBalance(lot, lotEntries)) {
                                is DomainResult.Success -> res.value
                                is DomainResult.Failure -> 0
                            }
                            CreditLotSummary(
                                lot = lot,
                                remainingBalance = derivedBalance,
                                tenantDisplayName = tenantMap[lot.tenantId]?.displayName ?: lot.tenantId,
                                isExpiredByClock = lot.expiresAt <= now,
                            )
                        }

                    latestSummaries = summaries
                    latestTenants = snapshot.tenants

                    val currentSelectedId = _uiState.value.selectedLotId
                    val validSelectedId = currentSelectedId?.takeIf { id ->
                        summaries.any { it.lot.id == id }
                    }

                    _uiState.update { state ->
                        val updatedState = state.copy(
                            isLoading = false,
                            allLots = summaries,
                            products = snapshot.products,
                            tenants = snapshot.tenants,
                            verifiedPayments = snapshot.verifiedPayments,
                            selectedLotId = validSelectedId,
                            listError = null,
                        )
                        val refreshedConsume = state.consumeDialog?.let {
                            refreshConsumePreview(it, snapshot.tenants, summaries, now)
                        }
                        updatedState.copy(
                            filteredLots = applyFilters(
                                items = summaries,
                                query = updatedState.searchQuery,
                                tenantFilter = updatedState.selectedTenantFilter,
                                statusFilter = updatedState.selectedStatusFilter,
                            ),
                            consumeDialog = refreshedConsume,
                        )
                    }

                    if (validSelectedId != null) {
                        loadDetail(validSelectedId, showSpinner = false)
                    } else if (currentSelectedId != null) {
                        _uiState.update { it.copy(selectedDetail = null, detailError = null) }
                    }
                }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                filteredLots = applyFilters(
                    items = state.allLots,
                    query = query,
                    tenantFilter = state.selectedTenantFilter,
                    statusFilter = state.selectedStatusFilter,
                ),
            )
        }
    }

    fun onTenantFilterSelected(tenantId: String?) {
        _uiState.update { state ->
            val next = if (state.selectedTenantFilter == tenantId) null else tenantId
            state.copy(
                selectedTenantFilter = next,
                filteredLots = applyFilters(
                    items = state.allLots,
                    query = state.searchQuery,
                    tenantFilter = next,
                    statusFilter = state.selectedStatusFilter,
                ),
            )
        }
    }

    fun onStatusFilterSelected(status: CreditLotStatus?) {
        _uiState.update { state ->
            val next = if (state.selectedStatusFilter == status) null else status
            state.copy(
                selectedStatusFilter = next,
                filteredLots = applyFilters(
                    items = state.allLots,
                    query = state.searchQuery,
                    tenantFilter = state.selectedTenantFilter,
                    statusFilter = next,
                ),
            )
        }
    }

    fun clearFilters() {
        _uiState.update { state ->
            state.copy(
                searchQuery = "",
                selectedTenantFilter = null,
                selectedStatusFilter = null,
                filteredLots = state.allLots,
            )
        }
    }

    fun selectLot(lotInternalId: String) {
        _uiState.update { it.copy(selectedLotId = lotInternalId, detailError = null) }
        loadDetail(lotInternalId, showSpinner = true)
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedLotId = null, selectedDetail = null, detailError = null) }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    private fun loadDetail(lotInternalId: String, showSpinner: Boolean) {
        viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isLoadingDetail = true, detailError = null) }
            }
            when (val res = getCreditLotDetailUseCase(lotInternalId)) {
                is DomainResult.Success -> {
                    _uiState.update { state ->
                        if (state.selectedLotId == lotInternalId) {
                            state.copy(isLoadingDetail = false, selectedDetail = res.value, detailError = null)
                        } else {
                            state
                        }
                    }
                }
                is DomainResult.Failure -> {
                    _uiState.update { state ->
                        if (state.selectedLotId == lotInternalId) {
                            state.copy(isLoadingDetail = false, detailError = res.error.message)
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    fun openGrantDialog() {
        val defaultTenant = _uiState.value.eligiblePartnerTenants.firstOrNull()?.tenantId.orEmpty()
        _uiState.update { state ->
            state.copy(
                grantDialog = GrantCreditDialogState(
                    operationId = newOperationId("grant"),
                    tenantId = defaultTenant,
                    receivedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun dismissGrantDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(grantDialog = null) }
    }

    fun updateGrantDialog(transform: (GrantCreditDialogState) -> GrantCreditDialogState) {
        _uiState.update { state ->
            val current = state.grantDialog ?: return@update state
            state.copy(grantDialog = transform(current).copy(errorMessage = null))
        }
    }

    fun submitGrant() {
        val currentState = _uiState.value
        if (currentState.isSubmitting) return
        val dialog = currentState.grantDialog ?: return
        val quantity = dialog.quantityInput.trim().toIntOrNull()
        if (dialog.tenantId.isBlank()) {
            _uiState.update { it.copy(grantDialog = dialog.copy(errorMessage = "Pilih tenant mitra PERFUME_PARTNER_CREDIT.")) }
            return
        }
        if (quantity == null || quantity <= 0) {
            _uiState.update { it.copy(grantDialog = dialog.copy(errorMessage = "Jumlah kredit harus berupa bilangan bulat positif.")) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            val result = grantCreditLotUseCase(
                GrantCreditLotRequest(
                    operationId = dialog.operationId,
                    lotId = dialog.lotId.trim().takeIf { it.isNotEmpty() },
                    tenantId = dialog.tenantId,
                    quantity = quantity,
                    receivedAt = dialog.receivedAtEpochMs,
                    sourcePaymentId = dialog.sourcePaymentId.trim().takeIf { it.isNotEmpty() },
                    reason = dialog.reason.trim().takeIf { it.isNotEmpty() },
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    val lot = result.value.lot
                    val message = if (result.value.idempotentReplay) {
                        "Grant lot ${lot.lotId} sudah diproses sebelumnya (idempotent)."
                    } else {
                        "Credit lot ${lot.lotId} berhasil ditambahkan (${lot.grantedQuantity} kredit)."
                    }
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            grantDialog = null,
                            selectedLotId = lot.id,
                            feedbackMessage = message,
                        )
                    }
                    loadDetail(lot.id, showSpinner = false)
                }
                is DomainResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            grantDialog = state.grantDialog?.copy(errorMessage = result.error.message),
                        )
                    }
                }
            }
        }
    }

    fun openConsumeDialog() {
        val state = _uiState.value
        val defaultTenant = state.selectedTenantFilter
            ?.takeIf { id -> state.eligiblePartnerTenants.any { it.tenantId == id } }
            ?: state.selectedDetail?.tenant?.tenantId
                ?.takeIf { id -> state.eligiblePartnerTenants.any { it.tenantId == id } }
            ?: state.eligiblePartnerTenants.firstOrNull()?.tenantId.orEmpty()
        val initial = ConsumeFefoDialogState(
            operationId = newOperationId("consume"),
            tenantId = defaultTenant,
        )
        val withPreview = refreshConsumePreview(
            dialog = initial,
            tenants = state.tenants,
            summaries = state.allLots,
            nowEpochMs = System.currentTimeMillis(),
        )
        _uiState.update { it.copy(consumeDialog = withPreview) }
    }

    fun dismissConsumeDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(consumeDialog = null) }
    }

    fun updateConsumeDialog(transform: (ConsumeFefoDialogState) -> ConsumeFefoDialogState) {
        _uiState.update { state ->
            val current = state.consumeDialog ?: return@update state
            val updated = transform(current).copy(errorMessage = null)
            state.copy(
                consumeDialog = refreshConsumePreview(
                    dialog = updated,
                    tenants = state.tenants,
                    summaries = state.allLots,
                    nowEpochMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun submitConsumeFefo() {
        val currentState = _uiState.value
        if (currentState.isSubmitting) return
        val dialog = currentState.consumeDialog ?: return
        val quantity = dialog.quantityInput.trim().toIntOrNull()
        if (dialog.tenantId.isBlank()) {
            _uiState.update { it.copy(consumeDialog = dialog.copy(errorMessage = "Pilih tenant mitra PERFUME_PARTNER_CREDIT.")) }
            return
        }
        if (quantity == null || quantity <= 0) {
            _uiState.update { it.copy(consumeDialog = dialog.copy(errorMessage = "Jumlah konsumsi harus berupa bilangan bulat positif.")) }
            return
        }
        if (dialog.reason.trim().isEmpty()) {
            _uiState.update { it.copy(consumeDialog = dialog.copy(errorMessage = "Alasan wajib diisi untuk konsumsi kredit.")) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            val result = consumeCreditsFefoUseCase(
                ConsumeCreditsFefoRequest(
                    operationId = dialog.operationId,
                    tenantId = dialog.tenantId,
                    quantity = quantity,
                    reason = dialog.reason.trim(),
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    val consumed = result.value
                    val msg = if (consumed.idempotentReplay) {
                        "Konsumsi kredit sudah diproses sebelumnya (idempotent)."
                    } else {
                        "Berhasil mengonsumsi ${consumed.totalConsumed} kredit secara FEFO (${consumed.ledgerEntries.size} lot)."
                    }
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            consumeDialog = null,
                            feedbackMessage = msg,
                        )
                    }
                    _uiState.value.selectedLotId?.let { loadDetail(it, showSpinner = false) }
                }
                is DomainResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            consumeDialog = state.consumeDialog?.copy(errorMessage = result.error.message),
                        )
                    }
                }
            }
        }
    }

    fun openAdjustDialog(lot: CreditLot, currentBalance: Int) {
        _uiState.update {
            it.copy(
                adjustDialog = AdjustCreditDialogState(
                    operationId = newOperationId("adjust"),
                    lot = lot,
                    currentBalance = currentBalance,
                ),
            )
        }
    }

    fun dismissAdjustDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(adjustDialog = null) }
    }

    fun updateAdjustDialog(transform: (AdjustCreditDialogState) -> AdjustCreditDialogState) {
        _uiState.update { state ->
            val current = state.adjustDialog ?: return@update state
            state.copy(adjustDialog = transform(current).copy(errorMessage = null))
        }
    }

    fun submitAdjust() {
        val currentState = _uiState.value
        if (currentState.isSubmitting) return
        val dialog = currentState.adjustDialog ?: return
        val absAmount = dialog.amountInput.trim().toIntOrNull()
        if (absAmount == null || absAmount <= 0) {
            _uiState.update { it.copy(adjustDialog = dialog.copy(errorMessage = "Nominal penyesuaian harus bilangan bulat positif.")) }
            return
        }
        val delta = if (dialog.isAddition) absAmount else -absAmount
        if (dialog.currentBalance.toLong() + delta.toLong() < 0L) {
            _uiState.update { it.copy(adjustDialog = dialog.copy(errorMessage = "Penyesuaian tidak boleh membuat saldo lot negatif.")) }
            return
        }
        if (dialog.reason.trim().isEmpty()) {
            _uiState.update { it.copy(adjustDialog = dialog.copy(errorMessage = "Alasan wajib diisi untuk penyesuaian saldo.")) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            val result = adjustCreditLotUseCase(
                AdjustCreditLotRequest(
                    operationId = dialog.operationId,
                    lotInternalId = dialog.lot.id,
                    quantityDelta = delta,
                    reason = dialog.reason.trim(),
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    val res = result.value
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            adjustDialog = null,
                            feedbackMessage = "Penyesuaian lot ${res.lot.lotId} berhasil. Saldo baru: ${res.remainingBalanceAfter}.",
                        )
                    }
                    loadDetail(res.lot.id, showSpinner = false)
                }
                is DomainResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            adjustDialog = state.adjustDialog?.copy(errorMessage = result.error.message),
                        )
                    }
                }
            }
        }
    }

    fun openReverseDialog(lot: CreditLot, targetEntry: CreditLedgerEntry, currentBalance: Int) {
        _uiState.update {
            it.copy(
                reverseDialog = ReverseCreditDialogState(
                    operationId = newOperationId("reverse"),
                    lot = lot,
                    targetEntry = targetEntry,
                    currentBalance = currentBalance,
                ),
            )
        }
    }

    fun dismissReverseDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(reverseDialog = null) }
    }

    fun updateReverseDialog(transform: (ReverseCreditDialogState) -> ReverseCreditDialogState) {
        _uiState.update { state ->
            val current = state.reverseDialog ?: return@update state
            state.copy(reverseDialog = transform(current).copy(errorMessage = null))
        }
    }

    fun submitReverse() {
        val currentState = _uiState.value
        if (currentState.isSubmitting) return
        val dialog = currentState.reverseDialog ?: return
        val reverseDelta = -dialog.targetEntry.quantityDelta
        if (dialog.currentBalance.toLong() + reverseDelta.toLong() < 0L) {
            _uiState.update { it.copy(reverseDialog = dialog.copy(errorMessage = "Reversal tidak boleh membuat saldo lot negatif.")) }
            return
        }
        if (dialog.reason.trim().isEmpty()) {
            _uiState.update { it.copy(reverseDialog = dialog.copy(errorMessage = "Alasan wajib diisi untuk reversal.")) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            val result = reverseCreditEntryUseCase(
                ReverseCreditEntryRequest(
                    operationId = dialog.operationId,
                    targetEntryId = dialog.targetEntry.id,
                    reason = dialog.reason.trim(),
                ),
            )
            when (result) {
                is DomainResult.Success -> {
                    val res = result.value
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            reverseDialog = null,
                            feedbackMessage = "Reversal entri ${dialog.targetEntry.entryId} berhasil. Saldo baru: ${res.remainingBalanceAfter}.",
                        )
                    }
                    loadDetail(res.lot.id, showSpinner = false)
                }
                is DomainResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            reverseDialog = state.reverseDialog?.copy(errorMessage = result.error.message),
                        )
                    }
                }
            }
        }
    }

    fun evaluateExpiries() {
        if (_uiState.value.isEvaluatingExpiry || _uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isEvaluatingExpiry = true) }
            when (val res = expireCreditLotsUseCase()) {
                is DomainResult.Success -> {
                    val summary = res.value
                    val msg = if (summary.expiredLotsCount == 0) {
                        "Evaluasi expiry selesai: tidak ada lot baru yang kedaluwarsa."
                    } else {
                        "Evaluasi expiry selesai: ${summary.expiredLotsCount} lot kedaluwarsa (${summary.expiredQuantityTotal} kredit dihapuskan)."
                    }
                    _uiState.update { it.copy(isEvaluatingExpiry = false, feedbackMessage = msg) }
                    _uiState.value.selectedLotId?.let { loadDetail(it, showSpinner = false) }
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isEvaluatingExpiry = false,
                            feedbackMessage = res.error.message,
                        )
                    }
                }
            }
        }
    }

    private fun refreshConsumePreview(
        dialog: ConsumeFefoDialogState,
        tenants: List<Tenant>,
        summaries: List<CreditLotSummary>,
        nowEpochMs: Long,
    ): ConsumeFefoDialogState {
        val tenant = tenants.firstOrNull {
            it.tenantId == dialog.tenantId && it.customerModel == CustomerModel.PERFUME_PARTNER_CREDIT
        }
        if (tenant == null) {
            return dialog.copy(availableActiveBalance = 0, previewPlan = null, previewError = null)
        }
        val lotsWithBalance = summaries.map { CreditLotBalance(it.lot, it.remainingBalance) }
        val activeLots = CreditPolicy.selectFefoLots(lotsWithBalance, tenant.tenantId, nowEpochMs)
        val totalAvailable = activeLots.fold(0L) { acc, item -> acc + item.remainingBalance.toLong() }
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val parsedQty = dialog.quantityInput.trim().toIntOrNull()
        if (parsedQty == null || parsedQty <= 0) {
            return dialog.copy(
                availableActiveBalance = totalAvailable,
                previewPlan = null,
                previewError = null,
            )
        }
        return when (
            val plan = CreditPolicy.planFefoConsumption(
                tenant = tenant,
                lotsWithBalance = lotsWithBalance,
                quantityToConsume = parsedQty,
                nowEpochMs = nowEpochMs,
                isReconciliationFromLaundry = false,
            )
        ) {
            is DomainResult.Success -> dialog.copy(
                availableActiveBalance = totalAvailable,
                previewPlan = plan.value,
                previewError = null,
            )
            is DomainResult.Failure -> dialog.copy(
                availableActiveBalance = totalAvailable,
                previewPlan = null,
                previewError = plan.error.message,
            )
        }
    }

    private fun applyFilters(
        items: List<CreditLotSummary>,
        query: String,
        tenantFilter: String?,
        statusFilter: CreditLotStatus?,
    ): List<CreditLotSummary> {
        val normalizedQuery = query.trim().lowercase()
        return items.filter { summary ->
            val matchesTenant = tenantFilter == null || summary.lot.tenantId == tenantFilter
            val matchesStatus = statusFilter == null || summary.lot.status == statusFilter
            val matchesQuery = normalizedQuery.isEmpty() ||
                summary.lot.lotId.lowercase().contains(normalizedQuery) ||
                summary.lot.tenantId.lowercase().contains(normalizedQuery) ||
                summary.tenantDisplayName.lowercase().contains(normalizedQuery) ||
                summary.lot.productId.lowercase().contains(normalizedQuery)
            matchesTenant && matchesStatus && matchesQuery
        }
    }

    private fun newOperationId(prefix: String): String =
        "$prefix-${UUID.randomUUID().toString().take(12)}"

    private data class SnapshotData(
        val lots: List<CreditLot>,
        val ledgerEntries: List<CreditLedgerEntry>,
        val products: List<Product>,
        val tenants: List<Tenant>,
        val verifiedPayments: List<Payment>,
    )
}
