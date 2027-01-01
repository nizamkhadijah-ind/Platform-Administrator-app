package com.sumberbarokah.adminapp.feature.devices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeleteRejectedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.GetDeviceDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.ObserveDevicesUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RecoverRevokedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RejectDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RevokeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.SuspendDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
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
 * ViewModel Device Registry (T07).
 *
 * Sengaja TIDAK menyuntikkan `RegisterOrResolveDeviceUseCase`: tidak ada form bebas `device_id`.
 * Seluruh mutasi sensitif (Authorize/Suspend/Revoke/Transfer) wajib autentikasi ulang PIN nyata
 * menggunakan mekanisme T04 (`VerifyReauthenticationUseCase` + `AdministratorAuthManager`).
 */
@HiltViewModel
class DevicesViewModel @Inject constructor(
    private val observeDevicesUseCase: ObserveDevicesUseCase,
    private val observeProductsUseCase: ObserveProductsUseCase,
    private val getDeviceDetailUseCase: GetDeviceDetailUseCase,
    private val authorizeDeviceUseCase: AuthorizeDeviceUseCase,
    private val suspendDeviceUseCase: SuspendDeviceUseCase,
    private val rejectDeviceUseCase: RejectDeviceUseCase,
    private val revokeDeviceUseCase: RevokeDeviceUseCase,
    private val recoverRevokedDeviceUseCase: RecoverRevokedDeviceUseCase,
    private val deleteRejectedDeviceUseCase: DeleteRejectedDeviceUseCase,
    private val transferDeviceUseCase: TransferDeviceUseCase,
    private val verifyReauthenticationUseCase: VerifyReauthenticationUseCase,
    private val authManager: AdministratorAuthManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DevicesUiState())
    val uiState: StateFlow<DevicesUiState> = _uiState.asStateFlow()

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
                observeDevicesUseCase(),
                observeProductsUseCase(),
            ) { devices, products -> devices to products }
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadError = "Gagal memuat daftar perangkat dari penyimpanan lokal.",
                        )
                    }
                }
                .collect { (devices, products) ->
                    val selectedId = _uiState.value.selectedDeviceInternalId
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadError = null,
                            allDevices = devices,
                            availableProducts = products,
                        )
                    }
                    if (selectedId != null) {
                        if (devices.any { it.id == selectedId }) {
                            loadDeviceDetail(selectedId)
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

    fun updateStatusFilter(status: DeviceStatus?) {
        _uiState.update { it.copy(statusFilter = status) }
    }

    fun clearAllFilters() {
        _uiState.update {
            it.copy(searchQuery = "", productFilter = null, statusFilter = null)
        }
    }

    fun selectDevice(deviceInternalId: String) {
        _uiState.update {
            it.copy(
                selectedDeviceInternalId = deviceInternalId,
                isDetailLoading = true,
                detailError = null,
            )
        }
        loadDeviceDetail(deviceInternalId)
    }

    fun clearSelection() {
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedDeviceInternalId = null,
                selectedDetail = null,
                isDetailLoading = false,
                detailError = null,
            )
        }
    }

    fun refreshSelectedDetail() {
        val selectedId = _uiState.value.selectedDeviceInternalId ?: return
        loadDeviceDetail(selectedId)
    }

    private fun loadDeviceDetail(deviceInternalId: String) {
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            _uiState.update { it.copy(isDetailLoading = true, detailError = null) }
            try {
                when (val result = getDeviceDetailUseCase(deviceInternalId)) {
                    is DomainResult.Success -> _uiState.update {
                        it.copy(
                            selectedDeviceInternalId = result.value.device.id,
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

    fun requestDeviceAction(device: Device, action: DeviceReauthActionType) {
        val tenantName = _uiState.value.selectedDetail?.tenant?.displayName
        _uiState.update {
            it.copy(
                actionDialogState = DeviceActionDialogState(
                    device = device,
                    action = action,
                    tenantName = tenantName,
                ),
            )
        }
    }

    fun updateActionReason(reason: String) {
        _uiState.update { state ->
            state.copy(
                actionDialogState = state.actionDialogState?.copy(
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

    fun confirmDeviceAction(currentPin: String) {
        val state = _uiState.value
        val dialog = state.actionDialogState ?: return
        if (state.isSubmitting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            val pinChars = currentPin.toCharArray()
            try {
                val proof = verifyPinForCriticalAction(pinChars) { errorMessage ->
                    _uiState.update { current ->
                        current.copy(
                            actionDialogState = current.actionDialogState?.copy(errorMessage = errorMessage),
                        )
                    }
                } ?: return@launch

                val result = when (dialog.action) {
                    DeviceReauthActionType.AUTHORIZE ->
                        authorizeDeviceUseCase(dialog.device.id, dialog.reason, proof)
                    DeviceReauthActionType.SUSPEND ->
                        suspendDeviceUseCase(dialog.device.id, dialog.reason, proof)
                    DeviceReauthActionType.REJECT ->
                        rejectDeviceUseCase(dialog.device.id, dialog.reason, proof)
                    DeviceReauthActionType.REVOKE ->
                        revokeDeviceUseCase(dialog.device.id, dialog.reason, proof)
                    DeviceReauthActionType.RECOVER ->
                        recoverRevokedDeviceUseCase(dialog.device.id, dialog.reason, proof)
                    DeviceReauthActionType.DELETE ->
                        deleteRejectedDeviceUseCase(dialog.device.id, dialog.reason, proof)
                }

                when (result) {
                    is DomainResult.Success -> {
                        val updated = result.value
                        if (dialog.action == DeviceReauthActionType.DELETE) {
                            detailJob?.cancel()
                            _uiState.update {
                                it.copy(
                                    actionDialogState = null,
                                    selectedDeviceInternalId = null,
                                    selectedDetail = null,
                                    isDetailLoading = false,
                                    detailError = null,
                                    feedbackMessage = "Perangkat ${updated.deviceId} berhasil dihapus. Perangkat dapat didaftarkan ulang melalui QR Request baru.",
                                )
                            }
                        } else {
                            val verb = when (dialog.action) {
                                DeviceReauthActionType.AUTHORIZE -> "diotorisasi"
                                DeviceReauthActionType.SUSPEND -> "ditangguhkan"
                                DeviceReauthActionType.REJECT -> "ditolak"
                                DeviceReauthActionType.REVOKE -> "dicabut"
                                DeviceReauthActionType.RECOVER -> "dipulihkan"
                                DeviceReauthActionType.DELETE -> "dihapus"
                            }
                            _uiState.update {
                                it.copy(
                                    actionDialogState = null,
                                    feedbackMessage = "Perangkat ${updated.deviceId} berhasil $verb (${updated.status.name}).",
                                )
                            }
                            loadDeviceDetail(updated.id)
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
                _uiState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun openTransferDialog() {
        val detail = _uiState.value.selectedDetail ?: return
        _uiState.update {
            it.copy(
                transferDialogState = DeviceTransferDialogState(
                    sourceDevice = detail.device,
                    eligibleTargets = detail.eligibleTransferTargets,
                ),
            )
        }
    }

    fun selectTransferTarget(targetInternalId: String) {
        _uiState.update { state ->
            state.copy(
                transferDialogState = state.transferDialogState?.copy(
                    selectedTargetInternalId = targetInternalId,
                    errorMessage = null,
                ),
            )
        }
    }

    fun updateTransferReason(reason: String) {
        _uiState.update { state ->
            state.copy(
                transferDialogState = state.transferDialogState?.copy(
                    reason = reason,
                    errorMessage = null,
                ),
            )
        }
    }

    fun dismissTransferDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(transferDialogState = null) }
    }

    fun confirmTransfer(currentPin: String) {
        val state = _uiState.value
        val dialog = state.transferDialogState ?: return
        if (state.isSubmitting) return

        val target = dialog.selectedTarget
        if (target == null) {
            _uiState.update { current ->
                current.copy(
                    transferDialogState = current.transferDialogState?.copy(
                        errorMessage = "Pilih perangkat tujuan pengganti yang sudah terdaftar (PENDING).",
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
                            transferDialogState = current.transferDialogState?.copy(errorMessage = errorMessage),
                        )
                    }
                } ?: return@launch

                when (
                    val result = transferDeviceUseCase(
                        request = TransferDeviceRequest(
                            sourceDeviceInternalId = dialog.sourceDevice.id,
                            targetDeviceId = target.deviceId,
                            targetDeviceLabel = target.deviceLabel,
                            targetAppVersion = target.appVersion,
                            targetContractVersion = target.contractVersion,
                            reason = dialog.reason,
                        ),
                        reauthProof = proof,
                    )
                ) {
                    is DomainResult.Success -> {
                        val transferred = result.value
                        _uiState.update {
                            it.copy(
                                transferDialogState = null,
                                selectedDeviceInternalId = transferred.targetDevice.id,
                                feedbackMessage = "Otorisasi berhasil ditransfer dari ${transferred.sourceDevice.deviceId} ke ${transferred.targetDevice.deviceId}.",
                            )
                        }
                        loadDeviceDetail(transferred.targetDevice.id)
                    }
                    is DomainResult.Failure -> _uiState.update { current ->
                        current.copy(
                            transferDialogState = current.transferDialogState?.copy(
                                errorMessage = result.error.message,
                            ),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
                _uiState.update { it.copy(isSubmitting = false) }
            }
        }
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

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }
}
