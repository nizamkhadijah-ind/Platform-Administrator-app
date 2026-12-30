package com.sumberbarokah.adminapp.core.qr

import android.util.Log
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraInfoUnavailableException
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.CameraUnavailableException
import androidx.camera.view.PreviewView
import java.util.concurrent.ExecutionException
import java.util.concurrent.atomic.AtomicBoolean

internal enum class CameraErrorStage {
    PERMISSION,
    SCANNER_INIT,
    PROVIDER_INIT,
    CAMERA_DISCOVERY,
    BINDING,
    CAMERA_OPEN,
    PREVIEW_STREAM,
}

internal data class CameraStartError(
    val stage: CameraErrorStage,
    val userMessage: String,
    val causeType: String,
)

internal object CameraScannerErrorMessages {
    const val PERMISSION_MISSING =
        "Izin kamera belum diberikan. Izinkan akses kamera untuk memindai QR."

    const val CAMERA_NOT_FOUND =
        "Kamera tidak ditemukan pada perangkat ini."

    const val CAMERA_IN_USE =
        "Kamera sedang digunakan aplikasi lain. Tutup aplikasi tersebut, lalu tekan Coba Lagi."

    const val PREVIEW_START_FAILED =
        "Preview kamera gagal dimulai. Coba putar layar atau tekan Coba Lagi."

    fun cameraOpenFailed(detail: String): String =
        "Kamera gagal dibuka ($detail). Tutup aplikasi lain yang memakai kamera, lalu tekan Coba Lagi."

    fun bindFailed(detail: String): String =
        "Kamera ditemukan, tetapi gagal diaktifkan ($detail). Tutup aplikasi lain yang memakai kamera, lalu tekan Coba Lagi."

    fun providerInitFailed(detail: String): String =
        "Layanan kamera gagal diinisialisasi ($detail). Tekan Coba Lagi."

    fun scannerInitFailed(detail: String): String =
        "Layanan pemindai QR offline gagal diinisialisasi ($detail). Pastikan perangkat mendukung kamera dan tekan Coba Lagi."
}

/**
 * Logger diagnostik aman untuk siklus hidup kamera QR offline.
 * Hanya mencatat metadata teknis (tahap, tipe error, jumlah kamera, state lifecycle/preview).
 * Dilarang mencatat payload QR, PIN, secret, kunci, atau data sensitif pengguna.
 */
internal object OfflineQrCameraLog {
    const val TAG = "OfflineQrCamera"

    enum class Level { DEBUG, INFO, WARN, ERROR }

    @Volatile
    var sink: ((Level, String, String, Throwable?) -> Unit)? = null

    fun d(stage: String, message: String) = log(Level.DEBUG, stage, message, null)
    fun i(stage: String, message: String) = log(Level.INFO, stage, message, null)
    fun w(stage: String, message: String, error: Throwable? = null) =
        log(Level.WARN, stage, message, error)

    fun e(stage: String, message: String, error: Throwable? = null) =
        log(Level.ERROR, stage, message, error)

    private fun log(level: Level, stage: String, message: String, error: Throwable?) {
        val customSink = sink
        if (customSink != null) {
            customSink(level, stage, message, error)
            return
        }
        val formatted = "[$stage] $message"
        runCatching {
            when (level) {
                Level.DEBUG -> Log.d(TAG, formatted, error)
                Level.INFO -> Log.i(TAG, formatted, error)
                Level.WARN -> Log.w(TAG, formatted, error)
                Level.ERROR -> Log.e(TAG, formatted, error)
            }
        }
    }

    fun formatLensFacing(lensFacing: Int): String = when (lensFacing) {
        CameraSelector.LENS_FACING_BACK -> "BACK"
        CameraSelector.LENS_FACING_FRONT -> "FRONT"
        CameraSelector.LENS_FACING_EXTERNAL -> "EXTERNAL"
        else -> "UNKNOWN($lensFacing)"
    }

    fun formatCameraStateError(code: Int): String = when (code) {
        CameraState.ERROR_CAMERA_IN_USE -> "ERROR_CAMERA_IN_USE"
        CameraState.ERROR_MAX_CAMERAS_IN_USE -> "ERROR_MAX_CAMERAS_IN_USE"
        CameraState.ERROR_OTHER_RECOVERABLE_ERROR -> "ERROR_OTHER_RECOVERABLE_ERROR"
        CameraState.ERROR_STREAM_CONFIG -> "ERROR_STREAM_CONFIG"
        CameraState.ERROR_CAMERA_DISABLED -> "ERROR_CAMERA_DISABLED"
        CameraState.ERROR_CAMERA_FATAL_ERROR -> "ERROR_CAMERA_FATAL_ERROR"
        CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED -> "ERROR_DO_NOT_DISTURB_MODE_ENABLED"
        else -> "ERROR_CODE_$code"
    }
}

