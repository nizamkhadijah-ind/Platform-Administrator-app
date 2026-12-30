package com.sumberbarokah.adminapp.feature.qrissuer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.core.qr.OfflineQrCameraLog
import com.sumberbarokah.adminapp.core.qr.QrCodeBitmapEncoder
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticsRecorder
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticsStore
import com.sumberbarokah.adminapp.core.qr.QrValidationStatus
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceFromQrUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceRequest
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
 * ViewModel pemindaian QR Request multi-produk (M7-04A), registrasi tenant & binding perangkat
 * POS Parfum (M7-04C), dan penerbitan QR Response POS Parfum (`POSQR-RES|v1|`, M7-04B).
 *
 * Ketentuan ketat:
 * - Mencegah pemindaian berulang saat satu hasil sedang diproses atau ditampilkan.
 * - Produk `LAUNDRY_MANAGEMENT` tetap pratinjau saja (`DISABLED_PENDING_CONTRACT`, tanpa tombol
 *   registrasi, otorisasi, maupun penerbitan/signing).
 * - Identitas `tenant_id` dan `device_id` hanya diambil dari QR Request tervalidasi (zero manual input).
 * - Produk `POS_PARFUM` hanya merender QR bitmap dan wire `POSQR-RES|v1|` setelah seluruh gerbang
 *   fail-closed (termasuk `PosTrustedKeyProvisioningGate`), re-autentikasi PIN, ECDSA P-256
 *   signing, dan commit DB selesai berhasil.
 */
