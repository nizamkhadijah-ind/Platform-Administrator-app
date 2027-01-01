package com.sumberbarokah.adminapp.core.qr

import android.graphics.ImageFormat
import android.os.Build
import com.sumberbarokah.adminapp.BuildConfig
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tahapan pemindaian QR yang wajib direkam oleh sistem diagnostik internal.
 * Nama enum mengikuti spesifikasi diagnostik secara persis.
 */
enum class QrDiagnosticStage {
    CAMERA_PREVIEW_ACTIVE,
    ANALYZER_FRAME_RECEIVED,
    SCAN_GATE_STATE,
    FRAME_MEDIA_CHECK,
    FRAME_CONVERSION_START,
    FRAME_CONVERSION_SUCCESS,
    FRAME_CONVERSION_FAILURE,
    MLKIT_PROCESS_START,
    MLKIT_PROCESS_SUCCESS,
    MLKIT_PROCESS_FAILURE,
    QR_DETECTION_EMPTY,
    QR_DETECTION_FOUND,
    QR_CALLBACK_INVOKED,
    VIEWMODEL_RECEIVED_QR,
    FRAME_RELEASED,
}

data class QrDiagnosticEvent(
    val id: Long = 0L,
    val timestampEpochMs: Long,
    val stage: QrDiagnosticStage,
    val success: Boolean,
    val message: String,
    val exceptionType: String? = null,
    val exceptionMessage: String? = null,
)

data class QrDiagnosticStats(
    val totalFramesReceived: Long = 0L,
    val totalFramesSkipped: Long = 0L,
    val totalFramesSubmittedToMlKit: Long = 0L,
    val totalMlKitSuccess: Long = 0L,
    val totalMlKitFailure: Long = 0L,
    val totalFramesWithoutQr: Long = 0L,
    val totalQrFound: Long = 0L,
    val totalCallbacksReceivedByViewModel: Long = 0L,
)

data class QrDiagnosticFrameInfo(
    val format: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val rotationDegrees: Int? = null,
    val mediaAvailable: Boolean? = null,
    val conversionPath: String? = null,
) {
    val formatLabel: String
        get() = when (format) {
            null -> "Belum ada"
            ImageFormat.YUV_420_888 -> "YUV_420_888 (35)"
            ImageFormat.NV21 -> "NV21 (17)"
            ImageFormat.JPEG -> "JPEG (256)"
            else -> "FORMAT_$format"
        }

    val dimensionLabel: String
        get() = if (width != null && height != null) "${width}x${height}" else "Belum ada"
}

data class QrDiagnosticSnapshot(
    val isRecording: Boolean = false,
    val hasRecordedSession: Boolean = false,
    val recordingStartedAtEpochMs: Long? = null,
    val recordingStoppedAtEpochMs: Long? = null,
    val cameraStatus: String = "Belum aktif",
    val imageAnalysisStatus: String = "Belum aktif",
    val mlKitStatus: String = "Belum diinisialisasi",
    val frameProcessingStatus: String = "Menunggu frame",
    val lastScanEnabled: Boolean? = null,
    val lastScanDisabledReason: String? = null,
    val frameInfo: QrDiagnosticFrameInfo = QrDiagnosticFrameInfo(),
    val stats: QrDiagnosticStats = QrDiagnosticStats(),
    val events: List<QrDiagnosticEvent> = emptyList(),
    val sawCameraPreviewActive: Boolean = false,
    val sawMediaNullEvent: Boolean = false,
    val sawConversionFailure: Boolean = false,
    val lastFailureStage: QrDiagnosticStage? = null,
    val lastFailureMessage: String? = null,
    val lastFailureException: String? = null,
    val diagnosticConclusion: String = QrDiagnosticAnalyzer.UNKNOWN_CONCLUSION_PREFIX,
)

/**
 * Penyimpanan bersama untuk perekaman diagnostik pemindai QR agar riwayat dan
 * statistik tetap bertahan saat pengguna berpindah antara layar pemindai dan
 * layar diagnostik (mengikuti pola `OfflineQrCameraLog`).
 */
internal object QrDiagnosticsStore {
    val recorder: QrDiagnosticsRecorder = QrDiagnosticsRecorder()
}

/**
 * Perekam diagnostik internal yang aman untuk pemindai QR.
 *
 * - Tidak pernah mencatat isi QR, token, challenge, tenant ID, device ID, atau data sensitif.
 * - Statistik selalu dihitung akurat setiap frame saat perekaman aktif.
 * - Pencatatan kejadian berulang dibatasi (throttled) dan dibatasi maksimal 300 kejadian terbaru.
 * - Thread-safe dan tidak melakukan I/O pada thread pemanggil.
 */
