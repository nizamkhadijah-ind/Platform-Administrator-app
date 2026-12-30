package com.sumberbarokah.adminapp

import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.Rect
import android.media.Image
import android.os.Looper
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
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.barcode.common.internal.BarcodeSource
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
import com.sumberbarokah.adminapp.core.qr.resolveCameraCandidates
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import com.sumberbarokah.adminapp.feature.qrissuer.CameraHardwareState
import com.sumberbarokah.adminapp.feature.qrissuer.CameraPermissionStatus
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerViewModel
import kotlinx.coroutines.Dispatchers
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

    private class TrackingImageProxy : ImageProxy {
        var closeCount: Int = 0
            private set
        private val info = object : ImageInfo {
            override fun getTagBundle(): TagBundle = TagBundle.emptyBundle()
            override fun getTimestamp(): Long = 1L
            override fun getRotationDegrees(): Int = 0
            override fun getSensorToBufferTransformMatrix(): Matrix = Matrix()
            override fun populateExifData(exifBuilder: ExifData.Builder) {}
        }

        override fun close() {
            closeCount++
        }

        override fun getCropRect(): Rect = Rect(0, 0, 4, 4)
        override fun setCropRect(rect: Rect?) {}
        override fun getFormat(): Int = ImageFormat.YUV_420_888
        override fun getHeight(): Int = 4
        override fun getWidth(): Int = 4
        override fun getPlanes(): Array<ImageProxy.PlaneProxy> = emptyArray()
        override fun getImageInfo(): ImageInfo = info
        override fun getImage(): Image? = null
    }

    private class MinimalBarcodeSource(
        private val raw: String?,
    ) : BarcodeSource {
        override fun getFormat(): Int = Barcode.FORMAT_QR_CODE
        override fun getBoundingBox(): Rect? = null
        override fun getCornerPoints(): Array<Point>? = null
        override fun getRawValue(): String? = raw
        override fun getRawBytes(): ByteArray? = raw?.toByteArray()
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
