package com.sumberbarokah.adminapp.feature.qrissuer

import android.graphics.Bitmap
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.usecase.qr.PosIssuanceReadiness
import com.sumberbarokah.adminapp.domain.usecase.qr.PosQrBindingInspection
import com.sumberbarokah.adminapp.domain.usecase.qr.PosQrBindingResult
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

data class PosIssuedQrDisplay(
    val wireResponse: String,
    val qrBitmap: Bitmap,
    val responseId: String,
    val licenseId: String,
    val tenantId: String,
    val deviceId: String,
    val planCode: String,
    val subscriptionStatus: SubscriptionStatus,
    val sequenceNumber: Long,
    val keyId: String,
    val validFromEpochMs: Long,
    val validUntilEpochMs: Long,
    val isIdempotentRetry: Boolean,
)

data class QrScannerUiState(
    val permissionStatus: CameraPermissionStatus = CameraPermissionStatus.UNKNOWN,
    val cameraState: CameraHardwareState = CameraHardwareState.INITIALIZING,
    val cameraErrorMessage: String? = null,
    val cameraRetryCount: Int = 0,
    val isProcessingScan: Boolean = false,
    val decodeErrorMessage: String? = null,
    val preview: QrScanPreview? = null,
    val isInspectingPosBinding: Boolean = false,
    val posBindingInspection: PosQrBindingInspection? = null,
    val pairingCodeConfirmed: Boolean = false,
    val isBindingPosEntity: Boolean = false,
    val posBindingResult: PosQrBindingResult? = null,
    val posBindingErrorCode: DomainErrorCode? = null,
    val posBindingErrorMessage: String? = null,
    val isAuthorizingPosDevice: Boolean = false,
    val showPosDeviceAuthorizeDialog: Boolean = false,
    val posDeviceAuthorizeErrorMessage: String? = null,
    val isCheckingPosReadiness: Boolean = false,
    val posReadiness: PosIssuanceReadiness? = null,
    val posReadinessErrorCode: DomainErrorCode? = null,
    val posReadinessErrorMessage: String? = null,
    val isIssuingPosQr: Boolean = false,
    val showPosReauthDialog: Boolean = false,
    val posReauthErrorMessage: String? = null,
    val posIssuanceErrorCode: DomainErrorCode? = null,
    val posIssuanceErrorMessage: String? = null,
    val posIssuedQr: PosIssuedQrDisplay? = null,
) {
    val canAcceptCameraFrame: Boolean
        get() = permissionStatus == CameraPermissionStatus.GRANTED &&
            cameraState != CameraHardwareState.UNAVAILABLE &&
            !isProcessingScan &&
            preview == null

    val scanDisabledReason: String?
        get() = when {
            permissionStatus != CameraPermissionStatus.GRANTED ->
                "izin kamera belum diberikan ($permissionStatus)"
            cameraState == CameraHardwareState.UNAVAILABLE ->
                "kamera tidak tersedia"
            isProcessingScan ->
                "sedang memproses QR sebelumnya"
            preview != null ->
                "hasil QR sedang ditampilkan"
            else -> null
        }
}