internal object CameraErrorClassifier {

    fun unwrapCause(error: Throwable): Throwable {
        var current: Throwable = error
        var depth = 0
        while (current is ExecutionException && current.cause != null && depth < 5) {
            current = current.cause!!
            depth++
        }
        return current
    }

    fun classifyStateError(errorCode: Int, cause: Throwable?): CameraStartError {
        val codeLabel = OfflineQrCameraLog.formatCameraStateError(errorCode)
        val detail = cause?.javaClass?.simpleName?.takeIf { it.isNotBlank() }?.let {
            "$codeLabel/$it"
        } ?: codeLabel

        return when (errorCode) {
            CameraState.ERROR_CAMERA_IN_USE,
            CameraState.ERROR_MAX_CAMERAS_IN_USE,
            -> CameraStartError(
                stage = CameraErrorStage.CAMERA_OPEN,
                userMessage = CameraScannerErrorMessages.CAMERA_IN_USE,
                causeType = detail,
            )

            CameraState.ERROR_STREAM_CONFIG -> CameraStartError(
                stage = CameraErrorStage.PREVIEW_STREAM,
                userMessage = CameraScannerErrorMessages.PREVIEW_START_FAILED,
                causeType = detail,
            )

            CameraState.ERROR_CAMERA_DISABLED,
            CameraState.ERROR_CAMERA_FATAL_ERROR,
            CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED,
            CameraState.ERROR_OTHER_RECOVERABLE_ERROR,
            -> CameraStartError(
                stage = CameraErrorStage.CAMERA_OPEN,
                userMessage = CameraScannerErrorMessages.cameraOpenFailed(codeLabel),
                causeType = detail,
            )

            else -> CameraStartError(
                stage = CameraErrorStage.CAMERA_OPEN,
                userMessage = CameraScannerErrorMessages.cameraOpenFailed(codeLabel),
                causeType = detail,
            )
        }
    }

    fun classifyException(stage: CameraErrorStage, rawError: Throwable): CameraStartError {
        val error = unwrapCause(rawError)
        val typeName = error.javaClass.simpleName.ifBlank { "Throwable" }

        if (error is SecurityException) {
            return CameraStartError(
                stage = CameraErrorStage.PERMISSION,
                userMessage = CameraScannerErrorMessages.PERMISSION_MISSING,
                causeType = typeName,
            )
        }

        if (error is CameraUnavailableException) {
            return when (error.reason) {
                CameraUnavailableException.CAMERA_IN_USE,
                CameraUnavailableException.CAMERA_MAX_IN_USE,
                -> CameraStartError(
                    stage = stage,
                    userMessage = CameraScannerErrorMessages.CAMERA_IN_USE,
                    causeType = "$typeName(${error.reason})",
                )
                else -> CameraStartError(
                    stage = stage,
                    userMessage = CameraScannerErrorMessages.cameraOpenFailed("$typeName/${error.reason}"),
                    causeType = "$typeName(${error.reason})",
                )
            }
        }

        if (error is CameraInfoUnavailableException) {
            return CameraStartError(
                stage = CameraErrorStage.CAMERA_DISCOVERY,
                userMessage = CameraScannerErrorMessages.CAMERA_NOT_FOUND,
                causeType = typeName,
            )
        }

        return when (stage) {
            CameraErrorStage.PERMISSION -> CameraStartError(
                stage = stage,
                userMessage = CameraScannerErrorMessages.PERMISSION_MISSING,
                causeType = typeName,
            )
            CameraErrorStage.SCANNER_INIT -> CameraStartError(
                stage = stage,
                userMessage = CameraScannerErrorMessages.scannerInitFailed(typeName),
                causeType = typeName,
            )
            CameraErrorStage.PROVIDER_INIT -> CameraStartError(
                stage = stage,
                userMessage = CameraScannerErrorMessages.providerInitFailed(typeName),
                causeType = typeName,
            )
            CameraErrorStage.CAMERA_DISCOVERY -> CameraStartError(
                stage = stage,
                userMessage = CameraScannerErrorMessages.CAMERA_NOT_FOUND,
                causeType = typeName,
            )
            CameraErrorStage.BINDING -> CameraStartError(
                stage = stage,
                userMessage = CameraScannerErrorMessages.bindFailed(typeName),
                causeType = typeName,
            )
            CameraErrorStage.CAMERA_OPEN -> CameraStartError(
                stage = stage,
                userMessage = CameraScannerErrorMessages.cameraOpenFailed(typeName),
                causeType = typeName,
            )
            CameraErrorStage.PREVIEW_STREAM -> CameraStartError(
                stage = stage,
                userMessage = CameraScannerErrorMessages.PREVIEW_START_FAILED,
                causeType = typeName,
            )
        }
    }
}

