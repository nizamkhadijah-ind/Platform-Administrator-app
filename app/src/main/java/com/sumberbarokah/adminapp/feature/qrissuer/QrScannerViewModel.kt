package com.sumberbarokah.adminapp.feature.qrissuer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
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
 * ViewModel pemindaian & pratinjau QR Request multi-produk (M7-04A).
 *
 * Mencegah pemindaian berulang saat satu hasil sedang diproses atau ditampilkan, serta menjaga
 * batas aman tanpa mutasi tenant/device, tanpa aktivasi adapter Laundry, dan tanpa signing.
 */
@HiltViewModel
class QrScannerViewModel @Inject constructor(
    private val parseQrRequestUseCase: ParseQrRequestUseCase,
) : ViewModel() {

    private var workDispatcher: CoroutineDispatcher = Dispatchers.Default

    internal constructor(
        parseQrRequestUseCase: ParseQrRequestUseCase,
        workDispatcher: CoroutineDispatcher,
    ) : this(parseQrRequestUseCase) {
        this.workDispatcher = workDispatcher
    }

    private val _uiState = MutableStateFlow(QrScannerUiState())
    val uiState: StateFlow<QrScannerUiState> = _uiState.asStateFlow()

    private val scanInFlight = AtomicBoolean(false)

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

        _uiState.update {
            it.copy(
                isProcessingScan = true,
                decodeErrorMessage = null,
            )
        }

        viewModelScope.launch {
            try {
                val preview = withContext(workDispatcher) {
                    parseQrRequestUseCase(rawQrString)
                }
                _uiState.update {
                    it.copy(
                        isProcessingScan = false,
                        preview = preview,
                    )
                }
            } catch (ce: CancellationException) {
                scanInFlight.set(false)
                _uiState.update { it.copy(isProcessingScan = false) }
                throw ce
            } catch (_: Exception) {
                scanInFlight.set(false)
                _uiState.update {
                    it.copy(
                        isProcessingScan = false,
                        decodeErrorMessage = "Gagal memproses payload QR secara aman.",
                    )
                }
            }
        }
        return true
    }

    fun rescan() {
        scanInFlight.set(false)
        _uiState.update {
            it.copy(
                isProcessingScan = false,
                decodeErrorMessage = null,
                preview = null,
            )
        }
    }
}
