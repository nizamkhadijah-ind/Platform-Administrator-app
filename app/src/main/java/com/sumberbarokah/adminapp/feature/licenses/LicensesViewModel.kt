package com.sumberbarokah.adminapp.feature.licenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseModerationAction
import com.sumberbarokah.adminapp.domain.usecase.license.ObserveLicensesUseCase
import com.sumberbarokah.adminapp.domain.usecase.license.SuspendOrRevokeLicenseRequest
import com.sumberbarokah.adminapp.domain.usecase.license.SuspendOrRevokeLicenseUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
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
 * ViewModel License Management (T13).
 *
 * - Membaca daftar lisensi dan histori issuance secara lokal (read-only untuk histori).
 * - Suspend dan Revoke wajib melalui SuspendOrRevokeLicenseUseCase dengan alasan dan
 *   autentikasi ulang PIN administrator (VerifyReauthenticationUseCase + AdministratorAuthManager).
 * - Tidak pernah mengubah atau menghapus histori issuance_requests.
 */
@HiltViewModel
class LicensesViewModel @Inject constructor(
    private val licenseRepository: LicenseRepository,
    private val observeLicensesUseCase: ObserveLicensesUseCase,
    private val suspendOrRevokeLicenseUseCase: SuspendOrRevokeLicenseUseCase,
    private val verifyReauthenticationUseCase: VerifyReauthenticationUseCase,
    private val authManager: AdministratorAuthManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LicensesUiState())
    val uiState: StateFlow<LicensesUiState> = _uiState.asStateFlow()

    private var observeJob: Job? = null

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
                observeLicensesUseCase.observeAll(),
                licenseRepository.observeAllIssuanceRequests(),
            ) { licenses, issuanceRequests -> licenses to issuanceRequests }
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadError = "Gagal memuat daftar lisensi dari penyimpanan lokal.",
                        )
                    }
                }
                .collect { (licenses, issuanceRequests) ->
                    _uiState.update { current ->
                        val keepSelection = current.selectedLicenseInternalId?.takeIf { id ->
                            licenses.any { it.id == id }
                        }
                        current.copy(
                            isLoading = false,
                            loadError = null,
                            allLicenses = licenses,
                            allIssuanceRequests = issuanceRequests,
                            selectedLicenseInternalId = keepSelection,
                        )
                    }
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun updateStatusFilter(status: LicenseStatus?) {
        _uiState.update { it.copy(statusFilter = status) }
    }

    fun updateProductFilter(productId: String?) {
        _uiState.update { it.copy(productFilter = productId) }
    }

    fun clearAllFilters() {
        _uiState.update {
            it.copy(searchQuery = "", statusFilter = null, productFilter = null)
        }
    }

    fun selectLicense(licenseInternalId: String) {
        _uiState.update { it.copy(selectedLicenseInternalId = licenseInternalId) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedLicenseInternalId = null) }
    }

    fun openActionDialog(license: LicenseRecord, action: LicenseModerationAction) {
        _uiState.update {
            it.copy(
                actionDialogState = LicenseActionDialogState(
                    license = license,
                    action = action,
                ),
            )
        }
    }

    fun updateActionReason(reason: String) {
        _uiState.update { current ->
            current.copy(
                actionDialogState = current.actionDialogState?.copy(
                    reason = reason,
                    errorMessage = null,
                ),
            )
        }
    }

    fun dismissActionDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(actionDialogState = null) }
    }

    fun confirmActionWithPin(currentPin: String) {
        val state = _uiState.value
        val dialog = state.actionDialogState ?: return
        if (state.isSubmitting) return

        val normalizedReason = dialog.reason.trim()
        if (normalizedReason.isEmpty()) {
            _uiState.update { current ->
                current.copy(
                    actionDialogState = current.actionDialogState?.copy(
                        errorMessage = "Alasan wajib diisi sebelum mengubah status lisensi.",
                    ),
                )
            }
            return
        }

        if (currentPin.isBlank()) {
            _uiState.update { current ->
                current.copy(
                    actionDialogState = current.actionDialogState?.copy(
                        errorMessage = "PIN administrator wajib diisi untuk autentikasi ulang.",
                    ),
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            val pinChars = currentPin.toCharArray()
            try {
                val proof = verifyPinForCriticalAction(pinChars) { errorMessage ->
                    _uiState.update { current ->
                        current.copy(
                            actionDialogState = current.actionDialogState?.copy(
                                errorMessage = errorMessage,
                            ),
                        )
                    }
                } ?: return@launch

                val result = suspendOrRevokeLicenseUseCase(
                    SuspendOrRevokeLicenseRequest(
                        licenseIdOrInternalId = dialog.license.id,
                        action = dialog.action,
                        reason = normalizedReason,
                        reauthProof = proof,
                    ),
                )

                when (result) {
                    is DomainResult.Success -> {
                        val updated = result.value.licenseRecord
                        val actionLabel = when (dialog.action) {
                            LicenseModerationAction.SUSPEND -> "ditangguhkan"
                            LicenseModerationAction.REVOKE -> "dicabut"
                        }
                        _uiState.update {
                            it.copy(
                                actionDialogState = null,
                                feedbackMessage = "Lisensi ${updated.licenseId} berhasil $actionLabel (${updated.status.name}).",
                            )
                        }
                    }
                    is DomainResult.Failure -> _uiState.update { current ->
                        current.copy(
                            actionDialogState = current.actionDialogState?.copy(
                                errorMessage = result.error.message,
                            ),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
                authManager.clearReauthProof()
                _uiState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    private suspend fun verifyPinForCriticalAction(
        pinChars: CharArray,
        onError: (String) -> Unit,
    ): ReauthenticationProof? {
        return when (val verifyRes = verifyReauthenticationUseCase(pinChars)) {
            is DomainResult.Failure -> {
                onError(verifyRes.error.message)
                null
            }
            is DomainResult.Success -> when (val outcome = verifyRes.value) {
                is PinVerificationResult.Unlocked -> {
                    authManager.storeReauthProof(outcome.reauthenticationProof)
                    outcome.reauthenticationProof
                }
                is PinVerificationResult.WrongPin -> {
                    authManager.updateLockState(outcome.failedAttempts, null)
                    onError("PIN salah. Sisa percobaan sebelum penguncian: ${outcome.attemptsBeforeLockout}.")
                    null
                }
                is PinVerificationResult.LockedOut -> {
                    val secs = ((outcome.remainingLockoutMs + 999L) / 1000L).coerceAtLeast(1L)
                    authManager.updateLockState(outcome.failedAttempts, outcome.lockoutUntilEpochMs)
                    onError("Akses dikunci sementara. Coba lagi dalam $secs detik.")
                    null
                }
                PinVerificationResult.RecoveryRequired -> {
                    authManager.markRecoveryRequired()
                    onError("Perangkat memerlukan recovery resmi Root Key.")
                    null
                }
                PinVerificationResult.NotConfigured -> {
                    onError("Administrator belum diinisialisasi.")
                    null
                }
            }
        }
    }
}