/**
 * Mengkoordinasikan pelaporan status siap/gagal kamera secara tunggal (single-emission)
 * berdasarkan keadaan aktual `CameraState` dan `PreviewView.StreamState`.
 *
 * `onCameraReady()` TIDAK pernah dipanggil hanya karena `bindToLifecycle()` selesai;
 * callback tersebut hanya dipanggil setelah `PreviewView.StreamState.STREAMING` benar-benar
 * tercapai tanpa error dan sesi belum di-dispose.
 */
internal class CameraPreviewReadinessGate(
    private val isDisposed: () -> Boolean,
    private val onCameraReady: () -> Unit,
    private val onCameraUnavailable: (CameraStartError) -> Unit,
    private val scheduleTimeout: (delayMs: Long, action: () -> Unit) -> Unit,
    private val cancelTimeout: () -> Unit,
    private val timeoutMs: Long = DEFAULT_PREVIEW_TIMEOUT_MS,
) {
    private val readyEmitted = AtomicBoolean(false)
    private val errorEmitted = AtomicBoolean(false)
    private var timeoutActive = false
    private var latestCameraStateType: CameraState.Type? = null
    private var latestStreamState: PreviewView.StreamState = PreviewView.StreamState.IDLE

    fun onBindSucceeded() {
        if (isDisposed() || errorEmitted.get()) return
        OfflineQrCameraLog.i("BIND", "Use cases bound; awaiting CameraState.OPEN and PreviewView.STREAMING.")
    }

    fun startOrResumeTimeoutIfNeeded() {
        if (isDisposed() || readyEmitted.get() || errorEmitted.get()) return
        if (latestStreamState == PreviewView.StreamState.STREAMING) return
        if (timeoutActive) return
        timeoutActive = true
        scheduleTimeout(timeoutMs) {
            timeoutActive = false
            if (isDisposed() || readyEmitted.get() || errorEmitted.get()) return@scheduleTimeout
            val diag = "cameraState=$latestCameraStateType, streamState=$latestStreamState, timeoutMs=$timeoutMs"
            OfflineQrCameraLog.e("PREVIEW_TIMEOUT", "Preview did not reach STREAMING ($diag).")
            emitError(
                CameraStartError(
                    stage = CameraErrorStage.PREVIEW_STREAM,
                    userMessage = CameraScannerErrorMessages.PREVIEW_START_FAILED,
                    causeType = "PreviewStreamTimeout($diag)",
                ),
            )
        }
    }

    fun pauseTimeout() {
        if (timeoutActive) {
            timeoutActive = false
            cancelTimeout()
        }
    }

    fun onCameraStateChanged(state: CameraState) {
        if (isDisposed()) return
        latestCameraStateType = state.type
        val stateError = state.error
        OfflineQrCameraLog.i(
            "CAMERA_STATE",
            "type=${state.type}, error=${stateError?.let { OfflineQrCameraLog.formatCameraStateError(it.code) } ?: "none"}, streamState=$latestStreamState",
        )
        if (stateError != null) {
            val classified = CameraErrorClassifier.classifyStateError(stateError.code, stateError.cause)
            OfflineQrCameraLog.e(
                "CAMERA_STATE",
                "Camera reported error ${classified.causeType} during ${classified.stage}.",
                stateError.cause,
            )
            emitError(classified)
            return
        }
        if (state.type == CameraState.Type.OPEN && latestStreamState == PreviewView.StreamState.STREAMING) {
            emitReady()
        }
    }

    fun onPreviewStreamStateChanged(streamState: PreviewView.StreamState) {
        if (isDisposed()) return
        latestStreamState = streamState
        OfflineQrCameraLog.i(
            "PREVIEW_STREAM",
            "streamState=$streamState, cameraState=$latestCameraStateType",
        )
        if (
            streamState == PreviewView.StreamState.STREAMING &&
            latestCameraStateType != CameraState.Type.CLOSED &&
            latestCameraStateType != CameraState.Type.CLOSING
        ) {
            emitReady()
        }
    }

    fun onFatalError(error: CameraStartError) {
        emitError(error)
    }

    fun dispose() {
        pauseTimeout()
    }

    private fun emitReady() {
        if (isDisposed() || errorEmitted.get()) return
        pauseTimeout()
        if (readyEmitted.compareAndSet(false, true)) {
            OfflineQrCameraLog.i("READY", "Camera preview is STREAMING and ready.")
            onCameraReady()
        }
    }

    private fun emitError(error: CameraStartError) {
        if (isDisposed() || readyEmitted.get()) return
        pauseTimeout()
        if (errorEmitted.compareAndSet(false, true)) {
            onCameraUnavailable(error)
        }
    }

    companion object {
        const val DEFAULT_PREVIEW_TIMEOUT_MS = 10_000L
    }
}