class QrDiagnosticsRecorder(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val maxEvents: Int = MAX_EVENTS,
    private val initialVerboseFrames: Long = INITIAL_VERBOSE_FRAMES,
    private val periodicLogInterval: Long = PERIODIC_LOG_INTERVAL,
) {
    private val lock = Any()
    private val eventsDeque = ArrayDeque<QrDiagnosticEvent>()
    private val recording = AtomicBoolean(false)

    private val totalFramesReceived = AtomicLong(0L)
    private val totalFramesSkipped = AtomicLong(0L)
    private val totalFramesSubmittedToMlKit = AtomicLong(0L)
    private val totalMlKitSuccess = AtomicLong(0L)
    private val totalMlKitFailure = AtomicLong(0L)
    private val totalFramesWithoutQr = AtomicLong(0L)
    private val totalQrFound = AtomicLong(0L)
    private val totalCallbacksReceivedByViewModel = AtomicLong(0L)

    private var hasRecordedSession = false
    private var recordingStartedAtEpochMs: Long? = null
    private var recordingStoppedAtEpochMs: Long? = null
    private var cameraStatus = "Belum aktif"
    private var imageAnalysisStatus = "Belum aktif"
    private var mlKitStatus = "Belum diinisialisasi"
    private var frameProcessingStatus = "Menunggu frame"
    private var lastScanEnabled: Boolean? = null
    private var lastScanDisabledReason: String? = null
    private var frameInfo = QrDiagnosticFrameInfo()
    private var sawCameraPreviewActive = false
    private var sawMediaNullEvent = false
    private var sawConversionFailure = false
    private var lastFailureStage: QrDiagnosticStage? = null
    private var lastFailureMessage: String? = null
    private var lastFailureException: String? = null

    private var recordedFrameSequence = 0L
    private var nextEventId = 1L
    private var verboseFramesRemaining = 0L
    private var lastRecordedScanEnabled: Boolean? = null
    private var lastRecordedScanDisabledReason: String? = null

    private val _snapshot = MutableStateFlow(buildSnapshotLocked())
    val snapshot: StateFlow<QrDiagnosticSnapshot> = _snapshot.asStateFlow()

    val isRecording: Boolean
        get() = recording.get()

    fun startRecording() {
        val now = clockMs()
        val updated = synchronized(lock) {
            eventsDeque.clear()
            totalFramesReceived.set(0L)
            totalFramesSkipped.set(0L)
            totalFramesSubmittedToMlKit.set(0L)
            totalMlKitSuccess.set(0L)
            totalMlKitFailure.set(0L)
            totalFramesWithoutQr.set(0L)
            totalQrFound.set(0L)
            totalCallbacksReceivedByViewModel.set(0L)

            hasRecordedSession = true
            recordingStartedAtEpochMs = now
            recordingStoppedAtEpochMs = null
            sawCameraPreviewActive = false
            sawMediaNullEvent = false
            sawConversionFailure = false
            lastFailureStage = null
            lastFailureMessage = null
            lastFailureException = null
            recordedFrameSequence = 0L
            verboseFramesRemaining = initialVerboseFrames
            lastRecordedScanEnabled = null
            lastRecordedScanDisabledReason = null
            frameProcessingStatus = "Merekam — menunggu frame"
            recording.set(true)
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun stopRecording() {
        if (!recording.compareAndSet(true, false)) return
        val now = clockMs()
        val updated = synchronized(lock) {
            recordingStoppedAtEpochMs = now
            if (totalFramesReceived.get() == 0L && frameProcessingStatus.startsWith("Merekam")) {
                frameProcessingStatus = "Rekaman dihentikan (belum ada frame)"
            }
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun updateCameraStatus(status: String) {
        val updated = synchronized(lock) {
            val safeStatus = sanitizeText(status)
            if (cameraStatus == safeStatus) return
            cameraStatus = safeStatus
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun updateImageAnalysisStatus(status: String) {
        val updated = synchronized(lock) {
            val safeStatus = sanitizeText(status)
            if (imageAnalysisStatus == safeStatus) return
            imageAnalysisStatus = safeStatus
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun updateMlKitStatus(status: String) {
        val updated = synchronized(lock) {
            val safeStatus = sanitizeText(status)
            if (mlKitStatus == safeStatus) return
            mlKitStatus = safeStatus
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun onScannerInitFailure(causeType: String, message: String) {
        val now = clockMs()
        val updated = synchronized(lock) {
            mlKitStatus = "Gagal inisialisasi ($causeType)"
            frameProcessingStatus = "ML Kit gagal inisialisasi"
            if (recording.get()) {
                val safeMsg = sanitizeText("ML Kit gagal diinisialisasi: $message")
                val safeExc = sanitizeText(causeType)
                lastFailureStage = QrDiagnosticStage.MLKIT_PROCESS_FAILURE
                lastFailureMessage = safeMsg
                lastFailureException = safeExc
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.MLKIT_PROCESS_FAILURE,
                        success = false,
                        message = safeMsg,
                        exceptionType = safeExc,
                        exceptionMessage = sanitizeText(message),
                    ),
                )
            }
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun onCameraPreviewActive(detail: String) {
        val now = clockMs()
        val updated = synchronized(lock) {
            cameraStatus = "Aktif (STREAMING)"
            sawCameraPreviewActive = true
            if (recording.get()) {
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.CAMERA_PREVIEW_ACTIVE,
                        success = true,
                        message = sanitizeText(detail),
                    ),
                )
            }
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun onCameraPreviewUnavailable(stageLabel: String, causeType: String, userMessage: String) {
        val now = clockMs()
        val updated = synchronized(lock) {
            cameraStatus = "Tidak tersedia ($stageLabel)"
            if (recording.get()) {
                val safeMsg = sanitizeText("Preview kamera tidak aktif ($stageLabel): $userMessage")
                val safeCause = sanitizeText(causeType)
                lastFailureStage = QrDiagnosticStage.CAMERA_PREVIEW_ACTIVE
                lastFailureMessage = safeMsg
                lastFailureException = safeCause
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.CAMERA_PREVIEW_ACTIVE,
                        success = false,
                        message = safeMsg,
                        exceptionType = safeCause,
                        exceptionMessage = sanitizeText(userMessage),
                    ),
                )
            }
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun onSessionDisposed() {
        val updated = synchronized(lock) {
            cameraStatus = "Nonaktif (halaman ditutup)"
            imageAnalysisStatus = "Dilepas"
            if (mlKitStatus.startsWith("Siap") || mlKitStatus.startsWith("Memproses")) {
                mlKitStatus = "Ditutup"
            }
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    /**
     * Memulai siklus pencatatan satu frame pada ImageAnalysis.
     * Mengembalikan `true` bila frame ini masuk jendela pencatatan verbose/periodik.
     */
    fun onFrameReceived(
        frameSeq: Long,
        format: Int,
        width: Int,
        height: Int,
        rotationDegrees: Int,
    ): Boolean {
        val now = clockMs()
        var shouldLog = false
        val updated = synchronized(lock) {
            frameInfo = frameInfo.copy(
                format = format,
                width = width,
                height = height,
                rotationDegrees = rotationDegrees,
            )
            imageAnalysisStatus = "Menerima frame (${width}x${height})"
            if (!recording.get()) {
                return@synchronized null
            }
            totalFramesReceived.incrementAndGet()
            recordedFrameSequence++
            shouldLog = verboseFramesRemaining > 0L ||
                recordedFrameSequence % periodicLogInterval == 0L
            if (verboseFramesRemaining > 0L) {
                verboseFramesRemaining--
            }
            if (shouldLog) {
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.ANALYZER_FRAME_RECEIVED,
                        success = true,
                        message = "frame=#$frameSeq, fmt=${formatName(format)}, size=${width}x${height}, rot=$rotationDegrees",
                    ),
                )
            }
            buildSnapshotLocked()
        }
        if (updated != null && (shouldLog || recordedFrameSequence <= 2L || recordedFrameSequence % periodicLogInterval == 0L)) {
            _snapshot.value = updated
        }
        return shouldLog
    }

    fun onScanGateState(
        frameSeq: Long,
        scanEnabled: Boolean,
        disabledReason: String?,
        skipped: Boolean,
        shouldLogFrame: Boolean,
    ) {
        val now = clockMs()
        val safeReason = disabledReason?.let(::sanitizeText)?.takeIf { it.isNotBlank() }
        val updated = synchronized(lock) {
            lastScanEnabled = scanEnabled
            lastScanDisabledReason = if (scanEnabled) null else safeReason
            if (skipped) {
                frameProcessingStatus = if (!scanEnabled) {
                    "Frame dilewati (${safeReason ?: "scanEnabled=false"})"
                } else {
                    "Frame dilewati (${safeReason ?: "analyzer sibuk"})"
                }
            }
            if (!recording.get()) {
                return@synchronized null
            }
            if (skipped) {
                totalFramesSkipped.incrementAndGet()
            }
            val stateChanged = lastRecordedScanEnabled != scanEnabled ||
                lastRecordedScanDisabledReason != lastScanDisabledReason
            if (stateChanged) {
                val reEnabled = lastRecordedScanEnabled == false && scanEnabled
                if (reEnabled) {
                    verboseFramesRemaining = maxOf(verboseFramesRemaining, RESCAN_VERBOSE_FRAMES)
                }
                lastRecordedScanEnabled = scanEnabled
                lastRecordedScanDisabledReason = lastScanDisabledReason
            }
            val emitEvent = stateChanged || shouldLogFrame
            if (emitEvent) {
                val msg = if (scanEnabled && !skipped) {
                    "frame=#$frameSeq scanEnabled=true (aktif)"
                } else if (scanEnabled) {
                    "frame=#$frameSeq scanEnabled=true tetapi dilewati (${safeReason ?: "frame_busy"})"
                } else {
                    "frame=#$frameSeq scanEnabled=false (${safeReason ?: "alasan tidak tercatat"})"
                }
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.SCAN_GATE_STATE,
                        success = scanEnabled && !skipped,
                        message = msg,
                    ),
                )
            }
            if (emitEvent || skipped) buildSnapshotLocked() else null
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun onFrameMediaCheck(
        frameSeq: Long,
        format: Int,
        width: Int,
        height: Int,
        rotationDegrees: Int,
        mediaAvailable: Boolean,
        conversionPath: String?,
        error: Throwable? = null,
        shouldLogFrame: Boolean,
    ) {
        val now = clockMs()
        val updated = synchronized(lock) {
            frameInfo = frameInfo.copy(
                format = format,
                width = width,
                height = height,
                rotationDegrees = rotationDegrees,
                mediaAvailable = mediaAvailable,
                conversionPath = conversionPath?.let(::sanitizeText),
            )
            if (!mediaAvailable) {
                frameProcessingStatus = "Media frame tidak tersedia (null)"
            }
            if (!recording.get()) {
                return@synchronized null
            }
            if (!mediaAvailable) {
                sawMediaNullEvent = true
                totalFramesSkipped.incrementAndGet()
                val excType = error?.javaClass?.simpleName
                val excMsg = error?.message?.let(::sanitizeText)
                val msg = sanitizeText(
                    "frame=#$frameSeq fmt=${formatName(format)}, size=${width}x${height}, rot=$rotationDegrees, mediaAvailable=false",
                )
                lastFailureStage = QrDiagnosticStage.FRAME_MEDIA_CHECK
                lastFailureMessage = msg
                lastFailureException = formatExceptionSummary(excType, excMsg)
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.FRAME_MEDIA_CHECK,
                        success = false,
                        message = msg,
                        exceptionType = excType,
                        exceptionMessage = excMsg,
                    ),
                )
                buildSnapshotLocked()
            } else if (shouldLogFrame) {
                val pathText = conversionPath?.let { ", path=$it" }.orEmpty()
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.FRAME_MEDIA_CHECK,
                        success = true,
                        message = sanitizeText(
                            "frame=#$frameSeq fmt=${formatName(format)}, size=${width}x${height}, rot=$rotationDegrees, mediaAvailable=true$pathText",
                        ),
                    ),
                )
                buildSnapshotLocked()
            } else {
                null
            }
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun onFrameConversionStart(
        frameSeq: Long,
        detail: String,
        shouldLogFrame: Boolean,
    ) {
        if (!recording.get() || !shouldLogFrame) return
        val now = clockMs()
        val updated = synchronized(lock) {
            if (!recording.get()) return@synchronized null
            appendEventLocked(
                QrDiagnosticEvent(
                    timestampEpochMs = now,
                    stage = QrDiagnosticStage.FRAME_CONVERSION_START,
                    success = true,
                    message = sanitizeText("frame=#$frameSeq $detail"),
                ),
            )
            buildSnapshotLocked()
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun onFrameConversionSuccess(
        frameSeq: Long,
        detail: String,
        shouldLogFrame: Boolean,
        conversionPath: String? = null,
        forceLog: Boolean = false,
    ) {
        val now = clockMs()
        val updated = synchronized(lock) {
            var changed = false
            if (conversionPath != null) {
                val sanitizedPath = sanitizeText(conversionPath)
                if (frameInfo.conversionPath != sanitizedPath) {
                    frameInfo = frameInfo.copy(conversionPath = sanitizedPath)
                    changed = true
                }
            }
            if (recording.get() && (shouldLogFrame || forceLog)) {
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.FRAME_CONVERSION_SUCCESS,
                        success = true,
                        message = sanitizeText("frame=#$frameSeq $detail"),
                    ),
                )
                changed = true
            }
            if (changed) buildSnapshotLocked() else null
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun onFrameConversionFailure(
        frameSeq: Long,
        error: Throwable,
    ) {
        val now = clockMs()
        val excType = error.javaClass.simpleName.ifBlank { "Throwable" }
        val excMsg = sanitizeText(error.message.orEmpty()).takeIf { it.isNotBlank() }
        val updated = synchronized(lock) {
            frameProcessingStatus = "Konversi frame gagal ($excType)"
            if (!recording.get()) return@synchronized buildSnapshotLocked()
            sawConversionFailure = true
            totalFramesSkipped.incrementAndGet()
            val msg = sanitizeText("frame=#$frameSeq konversi frame gagal")
            lastFailureStage = QrDiagnosticStage.FRAME_CONVERSION_FAILURE
            lastFailureMessage = msg
            lastFailureException = formatExceptionSummary(excType, excMsg)
            appendEventLocked(
                QrDiagnosticEvent(
                    timestampEpochMs = now,
                    stage = QrDiagnosticStage.FRAME_CONVERSION_FAILURE,
                    success = false,
                    message = msg,
                    exceptionType = excType,
                    exceptionMessage = excMsg,
                ),
            )
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun onMlKitProcessStart(
        frameSeq: Long,
        detail: String,
        shouldLogFrame: Boolean,
    ) {
        val now = clockMs()
        val updated = synchronized(lock) {
            mlKitStatus = "Memproses (FORMAT_QR_CODE)"
            frameProcessingStatus = "Mengirim frame ke ML Kit"
            if (!recording.get()) return@synchronized null
            totalFramesSubmittedToMlKit.incrementAndGet()
            if (shouldLogFrame) {
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.MLKIT_PROCESS_START,
                        success = true,
                        message = sanitizeText("frame=#$frameSeq $detail"),
                    ),
                )
                buildSnapshotLocked()
            } else {
                null
            }
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun onMlKitProcessSuccess(
        frameSeq: Long,
        barcodeCount: Int,
        shouldLogFrame: Boolean,
    ) {
        val now = clockMs()
        val updated = synchronized(lock) {
            mlKitStatus = "Siap (FORMAT_QR_CODE)"
            if (!recording.get()) return@synchronized null
            totalMlKitSuccess.incrementAndGet()
            if (shouldLogFrame || barcodeCount > 0) {
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.MLKIT_PROCESS_SUCCESS,
                        success = true,
                        message = "frame=#$frameSeq selesai memproses (jumlahBarcode=$barcodeCount)",
                    ),
                )
                buildSnapshotLocked()
            } else {
                null
            }
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun onMlKitProcessFailure(
        frameSeq: Long,
        error: Throwable?,
        reason: String,
    ) {
        val now = clockMs()
        val excType = error?.javaClass?.simpleName?.ifBlank { "Throwable" } ?: "TaskCanceled"
        val excMsg = error?.message?.let(::sanitizeText)?.takeIf { it.isNotBlank() }
        val updated = synchronized(lock) {
            mlKitStatus = "Gagal memproses ($excType)"
            frameProcessingStatus = "ML Kit gagal ($excType)"
            if (!recording.get()) return@synchronized buildSnapshotLocked()
            totalMlKitFailure.incrementAndGet()
            val msg = sanitizeText("frame=#$frameSeq $reason")
            lastFailureStage = QrDiagnosticStage.MLKIT_PROCESS_FAILURE
            lastFailureMessage = msg
            lastFailureException = formatExceptionSummary(excType, excMsg)
            appendEventLocked(
                QrDiagnosticEvent(
                    timestampEpochMs = now,
                    stage = QrDiagnosticStage.MLKIT_PROCESS_FAILURE,
                    success = false,
                    message = msg,
                    exceptionType = excType,
                    exceptionMessage = excMsg,
                ),
            )
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun onQrDetectionEmpty(
        frameSeq: Long,
        reason: String,
        shouldLogFrame: Boolean,
    ) {
        val now = clockMs()
        val updated = synchronized(lock) {
            frameProcessingStatus = "Memproses normal (QR belum terdeteksi)"
            if (!recording.get()) return@synchronized null
            totalFramesWithoutQr.incrementAndGet()
            if (shouldLogFrame) {
                appendEventLocked(
                    QrDiagnosticEvent(
                        timestampEpochMs = now,
                        stage = QrDiagnosticStage.QR_DETECTION_EMPTY,
                        success = true,
                        message = sanitizeText("frame=#$frameSeq $reason"),
                    ),
                )
                buildSnapshotLocked()
            } else {
                null
            }
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun onQrDetectionFound(
        frameSeq: Long,
        payloadLength: Int,
    ) {
        val now = clockMs()
        val updated = synchronized(lock) {
            frameProcessingStatus = "QR terdeteksi"
            if (!recording.get()) return@synchronized buildSnapshotLocked()
            totalQrFound.incrementAndGet()
            appendEventLocked(
                QrDiagnosticEvent(
                    timestampEpochMs = now,
                    stage = QrDiagnosticStage.QR_DETECTION_FOUND,
                    success = true,
                    message = "frame=#$frameSeq QR ditemukan (panjangPayload=$payloadLength)",
                ),
            )
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    fun onQrCallbackInvoked(
        frameSeq: Long,
        payloadLength: Int,
    ) {
        val now = clockMs()
        val updated = synchronized(lock) {
            if (!recording.get()) return@synchronized null
            appendEventLocked(
                QrDiagnosticEvent(
                    timestampEpochMs = now,
                    stage = QrDiagnosticStage.QR_CALLBACK_INVOKED,
                    success = true,
                    message = "frame=#$frameSeq callback QR dipanggil (panjangPayload=$payloadLength)",
                ),
            )
            buildSnapshotLocked()
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun onViewModelReceivedQr(
        accepted: Boolean,
        reason: String,
        payloadLength: Int,
    ) {
        val now = clockMs()
        val updated = synchronized(lock) {
            if (!recording.get()) return@synchronized null
            if (accepted) {
                totalCallbacksReceivedByViewModel.incrementAndGet()
                frameProcessingStatus = "Callback QR diterima ViewModel"
            }
            appendEventLocked(
                QrDiagnosticEvent(
                    timestampEpochMs = now,
                    stage = QrDiagnosticStage.VIEWMODEL_RECEIVED_QR,
                    success = accepted,
                    message = sanitizeText(
                        "ViewModel menerima QR (diterima=$accepted, panjangPayload=$payloadLength, alasan=$reason)",
                    ),
                ),
            )
            buildSnapshotLocked()
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun onFrameReleased(
        frameSeq: Long,
        reason: String,
        forceLog: Boolean,
        shouldLogFrame: Boolean,
    ) {
        if (!recording.get() || (!forceLog && !shouldLogFrame)) return
        val now = clockMs()
        val updated = synchronized(lock) {
            if (!recording.get()) return@synchronized null
            appendEventLocked(
                QrDiagnosticEvent(
                    timestampEpochMs = now,
                    stage = QrDiagnosticStage.FRAME_RELEASED,
                    success = true,
                    message = sanitizeText("frame=#$frameSeq ImageProxy ditutup (alasan=$reason)"),
                ),
            )
            buildSnapshotLocked()
        }
        if (updated != null) {
            _snapshot.value = updated
        }
    }

    fun currentSnapshot(): QrDiagnosticSnapshot = synchronized(lock) {
        buildSnapshotLocked()
    }

    fun resetAllForTest() {
        val updated = synchronized(lock) {
            recording.set(false)
            eventsDeque.clear()
            totalFramesReceived.set(0L)
            totalFramesSkipped.set(0L)
            totalFramesSubmittedToMlKit.set(0L)
            totalMlKitSuccess.set(0L)
            totalMlKitFailure.set(0L)
            totalFramesWithoutQr.set(0L)
            totalQrFound.set(0L)
            totalCallbacksReceivedByViewModel.set(0L)
            hasRecordedSession = false
            recordingStartedAtEpochMs = null
            recordingStoppedAtEpochMs = null
            cameraStatus = "Belum aktif"
            imageAnalysisStatus = "Belum aktif"
            mlKitStatus = "Belum diinisialisasi"
            frameProcessingStatus = "Menunggu frame"
            lastScanEnabled = null
            lastScanDisabledReason = null
            frameInfo = QrDiagnosticFrameInfo()
            sawCameraPreviewActive = false
            sawMediaNullEvent = false
            sawConversionFailure = false
            lastFailureStage = null
            lastFailureMessage = null
            lastFailureException = null
            recordedFrameSequence = 0L
            verboseFramesRemaining = 0L
            lastRecordedScanEnabled = null
            lastRecordedScanDisabledReason = null
            buildSnapshotLocked()
        }
        _snapshot.value = updated
    }

    private fun appendEventLocked(event: QrDiagnosticEvent) {
        val identified = event.copy(id = nextEventId++)
        eventsDeque.addLast(identified)
        while (eventsDeque.size > maxEvents) {
            eventsDeque.removeFirst()
        }
    }

    private fun buildSnapshotLocked(): QrDiagnosticSnapshot {
        val stats = QrDiagnosticStats(
            totalFramesReceived = totalFramesReceived.get(),
            totalFramesSkipped = totalFramesSkipped.get(),
            totalFramesSubmittedToMlKit = totalFramesSubmittedToMlKit.get(),
            totalMlKitSuccess = totalMlKitSuccess.get(),
            totalMlKitFailure = totalMlKitFailure.get(),
            totalFramesWithoutQr = totalFramesWithoutQr.get(),
            totalQrFound = totalQrFound.get(),
            totalCallbacksReceivedByViewModel = totalCallbacksReceivedByViewModel.get(),
        )
        val eventsCopy = eventsDeque.toList().asReversed()
        val draft = QrDiagnosticSnapshot(
            isRecording = recording.get(),
            hasRecordedSession = hasRecordedSession,
            recordingStartedAtEpochMs = recordingStartedAtEpochMs,
            recordingStoppedAtEpochMs = recordingStoppedAtEpochMs,
            cameraStatus = cameraStatus,
            imageAnalysisStatus = imageAnalysisStatus,
            mlKitStatus = mlKitStatus,
            frameProcessingStatus = frameProcessingStatus,
            lastScanEnabled = lastScanEnabled,
            lastScanDisabledReason = lastScanDisabledReason,
            frameInfo = frameInfo,
            stats = stats,
            events = eventsCopy,
            sawCameraPreviewActive = sawCameraPreviewActive,
            sawMediaNullEvent = sawMediaNullEvent,
            sawConversionFailure = sawConversionFailure,
            lastFailureStage = lastFailureStage,
            lastFailureMessage = lastFailureMessage,
            lastFailureException = lastFailureException,
        )
        return draft.copy(
            diagnosticConclusion = QrDiagnosticAnalyzer.diagnose(draft),
        )
    }

    companion object {
        const val MAX_EVENTS = 300
        private const val INITIAL_VERBOSE_FRAMES = 5L
        private const val RESCAN_VERBOSE_FRAMES = 3L
        private const val PERIODIC_LOG_INTERVAL = 30L
        private const val MAX_TEXT_LENGTH = 260

        private val SENSITIVE_WIRE_PREFIX_REGEX =
            Regex("(?:(?:POSQR-REQ|POSQR-RES|SBQR-REQ|SBQR-RES)\\|[^\\s]*|POSQR3:[0-9A-Z $%*+\\-./:]+)", RegexOption.IGNORE_CASE)
        private val LONG_TOKEN_REGEX =
            Regex("\\b[A-Za-z0-9+/_-]{24,}(?:={0,2})")
        private val UUID_REGEX =
            Regex("\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b")

        internal fun formatName(format: Int): String = when (format) {
            ImageFormat.YUV_420_888 -> "YUV_420_888"
            ImageFormat.NV21 -> "NV21"
            ImageFormat.JPEG -> "JPEG"
            else -> "FORMAT_$format"
        }

        internal fun sanitizeText(raw: String): String {
            if (raw.isBlank()) return ""
            val singleLine = raw
                .replace('\r', ' ')
                .replace('\n', ' ')
                .trim()
            val scrubbed = singleLine
                .replace(SENSITIVE_WIRE_PREFIX_REGEX, "[REDACTED_QR]")
                .replace(UUID_REGEX, "[REDACTED_ID]")
                .replace(LONG_TOKEN_REGEX, "[REDACTED_TOKEN]")
            return if (scrubbed.length > MAX_TEXT_LENGTH) {
                scrubbed.take(MAX_TEXT_LENGTH) + "…"
            } else {
                scrubbed
            }
        }

        private fun formatExceptionSummary(type: String?, message: String?): String? {
            if (type.isNullOrBlank()) return null
            return if (message.isNullOrBlank()) type else "$type: $message"
        }
    }
}

/**
 * Menghasilkan diagnosis otomatis berbasis bukti aktual serta menyusun laporan
 * diagnostik `.txt` berbahasa Indonesia tanpa data sensitif.
 */
object QrDiagnosticAnalyzer {
    const val UNKNOWN_CONCLUSION_PREFIX = "DIAGNOSIS BELUM DAPAT DIPASTIKAN"

    fun diagnose(snapshot: QrDiagnosticSnapshot): String {
        if (!snapshot.hasRecordedSession) {
            return "$UNKNOWN_CONCLUSION_PREFIX: Belum ada rekaman diagnostik yang dijalankan."
        }

        val stats = snapshot.stats
        return when {
            stats.totalFramesReceived == 0L && snapshot.sawCameraPreviewActive ->
                "Frame tidak pernah diterima analyzer meskipun preview kamera aktif."

            stats.totalFramesReceived == 0L && snapshot.lastFailureStage == QrDiagnosticStage.CAMERA_PREVIEW_ACTIVE ->
                "$UNKNOWN_CONCLUSION_PREFIX: Preview kamera tidak aktif (${snapshot.lastFailureException ?: snapshot.lastFailureMessage ?: "gagal dibuka"})."

            stats.totalFramesReceived == 0L ->
                "$UNKNOWN_CONCLUSION_PREFIX: Belum ada frame yang diterima analyzer maupun bukti preview aktif."

            stats.totalQrFound > 0L && stats.totalCallbacksReceivedByViewModel == 0L ->
                "QR terdeteksi tetapi callback tidak sampai ke ViewModel."

            stats.totalQrFound > 0L && stats.totalCallbacksReceivedByViewModel > 0L ->
                "QR terdeteksi dan callback diterima ViewModel (${stats.totalCallbacksReceivedByViewModel} kali)."

            stats.totalFramesSubmittedToMlKit == 0L &&
                snapshot.lastScanEnabled == false &&
                stats.totalFramesSkipped > 0L ->
                "Pemindaian dinonaktifkan oleh scan gate (${snapshot.lastScanDisabledReason ?: "scanEnabled=false"})."

            snapshot.sawConversionFailure && stats.totalFramesSubmittedToMlKit == 0L ->
                "Konversi frame gagal (${snapshot.lastFailureException ?: snapshot.lastFailureMessage ?: "lihat riwayat exception"})."

            stats.totalFramesSubmittedToMlKit == 0L && snapshot.sawMediaNullEvent ->
                "$UNKNOWN_CONCLUSION_PREFIX: Media frame (ImageProxy.image) tidak tersedia (null) sebelum konversi."

            stats.totalFramesSubmittedToMlKit == 0L && stats.totalFramesSkipped > 0L ->
                "Pemindaian dinonaktifkan oleh scan gate atau frame dilewati (${snapshot.lastScanDisabledReason ?: "periksa status gate/frameBusy"})."

            stats.totalMlKitFailure > 0L && stats.totalMlKitSuccess == 0L ->
                "ML Kit tidak berhasil memproses frame (${snapshot.lastFailureException ?: snapshot.lastFailureMessage ?: "lihat riwayat exception"})."

            stats.totalMlKitSuccess > 0L && stats.totalQrFound == 0L && stats.totalMlKitFailure > 0L ->
                "ML Kit memproses frame tetapi tidak menemukan QR (tercatat juga ${stats.totalMlKitFailure} kegagalan ML Kit)."

            stats.totalMlKitSuccess > 0L && stats.totalQrFound == 0L ->
                "ML Kit memproses frame tetapi tidak menemukan QR."

            snapshot.sawConversionFailure ->
                "Konversi frame gagal (${snapshot.lastFailureException ?: snapshot.lastFailureMessage ?: "lihat riwayat exception"})."

            else ->
                "$UNKNOWN_CONCLUSION_PREFIX: ${stats.totalFramesReceived} frame diterima, ${stats.totalFramesSubmittedToMlKit} dikirim ke ML Kit, namun hasil pemrosesan belum cukup."
        }
    }

    fun buildTextReport(
        snapshot: QrDiagnosticSnapshot,
        appId: String = BuildConfig.APPLICATION_ID,
        versionName: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE,
        androidRelease: String = Build.VERSION.RELEASE ?: "tidak diketahui",
        androidSdkInt: Int = Build.VERSION.SDK_INT,
        deviceManufacturer: String = Build.MANUFACTURER ?: "tidak diketahui",
        deviceModel: String = Build.MODEL ?: "tidak diketahui",
        generatedAtEpochMs: Long = System.currentTimeMillis(),
    ): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        fun fmt(epochMs: Long?): String =
            if (epochMs == null || epochMs <= 0L) "-" else formatter.format(Date(epochMs))

        val conclusion = diagnose(snapshot)
        return buildString {
            appendLine("=== LAPORAN DIAGNOSTIK INTERNAL PEMINDAI QR ===")
            appendLine()
            appendLine("[DIAGNOSIS OTOMATIS]")
            appendLine(conclusion)
            appendLine()
            appendLine("[IDENTITAS & LINGKUNGAN]")
            appendLine("Aplikasi: $appId")
            appendLine("Versi Aplikasi: $versionName (code $versionCode)")
            appendLine("Versi Android: $androidRelease (API $androidSdkInt)")
            appendLine("Perangkat: $deviceManufacturer $deviceModel")
            appendLine("Waktu Pengambilan Laporan: ${fmt(generatedAtEpochMs)}")
            appendLine("Mulai Rekaman: ${fmt(snapshot.recordingStartedAtEpochMs)}")
            appendLine("Berhenti Rekaman: ${fmt(snapshot.recordingStoppedAtEpochMs)}")
            appendLine("Status Rekaman: ${if (snapshot.isRecording) "SEDANG MEREKAM" else "BERHENTI"}")
            appendLine()
            appendLine("[STATUS KOMPONEN]")
            appendLine("Status Kamera: ${snapshot.cameraStatus}")
            appendLine("Status ImageAnalysis: ${snapshot.imageAnalysisStatus}")
            appendLine("Status ML Kit: ${snapshot.mlKitStatus}")
            appendLine("Status Pemrosesan Frame: ${snapshot.frameProcessingStatus}")
            appendLine("Status Scan Gate (scanEnabled): ${snapshot.lastScanEnabled ?: "belum tercatat"}")
            if (!snapshot.lastScanDisabledReason.isNullOrBlank()) {
                appendLine("Alasan Nonaktif: ${snapshot.lastScanDisabledReason}")
            }
            appendLine()
            appendLine("[INFORMASI FRAME TERAKHIR]")
            appendLine("Format Frame: ${snapshot.frameInfo.formatLabel}")
            appendLine("Dimensi Frame: ${snapshot.frameInfo.dimensionLabel}")
            appendLine("Rotasi Frame: ${snapshot.frameInfo.rotationDegrees?.let { "${it}°" } ?: "Belum ada"}")
            appendLine(
                "Ketersediaan Media: ${
                    when (snapshot.frameInfo.mediaAvailable) {
                        true -> "Tersedia"
                        false -> "Tidak tersedia (null)"
                        null -> "Belum diperiksa"
                    }
                }",
            )
            appendLine("Jalur Konversi: ${snapshot.frameInfo.conversionPath ?: "Belum ada"}")
            appendLine()
            appendLine("[STATISTIK PEMINDAIAN]")
            appendLine("Total frame diterima: ${snapshot.stats.totalFramesReceived}")
            appendLine("Total frame dilewati: ${snapshot.stats.totalFramesSkipped}")
            appendLine("Total frame berhasil dikirim ke ML Kit: ${snapshot.stats.totalFramesSubmittedToMlKit}")
            appendLine("Total pemrosesan ML Kit berhasil: ${snapshot.stats.totalMlKitSuccess}")
            appendLine("Total pemrosesan ML Kit gagal: ${snapshot.stats.totalMlKitFailure}")
            appendLine("Total frame tanpa QR: ${snapshot.stats.totalFramesWithoutQr}")
            appendLine("Total QR berhasil ditemukan: ${snapshot.stats.totalQrFound}")
            appendLine("Total callback diterima ViewModel: ${snapshot.stats.totalCallbacksReceivedByViewModel}")
            appendLine()
            if (snapshot.lastFailureStage != null || !snapshot.lastFailureException.isNullOrBlank()) {
                appendLine("[KESALAHAN / EXCEPTION TERAKHIR]")
                appendLine("Tahapan: ${snapshot.lastFailureStage?.name ?: "-"}")
                appendLine("Pesan: ${snapshot.lastFailureMessage ?: "-"}")
                appendLine("Exception: ${snapshot.lastFailureException ?: "-"}")
                appendLine()
            }
            appendLine("[RIWAYAT TAHAPAN PEMROSESAN (${snapshot.events.size}/${QrDiagnosticsRecorder.MAX_EVENTS} terbaru)]")
            appendLine("Catatan: Kejadian berulang per-frame dibatasi pencatatannya, statistik tetap akurat.")
            if (snapshot.events.isEmpty()) {
                appendLine("(Belum ada kejadian tercatat)")
            } else {
                snapshot.events.forEach { event ->
                    val statusText = if (event.success) "BERHASIL" else "GAGAL"
                    val excSuffix = buildString {
                        if (!event.exceptionType.isNullOrBlank()) {
                            append(" | exc=${event.exceptionType}")
                            if (!event.exceptionMessage.isNullOrBlank()) {
                                append(": ${event.exceptionMessage}")
                            }
                        }
                    }
                    appendLine(
                        "[${fmt(event.timestampEpochMs)}] [${event.stage.name}] [$statusText] ${event.message}$excSuffix",
                    )
                }
            }
            appendLine()
            appendLine("[CATATAN PRIVASI]")
            appendLine("Laporan ini tidak memuat isi QR, token, challenge, tenant ID, device ID, maupun data pribadi.")
        }
    }
}