@HiltViewModel
class QrScannerViewModel @Inject constructor(
    private val parseQrRequestUseCase: ParseQrRequestUseCase,
    private val bindPosTenantAndDeviceFromQrUseCase: BindPosTenantAndDeviceFromQrUseCase?,
    private val authorizeDeviceUseCase: AuthorizeDeviceUseCase?,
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
        bindPosTenantAndDeviceFromQrUseCase = null,
        authorizeDeviceUseCase = null,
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
        bindPosTenantAndDeviceFromQrUseCase = null,
        authorizeDeviceUseCase = null,
        issuePosQrResponseUseCase = issuePosQrResponseUseCase,
        verifyReauthenticationUseCase = verifyReauthenticationUseCase,
        authManager = authManager,
    ) {
        this.workDispatcher = workDispatcher
        this.ioDispatcher = ioDispatcher
    }

    internal constructor(
        parseQrRequestUseCase: ParseQrRequestUseCase,
        bindPosTenantAndDeviceFromQrUseCase: BindPosTenantAndDeviceFromQrUseCase?,
        authorizeDeviceUseCase: AuthorizeDeviceUseCase?,
        issuePosQrResponseUseCase: IssuePosQrResponseUseCase?,
        verifyReauthenticationUseCase: VerifyReauthenticationUseCase?,
        authManager: AdministratorAuthManager?,
        workDispatcher: CoroutineDispatcher,
        ioDispatcher: CoroutineDispatcher = workDispatcher,
    ) : this(
        parseQrRequestUseCase = parseQrRequestUseCase,
        bindPosTenantAndDeviceFromQrUseCase = bindPosTenantAndDeviceFromQrUseCase,
        authorizeDeviceUseCase = authorizeDeviceUseCase,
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
    internal var diagnosticsRecorder: QrDiagnosticsRecorder = QrDiagnosticsStore.recorder

    fun syncPermissionGranted(granted: Boolean) {
        _uiState.update { current ->
            if (granted) {
                val permissionJustGranted = current.permissionStatus != CameraPermissionStatus.GRANTED
                if (permissionJustGranted) {
                    current.copy(
                        permissionStatus = CameraPermissionStatus.GRANTED,
                        cameraState = if (current.cameraState == CameraHardwareState.UNAVAILABLE) {
                            CameraHardwareState.INITIALIZING
                        } else {
                            current.cameraState
                        },
                        cameraErrorMessage = null,
                    )
                } else {
                    current
                }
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

    fun onCameraInitializing() {
        _uiState.update { current ->
            if (current.cameraState == CameraHardwareState.READY) {
                current.copy(cameraState = CameraHardwareState.INITIALIZING)
            } else {
                current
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
        val currentState = _uiState.value
        if (!currentState.canAcceptCameraFrame) {
            val reason = currentState.scanDisabledReason ?: "canAcceptCameraFrame=false"
            diagnosticsRecorder.onViewModelReceivedQr(
                accepted = false,
                reason = reason,
                payloadLength = rawQrString.length,
            )
            OfflineQrCameraLog.w(
                "QR_CALLBACK",
                "ViewModel.onQrScanned rejected (canAccept=false, permission=${currentState.permissionStatus}, cameraState=${currentState.cameraState}, isProcessing=${currentState.isProcessingScan}, hasPreview=${currentState.preview != null}, payloadLength=${rawQrString.length})",
            )
            return false
        }
        if (!scanInFlight.compareAndSet(false, true)) {
            diagnosticsRecorder.onViewModelReceivedQr(
                accepted = false,
                reason = "scanInFlight=true",
                payloadLength = rawQrString.length,
            )
            OfflineQrCameraLog.w(
                "QR_CALLBACK",
                "ViewModel.onQrScanned rejected (scanInFlight=true, payloadLength=${rawQrString.length})",
            )
            return false
        }
        diagnosticsRecorder.onViewModelReceivedQr(
            accepted = true,
            reason = "diterima untuk parsing",
            payloadLength = rawQrString.length,
        )
        OfflineQrCameraLog.i(
            "QR_CALLBACK",
            "ViewModel.onQrScanned accepted (cameraState=${currentState.cameraState}, payloadLength=${rawQrString.length})",
        )

        pendingRawPosQrString = null
        _uiState.update {
            it.copy(
                isProcessingScan = true,
                decodeErrorMessage = null,
                isInspectingPosBinding = false,
                posBindingInspection = null,
                isBindingPosEntity = false,
                posBindingResult = null,
                posBindingErrorCode = null,
                posBindingErrorMessage = null,
                isAuthorizingPosDevice = false,
                showPosDeviceAuthorizeDialog = false,
                posDeviceAuthorizeErrorMessage = null,
                isCheckingPosReadiness = false,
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
                        pairingCodeConfirmed = false,
                        isInspectingPosBinding = isEligiblePosPreview && bindPosTenantAndDeviceFromQrUseCase != null,
                        isCheckingPosReadiness = isEligiblePosPreview && issuePosQrResponseUseCase != null,
                    )
                }

                if (isEligiblePosPreview) {
                    refreshPosWorkflowState(rawQrString)
                }
            } catch (ce: CancellationException) {
                scanInFlight.set(false)
                pendingRawPosQrString = null
                _uiState.update {
                    it.copy(
                        isProcessingScan = false,
                        isInspectingPosBinding = false,
                        isCheckingPosReadiness = false,
                    )
                }
                throw ce
            } catch (error: Throwable) {
                OfflineQrCameraLog.w(
                    "QR_CALLBACK",
                    "ViewModel.onQrScanned parse failed (${error.javaClass.simpleName})",
                )
                scanInFlight.set(false)
                pendingRawPosQrString = null
                _uiState.update {
                    it.copy(
                        isProcessingScan = false,
                        isInspectingPosBinding = false,
                        isCheckingPosReadiness = false,
                        decodeErrorMessage = "Gagal memproses payload QR secara aman.",
                    )
                }
            }
        }
        return true
    }

    fun setPairingCodeConfirmed(confirmed: Boolean) {
        _uiState.update { current ->
            current.copy(pairingCodeConfirmed = confirmed)
        }
    }

    fun registerAndBindPosFromQr(
        tenantDisplayName: String = "",
        deviceLabel: String? = null,
    ) {
        val current = _uiState.value
        val preview = current.preview ?: return
        if (!preview.pairingCode.isNullOrBlank() && !current.pairingCodeConfirmed) return
        if (preview.canonicalProductId != PlatformProductIds.POS_PARFUM ||
            preview.status != QrValidationStatus.VALID ||
            current.isBindingPosEntity ||
            current.isAuthorizingPosDevice ||
            current.isIssuingPosQr
        ) {
            return
        }
        val rawQr = pendingRawPosQrString ?: return
        val binder = bindPosTenantAndDeviceFromQrUseCase ?: return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBindingPosEntity = true,
                    posBindingErrorCode = null,
                    posBindingErrorMessage = null,
                )
            }
            try {
                val result = withContext(ioDispatcher) {
                    binder(
                        BindPosTenantAndDeviceRequest(
                            rawQrString = rawQr,
                            tenantDisplayName = tenantDisplayName.trim().takeIf { it.isNotEmpty() },
                            deviceLabel = deviceLabel?.trim()?.takeIf { it.isNotEmpty() },
                        ),
                    )
                }
                when (result) {
                    is DomainResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isBindingPosEntity = false,
                                posBindingResult = result.value,
                                posBindingErrorCode = null,
                                posBindingErrorMessage = null,
                                isInspectingPosBinding = true,
                                isCheckingPosReadiness = issuePosQrResponseUseCase != null,
                            )
                        }
                        refreshPosWorkflowState(rawQr)
                    }
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isBindingPosEntity = false,
                                posBindingErrorCode = result.error.code,
                                posBindingErrorMessage = result.error.message,
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update {
                    it.copy(
                        isBindingPosEntity = false,
                        posBindingErrorCode = DomainErrorCode.STORAGE_FAILURE,
                        posBindingErrorMessage = "Gagal menyimpan registrasi tenant dan binding perangkat POS.",
                    )
                }
            }
        }
    }

    fun requestAuthorizeBoundPosDevice() {
        val current = _uiState.value
        val preview = current.preview ?: return
        if (preview.canonicalProductId != PlatformProductIds.POS_PARFUM ||
            preview.status != QrValidationStatus.VALID ||
            current.isAuthorizingPosDevice ||
            current.isBindingPosEntity ||
            authorizeDeviceUseCase == null
        ) {
            return
        }
        val canAuthorize = current.posBindingResult?.canAuthorizeDevice
            ?: current.posBindingInspection?.canAuthorizeDevice
            ?: false
        val deviceInternalId = current.posBindingResult?.device?.id
            ?: current.posBindingInspection?.existingDevice?.id
        if (!canAuthorize || deviceInternalId == null) return

        _uiState.update {
            it.copy(
                showPosDeviceAuthorizeDialog = true,
                posDeviceAuthorizeErrorMessage = null,
                posBindingErrorCode = null,
                posBindingErrorMessage = null,
            )
        }
    }

    fun dismissPosDeviceAuthorizeDialog() {
        _uiState.update {
            it.copy(
                showPosDeviceAuthorizeDialog = false,
                posDeviceAuthorizeErrorMessage = null,
            )
        }
    }

    fun confirmAuthorizeBoundPosDeviceWithPin(
        pin: String,
        reason: String? = null,
    ) {
        val current = _uiState.value
        if (current.isAuthorizingPosDevice) return
        val rawQr = pendingRawPosQrString ?: return
        val deviceInternalId = current.posBindingResult?.device?.id
            ?: current.posBindingInspection?.existingDevice?.id
            ?: run {
                _uiState.update {
                    it.copy(
                        showPosDeviceAuthorizeDialog = false,
                        posBindingErrorCode = DomainErrorCode.NOT_FOUND,
                        posBindingErrorMessage = "Perangkat POS belum terdaftar untuk diotorisasi.",
                    )
                }
                return
            }
        val authorizer = authorizeDeviceUseCase
        val verifier = verifyReauthenticationUseCase
        val manager = authManager
        if (authorizer == null || verifier == null || manager == null) {
            _uiState.update {
                it.copy(
                    showPosDeviceAuthorizeDialog = false,
                    posBindingErrorCode = DomainErrorCode.SIGNING_UNAVAILABLE,
                    posBindingErrorMessage = "Layanan otorisasi perangkat atau keamanan PIN belum tersedia.",
                )
            }
            return
        }

        val effectiveReason = reason?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Otorisasi perangkat POS dari pemindaian QR Request tervalidasi."
        val pinChars = pin.toCharArray()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAuthorizingPosDevice = true,
                    posDeviceAuthorizeErrorMessage = null,
                    posBindingErrorCode = null,
                    posBindingErrorMessage = null,
                )
            }
            try {
                val proof = verifyPin(
                    pinChars = pinChars,
                    verifier = verifier,
                    manager = manager,
                    onDialogError = { msg ->
                        _uiState.update { it.copy(posDeviceAuthorizeErrorMessage = msg) }
                    },
                    onLockoutOrRecovery = { code, msg ->
                        _uiState.update {
                            it.copy(
                                showPosDeviceAuthorizeDialog = false,
                                posBindingErrorCode = code,
                                posBindingErrorMessage = msg,
                            )
                        }
                    },
                )
                if (proof == null) {
                    _uiState.update { it.copy(isAuthorizingPosDevice = false) }
                    return@launch
                }

                val authResult = try {
                    withContext(ioDispatcher) {
                        authorizer(
                            deviceInternalId = deviceInternalId,
                            reason = effectiveReason,
                            reauthProof = proof,
                        )
                    }
                } finally {
                    manager.clearReauthProof()
                }

                when (authResult) {
                    is DomainResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isAuthorizingPosDevice = false,
                                showPosDeviceAuthorizeDialog = false,
                                posBindingErrorCode = authResult.error.code,
                                posBindingErrorMessage = authResult.error.message,
                            )
                        }
                    }
                    is DomainResult.Success -> {
                        val updatedDevice = authResult.value
                        _uiState.update { state ->
                            state.copy(
                                isAuthorizingPosDevice = false,
                                showPosDeviceAuthorizeDialog = false,
                                posDeviceAuthorizeErrorMessage = null,
                                posBindingErrorCode = null,
                                posBindingErrorMessage = null,
                                posBindingResult = state.posBindingResult?.copy(
                                    device = updatedDevice,
                                    canAuthorizeDevice = false,
                                    authorizationBlockerMessage = null,
                                ),
                                isInspectingPosBinding = bindPosTenantAndDeviceFromQrUseCase != null,
                                isCheckingPosReadiness = issuePosQrResponseUseCase != null,
                            )
                        }
                        refreshPosWorkflowState(rawQr)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update {
                    it.copy(
                        isAuthorizingPosDevice = false,
                        showPosDeviceAuthorizeDialog = false,
                        posBindingErrorCode = DomainErrorCode.STORAGE_FAILURE,
                        posBindingErrorMessage = "Gagal mengotorisasi perangkat POS secara atomik.",
                    )
                }
            } finally {
                PinSecurityPolicy.zeroize(pinChars)
            }
        }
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
                val proof = verifyPin(
                    pinChars = pinChars,
                    verifier = verifier,
                    manager = manager,
                    onDialogError = { msg ->
                        _uiState.update { it.copy(posReauthErrorMessage = msg) }
                    },
                    onLockoutOrRecovery = { code, msg ->
                        _uiState.update {
                            it.copy(
                                showPosReauthDialog = false,
                                posIssuanceErrorCode = code,
                                posIssuanceErrorMessage = msg,
                            )
                        }
                    },
                )
                if (proof == null) {
                    _uiState.update { it.copy(isIssuingPosQr = false) }
                    return@launch
                }

                val issueResult = try {
                    withContext(ioDispatcher) {
                        issuer.issueForPosV2(rawQrString = rawQr, reauthProof = proof)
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
                                    subscriptionStatus = SubscriptionStatus.valueOf(
                                        issued.payload.subscriptionStatus,
                                    ),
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

    private suspend fun refreshPosWorkflowState(rawQrString: String) {
        val binder = bindPosTenantAndDeviceFromQrUseCase
        if (binder != null) {
            when (val inspectionRes = withContext(ioDispatcher) { binder.inspectBinding(rawQrString) }) {
                is DomainResult.Success -> _uiState.update {
                    it.copy(
                        isInspectingPosBinding = false,
                        posBindingInspection = inspectionRes.value,
                        posBindingErrorCode = null,
                        posBindingErrorMessage = null,
                    )
                }
                is DomainResult.Failure -> _uiState.update {
                    it.copy(
                        isInspectingPosBinding = false,
                        posBindingInspection = null,
                        posBindingErrorCode = inspectionRes.error.code,
                        posBindingErrorMessage = inspectionRes.error.message,
                    )
                }
            }
        } else {
            _uiState.update { it.copy(isInspectingPosBinding = false) }
        }

        val issuer = issuePosQrResponseUseCase
        if (issuer != null) {
            when (val readinessRes = withContext(ioDispatcher) { issuer.assessReadiness(rawQrString) }) {
                is DomainResult.Success -> _uiState.update {
                    it.copy(
                        isCheckingPosReadiness = false,
                        posReadiness = readinessRes.value,
                        posReadinessErrorCode = null,
                        posReadinessErrorMessage = null,
                    )
                }
                is DomainResult.Failure -> _uiState.update {
                    it.copy(
                        isCheckingPosReadiness = false,
                        posReadiness = null,
                        posReadinessErrorCode = readinessRes.error.code,
                        posReadinessErrorMessage = readinessRes.error.message,
                    )
                }
            }
        } else {
            _uiState.update { it.copy(isCheckingPosReadiness = false) }
        }
    }

    private suspend fun verifyPin(
        pinChars: CharArray,
        verifier: VerifyReauthenticationUseCase,
        manager: AdministratorAuthManager,
        onDialogError: (String) -> Unit,
        onLockoutOrRecovery: (DomainErrorCode, String) -> Unit,
    ): ReauthenticationProof? {
        val verifyRes = withContext(workDispatcher) {
            verifier(pinChars)
        }
        return when (verifyRes) {
            is DomainResult.Failure -> {
                onDialogError(verifyRes.error.message)
                null
            }
            is DomainResult.Success -> when (val outcome = verifyRes.value) {
                is PinVerificationResult.Unlocked -> {
                    manager.storeReauthProof(outcome.reauthenticationProof)
                    outcome.reauthenticationProof
                }
                is PinVerificationResult.WrongPin -> {
                    manager.updateLockState(outcome.failedAttempts, null)
                    onDialogError(
                        "PIN salah. Sisa percobaan sebelum penguncian: ${outcome.attemptsBeforeLockout}.",
                    )
                    null
                }
                is PinVerificationResult.LockedOut -> {
                    val secs = ((outcome.remainingLockoutMs + 999L) / 1000L).coerceAtLeast(1L)
                    manager.updateLockState(outcome.failedAttempts, outcome.lockoutUntilEpochMs)
                    onLockoutOrRecovery(
                        DomainErrorCode.VALIDATION_ERROR,
                        "Akses dikunci sementara. Coba lagi dalam $secs detik.",
                    )
                    null
                }
                PinVerificationResult.RecoveryRequired -> {
                    manager.markRecoveryRequired()
                    onLockoutOrRecovery(
                        DomainErrorCode.RECOVERY_NOT_AUTHORIZED,
                        "Perangkat memerlukan recovery resmi Root Key.",
                    )
                    null
                }
                PinVerificationResult.NotConfigured -> {
                    onDialogError("Administrator belum diinisialisasi.")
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
                pairingCodeConfirmed = false,
                isInspectingPosBinding = false,
                posBindingInspection = null,
                isBindingPosEntity = false,
                posBindingResult = null,
                posBindingErrorCode = null,
                posBindingErrorMessage = null,
                isAuthorizingPosDevice = false,
                showPosDeviceAuthorizeDialog = false,
                posDeviceAuthorizeErrorMessage = null,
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
