package com.sumberbarokah.adminapp.feature.qrissuer

import com.sumberbarokah.adminapp.domain.usecase.qr.QrScanPreview

enum class CameraPermissionStatus {
    UNKNOWN,
    GRANTED,
    DENIED,
    PERMANENTLY_DENIED,
}

enum class CameraHardwareState {
    INITIALIZING,
    READY,
    UNAVAILABLE,
}

data class QrScannerUiState(
    val permissionStatus: CameraPermissionStatus = CameraPermissionStatus.UNKNOWN,
    val cameraState: CameraHardwareState = CameraHardwareState.INITIALIZING,
    val cameraErrorMessage: String? = null,
    val cameraRetryCount: Int = 0,
    val isProcessingScan: Boolean = false,
    val decodeErrorMessage: String? = null,
    val preview: QrScanPreview? = null,
) {
    val canAcceptCameraFrame: Boolean
        get() = permissionStatus == CameraPermissionStatus.GRANTED &&
            cameraState != CameraHardwareState.UNAVAILABLE &&
            !isProcessingScan &&
            preview == null
}
