package com.sumberbarokah.adminapp.feature.backup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.core.backup.BackupCrypto
import com.sumberbarokah.adminapp.core.backup.BackupManager
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.usecase.backup.CreateBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.GetRecoveryReadinessUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.ObserveBackupHistoryUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.PrepareReplacementKeyPairUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.RestoreBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.SubmitRecoveryAuthorizationRequest
import com.sumberbarokah.adminapp.domain.usecase.backup.SubmitRootRecoveryAuthorizationUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.ValidateBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backupManager: BackupManager,
    private val observeBackupHistoryUseCase: ObserveBackupHistoryUseCase,
    private val createBackupUseCase: CreateBackupUseCase,
    private val validateBackupUseCase: ValidateBackupUseCase,
    private val restoreBackupUseCase: RestoreBackupUseCase,
    private val getRecoveryReadinessUseCase: GetRecoveryReadinessUseCase,
    private val prepareReplacementKeyPairUseCase: PrepareReplacementKeyPairUseCase,
    private val submitRootRecoveryAuthorizationUseCase: SubmitRootRecoveryAuthorizationUseCase,
    private val verifyReauthenticationUseCase: VerifyReauthenticationUseCase,
    private val authManager: AdministratorAuthManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    private var historyJob: Job? = null

    init {
        observeHistory()
        observeMaintenanceMode()
        refreshRecoveryReadiness()
    }

    fun retryLoad() {
        observeHistory()
        refreshRecoveryReadiness()
    }

    private fun observeHistory() {
        historyJob?.cancel()
        _uiState.update { it.copy(isLoadingHistory = true, historyLoadError = null) }
        historyJob = viewModelScope.launch {
            observeBackupHistoryUseCase()
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    _uiState.update {
                        it.copy(
                            isLoadingHistory = false,
                            historyLoadError = "Gagal memuat riwayat metadata backup lokal.",
                        )
                    }
                }
                .collect { records ->
                    _uiState.update {
                        it.copy(
                            isLoadingHistory = false,
                            historyLoadError = null,
                            backupHistory = records,
                        )
                    }
                }
        }
    }

    private fun observeMaintenanceMode() {
        viewModelScope.launch {
            backupManager.isMaintenanceMode.collect { active ->
                _uiState.update { it.copy(isMaintenanceMode = active) }
            }
        }
    }

    fun refreshRecoveryReadiness() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(recovery = it.recovery.copy(isLoading = true))
            }
            val result = withContext(Dispatchers.IO) { getRecoveryReadinessUseCase() }
            when (result) {
                is DomainResult.Success -> {
                    val readiness = result.value
                    _uiState.update { current ->
                        val selectedKey = current.recovery.selectedRecoveryKeyId
                            ?.takeIf { id -> readiness.pendingRecoveryKeys.any { it.keyId == id } }
                            ?: readiness.pendingRecoveryKeys.firstOrNull()?.keyId
                        current.copy(
                            recovery = current.recovery.copy(
                                isLoading = false,
                                deviceStatus = readiness.deviceStatus,
                                activeSigningKeyId = readiness.activeSigningKeyId,
                                activeSigningKeyFingerprint = readiness.activeSigningKeyFingerprint,
                                activeKeyPresentInLocalKeystore = readiness.activeKeyPresentInLocalKeystore,
                                pendingRecoveryKeys = readiness.pendingRecoveryKeys,
                                selectedRecoveryKeyId = selectedKey,
                                rootPublicKeyProvisioned = readiness.rootPublicKeyProvisioned,
                            ),
                        )
                    }
                }
                is DomainResult.Failure -> {
                    _uiState.update { current ->
                        current.copy(
                            recovery = current.recovery.copy(
                                isLoading = false,
                                recoveryBlockedMessage = result.error.message,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun onExportUriPicked(uriString: String?, displayName: String?) {
        if (uriString.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    createBackupDialog = null,
                    operationStatus = BackupOperationStatus.Cancelled("Pembuatan file ekspor SAF dibatalkan oleh pengguna."),
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                operationStatus = BackupOperationStatus.Idle,
                createBackupDialog = CreateBackupDialogState(
                    destinationUri = uriString,
                    displayName = displayName,
                ),
            )
        }
    }

    fun updateCreateBackupNote(note: String) {
        _uiState.update { current ->
            current.copy(
                createBackupDialog = current.createBackupDialog?.copy(
                    note = note,
                    errorMessage = null,
                    errorField = null,
                ),
            )
        }
    }

    fun cancelCreateBackupDialog() {
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                createBackupDialog = null,
                operationStatus = BackupOperationStatus.Cancelled("Pembuatan backup terenkripsi dibatalkan."),
            )
        }
    }

    fun submitCreateBackup(
        password: String,
        passwordConfirmation: String,
        adminPin: String,
    ) {
        val dialog = _uiState.value.createBackupDialog ?: return
        if (_uiState.value.isBusy) return

        val passwordChars = password.toCharArray()
        val confirmChars = passwordConfirmation.toCharArray()
        val pinChars = adminPin.toCharArray()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationStatus = BackupOperationStatus.InProgress("Memverifikasi PIN & membuat snapshot WAL konsisten…"),
                    createBackupDialog = dialog.copy(errorMessage = null, errorField = null),
                )
            }
            try {
                val proof = verifyPinForCriticalAction(pinChars) { errMsg ->
                    _uiState.update { current ->
                        current.copy(
                            operationStatus = BackupOperationStatus.Idle,
                            createBackupDialog = current.createBackupDialog?.copy(
                                errorMessage = errMsg,
                                errorField = "pin",
                            ),
                        )
                    }
                } ?: return@launch

                _uiState.update {
                    it.copy(
                        operationStatus = BackupOperationStatus.InProgress("Mengenkripsi Argon2id + AES-256-GCM & mengekspor ke SAF…"),
                    )
                }

                val result = try {
                    withContext(Dispatchers.IO) {
                        createBackupUseCase(
                            destinationUri = dialog.destinationUri,
                            password = passwordChars,
                            passwordConfirmation = confirmChars,
                            reauthProof = proof,
                            note = dialog.note,
                        )
                    }
                } finally {
                    authManager.clearReauthProof()
                }

                when (result) {
                    is DomainResult.Success -> {
                        _uiState.update {
                            it.copy(
                                createBackupDialog = null,
                                operationStatus = BackupOperationStatus.ExportSuccess(result.value),
                            )
                        }
                    }
                    is DomainResult.Failure -> {
                        _uiState.update { current ->
                            current.copy(
                                operationStatus = BackupOperationStatus.Error(
                                    code = result.error.code,
                                    message = result.error.message,
                                ),
                                createBackupDialog = current.createBackupDialog?.copy(
                                    errorMessage = result.error.message,
                                    errorField = result.error.field,
                                ),
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(
                        createBackupDialog = null,
                        operationStatus = BackupOperationStatus.Cancelled("Proses ekspor backup dibatalkan."),
                    )
                }
                throw ce
            } finally {
                BackupCrypto.zeroize(passwordChars)
                BackupCrypto.zeroize(confirmChars)
                PinSecurityPolicy.zeroize(pinChars)
            }
        }
    }

    fun onRestoreSourcePicked(uriString: String?, displayName: String?) {
        val currentToken = _uiState.value.restoreFlow.validatedPreview?.token?.tokenId
        validateBackupUseCase.discardToken(currentToken)

        if (uriString.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    restoreFlow = RestoreFlowState(),
                    operationStatus = BackupOperationStatus.Cancelled("Pemilihan file backup untuk restore dibatalkan."),
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                operationStatus = BackupOperationStatus.Idle,
                restoreFlow = RestoreFlowState(
                    selectedSourceUri = uriString,
                    selectedDisplayName = displayName,
                ),
            )
        }
    }

    fun submitValidateBackup(password: String) {
        val sourceUri = _uiState.value.restoreFlow.selectedSourceUri ?: return
        if (_uiState.value.isBusy) return
        val passwordChars = password.toCharArray()

        viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    operationStatus = BackupOperationStatus.InProgress("Memverifikasi header SBADM-BKP, tag GCM, kompatibilitas & integritas SQLite…"),
                    restoreFlow = current.restoreFlow.copy(
                        validatedPreview = null,
                        validationError = null,
                        restoreDialogError = null,
                    ),
                )
            }
            try {
                val result = withContext(Dispatchers.IO) {
                    validateBackupUseCase(sourceUri = sourceUri, password = passwordChars)
                }
                when (result) {
                    is DomainResult.Success -> {
                        _uiState.update { current ->
                            current.copy(
                                operationStatus = BackupOperationStatus.Idle,
                                restoreFlow = current.restoreFlow.copy(
                                    validatedPreview = result.value,
                                    validationError = null,
                                ),
                            )
                        }
                    }
                    is DomainResult.Failure -> {
                        _uiState.update { current ->
                            current.copy(
                                operationStatus = BackupOperationStatus.Error(
                                    code = result.error.code,
                                    message = result.error.message,
                                ),
                                restoreFlow = current.restoreFlow.copy(
                                    validatedPreview = null,
                                    validationError = result.error.message,
                                ),
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(operationStatus = BackupOperationStatus.Cancelled("Validasi file backup dibatalkan."))
                }
                throw ce
            } finally {
                BackupCrypto.zeroize(passwordChars)
            }
        }
    }

    fun openRestoreConfirmation() {
        if (_uiState.value.restoreFlow.validatedPreview == null || _uiState.value.isBusy) return
        _uiState.update { current ->
            current.copy(
                restoreFlow = current.restoreFlow.copy(
                    showRestoreConfirmDialog = true,
                    restoreDialogError = null,
                ),
            )
        }
    }

    fun dismissRestoreConfirmation() {
        if (_uiState.value.isBusy) return
        _uiState.update { current ->
            current.copy(
                restoreFlow = current.restoreFlow.copy(
                    showRestoreConfirmDialog = false,
                    restoreDialogError = null,
                ),
            )
        }
    }

    fun cancelValidatedRestore() {
        if (_uiState.value.isBusy) return
        val tokenId = _uiState.value.restoreFlow.validatedPreview?.token?.tokenId
        validateBackupUseCase.discardToken(tokenId)
        _uiState.update {
            it.copy(
                restoreFlow = RestoreFlowState(),
                operationStatus = BackupOperationStatus.Cancelled("Alur restore dibatalkan dan file sementara telah dibersihkan."),
            )
        }
    }

    fun confirmRestoreWithPin(adminPin: String) {
        val preview = _uiState.value.restoreFlow.validatedPreview ?: return
        if (_uiState.value.isBusy) return
        val pinChars = adminPin.toCharArray()

        viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    operationStatus = BackupOperationStatus.InProgress("Memasuki maintenance mode, membuat rollback copy, dan memulihkan database…"),
                    restoreFlow = current.restoreFlow.copy(restoreDialogError = null),
                )
            }
            try {
                val proof = verifyPinForCriticalAction(pinChars) { errMsg ->
                    _uiState.update { current ->
                        current.copy(
                            operationStatus = BackupOperationStatus.Idle,
                            restoreFlow = current.restoreFlow.copy(restoreDialogError = errMsg),
                        )
                    }
                } ?: return@launch

                val result = try {
                    withContext(Dispatchers.IO) {
                        restoreBackupUseCase(
                            validatedToken = preview.token,
                            reauthProof = proof,
                        )
                    }
                } finally {
                    authManager.clearReauthProof()
                }

                when (result) {
                    is DomainResult.Success -> {
                        _uiState.update {
                            it.copy(
                                restoreFlow = RestoreFlowState(),
                                operationStatus = BackupOperationStatus.RestoreSuccess(result.value),
                            )
                        }
                        refreshRecoveryReadiness()
                    }
                    is DomainResult.Failure -> {
                        _uiState.update { current ->
                            current.copy(
                                operationStatus = BackupOperationStatus.Error(
                                    code = result.error.code,
                                    message = result.error.message,
                                ),
                                restoreFlow = current.restoreFlow.copy(
                                    showRestoreConfirmDialog = false,
                                    restoreDialogError = null,
                                ),
                            )
                        }
                        refreshRecoveryReadiness()
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(operationStatus = BackupOperationStatus.Cancelled("Proses restore dibatalkan."))
                }
                throw ce
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
            }
        }
    }

    fun updateOldDeviceNoLongerUsed(checked: Boolean) {
        _uiState.update { current ->
            current.copy(
                recovery = current.recovery.copy(
                    oldDeviceNoLongerUsedConfirmed = checked,
                    recoveryBlockedMessage = null,
                    recoveryFeedbackMessage = null,
                ),
            )
        }
    }

    fun updateOldDeviceDeactivated(checked: Boolean) {
        _uiState.update { current ->
            current.copy(
                recovery = current.recovery.copy(
                    oldDeviceOperationallyDeactivatedConfirmed = checked,
                    recoveryBlockedMessage = null,
                    recoveryFeedbackMessage = null,
                ),
            )
        }
    }

    fun selectRecoveryKey(keyId: String) {
        _uiState.update { current ->
            current.copy(
                recovery = current.recovery.copy(
                    selectedRecoveryKeyId = keyId,
                    recoveryBlockedMessage = null,
                ),
            )
        }
    }

    fun updateRootEnvelopeInput(value: String) {
        _uiState.update { current ->
            current.copy(
                recovery = current.recovery.copy(
                    rootEnvelopeInput = value,
                    recoveryBlockedMessage = null,
                ),
            )
        }
    }

    fun requestPrepareRecoveryKeyPair() {
        if (_uiState.value.isBusy) return
        _uiState.update { current ->
            current.copy(
                recovery = current.recovery.copy(
                    pendingPinAction = RecoveryPinAction.PREPARE_KEYPAIR,
                    recoveryPinDialogError = null,
                    recoveryBlockedMessage = null,
                    recoveryFeedbackMessage = null,
                ),
            )
        }
    }

    fun requestSubmitRootAuthorization() {
        if (_uiState.value.isBusy) return
        val recoveryState = _uiState.value.recovery
        if (!recoveryState.oldDeviceNoLongerUsedConfirmed ||
            !recoveryState.oldDeviceOperationallyDeactivatedConfirmed
        ) {
            val msg = "Konfirmasikan terlebih dahulu bahwa perangkat lama tidak digunakan lagi dan telah dinonaktifkan secara operasional."
            _uiState.update { current ->
                current.copy(
                    operationStatus = BackupOperationStatus.RecoveryBlocked(msg),
                    recovery = current.recovery.copy(recoveryBlockedMessage = msg),
                )
            }
            return
        }
        _uiState.update { current ->
            current.copy(
                recovery = current.recovery.copy(
                    pendingPinAction = RecoveryPinAction.SUBMIT_ROOT_AUTHORIZATION,
                    recoveryPinDialogError = null,
                    recoveryBlockedMessage = null,
                    recoveryFeedbackMessage = null,
                ),
            )
        }
    }

    fun dismissRecoveryPinDialog() {
        if (_uiState.value.isBusy) return
        _uiState.update { current ->
            current.copy(
                recovery = current.recovery.copy(
                    pendingPinAction = null,
                    recoveryPinDialogError = null,
                ),
            )
        }
    }

    fun confirmRecoveryPinAction(adminPin: String) {
        val action = _uiState.value.recovery.pendingPinAction ?: return
        if (_uiState.value.isBusy) return
        val pinChars = adminPin.toCharArray()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationStatus = BackupOperationStatus.InProgress("Memverifikasi PIN & memproses operasi recovery…"),
                    recovery = it.recovery.copy(recoveryPinDialogError = null),
                )
            }
            try {
                val proof = verifyPinForCriticalAction(pinChars) { errMsg ->
                    _uiState.update { current ->
                        current.copy(
                            operationStatus = BackupOperationStatus.Idle,
                            recovery = current.recovery.copy(recoveryPinDialogError = errMsg),
                        )
                    }
                } ?: return@launch

                val recoveryState = _uiState.value.recovery
                when (action) {
                    RecoveryPinAction.PREPARE_KEYPAIR -> {
                        val res = try {
                            withContext(Dispatchers.IO) {
                                prepareReplacementKeyPairUseCase(proof)
                            }
                        } finally {
                            authManager.clearReauthProof()
                        }
                        when (res) {
                            is DomainResult.Success -> {
                                _uiState.update { current ->
                                    current.copy(
                                        operationStatus = BackupOperationStatus.Idle,
                                        recovery = current.recovery.copy(
                                            pendingPinAction = null,
                                            selectedRecoveryKeyId = res.value.keyId,
                                            recoveryFeedbackMessage = "Keypair perangkat baru (${res.value.keyId}) dibuat di Android Keystore berstatus PENDING. Aktivasi tetap menunggu otorisasi Root Key.",
                                            recoveryBlockedMessage = null,
                                        ),
                                    )
                                }
                                refreshRecoveryReadiness()
                            }
                            is DomainResult.Failure -> {
                                _uiState.update { current ->
                                    current.copy(
                                        operationStatus = BackupOperationStatus.Error(res.error.code, res.error.message),
                                        recovery = current.recovery.copy(
                                            pendingPinAction = null,
                                            recoveryBlockedMessage = res.error.message,
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    RecoveryPinAction.SUBMIT_ROOT_AUTHORIZATION -> {
                        val res = try {
                            withContext(Dispatchers.IO) {
                                submitRootRecoveryAuthorizationUseCase(
                                    SubmitRecoveryAuthorizationRequest(
                                        targetKeyId = recoveryState.selectedRecoveryKeyId.orEmpty(),
                                        rawRootEnvelope = recoveryState.rootEnvelopeInput,
                                        oldDeviceNoLongerUsedConfirmed = recoveryState.oldDeviceNoLongerUsedConfirmed,
                                        oldDeviceOperationallyDeactivatedConfirmed = recoveryState.oldDeviceOperationallyDeactivatedConfirmed,
                                        reauthProof = proof,
                                    ),
                                )
                            }
                        } finally {
                            authManager.clearReauthProof()
                        }
                        when (res) {
                            is DomainResult.Success -> {
                                _uiState.update { current ->
                                    current.copy(
                                        operationStatus = BackupOperationStatus.Idle,
                                        recovery = current.recovery.copy(
                                            pendingPinAction = null,
                                            recoveryFeedbackMessage = "Otorisasi Root berhasil diverifikasi.",
                                        ),
                                    )
                                }
                                refreshRecoveryReadiness()
                            }
                            is DomainResult.Failure -> {
                                _uiState.update { current ->
                                    current.copy(
                                        operationStatus = BackupOperationStatus.RecoveryBlocked(res.error.message),
                                        recovery = current.recovery.copy(
                                            pendingPinAction = null,
                                            recoveryBlockedMessage = res.error.message,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
            }
        }
    }

    fun clearOperationStatus() {
        if (_uiState.value.operationStatus is BackupOperationStatus.InProgress) return
        _uiState.update { it.copy(operationStatus = BackupOperationStatus.Idle) }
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

    override fun onCleared() {
        validateBackupUseCase.discardToken(_uiState.value.restoreFlow.validatedPreview?.token?.tokenId)
        super.onCleared()
    }
}