/**
 * Menyusun kandidat `CameraSelector` secara diagnostik dan tidak menelan exception.
 * Urutan prioritas:
 * 1. Kamera belakang default (bila tersedia)
 * 2. Kamera depan default (bila tersedia)
 * 3. Fallback ke `CameraInfo.cameraSelector` lain yang benar-benar dilaporkan tersedia
 *    (mis. perangkat tablet/foldable dengan lens facing EXTERNAL atau konfigurasi tunggal).
 */
internal data class CameraCandidateResult(
    val candidates: List<Pair<String, CameraSelector>>,
    val discoverySummary: String,
    val lastDiscoveryError: Throwable?,
)

internal fun resolveCameraCandidates(
    availableCameraInfos: List<CameraInfo>,
    hasCamera: (CameraSelector) -> Boolean,
): CameraCandidateResult {
    val infoLabels = availableCameraInfos.mapIndexed { idx, info ->
        "cam[$idx]=${OfflineQrCameraLog.formatLensFacing(info.lensFacing)}"
    }
    var lastError: Throwable? = null
    val candidates = mutableListOf<Pair<String, CameraSelector>>()

    val defaultChecks = listOf(
        "DEFAULT_BACK" to CameraSelector.DEFAULT_BACK_CAMERA,
        "DEFAULT_FRONT" to CameraSelector.DEFAULT_FRONT_CAMERA,
    )
    for ((label, selector) in defaultChecks) {
        try {
            if (hasCamera(selector)) {
                candidates.add(label to selector)
            }
        } catch (error: Throwable) {
            lastError = error
            OfflineQrCameraLog.w(
                "DISCOVERY",
                "hasCamera($label) threw ${error.javaClass.simpleName}: ${error.message.orEmpty()}",
                error,
            )
        }
    }

    // Sertakan selector langsung dari CameraInfo jika ada kamera yang belum tercakup
    // oleh selector default (mis. LENS_FACING_EXTERNAL pada tablet).
    availableCameraInfos.forEachIndexed { idx, info ->
        val alreadyCovered = when (info.lensFacing) {
            CameraSelector.LENS_FACING_BACK -> candidates.any { it.first == "DEFAULT_BACK" }
            CameraSelector.LENS_FACING_FRONT -> candidates.any { it.first == "DEFAULT_FRONT" }
            else -> false
        }
        if (!alreadyCovered) {
            runCatching { info.cameraSelector }
                .onSuccess { selector ->
                    candidates.add("INFO_${idx}_${OfflineQrCameraLog.formatLensFacing(info.lensFacing)}" to selector)
                }
                .onFailure { error ->
                    lastError = error
                    OfflineQrCameraLog.w(
                        "DISCOVERY",
                        "cameraInfo[$idx].cameraSelector failed: ${error.javaClass.simpleName}",
                        error,
                    )
                }
        }
    }

    val summary = "availableInfos=${availableCameraInfos.size} [${infoLabels.joinToString()}], candidates=${candidates.map { it.first }}"
    return CameraCandidateResult(
        candidates = candidates,
        discoverySummary = summary,
        lastDiscoveryError = lastError,
    )
}

/**
 * Mengelola pelepasan use case CameraX milik satu sesi saja (TANPA `unbindAll()`).
 */
internal class OwnedCameraSessionCleanup(
    private val clearAnalyzer: () -> Unit,
    private val clearSurfaceProvider: () -> Unit,
    private val removeObservers: () -> Unit,
    private val unbindOwnedUseCases: () -> Unit,
) {
    private val cleanedUp = AtomicBoolean(false)

    fun disposeOnce() {
        if (!cleanedUp.compareAndSet(false, true)) return
        runCatching { removeObservers() }
            .onFailure { OfflineQrCameraLog.w("DISPOSE", "removeObservers failed: ${it.javaClass.simpleName}") }
        runCatching { clearAnalyzer() }
            .onFailure { OfflineQrCameraLog.w("DISPOSE", "clearAnalyzer failed: ${it.javaClass.simpleName}") }
        runCatching { clearSurfaceProvider() }
            .onFailure { OfflineQrCameraLog.w("DISPOSE", "clearSurfaceProvider failed: ${it.javaClass.simpleName}") }
        runCatching { unbindOwnedUseCases() }
            .onFailure { OfflineQrCameraLog.w("DISPOSE", "unbindOwnedUseCases failed: ${it.javaClass.simpleName}") }
    }
}
