package com.sumberbarokah.adminapp

import android.app.Application
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.Rect
import android.media.Image
import android.media.ImageReader
import android.os.Looper
import android.util.Size
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraInfoUnavailableException
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.CameraUnavailableException
import androidx.camera.core.ExposureState
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.camera.core.ZoomState
import androidx.camera.core.impl.TagBundle
import androidx.camera.core.impl.utils.ExifData
import androidx.camera.view.PreviewView
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.barcode.common.internal.BarcodeSource
import com.google.mlkit.vision.common.InputImage
import com.sumberbarokah.adminapp.core.qr.BuiltInputImage
import com.sumberbarokah.adminapp.core.qr.CameraErrorClassifier
import com.sumberbarokah.adminapp.core.qr.CameraErrorStage
import com.sumberbarokah.adminapp.core.qr.CameraFrameMedia
import com.sumberbarokah.adminapp.core.qr.CameraPreviewReadinessGate
import com.sumberbarokah.adminapp.core.qr.CameraScannerErrorMessages
import com.sumberbarokah.adminapp.core.qr.CameraStartError
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.OfflineQrCameraLog
import com.sumberbarokah.adminapp.core.qr.OfflineQrFrameProcessor
import com.sumberbarokah.adminapp.core.qr.OwnedCameraSessionCleanup
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticStage
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticsRecorder
import com.sumberbarokah.adminapp.core.qr.extractBarcodePayload
import com.sumberbarokah.adminapp.core.qr.normalizeRotationDegrees
import com.sumberbarokah.adminapp.core.qr.nv21BufferSize
import com.sumberbarokah.adminapp.core.qr.packYPlaneToNv21DirectBuffer
import com.sumberbarokah.adminapp.core.qr.packYuv420PlanesToNv21DirectBuffer
import com.sumberbarokah.adminapp.core.qr.resolveCameraCandidates
import com.sumberbarokah.adminapp.core.qr.selectPreferredQrAnalysisSizes
import com.sumberbarokah.adminapp.core.qr.shouldPackYPlaneToNv21
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import com.sumberbarokah.adminapp.feature.qrissuer.CameraHardwareState
import com.sumberbarokah.adminapp.feature.qrissuer.CameraPermissionStatus
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerViewModel
import kotlinx.coroutines.Dispatchers
import java.nio.ByteBuffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.ExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CameraSessionHardeningTest {

    @After
    fun tearDown() {
        OfflineQrCameraLog.sink = null
    }

    private fun createViewModel(): QrScannerViewModel {
        val clock = QrClock { 1_735_000_100_000L }
        val parser = MultiProductQrParser(
            laundryParser = LaundryQrParser(clock),
            posLegacyParser = PosLegacyQrParser(clock),
        )
        return QrScannerViewModel(
            parseQrRequestUseCase = ParseQrRequestUseCase(parser),
            workDispatcher = Dispatchers.Unconfined,
        )
    }

    @Test
    fun errorClassifier_mapsRequiredStagesAndExceptionsToDistinctIndonesianMessages() {
        val permError = CameraErrorClassifier.classifyException(
            CameraErrorStage.BINDING,
            SecurityException("camera denied"),
        )
        assertEquals(CameraErrorStage.PERMISSION, permError.stage)
        assertEquals(CameraScannerErrorMessages.PERMISSION_MISSING, permError.userMessage)

        val inUseWrapped = ExecutionException(
            CameraUnavailableException(CameraUnavailableException.CAMERA_IN_USE),
        )
        val inUseError = CameraErrorClassifier.classifyException(
            CameraErrorStage.PROVIDER_INIT,
            inUseWrapped,
        )
        assertEquals(CameraScannerErrorMessages.CAMERA_IN_USE, inUseError.userMessage)

        val noCamError = CameraErrorClassifier.classifyException(
            CameraErrorStage.CAMERA_DISCOVERY,
            CameraInfoUnavailableException("no camera"),
        )
        assertEquals(CameraScannerErrorMessages.CAMERA_NOT_FOUND, noCamError.userMessage)

        val scannerInitError = CameraErrorClassifier.classifyException(
            CameraErrorStage.SCANNER_INIT,
            IllegalStateException("MlKitContext missing"),
        )
        assertEquals(CameraErrorStage.SCANNER_INIT, scannerInitError.stage)
        assertTrue(scannerInitError.userMessage.contains("pemindai QR offline gagal diinisialisasi"))

        val providerError = CameraErrorClassifier.classifyException(
            CameraErrorStage.PROVIDER_INIT,
            IllegalStateException("camera provider failed"),
        )
        assertEquals(CameraErrorStage.PROVIDER_INIT, providerError.stage)
        assertTrue(providerError.userMessage.contains("Layanan kamera gagal diinisialisasi"))

        val bindError = CameraErrorClassifier.classifyException(
            CameraErrorStage.BINDING,
            IllegalArgumentException("no supported config"),
        )
        assertEquals(CameraErrorStage.BINDING, bindError.stage)
        assertTrue(bindError.userMessage.contains("gagal diaktifkan"))

        val streamError = CameraErrorClassifier.classifyStateError(
            CameraState.ERROR_STREAM_CONFIG,
            null,
        )
        assertEquals(CameraErrorStage.PREVIEW_STREAM, streamError.stage)
        assertEquals(CameraScannerErrorMessages.PREVIEW_START_FAILED, streamError.userMessage)

        val stateInUse = CameraErrorClassifier.classifyStateError(
            CameraState.ERROR_MAX_CAMERAS_IN_USE,
            null,
        )
        assertEquals(CameraScannerErrorMessages.CAMERA_IN_USE, stateInUse.userMessage)

        val stateFatal = CameraErrorClassifier.classifyStateError(
            CameraState.ERROR_CAMERA_FATAL_ERROR,
            RuntimeException("hal crash"),
        )
        assertEquals(CameraErrorStage.CAMERA_OPEN, stateFatal.stage)
        assertTrue(stateFatal.userMessage.contains("Kamera gagal dibuka"))
    }

    @Test
    fun readinessGate_waitsForStreaming_andNeverReportsReadyRightAfterBind() {
        var readyCount = 0
        val errors = mutableListOf<CameraStartError>()
        var scheduledTimeout: (() -> Unit)? = null
        var cancelCount = 0

        val gate = CameraPreviewReadinessGate(
            isDisposed = { false },
            onCameraReady = { readyCount++ },
            onCameraUnavailable = { errors += it },
            scheduleTimeout = { _, action -> scheduledTimeout = action },
            cancelTimeout = {
                cancelCount++
                scheduledTimeout = null
            },
        )

        gate.onBindSucceeded()
        gate.startOrResumeTimeoutIfNeeded()
        assertEquals(0, readyCount)
        assertTrue(errors.isEmpty())
        assertNotNull(scheduledTimeout)

        // OPEN tanpa STREAMING belum boleh dianggap siap.
        gate.onCameraStateChanged(CameraState.create(CameraState.Type.OPEN))
        assertEquals(0, readyCount)
        assertTrue(errors.isEmpty())

        // STREAMING saat CLOSING juga belum boleh dianggap siap.
        gate.onCameraStateChanged(CameraState.create(CameraState.Type.CLOSING))
        gate.onPreviewStreamStateChanged(PreviewView.StreamState.STREAMING)
        assertEquals(0, readyCount)

        // Setelah OPEN + STREAMING tercapai -> siap tepat satu kali dan timeout dibatalkan.
        gate.onCameraStateChanged(CameraState.create(CameraState.Type.OPEN))
        gate.onPreviewStreamStateChanged(PreviewView.StreamState.STREAMING)
        assertEquals(1, readyCount)
        assertEquals(1, cancelCount)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun readinessGate_timeoutAndBackgroundPause_behaveSafely() {
        var readyCount = 0
        val errors = mutableListOf<CameraStartError>()
        var scheduledTimeout: (() -> Unit)? = null
        var cancelCount = 0

        val gate = CameraPreviewReadinessGate(
            isDisposed = { false },
            onCameraReady = { readyCount++ },
            onCameraUnavailable = { errors += it },
            scheduleTimeout = { _, action -> scheduledTimeout = action },
            cancelTimeout = {
                cancelCount++
                scheduledTimeout = null
            },
        )

        gate.onBindSucceeded()
        gate.startOrResumeTimeoutIfNeeded()
        assertNotNull(scheduledTimeout)

        // Saat app ke background, timeout dijeda agar tidak memicu false error.
        gate.pauseTimeout()
        assertNull(scheduledTimeout)
        assertEquals(1, cancelCount)
        assertTrue(errors.isEmpty())

        // Saat kembali foreground tanpa STREAMING, timeout diaktifkan ulang dan gagal bila macet.
        gate.startOrResumeTimeoutIfNeeded()
        assertNotNull(scheduledTimeout)
        scheduledTimeout?.invoke()

        assertEquals(0, readyCount)
        assertEquals(1, errors.size)
        assertEquals(CameraErrorStage.PREVIEW_STREAM, errors.single().stage)
        assertEquals(CameraScannerErrorMessages.PREVIEW_START_FAILED, errors.single().userMessage)

        // Callback STREAMING terlambat setelah error tidak boleh menimpa status error.
        gate.onPreviewStreamStateChanged(PreviewView.StreamState.STREAMING)
        assertEquals(0, readyCount)
    }

    @Test
    fun readinessGate_cameraStateErrorCancelsTimeout_andDisposeSuppressesCallbacks() {
        var readyCount = 0
        val errors = mutableListOf<CameraStartError>()
        var disposed = false
        var cancelCount = 0

        val gate = CameraPreviewReadinessGate(
            isDisposed = { disposed },
            onCameraReady = { readyCount++ },
            onCameraUnavailable = { errors += it },
            scheduleTimeout = { _, _ -> },
            cancelTimeout = { cancelCount++ },
        )

        gate.onBindSucceeded()
        gate.startOrResumeTimeoutIfNeeded()
        gate.onCameraStateChanged(
            CameraState.create(
                CameraState.Type.CLOSED,
                CameraState.StateError.create(CameraState.ERROR_CAMERA_IN_USE),
            ),
        )
        assertEquals(1, cancelCount)
        assertEquals(1, errors.size)
        assertEquals(CameraScannerErrorMessages.CAMERA_IN_USE, errors.single().userMessage)
        assertEquals(0, readyCount)

        // Sesi baru yang sudah di-dispose tidak boleh memicu callback sama sekali.
        var lateReady = 0
        val lateErrors = mutableListOf<CameraStartError>()
        disposed = true
        val disposedGate = CameraPreviewReadinessGate(
            isDisposed = { disposed },
            onCameraReady = { lateReady++ },
            onCameraUnavailable = { lateErrors += it },
            scheduleTimeout = { _, _ -> },
            cancelTimeout = {},
        )
        disposedGate.onCameraStateChanged(CameraState.create(CameraState.Type.OPEN))
        disposedGate.onPreviewStreamStateChanged(PreviewView.StreamState.STREAMING)
        disposedGate.onFatalError(
            CameraStartError(CameraErrorStage.BINDING, "err", "err"),
        )
        assertEquals(0, lateReady)
        assertTrue(lateErrors.isEmpty())
    }

    @Test
    fun resolveCameraCandidates_includesExternalCameraAndLogsDiscoveryErrors() {
        val logged = mutableListOf<String>()
        OfflineQrCameraLog.sink = { _, stage, msg, _ ->
            logged += "$stage:$msg"
        }

        val externalCamera = FakeCameraInfo(CameraSelector.LENS_FACING_EXTERNAL)
        val result = resolveCameraCandidates(
            availableCameraInfos = listOf(externalCamera),
            hasCamera = { selector ->
                if (selector == CameraSelector.DEFAULT_BACK_CAMERA) {
                    throw CameraInfoUnavailableException("back check failed")
                }
                false
            },
        )

        assertTrue(result.candidates.any { it.first.contains("EXTERNAL") })
        assertNotNull(result.lastDiscoveryError)
        assertTrue(logged.any { it.contains("hasCamera(DEFAULT_BACK) threw CameraInfoUnavailableException") })

        val emptyResult = resolveCameraCandidates(
            availableCameraInfos = emptyList(),
            hasCamera = { false },
        )
        assertTrue(emptyResult.candidates.isEmpty())
        assertNull(emptyResult.lastDiscoveryError)
    }

    @Test
    fun ownedCleanup_runsInSafeOrderOnce_andDoesNotStopOtherSession() {
        val events = mutableListOf<String>()
        val sessionA = OwnedCameraSessionCleanup(
            clearAnalyzer = { events += "A:clearAnalyzer" },
            clearSurfaceProvider = { events += "A:clearSurfaceProvider" },
            removeObservers = { events += "A:removeObservers" },
            unbindOwnedUseCases = { events += "A:unbindOwned" },
        )
        val sessionBActive = AtomicBoolean(true)
        val sessionB = OwnedCameraSessionCleanup(
            clearAnalyzer = { sessionBActive.set(false); events += "B:clearAnalyzer" },
            clearSurfaceProvider = { events += "B:clearSurfaceProvider" },
            removeObservers = { events += "B:removeObservers" },
            unbindOwnedUseCases = { events += "B:unbindOwned" },
        )

        // Simulasi rotasi/layout switch >= 840.dp: sessionA di-dispose setelah sessionB dibuat.
        sessionA.disposeOnce()
        sessionA.disposeOnce() // idempoten

        assertEquals(
            listOf(
                "A:removeObservers",
                "A:clearAnalyzer",
                "A:clearSurfaceProvider",
                "A:unbindOwned",
            ),
            events,
        )
        assertTrue(sessionBActive.get())

        sessionB.disposeOnce()
        assertFalse(sessionBActive.get())
    }

    @Test
    fun frameProcessor_invokesOnFrameReleasedAfterTaskCompletesAndClosesOnce() {
        val frameBusy = AtomicBoolean(false)
        val releasedOrder = mutableListOf<String>()
        val pendingTask = TaskCompletionSource<List<Barcode>>()
        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { false },
            isScanEnabled = { true },
            onQrCodeScanned = { releasedOrder += "scanned" },
            onDecodeError = {},
            extractMedia = {
                object : CameraFrameMedia<String> {
                    override fun toInputImage(): String = "ok"
                }
            },
            scanImage = { pendingTask.task },
            onFrameReleased = {
                releasedOrder += "released(busy=${frameBusy.get()})"
            },
        )

        val frame = TrackingImageProxy()
        processor.analyze(frame)
        assertTrue(frameBusy.get())
        assertEquals(0, frame.closeCount)

        pendingTask.setResult(listOf(Barcode(MinimalBarcodeSource("POSQR-REQ|v1|demo"))))
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, frame.closeCount)
        assertFalse(frameBusy.get())
        assertEquals(listOf("scanned", "released(busy=false)"), releasedOrder)
    }

    @Test
    fun viewModel_permissionAndLifecycleTransitions_avoidRestartLoopAndSupportRecovery() {
        val vm = createViewModel()

        // 1. Izin ditolak permanen lalu pengguna mengaktifkan lewat Settings dan kembali ON_RESUME.
        vm.onPermissionResult(granted = false, shouldShowRationale = false)
        assertEquals(CameraPermissionStatus.PERMANENTLY_DENIED, vm.uiState.value.permissionStatus)
        vm.onCameraUnavailable(CameraScannerErrorMessages.PERMISSION_MISSING)

        vm.syncPermissionGranted(true)
        assertEquals(CameraPermissionStatus.GRANTED, vm.uiState.value.permissionStatus)
        assertEquals(CameraHardwareState.INITIALIZING, vm.uiState.value.cameraState)
        assertNull(vm.uiState.value.cameraErrorMessage)

        // 2. Kamera gagal dibuka saat izin SUDAH granted; ON_RESUME berulang tidak boleh restart otomatis.
        vm.onCameraUnavailable(CameraScannerErrorMessages.CAMERA_IN_USE)
        vm.syncPermissionGranted(true)
        assertEquals(CameraHardwareState.UNAVAILABLE, vm.uiState.value.cameraState)
        assertEquals(CameraScannerErrorMessages.CAMERA_IN_USE, vm.uiState.value.cameraErrorMessage)

        // 3. Tombol Coba Lagi menaikkan retry trigger dan mereset state ke INITIALIZING.
        val prevRetry = vm.uiState.value.cameraRetryCount
        vm.retryCamera()
        assertEquals(prevRetry + 1, vm.uiState.value.cameraRetryCount)
        assertEquals(CameraHardwareState.INITIALIZING, vm.uiState.value.cameraState)
        assertNull(vm.uiState.value.cameraErrorMessage)

        // 4. Sesi siap -> keluar & masuk lagi (onCameraInitializing) kembali ke INITIALIZING tanpa error.
        vm.onCameraReady()
        assertEquals(CameraHardwareState.READY, vm.uiState.value.cameraState)
        vm.onCameraInitializing()
        assertEquals(CameraHardwareState.INITIALIZING, vm.uiState.value.cameraState)

        // 5. onCameraInitializing tidak boleh menimpa error UNAVAILABLE.
        vm.onCameraUnavailable(CameraScannerErrorMessages.PREVIEW_START_FAILED)
        vm.onCameraInitializing()
        assertEquals(CameraHardwareState.UNAVAILABLE, vm.uiState.value.cameraState)
    }

    @Test
    fun frameProcessor_emitsAllDiagnosticStagesSafelyWithoutPayload_andSupportsEmptyCanceledAndRescan() {
        val logs = mutableListOf<Pair<String, String>>()
        OfflineQrCameraLog.sink = { _, stage, message, _ ->
            logs += stage to message
        }

        val vm = createViewModel()
        vm.syncPermissionGranted(true)
        vm.onCameraReady()
        assertEquals(CameraHardwareState.READY, vm.uiState.value.cameraState)
        assertTrue(vm.uiState.value.canAcceptCameraFrame)

        val frameBusy = AtomicBoolean(false)
        val disposed = AtomicBoolean(false)
        val decodeErrors = mutableListOf<String>()
        var mode = 0
        val emptyTask = TaskCompletionSource<List<Barcode>>()
        val failureTask = TaskCompletionSource<List<Barcode>>()
        val successTask = TaskCompletionSource<List<Barcode>>()
        val secretQr = "POSQR-REQ|v1|SECRET_TOKEN_SHOULD_NEVER_BE_LOGGED"

        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { disposed.get() },
            isScanEnabled = { vm.uiState.value.canAcceptCameraFrame },
            onQrCodeScanned = { raw -> vm.onQrScanned(raw) },
            onDecodeError = { decodeErrors += it },
            extractMedia = { proxy ->
                val tracking = proxy as TrackingImageProxy
                if (!tracking.hasMedia) null
                else object : CameraFrameMedia<String> {
                    override fun toInputImage(): String = "input-rot-${proxy.imageInfo.rotationDegrees}"
                }
            },
            scanImage = {
                when (mode) {
                    0 -> emptyTask.task
                    1 -> Tasks.forCanceled()
                    2 -> failureTask.task
                    else -> successTask.task
                }
            },
        )

        // 1. Frame dengan hasil kosong (count=0): scanning tetap aktif.
        val emptyFrame = TrackingImageProxy(hasMedia = true)
        processor.analyze(emptyFrame)
        assertTrue(frameBusy.get())
        assertEquals(0, emptyFrame.closeCount)
        emptyTask.setResult(emptyList())
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, emptyFrame.closeCount)
        assertFalse(frameBusy.get())
        assertNull(vm.uiState.value.preview)
        assertTrue(vm.uiState.value.canAcceptCameraFrame)
        assertTrue(logs.any { it.first == "FRAME_RECEIVED" })
        assertTrue(logs.any { it.first == "FRAME_SUBMITTED" })
        assertTrue(logs.any { it.first == "MLKIT_SUCCESS" && it.second.contains("count=0") })
        assertTrue(logs.any { it.first == "FRAME_RELEASED" })

        // 2. Frame dengan media null -> FRAME_MEDIA_NULL & frame ditutup sekali.
        val nullMediaFrame = TrackingImageProxy(hasMedia = false)
        processor.analyze(nullMediaFrame)
        assertEquals(1, nullMediaFrame.closeCount)
        assertFalse(frameBusy.get())
        assertTrue(logs.any { it.first == "FRAME_MEDIA_NULL" })

        // 3. Task ML Kit dibatalkan -> MLKIT_FAILURE(TaskCanceled), frame dilepas & tidak menghentikan scanner.
        mode = 1
        val canceledFrame = TrackingImageProxy(hasMedia = true)
        processor.analyze(canceledFrame)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, canceledFrame.closeCount)
        assertFalse(frameBusy.get())
        assertTrue(logs.any { it.first == "MLKIT_FAILURE" && it.second.contains("TaskCanceled") })

        // 4. Task ML Kit gagal dengan MlKitException -> MLKIT_FAILURE, frame dilepas, scan tetap bisa lanjut.
        mode = 2
        val failedFrame = TrackingImageProxy(hasMedia = true)
        processor.analyze(failedFrame)
        failureTask.setException(MlKitException("Transient decode failure", MlKitException.INTERNAL))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, failedFrame.closeCount)
        assertFalse(frameBusy.get())
        assertEquals(1, decodeErrors.size)
        assertTrue(logs.any { it.first == "MLKIT_FAILURE" && it.second.contains("MlKitException") })

        // 5. Frame berikutnya mendeteksi QR -> QR_CALLBACK -> ViewModel memproses & menonaktifkan scan.
        mode = 3
        val validFrame = TrackingImageProxy(hasMedia = true)
        processor.analyze(validFrame)
        successTask.setResult(listOf(Barcode(MinimalBarcodeSource(secretQr))))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, validFrame.closeCount)
        assertFalse(frameBusy.get())
        assertNotNull(vm.uiState.value.preview)
        assertFalse(vm.uiState.value.canAcceptCameraFrame)
        assertTrue(logs.any { it.first == "MLKIT_SUCCESS" && it.second.contains("count=1") })
        assertTrue(logs.any { it.first == "QR_CALLBACK" && it.second.contains("accepted") })

        // 6. Frame masuk saat scanEnabled=false -> SCAN_DISABLED & frame ditutup tanpa memanggil ML Kit.
        val disabledFrame = TrackingImageProxy(hasMedia = true)
        processor.analyze(disabledFrame)
        assertEquals(1, disabledFrame.closeCount)
        assertFalse(frameBusy.get())
        assertTrue(logs.any { it.first == "SCAN_DISABLED" })

        // 7. Pastikan payload QR TIDAK PERNAH bocor ke log diagnostik apa pun.
        assertFalse(logs.any { (_, msg) -> msg.contains("SECRET_TOKEN_SHOULD_NEVER_BE_LOGGED") })
        assertFalse(logs.any { (_, msg) -> msg.contains("POSQR-REQ") })

        // 8. rescan() mengaktifkan kembali pemindaian.
        vm.rescan()
        assertNull(vm.uiState.value.preview)
        assertTrue(vm.uiState.value.canAcceptCameraFrame)
    }

    @Test
    fun defaultExtractMedia_createsInputImageWithExpectedRotationDegrees() {
        MlKitContext.initializeIfNeeded(ApplicationProvider.getApplicationContext<Application>())
        val nullProxy = TrackingImageProxy(hasMedia = false, backingImage = null)
        assertNull(OfflineQrFrameProcessor.defaultExtractMedia(nullProxy))

        val reader = ImageReader.newInstance(1280, 960, ImageFormat.YUV_420_888, 2)
        val surface = reader.surface
        var mediaImage: Image? = null
        try {
            val canvas = surface.lockCanvas(null)
            surface.unlockCanvasAndPost(canvas)
            mediaImage = reader.acquireNextImage()
            assertNotNull(mediaImage)

            val proxy90 = TrackingImageProxy(
                hasMedia = true,
                backingImage = mediaImage,
                rotationDegrees = 90,
                width = 1280,
                height = 960,
            )
            var capturedRotation = -1
            var capturedImage: Image? = null
            val media90 = OfflineQrFrameProcessor.extractMediaFromProxy(proxy90) { img, rot ->
                capturedImage = img
                capturedRotation = rot
                InputImage.fromByteBuffer(
                    ByteBuffer.allocateDirect(1280 * 960 * 3 / 2),
                    1280,
                    960,
                    rot,
                    InputImage.IMAGE_FORMAT_NV21,
                )
            }
            assertNotNull(media90)
            val inputImage90 = media90!!.toInputImage()
            assertEquals(mediaImage, capturedImage)
            assertEquals(90, capturedRotation)
            assertEquals(90, inputImage90.rotationDegrees)
            assertEquals(1280, inputImage90.width)
            assertEquals(960, inputImage90.height)

            val oddRotProxy = TrackingImageProxy(
                hasMedia = true,
                backingImage = mediaImage,
                rotationDegrees = -90,
                width = 1280,
                height = 960,
            )
            var normalizedCaptured = -1
            val mediaNormalized = OfflineQrFrameProcessor.extractMediaFromProxy(oddRotProxy) { _, rot ->
                normalizedCaptured = rot
                InputImage.fromByteBuffer(
                    ByteBuffer.allocateDirect(1280 * 960 * 3 / 2),
                    1280,
                    960,
                    rot,
                    InputImage.IMAGE_FORMAT_NV21,
                )
            }
            mediaNormalized!!.toInputImage()
            assertEquals(270, normalizedCaptured)
        } finally {
            runCatching { mediaImage?.close() }
            runCatching { surface.release() }
            runCatching { reader.close() }
        }

        assertEquals(270, normalizeRotationDegrees(-90))
        assertEquals(180, normalizeRotationDegrees(540))
        assertEquals(0, normalizeRotationDegrees(45))
    }

    @Test
    fun resolutionFilterAndBarcodeFallback_preferHdSizesAndRecoverRawBytes() {
        val supported = listOf(
            Size(4000, 3000),
            Size(1920, 1080),
            Size(1280, 960),
            Size(640, 480),
        )
        val ordered = selectPreferredQrAnalysisSizes(supported)
        assertEquals(listOf(Size(1920, 1080), Size(1280, 960), Size(4000, 3000), Size(640, 480)), ordered)

        val vgaOnly = listOf(Size(640, 480), Size(320, 240))
        assertEquals(vgaOnly, selectPreferredQrAnalysisSizes(vgaOnly))

        val bytesOnlyBarcode = Barcode(
            MinimalBarcodeSource(raw = null, rawBytesValue = "POSQR-BYTES-FALLBACK".toByteArray()),
        )
        assertEquals("POSQR-BYTES-FALLBACK", extractBarcodePayload(listOf(bytesOnlyBarcode)))
        val nonQrBarcode = Barcode(
            MinimalBarcodeSource(
                raw = "EAN-1234567890",
                barcodeFormat = Barcode.FORMAT_EAN_13,
            ),
        )
        assertNull(extractBarcodePayload(listOf(nonQrBarcode)))
        assertEquals(
            "POSQR-BYTES-FALLBACK",
            extractBarcodePayload(listOf(nonQrBarcode, bytesOnlyBarcode)),
        )
        assertNull(extractBarcodePayload(emptyList()))
    }

    @Test
    fun yPlaneNormalization_handlesTightPaddedUnpaddedLastRowAndPixelStrideSafely() {
        // Tight unpadded YUV_420_888 keeps zero-copy MediaImage fast path.
        assertFalse(
            shouldPackYPlaneToNv21(
                format = ImageFormat.YUV_420_888,
                width = 4,
                height = 2,
                rowStride = 4,
                pixelStride = 1,
                bufferRemaining = 8,
            ),
        )
        // Non-YUV format never packs.
        assertFalse(
            shouldPackYPlaneToNv21(
                format = ImageFormat.NV21,
                width = 4,
                height = 2,
                rowStride = 6,
                pixelStride = 1,
                bufferRemaining = 12,
            ),
        )
        // Padded rowStride > width or truncated last row MUST normalize to NV21.
        assertTrue(
            shouldPackYPlaneToNv21(
                format = ImageFormat.YUV_420_888,
                width = 4,
                height = 2,
                rowStride = 6,
                pixelStride = 1,
                bufferRemaining = 10, // unpadded last row: 6 * (2 - 1) + 4 = 10 < 12
            ),
        )
        assertTrue(
            shouldPackYPlaneToNv21(
                format = ImageFormat.YUV_420_888,
                width = 4,
                height = 2,
                rowStride = 4,
                pixelStride = 2,
                bufferRemaining = 16,
            ),
        )

        // Verify unpadded last row with rowStride=6, width=4, height=2 copies exact Y bytes and neutral UV (0x80).
        val unpaddedLastRow = ByteBuffer.allocateDirect(10).apply {
            put(byteArrayOf(10, 11, 12, 13, 99, 99, 20, 21, 22, 23))
            rewind()
        }
        val packed = packYPlaneToNv21DirectBuffer(
            yBuffer = unpaddedLastRow,
            width = 4,
            height = 2,
            rowStride = 6,
            pixelStride = 1,
        )
        assertNotNull(packed)
        assertTrue(packed!!.isDirect)
        assertEquals(nv21BufferSize(4, 2), packed.remaining())
        val out = ByteArray(packed.remaining())
        packed.get(out)
        assertEquals(
            listOf<Byte>(10, 11, 12, 13, 20, 21, 22, 23, 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte()),
            out.toList(),
        )

        // Verify pixelStride=2 extraction.
        val interleaved = ByteBuffer.allocateDirect(15).apply {
            put(byteArrayOf(1, 9, 2, 9, 3, 9, 4, 9, 5, 9, 6, 9, 7, 9, 8))
            rewind()
        }
        val packedStride2 = packYPlaneToNv21DirectBuffer(
            yBuffer = interleaved,
            width = 4,
            height = 2,
            rowStride = 8,
            pixelStride = 2,
        )
        assertNotNull(packedStride2)
        val yStride2 = ByteArray(8)
        packedStride2!!.get(yStride2)
        assertEquals(listOf<Byte>(1, 2, 3, 4, 5, 6, 7, 8), yStride2.toList())

        // Insufficient buffer returns null safely instead of throwing BufferUnderflowException.
        val tooShort = ByteBuffer.allocateDirect(9)
        assertNull(
            packYPlaneToNv21DirectBuffer(
                yBuffer = tooShort,
                width = 4,
                height = 2,
                rowStride = 6,
                pixelStride = 1,
            ),
        )
    }

    @Test
    fun frameProcessor_logsNonEmptyUnreadableBarcodeSafely_andThrottlesScanDisabledLogs() {
        val logs = mutableListOf<Pair<String, String>>()
        OfflineQrCameraLog.sink = { _, stage, message, _ ->
            logs += stage to message
        }

        val frameBusy = AtomicBoolean(false)
        val scanEnabled = AtomicBoolean(true)
        val scanned = mutableListOf<String>()
        val nonQrTask = TaskCompletionSource<List<Barcode>>()
        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { false },
            isScanEnabled = { scanEnabled.get() },
            onQrCodeScanned = { scanned += it },
            onDecodeError = {},
            extractMedia = {
                object : CameraFrameMedia<String> {
                    override val debugDescription: String = "path=NV21_PACKED, fmt=35"
                    override fun toInputImage(): String = "frame"
                }
            },
            scanImage = { nonQrTask.task },
        )

        // Non-QR barcode with count=1 logs warning and never invokes onQrCodeScanned.
        val frame = TrackingImageProxy(hasMedia = true)
        processor.analyze(frame)
        nonQrTask.setResult(
            listOf(
                Barcode(
                    MinimalBarcodeSource(
                        raw = "SENSITIVE-NON-QR-DATA",
                        barcodeFormat = Barcode.FORMAT_CODE_128,
                    ),
                ),
            ),
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(scanned.isEmpty())
        assertEquals(1, frame.closeCount)
        assertFalse(frameBusy.get())
        assertTrue(logs.any { it.first == "FRAME_SUBMITTED" && it.second.contains("path=NV21_PACKED") })
        assertTrue(logs.any { it.first == "QR_CALLBACK" && it.second.contains("skipped non-QR or empty payload") })
        assertFalse(logs.any { it.second.contains("SENSITIVE-NON-QR-DATA") })

        // SCAN_DISABLED logs on transition + verbose/periodic frames, not every frame continuously.
        logs.clear()
        scanEnabled.set(false)
        repeat(13) {
            processor.analyze(TrackingImageProxy(hasMedia = true))
        }
        val disabledLogCount = logs.count { it.first == "SCAN_DISABLED" }
        assertTrue("Expected SCAN_DISABLED to be throttled (<13), got $disabledLogCount", disabledLogCount in 1..10)
    }

    @Test
    fun fullYuv420ToNv21Packing_preservesChromaInVuOrder_andHandlesPaddingAndOddSizes() {
        // 4x4 frame with padded Y (rowStride=6, unpadded last row) and semi-planar padded U/V (pixelStride=2, rowStride=5, unpadded last row).
        // Y rows: [1,2,3,4], [5,6,7,8], [9,10,11,12], [13,14,15,16]
        val yBytes = byteArrayOf(
            1, 2, 3, 4, 99, 99,
            5, 6, 7, 8, 99, 99,
            9, 10, 11, 12, 99, 99,
            13, 14, 15, 16,
        )
        // uvWidth=2, uvHeight=2. U samples: (0,0)=21, (1,0)=22, (0,1)=23, (1,1)=24.
        val uBytes = byteArrayOf(
            21, 88, 22, 77, 77,
            23, 88, 24,
        )
        // V samples: (0,0)=31, (1,0)=32, (0,1)=33, (1,1)=34.
        val vBytes = byteArrayOf(
            31, 66, 32, 55, 55,
            33, 66, 34,
        )

        val reusable = ByteBuffer.allocateDirect(nv21BufferSize(4, 4))
        val packed = packYuv420PlanesToNv21DirectBuffer(
            yBuffer = ByteBuffer.wrap(yBytes),
            yRowStride = 6,
            yPixelStride = 1,
            uBuffer = ByteBuffer.wrap(uBytes),
            uRowStride = 5,
            uPixelStride = 2,
            vBuffer = ByteBuffer.wrap(vBytes),
            vRowStride = 5,
            vPixelStride = 2,
            width = 4,
            height = 4,
            reusableBuffer = reusable,
        )
        assertNotNull(packed)
        assertTrue(packed === reusable)
        assertEquals(nv21BufferSize(4, 4), packed!!.remaining())
        val out = ByteArray(packed.remaining())
        packed.get(out)
        assertEquals(
            listOf<Byte>(
                1, 2, 3, 4,
                5, 6, 7, 8,
                9, 10, 11, 12,
                13, 14, 15, 16,
                // NV21 VU pairs: (V0,U0), (V1,U1), (V2,U2), (V3,U3)
                31, 21, 32, 22,
                33, 23, 34, 24,
            ),
            out.toList(),
        )

        // Odd size 3x3: uvWidth=2, uvHeight=2 -> 9 + 2*2*2 = 17 bytes.
        val oddY = ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9))
        val oddU = ByteBuffer.wrap(byteArrayOf(41, 42, 43, 44))
        val oddV = ByteBuffer.wrap(byteArrayOf(51, 52, 53, 54))
        val oddPacked = packYuv420PlanesToNv21DirectBuffer(
            yBuffer = oddY,
            yRowStride = 3,
            yPixelStride = 1,
            uBuffer = oddU,
            uRowStride = 2,
            uPixelStride = 1,
            vBuffer = oddV,
            vRowStride = 2,
            vPixelStride = 1,
            width = 3,
            height = 3,
        )
        assertNotNull(oddPacked)
        assertEquals(nv21BufferSize(3, 3), oddPacked!!.remaining())
        val oddOut = ByteArray(oddPacked.remaining())
        oddPacked.get(oddOut)
        assertEquals(
            listOf<Byte>(
                1, 2, 3, 4, 5, 6, 7, 8, 9,
                51, 41, 52, 42, 53, 43, 54, 44,
            ),
            oddOut.toList(),
        )

        // Insufficient V buffer returns null safely instead of throwing.
        val shortV = ByteBuffer.wrap(byteArrayOf(31, 66, 32, 55, 55, 33, 66))
        assertNull(
            packYuv420PlanesToNv21DirectBuffer(
                yBuffer = ByteBuffer.wrap(yBytes),
                yRowStride = 6,
                yPixelStride = 1,
                uBuffer = ByteBuffer.wrap(uBytes),
                uRowStride = 5,
                uPixelStride = 2,
                vBuffer = shortV,
                vRowStride = 5,
                vPixelStride = 2,
                width = 4,
                height = 4,
            ),
        )
    }

    @Test
    fun frameProcessor_recordsActualMediaPathAndFallback_andClosesImageProxyOnceOnAllPaths() {
        MlKitContext.initializeIfNeeded(ApplicationProvider.getApplicationContext<Application>())
        val reader = ImageReader.newInstance(1280, 960, ImageFormat.YUV_420_888, 2)
        val surface = reader.surface
        var mediaImage: Image? = null
        try {
            val canvas = surface.lockCanvas(null)
            surface.unlockCanvasAndPost(canvas)
            mediaImage = reader.acquireNextImage()
            assertNotNull(mediaImage)

            val proxy = TrackingImageProxy(
                hasMedia = true,
                backingImage = mediaImage,
                rotationDegrees = 90,
                width = 1280,
                height = 960,
            )
            // Primary path metadata includes planes, crop, U/V strides, and defaults to MEDIA_IMAGE.
            val mediaPrimary = OfflineQrFrameProcessor.extractMediaFromProxyWithPath(proxy) { _, rot ->
                BuiltInputImage(
                    inputImage = InputImage.fromByteBuffer(
                        ByteBuffer.allocateDirect(1280 * 960 * 3 / 2),
                        1280,
                        960,
                        rot,
                        InputImage.IMAGE_FORMAT_NV21,
                    ),
                    actualPathLabel = "MEDIA_IMAGE",
                    usedFallback = false,
                )
            }
            assertNotNull(mediaPrimary)
            assertTrue(mediaPrimary!!.debugDescription.contains("path=MEDIA_IMAGE"))
            assertTrue(mediaPrimary.debugDescription.contains("planes="))
            assertTrue(mediaPrimary.debugDescription.contains("crop=0,0-1280,960"))
            assertTrue(mediaPrimary.debugDescription.contains("uRowStride="))
            assertTrue(mediaPrimary.debugDescription.contains("vRowStride="))
            assertTrue(mediaPrimary.debugDescription.contains("uPixelStride="))
            assertTrue(mediaPrimary.debugDescription.contains("vPixelStride="))
            mediaPrimary.toInputImage()
            assertFalse(mediaPrimary.usedFallback)
            assertTrue(mediaPrimary.resolvedDebugDescription.contains("path=MEDIA_IMAGE"))

            // Fallback path updates resolvedDebugDescription, diagnostics, and logs, closing ImageProxy once.
            val logs = mutableListOf<Pair<String, String>>()
            OfflineQrCameraLog.sink = { _, stage, message, _ ->
                logs += stage to message
            }
            val recorder = QrDiagnosticsRecorder()
            recorder.startRecording()
            val frameBusy = AtomicBoolean(false)
            val cts = CancellationTokenSource()
            val fallbackTask = TaskCompletionSource<List<Barcode>>(cts.token)
            val fallbackProcessor = OfflineQrFrameProcessor<String>(
                frameBusy = frameBusy,
                isDisposed = { false },
                isScanEnabled = { true },
                onQrCodeScanned = {},
                onDecodeError = {},
                extractMedia = {
                    object : CameraFrameMedia<String> {
                        private var resolved = "path=MEDIA_IMAGE, fmt=35"
                        private var fallback = false
                        override val debugDescription: String = "path=MEDIA_IMAGE, fmt=35"
                        override val resolvedDebugDescription: String
                            get() = resolved
                        override val usedFallback: Boolean
                            get() = fallback

                        override fun toInputImage(): String {
                            fallback = true
                            resolved = "path=NV21_PACKED_FALLBACK(from=IllegalArgumentException), fmt=35"
                            return "fallback_frame"
                        }
                    }
                },
                scanImage = { fallbackTask.task },
                diagnostics = recorder,
            )

            val fallbackProxy = TrackingImageProxy(hasMedia = true)
            fallbackProcessor.analyze(fallbackProxy)
            assertEquals(0, fallbackProxy.closeCount) // Still open while ML Kit task is active
            cts.cancel()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, fallbackProxy.closeCount)
            assertFalse(frameBusy.get())
            val snapshot = recorder.snapshot.value
            assertTrue(snapshot.frameInfo.conversionPath?.contains("NV21_PACKED_FALLBACK") == true)
            assertTrue(
                snapshot.events.any {
                    it.stage == QrDiagnosticStage.FRAME_CONVERSION_SUCCESS &&
                        it.message.contains("NV21_PACKED_FALLBACK")
                },
            )
            assertTrue(logs.any { it.first == "FRAME_SUBMITTED" && it.second.contains("NV21_PACKED_FALLBACK") })

            // Conversion failure closes ImageProxy exactly once and records failure without touching ML Kit.
            var mlKitCalled = false
            val failProcessor = OfflineQrFrameProcessor<String>(
                frameBusy = frameBusy,
                isDisposed = { false },
                isScanEnabled = { true },
                onQrCodeScanned = {},
                onDecodeError = {},
                extractMedia = {
                    object : CameraFrameMedia<String> {
                        override fun toInputImage(): String = throw IllegalStateException("hal_error")
                    }
                },
                scanImage = {
                    mlKitCalled = true
                    Tasks.forResult(emptyList())
                },
                diagnostics = recorder,
            )
            val failProxy = TrackingImageProxy(hasMedia = true)
            failProcessor.analyze(failProxy)
            assertFalse(mlKitCalled)
            assertEquals(1, failProxy.closeCount)
            assertFalse(frameBusy.get())
            assertTrue(recorder.snapshot.value.events.any { it.stage == QrDiagnosticStage.FRAME_CONVERSION_FAILURE })
        } finally {
            runCatching { mediaImage?.close() }
            runCatching { surface.release() }
            runCatching { reader.close() }
        }
    }

    private class FakeCameraInfo(
        private val lens: Int,
    ) : CameraInfo {
        private val stateLiveData = MutableLiveData(CameraState.create(CameraState.Type.CLOSED))
        private val torchLiveData = MutableLiveData(0)
        private val zoomLiveData = MutableLiveData<ZoomState>()

        override fun getSensorRotationDegrees(): Int = 0
        override fun getSensorRotationDegrees(relativeRotation: Int): Int = 0
        override fun hasFlashUnit(): Boolean = false
        override fun getTorchState(): LiveData<Int> = torchLiveData
        override fun getZoomState(): LiveData<ZoomState> = zoomLiveData
        override fun getExposureState(): ExposureState = throw UnsupportedOperationException()
        override fun getCameraState(): LiveData<CameraState> = stateLiveData
        override fun getImplementationType(): String = "fake"
        override fun getLensFacing(): Int = lens
        override fun getCameraSelector(): CameraSelector =
            CameraSelector.Builder()
                .addCameraFilter { infos -> infos.filter { it === this } }
                .build()
    }

    private class TrackingImageProxy(
        val hasMedia: Boolean = true,
        private val backingImage: Image? = null,
        private val rotationDegrees: Int = 0,
        private val width: Int = 640,
        private val height: Int = 480,
    ) : ImageProxy {
        var closeCount: Int = 0
            private set
        private val info = object : ImageInfo {
            override fun getTagBundle(): TagBundle = TagBundle.emptyBundle()
            override fun getTimestamp(): Long = 1L
            override fun getRotationDegrees(): Int = this@TrackingImageProxy.rotationDegrees
            override fun getSensorToBufferTransformMatrix(): Matrix = Matrix()
            override fun populateExifData(exifBuilder: ExifData.Builder) {}
        }

        override fun close() {
            closeCount++
        }

        override fun getCropRect(): Rect = Rect(0, 0, width, height)
        override fun setCropRect(rect: Rect?) {}
        override fun getFormat(): Int = ImageFormat.YUV_420_888
        override fun getHeight(): Int = height
        override fun getWidth(): Int = width
        override fun getPlanes(): Array<ImageProxy.PlaneProxy> = emptyArray()
        override fun getImageInfo(): ImageInfo = info
        override fun getImage(): Image? = backingImage
    }

    private class MinimalBarcodeSource(
        private val raw: String?,
        private val rawBytesValue: ByteArray? = raw?.toByteArray(),
        private val barcodeFormat: Int = Barcode.FORMAT_QR_CODE,
    ) : BarcodeSource {
        override fun getFormat(): Int = barcodeFormat
        override fun getBoundingBox(): Rect? = null
        override fun getCornerPoints(): Array<Point>? = null
        override fun getRawValue(): String? = raw
        override fun getRawBytes(): ByteArray? = rawBytesValue
        override fun getDisplayValue(): String? = raw
        override fun getValueType(): Int = Barcode.TYPE_TEXT
        override fun getEmail(): Barcode.Email? = null
        override fun getPhone(): Barcode.Phone? = null
        override fun getSms(): Barcode.Sms? = null
        override fun getWifi(): Barcode.WiFi? = null
        override fun getUrl(): Barcode.UrlBookmark? = null
        override fun getGeoPoint(): Barcode.GeoPoint? = null
        override fun getCalendarEvent(): Barcode.CalendarEvent? = null
        override fun getContactInfo(): Barcode.ContactInfo? = null
        override fun getDriverLicense(): Barcode.DriverLicense? = null
    }
}
