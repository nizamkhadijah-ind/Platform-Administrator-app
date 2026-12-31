package com.sumberbarokah.adminapp.feature.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.core.security.AdminSessionState
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.core.security.BiometricAvailability
import com.sumberbarokah.adminapp.core.backup.BackupCrypto
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyAttestationStore
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyLifecycleAction
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.usecase.security.BootstrapAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ChangeAdministratorPinUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ClearPosTrustedKeyAttestationUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ExportSigningKeyBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ExportSigningPublicKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.GenerateSigningKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.GetAdministratorSetupStateUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ManageSigningKeyLifecycleUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ObserveSigningKeysUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.RecordPosTrustedKeyAttestationUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.RestoreSigningKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ValidateSigningKeyBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class SecurityViewModel @Inject constructor(
    private val authManager: AdministratorAuthManager,
    private val getSetupStateUseCase: GetAdministratorSetupStateUseCase,
    private val observeSigningKeysUseCase: ObserveSigningKeysUseCase,
    private val bootstrapAdministratorUseCase: BootstrapAdministratorUseCase,
    private val unlockAdministratorUseCase: UnlockAdministratorUseCase,
    private val verifyReauthenticationUseCase: VerifyReauthenticationUseCase,
    private val changeAdministratorPinUseCase: ChangeAdministratorPinUseCase,
    private val generateSigningKeyUseCase: GenerateSigningKeyUseCase,
    private val manageSigningKeyLifecycleUseCase: ManageSigningKeyLifecycleUseCase,
    private val exportSigningPublicKeyUseCase: ExportSigningPublicKeyUseCase,
    private val posTrustedKeyAttestationStore: PosTrustedKeyAttestationStore,
    private val posTrustedKeyProvisioningGate: PosTrustedKeyProvisioningGate,
    private val signingKeyRepository: SigningKeyRepository,
    private val recordPosTrustedKeyAttestationUseCase: RecordPosTrustedKeyAttestationUseCase,
    private val clearPosTrustedKeyAttestationUseCase: ClearPosTrustedKeyAttestationUseCase,
    private val signingService: SigningService,
    private val exportSigningKeyBackupUseCase: ExportSigningKeyBackupUseCase,
    private val validateSigningKeyBackupUseCase: ValidateSigningKeyBackupUseCase,
    private val restoreSigningKeyUseCase: RestoreSigningKeyUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SecurityUiState())
    val uiState: StateFlow<SecurityUiState> = _uiState.asStateFlow()

    private var lockoutTickerJob: Job? = null
    private var posTrustedKeyCheckJob: Job? = null

    init {
        observeSecuritySession()
        observeSetupState()
        observeSigningKeys()
        refreshPosTrustedKeyVerification()
    }

    /**
     * Memuat metadata attestation dan menjalankan self-test kriptografi nyata melalui
     * [PosTrustedKeyProvisioningGate] terhadap signing key aktif di Android Keystore.
     * UI tidak pernah menganggap key terverifikasi hanya karena data tersimpan di SharedPreferences.
     */
    fun refreshPosTrustedKeyVerification() {
        posTrustedKeyCheckJob?.cancel()
        val attestation = posTrustedKeyAttestationStore.load()
        _uiState.update {
            it.copy(
                posTrustedKeyAttestation = attestation,
                isCheckingPosTrustedKey = true,
                posTrustedKeyLiveVerified = false,
                posTrustedKeyLiveError = null,
            )
        }
        posTrustedKeyCheckJob = viewModelScope.launch {
            val (liveVerified, liveError) = withContext(Dispatchers.IO) {
                val activeKey = when (val res = signingKeyRepository.getByStatus(SigningKeyStatus.ACTIVE)) {
                    is DomainResult.Success -> res.value.firstOrNull {
                        it.keyRole == SigningKeyRole.ADMIN_SIGNING
                    }
                    is DomainResult.Failure -> return@withContext false to res.error.message
                }
                if (activeKey == null) {
                    return@withContext false to "Signing key aktif Administrator belum tersedia."
                }
                when (val gateRes = posTrustedKeyProvisioningGate.verifyTrustedForPos(activeKey)) {
                    is DomainResult.Success -> true to null
                    is DomainResult.Failure -> false to gateRes.error.message
                }
            }
            _uiState.update {
                it.copy(
                    posTrustedKeyAttestation = posTrustedKeyAttestationStore.load(),
                    isCheckingPosTrustedKey = false,
                    posTrustedKeyLiveVerified = liveVerified,
                    posTrustedKeyLiveError = liveError,
                )
            }
        }
    }

    private fun observeSecuritySession() {
        viewModelScope.launch {
            authManager.sessionState.collect { session ->
                _uiState.update { current ->
                    current.copy(
                        sessionState = session,
                        showSecuritySettings = if (session is AdminSessionState.Unlocked) {
                            current.showSecuritySettings
                        } else {
                            false
                        },
                        pendingKeyAction = if (session is AdminSessionState.Unlocked) {
                            current.pendingKeyAction
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    private fun observeSetupState() {
        viewModelScope.launch {
            getSetupStateUseCase.observe()
                .catch { e ->
                    if (e is CancellationException) throw e
                    authManager.reportError("Gagal memuat status keamanan lokal dari penyimpanan.")
                }
                .collect { setupState ->
                    authManager.applySetupState(setupState)
                    _uiState.update { current ->
                        current.copy(
                            activeSigningKeyId = setupState.activeSigningKeyId,
                            deviceStatus = setupState.administratorDeviceStatus,
                            failedAttempts = setupState.failedAttempts,
                            lockoutUntilEpochMs = setupState.lockoutUntil,
                        )
                    }
                    syncLockoutCountdown(setupState.lockoutUntil)
                }
        }
    }

    private fun observeSigningKeys() {
        viewModelScope.launch {
            observeSigningKeysUseCase()
                .catch { e ->
                    if (e is CancellationException) throw e
                    _uiState.update {
                        it.copy(keyActionErrorMessage = "Gagal membaca daftar metadata signing key.")
                    }
                }
                .collect { keys ->
                    _uiState.update { it.copy(signingKeys = keys) }
                    refreshKeyRecoveryMetadata(keys)
                    refreshPosTrustedKeyVerification()
                }
        }
    }

    private fun refreshKeyRecoveryMetadata(keys: List<SigningKey> = _uiState.value.signingKeys) {
        viewModelScope.launch {
            val (recoverable, timestamps) = withContext(Dispatchers.IO) {
                val recoverableSet = linkedSetOf<String>()
                val tsMap = linkedMapOf<String, Long>()
                for (key in keys) {
                    if (signingService.isRecoverableKey(key.keystoreAlias)) {
                        recoverableSet.add(key.keyId)
                    }
                    val ts = signingService.getKeyBackupTimestamp(key.keyId)
                    if (ts != null && ts > 0L) {
                        tsMap[key.keyId] = ts
                    }
                }
                recoverableSet to tsMap
            }
            _uiState.update {
                it.copy(
                    recoverableKeyIds = recoverable,
                    keyBackupTimestamps = timestamps,
                )
            }
        }
    }

    fun updateBiometricAvailability(availability: BiometricAvailability) {
        _uiState.update { it.copy(biometricAvailability = availability) }
    }

    fun submitBootstrap(pin: String, pinConfirmation: String) {
        if (_uiState.value.isSubmitting) return
        val pinChars = pin.toCharArray()
        val confirmChars = pinConfirmation.toCharArray()
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, errorMessage = null, errorField = null, successMessage = null)
            }
            try {
                val result = withContext(Dispatchers.Default) {
                    bootstrapAdministratorUseCase(pin = pinChars, pinConfirmation = confirmChars)
                }
                when (result) {
                    is DomainResult.Success -> {
                        val stateResult = withContext(Dispatchers.IO) { getSetupStateUseCase() }
                        if (stateResult is DomainResult.Success) {
                            authManager.applySetupState(stateResult.value)
                        }
                        // Setelah bootstrap selesai, arahkan langsung ke App Lock agar PIN segera diverifikasi
                        // dan administrator masuk dengan sesi terautentikasi yang jelas.
                        authManager.lock()
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                successMessage = "Administrator berhasil diinisialisasi. Silakan masukkan PIN untuk membuka aplikasi.",
                            )
                        }
                    }
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                errorMessage = result.error.message,
                                errorField = result.error.field,
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
                PinSecurityPolicy.zeroize(confirmChars)
            }
        }
    }

    fun submitUnlock(pin: String) {
        if (_uiState.value.isSubmitting) return
        val pinChars = pin.toCharArray()
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, errorMessage = null, errorField = null, successMessage = null)
            }
            try {
                val result = withContext(Dispatchers.Default) {
                    unlockAdministratorUseCase(pinChars)
                }
                when (result) {
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                errorMessage = result.error.message,
                                errorField = result.error.field,
                            )
                        }
                    }
                    is DomainResult.Success -> handleUnlockOutcome(result.value)
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
            }
        }
    }

    private fun handleUnlockOutcome(outcome: PinVerificationResult) {
        when (outcome) {
            is PinVerificationResult.Unlocked -> {
                syncLockoutCountdown(null)
                authManager.markUnlockedByPin(outcome.reauthenticationProof)
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = null,
                        errorField = null,
                        failedAttempts = 0,
                        lockoutUntilEpochMs = null,
                        remainingLockoutSeconds = 0L,
                    )
                }
            }
            is PinVerificationResult.WrongPin -> {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        failedAttempts = outcome.failedAttempts,
                        errorField = "pin",
                        errorMessage = "PIN salah. Sisa percobaan sebelum penguncian sementara: ${outcome.attemptsBeforeLockout}.",
                    )
                }
            }
            is PinVerificationResult.LockedOut -> {
                authManager.updateLockState(outcome.failedAttempts, outcome.lockoutUntilEpochMs)
                syncLockoutCountdown(outcome.lockoutUntilEpochMs)
                val seconds = ((outcome.remainingLockoutMs + 999L) / 1000L).coerceAtLeast(1L)
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        failedAttempts = outcome.failedAttempts,
                        lockoutUntilEpochMs = outcome.lockoutUntilEpochMs,
                        errorField = "pin",
                        errorMessage = "Terlalu banyak percobaan gagal. Coba lagi dalam $seconds detik.",
                    )
                }
            }
            PinVerificationResult.RecoveryRequired -> {
                authManager.markRecoveryRequired()
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = "Perangkat memerlukan recovery resmi dengan otorisasi Root Key.",
                    )
                }
            }
            PinVerificationResult.NotConfigured -> {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = "Bootstrap administrator belum selesai.",
                    )
                }
            }
        }
    }

    fun onBiometricAuthenticated() {
        val unlocked = authManager.markUnlockedByBiometric()
        if (!unlocked) {
            _uiState.update {
                it.copy(errorMessage = "Biometrik tidak dapat digunakan saat ini. Silakan masukkan PIN.")
            }
        } else {
            _uiState.update { it.copy(errorMessage = null, errorField = null) }
        }
    }

    fun onBiometricError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    fun onAppBackgrounded() {
        authManager.onAppBackgrounded()
    }

    fun lockApp() {
        authManager.lock()
        _uiState.update {
            it.copy(
                showSecuritySettings = false,
                pinChangeErrorMessage = null,
                pinChangeSuccessMessage = null,
                keyActionErrorMessage = null,
                keyActionSuccessMessage = null,
                pendingKeyAction = null,
                reauthDialogError = null,
                exportedPublicKey = null,
                keyBackupDialog = null,
                keyRestoreDialog = null,
            )
        }
    }

    fun openSecuritySettings() {
        _uiState.update {
            it.copy(
                showSecuritySettings = true,
                pinChangeErrorMessage = null,
                pinChangeErrorField = null,
                pinChangeSuccessMessage = null,
                keyActionErrorMessage = null,
                keyActionSuccessMessage = null,
            )
        }
        refreshPosTrustedKeyVerification()
    }

    fun closeSecuritySettings() {
        _uiState.update {
            it.copy(
                showSecuritySettings = false,
                pendingKeyAction = null,
                reauthDialogError = null,
            )
        }
    }

    fun showRecoveryInfoDialog() {
        _uiState.update { it.copy(showRecoveryInfoDialog = true) }
    }

    fun dismissRecoveryInfoDialog() {
        _uiState.update { it.copy(showRecoveryInfoDialog = false) }
    }

    fun submitChangePin(currentPin: String, newPin: String, newPinConfirmation: String) {
        if (_uiState.value.isSubmitting) return
        val currentChars = currentPin.toCharArray()
        val newChars = newPin.toCharArray()
        val confirmChars = newPinConfirmation.toCharArray()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    pinChangeErrorMessage = null,
                    pinChangeErrorField = null,
                    pinChangeSuccessMessage = null,
                )
            }
            try {
                val result = withContext(Dispatchers.Default) {
                    changeAdministratorPinUseCase(
                        currentPin = currentChars,
                        newPin = newChars,
                        newPinConfirmation = confirmChars,
                    )
                }
                when (result) {
                    is DomainResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                pinChangeSuccessMessage = "PIN administrator berhasil diperbarui dan tercatat di audit.",
                            )
                        }
                    }
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                pinChangeErrorMessage = result.error.message,
                                pinChangeErrorField = result.error.field,
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                PinSecurityPolicy.zeroize(currentChars)
                PinSecurityPolicy.zeroize(newChars)
                PinSecurityPolicy.zeroize(confirmChars)
            }
        }
    }

    fun requestGenerateNewKey() {
        _uiState.update {
            it.copy(
                pendingKeyAction = PendingKeyAction.GenerateNewKey,
                reauthDialogError = null,
                keyActionErrorMessage = null,
                keyActionSuccessMessage = null,
            )
        }
    }

    fun requestKeyLifecycleAction(keyId: String, action: SigningKeyLifecycleAction) {
        _uiState.update {
            it.copy(
                pendingKeyAction = PendingKeyAction.ChangeLifecycle(keyId, action),
                reauthDialogError = null,
                keyActionErrorMessage = null,
                keyActionSuccessMessage = null,
            )
        }
    }

    fun requestVerifyPosTrustedKey(
        posKeyId: String,
        posPublicKeyPemOrSpkiB64: String,
        posFingerprintSha256: String,
    ) {
        _uiState.update {
            it.copy(
                pendingKeyAction = PendingKeyAction.VerifyPosTrustedKey(
                    posKeyId = posKeyId,
                    posPublicKeyPemOrSpkiB64 = posPublicKeyPemOrSpkiB64,
                    posFingerprintSha256 = posFingerprintSha256,
                ),
                reauthDialogError = null,
                keyActionErrorMessage = null,
                keyActionSuccessMessage = null,
            )
        }
    }

    fun requestClearPosTrustedKey() {
        _uiState.update {
            it.copy(
                pendingKeyAction = PendingKeyAction.ClearPosTrustedKey,
                reauthDialogError = null,
                keyActionErrorMessage = null,
                keyActionSuccessMessage = null,
            )
        }
    }

    fun dismissPendingKeyAction() {
        _uiState.update { it.copy(pendingKeyAction = null, reauthDialogError = null) }
    }

    fun confirmPendingKeyAction(currentPin: String, reason: String) {
        val action = _uiState.value.pendingKeyAction ?: return
        if (_uiState.value.isSubmitting) return
        val pinChars = currentPin.toCharArray()

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, reauthDialogError = null) }
            try {
                val reauthRes = withContext(Dispatchers.Default) {
                    verifyReauthenticationUseCase(pinChars)
                }
                val proof = when (reauthRes) {
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(isSubmitting = false, reauthDialogError = reauthRes.error.message)
                        }
                        return@launch
                    }
                    is DomainResult.Success -> when (val outcome = reauthRes.value) {
                        is PinVerificationResult.Unlocked -> outcome.reauthenticationProof
                        is PinVerificationResult.WrongPin -> {
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    reauthDialogError = "PIN salah. Sisa percobaan: ${outcome.attemptsBeforeLockout}.",
                                )
                            }
                            return@launch
                        }
                        is PinVerificationResult.LockedOut -> {
                            authManager.updateLockState(outcome.failedAttempts, outcome.lockoutUntilEpochMs)
                            syncLockoutCountdown(outcome.lockoutUntilEpochMs)
                            _uiState.update {
                                it.copy(isSubmitting = false, pendingKeyAction = null, reauthDialogError = null)
                            }
                            return@launch
                        }
                        PinVerificationResult.RecoveryRequired -> {
                            authManager.markRecoveryRequired()
                            _uiState.update { it.copy(isSubmitting = false, pendingKeyAction = null) }
                            return@launch
                        }
                        PinVerificationResult.NotConfigured -> {
                            _uiState.update {
                                it.copy(isSubmitting = false, reauthDialogError = "Administrator belum diinisialisasi.")
                            }
                            return@launch
                        }
                    }
                }

                authManager.storeReauthProof(proof)
                val execResult: DomainResult<String> = try {
                    withContext(Dispatchers.IO) {
                        when (action) {
                            PendingKeyAction.GenerateNewKey ->
                                when (val res = generateSigningKeyUseCase(reauthProof = proof)) {
                                    is DomainResult.Success -> DomainResult.Success(
                                        "Signing key baru (${res.value.keyId}) dibuat di Keystore (status PENDING).",
                                    )
                                    is DomainResult.Failure -> res
                                }
                            is PendingKeyAction.ChangeLifecycle ->
                                when (
                                    val res = manageSigningKeyLifecycleUseCase(
                                        keyId = action.keyId,
                                        action = action.action,
                                        reason = reason,
                                        reauthProof = proof,
                                    )
                                ) {
                                    is DomainResult.Success -> DomainResult.Success(
                                        "Status key ${res.value.keyId} diperbarui menjadi ${res.value.status.name}.",
                                    )
                                    is DomainResult.Failure -> res
                                }
                            is PendingKeyAction.VerifyPosTrustedKey ->
                                when (
                                    val res = recordPosTrustedKeyAttestationUseCase(
                                        reauthProof = proof,
                                        posEmbeddedKeyId = action.posKeyId,
                                        posEmbeddedPublicKeyPemOrSpkiB64 = action.posPublicKeyPemOrSpkiB64,
                                        posEmbeddedFingerprintSha256 = action.posFingerprintSha256,
                                    )
                                ) {
                                    is DomainResult.Success -> DomainResult.Success(
                                        "Trusted public key POS (${res.value.keyId}) terverifikasi dan tersimpan.",
                                    )
                                    is DomainResult.Failure -> res
                                }
                            PendingKeyAction.ClearPosTrustedKey ->
                                when (
                                    val res = clearPosTrustedKeyAttestationUseCase(
                                        reauthProof = proof,
                                        reason = reason,
                                    )
                                ) {
                                    is DomainResult.Success -> DomainResult.Success(
                                        "Catatan verifikasi trusted public key POS dicabut (kembali fail-closed).",
                                    )
                                    is DomainResult.Failure -> res
                                }
                        }
                    }
                } finally {
                    authManager.clearReauthProof()
                }

                when (execResult) {
                    is DomainResult.Success -> {
                        refreshPosTrustedKeyVerification()
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                pendingKeyAction = null,
                                reauthDialogError = null,
                                keyActionSuccessMessage = execResult.value,
                            )
                        }
                    }
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                reauthDialogError = execResult.error.message,
                            )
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

    fun exportPublicKey(keyId: String) {
        if (_uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, keyActionErrorMessage = null, keyActionSuccessMessage = null)
            }
            val result = withContext(Dispatchers.IO) { exportSigningPublicKeyUseCase(keyId) }
            when (result) {
                is DomainResult.Success -> {
                    _uiState.update {
                        it.copy(isSubmitting = false, exportedPublicKey = result.value)
                    }
                }
                is DomainResult.Failure -> {
                    _uiState.update {
                        it.copy(isSubmitting = false, keyActionErrorMessage = result.error.message)
                    }
                }
            }
        }
    }

    fun dismissExportedPublicKey() {
        _uiState.update { it.copy(exportedPublicKey = null) }
    }

    fun onKeyBackupDestinationPicked(keyId: String, destinationUri: String?, displayName: String?) {
        if (destinationUri.isNullOrBlank()) return
        _uiState.update {
            it.copy(
                keyBackupDialog = KeyBackupDialogState(
                    keyId = keyId,
                    destinationUri = destinationUri,
                    displayName = displayName,
                ),
                keyActionErrorMessage = null,
                keyActionSuccessMessage = null,
            )
        }
    }

    fun dismissKeyBackupDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(keyBackupDialog = null) }
    }

    fun submitExportKeyBackup(
        password: String,
        passwordConfirmation: String,
        adminPin: String,
        writeBackupBytes: (ByteArray) -> DomainResult<Unit>,
    ) {
        val dialog = _uiState.value.keyBackupDialog ?: return
        if (_uiState.value.isSubmitting) return

        val pinChars = adminPin.toCharArray()
        val pwChars = password.toCharArray()
        val confirmChars = passwordConfirmation.toCharArray()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    keyBackupDialog = dialog.copy(errorMessage = null),
                )
            }
            try {
                val proof = verifyPinForSensitiveAction(pinChars) { err ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            keyBackupDialog = dialog.copy(errorMessage = err),
                        )
                    }
                } ?: return@launch

                authManager.storeReauthProof(proof)
                val result = try {
                    withContext(Dispatchers.IO) {
                        exportSigningKeyBackupUseCase(
                            keyId = dialog.keyId,
                            password = pwChars,
                            passwordConfirmation = confirmChars,
                            reauthProof = proof,
                            writeBackupBytes = writeBackupBytes,
                        )
                    }
                } finally {
                    authManager.clearReauthProof()
                }

                when (result) {
                    is DomainResult.Success -> {
                        refreshKeyRecoveryMetadata()
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                keyBackupDialog = null,
                                keyActionSuccessMessage = "Cadangan kunci (${result.value.keyId}) berhasil disimpan. Simpan file dan password di tempat aman.",
                                keyActionErrorMessage = null,
                            )
                        }
                    }
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                keyBackupDialog = dialog.copy(errorMessage = result.error.message),
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
                BackupCrypto.zeroize(pwChars)
                BackupCrypto.zeroize(confirmChars)
            }
        }
    }

    fun onKeyRestoreSourcePicked(sourceUri: String?, displayName: String?) {
        if (sourceUri.isNullOrBlank()) return
        _uiState.update {
            it.copy(
                keyRestoreDialog = KeyRestoreDialogState(
                    sourceUri = sourceUri,
                    displayName = displayName,
                ),
                keyActionErrorMessage = null,
                keyActionSuccessMessage = null,
            )
        }
    }

    fun dismissKeyRestoreDialog() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(keyRestoreDialog = null) }
    }

    fun toggleConfirmReplaceActiveKey(confirmed: Boolean) {
        _uiState.update { state ->
            state.copy(keyRestoreDialog = state.keyRestoreDialog?.copy(confirmReplaceActive = confirmed))
        }
    }

    fun submitValidateKeyRestore(backupBytes: ByteArray, password: String) {
        val dialog = _uiState.value.keyRestoreDialog ?: return
        if (_uiState.value.isSubmitting || dialog.isValidating) return
        val pwChars = password.toCharArray()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    keyRestoreDialog = dialog.copy(
                        isValidating = true,
                        errorMessage = null,
                        preview = null,
                        confirmReplaceActive = false,
                    ),
                )
            }
            try {
                val res = withContext(Dispatchers.IO) {
                    validateSigningKeyBackupUseCase(backupBytes = backupBytes, password = pwChars)
                }
                when (res) {
                    is DomainResult.Success -> {
                        _uiState.update {
                            it.copy(
                                keyRestoreDialog = dialog.copy(
                                    isValidating = false,
                                    errorMessage = null,
                                    preview = res.value,
                                    confirmReplaceActive = false,
                                ),
                            )
                        }
                    }
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                keyRestoreDialog = dialog.copy(
                                    isValidating = false,
                                    errorMessage = res.error.message,
                                    preview = null,
                                ),
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                BackupCrypto.zeroize(pwChars)
            }
        }
    }

    fun submitConfirmKeyRestore(
        backupBytes: ByteArray,
        password: String,
        adminPin: String,
        activateRestoredKey: Boolean = true,
    ) {
        val dialog = _uiState.value.keyRestoreDialog ?: return
        if (_uiState.value.isSubmitting || dialog.preview == null) return

        val pinChars = adminPin.toCharArray()
        val pwChars = password.toCharArray()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    keyRestoreDialog = dialog.copy(errorMessage = null),
                )
            }
            try {
                val proof = verifyPinForSensitiveAction(pinChars) { err ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            keyRestoreDialog = dialog.copy(errorMessage = err),
                        )
                    }
                } ?: return@launch

                authManager.storeReauthProof(proof)
                val result = try {
                    withContext(Dispatchers.IO) {
                        restoreSigningKeyUseCase(
                            backupBytes = backupBytes,
                            password = pwChars,
                            reauthProof = proof,
                            confirmReplaceActiveKey = dialog.confirmReplaceActive,
                            activateRestoredKey = activateRestoredKey,
                        )
                    }
                } finally {
                    authManager.clearReauthProof()
                }

                when (result) {
                    is DomainResult.Success -> {
                        refreshKeyRecoveryMetadata()
                        refreshPosTrustedKeyVerification()
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                keyRestoreDialog = null,
                                keyActionSuccessMessage = "Kunci identitas (${result.value.keyId}) berhasil dipulihkan dan terverifikasi. Kunci lama tetap tersimpan tanpa dihapus.",
                                keyActionErrorMessage = null,
                            )
                        }
                    }
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                keyRestoreDialog = dialog.copy(errorMessage = result.error.message),
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
                BackupCrypto.zeroize(pwChars)
            }
        }
    }

    private suspend fun verifyPinForSensitiveAction(
        pinChars: CharArray,
        onError: (String) -> Unit,
    ): com.sumberbarokah.adminapp.domain.model.ReauthenticationProof? {
        val reauthRes = withContext(Dispatchers.Default) {
            verifyReauthenticationUseCase(pinChars)
        }
        return when (reauthRes) {
            is DomainResult.Failure -> {
                onError(reauthRes.error.message)
                null
            }
            is DomainResult.Success -> when (val outcome = reauthRes.value) {
                is PinVerificationResult.Unlocked -> outcome.reauthenticationProof
                is PinVerificationResult.WrongPin -> {
                    onError("PIN salah. Sisa percobaan: ${outcome.attemptsBeforeLockout}.")
                    null
                }
                is PinVerificationResult.LockedOut -> {
                    authManager.updateLockState(outcome.failedAttempts, outcome.lockoutUntilEpochMs)
                    syncLockoutCountdown(outcome.lockoutUntilEpochMs)
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            keyBackupDialog = null,
                            keyRestoreDialog = null,
                        )
                    }
                    null
                }
                PinVerificationResult.RecoveryRequired -> {
                    authManager.markRecoveryRequired()
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            keyBackupDialog = null,
                            keyRestoreDialog = null,
                        )
                    }
                    null
                }
                PinVerificationResult.NotConfigured -> {
                    onError("Administrator belum diinisialisasi.")
                    null
                }
            }
        }
    }

    private fun syncLockoutCountdown(lockoutUntilEpochMs: Long?) {
        lockoutTickerJob?.cancel()
        if (lockoutUntilEpochMs == null) {
            _uiState.update { it.copy(remainingLockoutSeconds = 0L) }
            return
        }
        lockoutTickerJob = viewModelScope.launch {
            while (true) {
                val remainingMs = lockoutUntilEpochMs - System.currentTimeMillis()
                if (remainingMs <= 0L) {
                    _uiState.update { it.copy(remainingLockoutSeconds = 0L, lockoutUntilEpochMs = null) }
                    break
                }
                val seconds = ((remainingMs + 999L) / 1000L).coerceAtLeast(1L)
                _uiState.update { it.copy(remainingLockoutSeconds = seconds) }
                delay(1_000L)
            }
        }
    }
}
