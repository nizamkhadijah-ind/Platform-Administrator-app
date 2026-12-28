package com.sumberbarokah.adminapp.feature.qrissuer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.core.qr.QrCodeBitmapEncoder
import com.sumberbarokah.adminapp.core.qr.QrValidationStatus
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * ViewModel pemindaian QR Request multi-produk (M7-04A) dan penerbitan QR Response POS Parfum
 * (`POSQR-RES|v1|`, M7-04B).
 *
 * Ketentuan ketat:
 * - Mencegah pemindaian berulang saat satu hasil sedang diproses atau ditampilkan.
 * - Produk `LAUNDRY_MANAGEMENT` tetap pratinjau saja (`DISABLED_PENDING_CONTRACT`, tanpa tombol penerbitan/signing).
 * - Produk `POS_PARFUM` hanya merender QR bitmap dan wire `POSQR-RES|v1|` setelah seluruh gerbang
 *   fail-closed, re-autentikasi PIN, ECDSA P-256 signing, dan commit DB selesai berhasil.
 */
@HiltViewModel
class QrScannerViewModel @Inject constructor(
    private val parseQrRequestUseCase: ParseQrRequestUseCase,
    private val issuePosQrResponseUseCase: IssuePosQrResponseUseCase?,
    private val verifyReauthenticationUseCase: VerifyReauthenticationUseCase?,
    private val authManager: AdministratorAuthManager?,
) : ViewModel() {

    private var workDispatcher: CoroutineDispatcher = Dispatchers.Default
    private var ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    internal constructor(
        parseQrRequestUseCase: ParseQrRequestUseCase,
        workDispatcher: CoroutineDispatcher,
    ) : this(
        parseQrRequestUseCase = parseQrRequestUseCase,
        issuePosQrResponseUseCase = null,
        verifyReauthenticationUseCase = null,
        authManager = null,
    ) {
        this.workDispatcher = workDispatcher
        this.ioDispatcher = workDispatcher
    }

    internal constructor(
        parseQrRequestUseCase: ParseQrRequestUseCase,
        issuePosQrResponseUseCase: IssuePosQrResponseUseCase?,
        verifyReauthenticationUseCase: VerifyReauthenticationUseCase?,
        authManager: AdministratorAuthManager?,
        workDispatcher: CoroutineDispatcher,
        ioDispatcher: CoroutineDispatcher = workDispatcher,
    ) : this(
        parseQrRequestUseCase = parseQrRequestUseCase,
        issuePosQrResponseUseCase = issuePosQrResponseUseCase,
        verifyReauthenticationUseCase = verifyReauthenticationUseCase,
        authManager = authManager,
    ) {
        this.workDispatcher = workDispatcher
        this.ioDispatcher = ioDispatcher
    }

    private val _uiState = MutableStateFlow(QrScannerUiState())
    val uiState: StateFlow<QrScannerUiState> = _uiState.asStateFlow()

    private val scanInFlight = AtomicBoolean(false)
    private var pendingRawPosQrString: String? = null

    fun syncPermissionGranted(granted: Boolean) {
        _uiState.update { current ->
            if (granted) {
                current.copy(
                    permissionStatus = CameraPermissionStatus.GRANTED,
                    cameraState = if (current.cameraState == CameraHardwareState.UNAVAILABLE) {
                        CameraHardwareState.INITIALIZING
                    } else {
                        current.cameraState
                    },
                    cameraErrorMessage = null,
                )
            } else if (current.permissionStatus == CameraPermissionStatus.GRANTED ||
                current.permissionStatus == CameraPermissionStatus.UNKNOWN
            ) {
                current.copy(permissionStatus = CameraPermissionStatus.DENIED)
            } else {
                current
            }
        }
    }

    fun onPermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        _uiState.update { current ->
            when {
                granted -> current.copy(
                    permissionStatus = CameraPermissionStatus.GRANTED,
                    cameraState = CameraHardwareState.INITIALIZING,
                    cameraErrorMessage = null,
                )
                shouldShowRationale -> current.copy(
                    permissionStatus = CameraPermissionStatus.DENIED,
                )
                else -> current.copy(
                    permissionStatus = CameraPermissionStatus.PERMANENTLY_DENIED,
                )
            }
        }
    }

    fun onCameraReady() {
        _uiState.update {
            it.copy(
                cameraState = CameraHardwareState.READY,
                cameraErrorMessage = null,
            )
        }
    }

    fun onCameraUnavailable(reason: String) {
        _uiState.update {
            it.copy(
                cameraState = CameraHardwareState.UNAVAILABLE,
                cameraErrorMessage = reason,
            )
        }
    }

    fun retryCamera() {
        _uiState.update {
            it.copy(
                cameraState = CameraHardwareState.INITIALIZING,
                cameraErrorMessage = null,
                decodeErrorMessage = null,
                cameraRetryCount = it.cameraRetryCount + 1,
            )
        }
    }

    fun onDecodeError(reason: String) {
        _uiState.update { current ->
            if (current.preview == null && !current.isProcessingScan) {
                current.copy(decodeErrorMessage = reason)
            } else {
                current
            }
        }
    }

    fun dismissDecodeError() {
        _uiState.update { it.copy(decodeErrorMessage = null) }
    }

    /**
     * Memproses string QR mentah hanya jika tidak ada hasil yang sedang diproses maupun
     * sedang ditampilkan. Frame berikutnya diabaikan hingga administrator menekan `rescan()`.
     */
    fun onQrScanned(rawQrString: String): Boolean {
        if (!_uiState.value.canAcceptCameraFrame) return false
        if (!scanInFlight.compareAndSet(false, true)) return false

        pendingRawPosQrString = null
        _uiState.update {
            it.copy(
                isProcessingScan = true,
                decodeErrorMessage = null,
                posReadiness = null,
                posReadinessErrorCode = null,
                posReadinessErrorMessage = null,
                posIssuanceErrorCode = null,
                posIssuanceErrorMessage = null,
                posIssuedQr = null,
                showPosReauthDialog = false,
                posReauthErrorMessage = null,
            )
        }

        viewModelScope.launch {
            try {
                val preview = withContext(workDispatcher) {
                    parseQrRequestUseCase(rawQrString)
                }
                val isEligiblePosPreview =
                    preview.canonicalProductId == PlatformProductIds.POS_PARFUM &&
                        preview.status == QrValidationStatus.VALID
                if (isEligiblePosPreview) {
                    pendingRawPosQrString = rawQrString
                }
                _uiState.update {
                    it.copy(
                        isProcessingScan = false,
                        preview = preview,
                        isCheckingPosReadiness = isEligiblePosPreview && issuePosQrResponseUseCase != null,
                    )
                }

                if (isEligiblePosPreview && issuePosQrResponseUseCase != null) {
                    val readinessResult = withContext(ioDispatcher) {
                        issuePosQrResponseUseCase.assessReadiness(rawQrString)
                    }
                    when (readinessResult) {
                        is DomainResult.Success -> _uiState.update {
                            it.copy(
                                isCheckingPosReadiness = false,
                                posReadiness = readinessResult.value,
                                posReadinessErrorCode = null,
                                posReadinessErrorMessage = null,
                            )
                        }
                        is DomainResult.Failure -> _uiState.update {
                            it.copy(
                                isCheckingPosReadiness = false,
                                posReadiness = null,
                                posReadinessErrorCode = readinessResult.error.code,
                                posReadinessErrorMessage = readinessResult.error.message,
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                scanInFlight.set(false)
                pendingRawPosQrString = null
                _uiState.update { it.copy(isProcessingScan = false, isCheckingPosReadiness = false) }
                throw ce
            } catch (_: Exception) {
                scanInFlight.set(false)
                pendingRawPosQrString = null
                _uiState.update {
                    it.copy(
                        isProcessingScan = false,
                        isCheckingPosReadiness = false,
                        decodeErrorMessage = "Gagal memproses payload QR secara aman.",
                    )
                }
            }
        }
        return true
    }

    fun requestPosIssuance() {
        val current = _uiState.value
        val preview = current.preview ?: return
        if (preview.canonicalProductId != PlatformProductIds.POS_PARFUM ||
            preview.status != QrValidationStatus.VALID ||
            current.posReadiness == null ||
            current.isIssuingPosQr
        ) {
            return
        }
        _uiState.update {
            it.copy(
                showPosReauthDialog = true,
                posReauthErrorMessage = null,
                posIssuanceErrorCode = null,
                posIssuanceErrorMessage = null,
            )
        }
    }

    fun dismissPosReauthDialog() {
        _uiState.update {
            it.copy(
                showPosReauthDialog = false,
                posReauthErrorMessage = null,
            )
        }
    }

    fun confirmPosIssuanceWithPin(pin: String) {
        val current = _uiState.value
        if (current.isIssuingPosQr) return
        val rawQr = pendingRawPosQrString ?: run {
            _uiState.update {
                it.copy(
                    showPosReauthDialog = false,
                    posIssuanceErrorCode = DomainErrorCode.VALIDATION_ERROR,
                    posIssuanceErrorMessage = "Payload QR Request POS tidak lagi tersedia. Silakan pindai ulang.",
                )
            }
            return
        }
        val issuer = issuePosQrResponseUseCase
        val verifier = verifyReauthenticationUseCase
        val manager = authManager
        if (issuer == null || verifier == null || manager == null) {
            _uiState.update {
                it.copy(
                    showPosReauthDialog = false,
                    posIssuanceErrorCode = DomainErrorCode.SIGNING_UNAVAILABLE,
                    posIssuanceErrorMessage = "Layanan penerbitan atau keamanan PIN belum tersedia.",
                )
            }
            return
        }

        val pinChars = pin.toCharArray()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isIssuingPosQr = true,
                    posReauthErrorMessage = null,
                    posIssuanceErrorCode = null,
                    posIssuanceErrorMessage = null,
                )
            }
            try {
                val proof = verifyPinForIssuance(pinChars, verifier, manager)
                if (proof == null) {
                    _uiState.update { it.copy(isIssuingPosQr = false) }
                    return@launch
                }

                val issueResult = try {
                    withContext(ioDispatcher) {
                        issuer(rawQrString = rawQr, reauthProof = proof)
                    }
                } finally {
                    manager.clearReauthProof()
                }

                when (issueResult) {
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isIssuingPosQr = false,
                                showPosReauthDialog = false,
                                posIssuedQr = null,
                                posIssuanceErrorCode = issueResult.error.code,
                                posIssuanceErrorMessage = issueResult.error.message,
                            )
                        }
                    }
                    is DomainResult.Success -> {
                        val issued = issueResult.value
                        val bitmap = withContext(workDispatcher) {
                            QrCodeBitmapEncoder.encodeToBitmap(issued.wireResponse)
                        }
                        _uiState.update {
                            it.copy(
                                isIssuingPosQr = false,
                                showPosReauthDialog = false,
                                posReauthErrorMessage = null,
                                posIssuanceErrorCode = null,
                                posIssuanceErrorMessage = null,
                                posIssuedQr = PosIssuedQrDisplay(
                                    wireResponse = issued.wireResponse,
                                    qrBitmap = bitmap,
                                    responseId = issued.payload.responseId,
                                    licenseId = issued.payload.licenseId,
                                    tenantId = issued.payload.tenantId,
                                    deviceId = issued.payload.deviceId,
                                    planCode = issued.payload.planCode,
                                    subscriptionStatus = issued.licenseRecord.status.let {
                                        com.sumberbarokah.adminapp.domain.model.SubscriptionStatus.valueOf(
                                            issued.payload.subscriptionStatus,
                                        )
                                    },
                                    sequenceNumber = issued.payload.sequenceNumber,
                                    keyId = issued.payload.keyId,
                                    validFromEpochMs = issued.payload.validFromEpochMs,
                                    validUntilEpochMs = issued.payload.validUntilEpochMs,
                                    isIdempotentRetry = issued.isIdempotentRetry,
                                ),
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update {
                    it.copy(
                        isIssuingPosQr = false,
                        showPosReauthDialog = false,
                        posIssuedQr = null,
                        posIssuanceErrorCode = DomainErrorCode.SIGNING_UNAVAILABLE,
                        posIssuanceErrorMessage = "Gagal menerbitkan atau membentuk QR Response POS secara aman.",
                    )
                }
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
            }
        }
    }

    private suspend fun verifyPinForIssuance(
        pinChars: CharArray,
        verifier: VerifyReauthenticationUseCase,
        manager: AdministratorAuthManager,
    ): ReauthenticationProof? {
        val verifyRes = withContext(workDispatcher) {
            verifier(pinChars)
        }
        return when (verifyRes) {
            is DomainResult.Failure -> {
                _uiState.update { it.copy(posReauthErrorMessage = verifyRes.error.message) }
                null
            }
            is DomainResult.Success -> when (val outcome = verifyRes.value) {
                is PinVerificationResult.Unlocked -> {
                    manager.storeReauthProof(outcome.reauthenticationProof)
                    outcome.reauthenticationProof
                }
                is PinVerificationResult.WrongPin -> {
                    manager.updateLockState(outcome.failedAttempts, null)
                    _uiState.update {
                        it.copy(
                            posReauthErrorMessage = "PIN salah. Sisa percobaan sebelum penguncian: ${outcome.attemptsBeforeLockout}.",
                        )
                    }
                    null
                }
                is PinVerificationResult.LockedOut -> {
                    val secs = ((outcome.remainingLockoutMs + 999L) / 1000L).coerceAtLeast(1L)
                    manager.updateLockState(outcome.failedAttempts, outcome.lockoutUntilEpochMs)
                    _uiState.update {
                        it.copy(
                            showPosReauthDialog = false,
                            posIssuanceErrorCode = DomainErrorCode.VALIDATION_ERROR,
                            posIssuanceErrorMessage = "Akses dikunci sementara. Coba lagi dalam $secs detik.",
                        )
                    }
                    null
                }
                PinVerificationResult.RecoveryRequired -> {
                    manager.markRecoveryRequired()
                    _uiState.update {
                        it.copy(
                            showPosReauthDialog = false,
                            posIssuanceErrorCode = DomainErrorCode.RECOVERY_NOT_AUTHORIZED,
                            posIssuanceErrorMessage = "Perangkat memerlukan recovery resmi Root Key.",
                        )
                    }
                    null
                }
                PinVerificationResult.NotConfigured -> {
                    _uiState.update {
                        it.copy(posReauthErrorMessage = "Administrator belum diinisialisasi.")
                    }
                    null
                }
            }
        }
    }

    fun rescan() {
        scanInFlight.set(false)
        pendingRawPosQrString = null
        _uiState.update {
            it.copy(
                isProcessingScan = false,
                decodeErrorMessage = null,
                preview = null,
                isCheckingPosReadiness = false,
                posReadiness = null,
                posReadinessErrorCode = null,
                posReadinessErrorMessage = null,
                isIssuingPosQr = false,
                showPosReauthDialog = false,
                posReauthErrorMessage = null,
                posIssuanceErrorCode = null,
                posIssuanceErrorMessage = null,
                posIssuedQr = null,
            )
        }
    }
}
