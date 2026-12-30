package com.sumberbarokah.adminapp

import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.Rect
import android.media.Image
import android.os.Looper
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.camera.core.impl.TagBundle
import androidx.camera.core.impl.utils.ExifData
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.barcode.common.internal.BarcodeSource
import com.sumberbarokah.adminapp.core.qr.CameraFrameMedia
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.OfflineQrFrameProcessor
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticAnalyzer
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticStage
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticsRecorder
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticsStore
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import com.sumberbarokah.adminapp.feature.qrissuer.QrDiagnosticsScreen
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerScreen
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerViewModel
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QrDiagnosticsUnitTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        QrDiagnosticsStore.recorder.resetAllForTest()
    }

    private fun createViewModel(recorder: QrDiagnosticsRecorder): QrScannerViewModel {
        val clock = QrClock { 1_735_000_100_000L }
        val parser = MultiProductQrParser(
            laundryParser = LaundryQrParser(clock),
            posLegacyParser = PosLegacyQrParser(clock),
        )
        return QrScannerViewModel(
            parseQrRequestUseCase = ParseQrRequestUseCase(parser),
            workDispatcher = Dispatchers.Unconfined,
        ).also { it.diagnosticsRecorder = recorder }
    }

    @Test
    fun recorder_capturesAllRequiredStages_sanitizesSensitiveData_andClosesImageProxy() {
        var now = 1_735_000_000_000L
        val recorder = QrDiagnosticsRecorder(clockMs = { now++ })
        val vm = createViewModel(recorder)
        vm.syncPermissionGranted(true)
        vm.onCameraReady()

        recorder.startRecording()
        recorder.onCameraPreviewActive("Preview kamera aktif")

        val frameBusy = AtomicBoolean(false)
        val secretPayload = "POSQR-REQ|v1|TENANT-12345678-1234-4123-8123-123456789abc|SECRET_TOKEN_ABCDEFGHIJKLMNOP"
        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { false },
            isScanEnabled = { vm.uiState.value.canAcceptCameraFrame },
            onQrCodeScanned = { raw -> vm.onQrScanned(raw) },
            onDecodeError = {},
            extractMedia = {
                object : CameraFrameMedia<String> {
                    override val debugDescription: String = "path=MEDIA_IMAGE, fmt=35"
                    override fun toInputImage(): String = "ok"
                }
            },
            scanImage = { Tasks.forResult(listOf(Barcode(MinimalBarcodeSource(secretPayload)))) },
            getScanDisabledReason = { vm.uiState.value.scanDisabledReason },
            diagnostics = recorder,
        )

        val proxy = FakeImageProxy()
        processor.analyze(proxy)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        recorder.stopRecording()

        val snap = recorder.currentSnapshot()
        assertEquals(1, proxy.closeCount)
        assertFalse(frameBusy.get())
        assertEquals(1L, snap.stats.totalFramesReceived)
        assertEquals(0L, snap.stats.totalFramesSkipped)
        assertEquals(1L, snap.stats.totalFramesSubmittedToMlKit)
        assertEquals(1L, snap.stats.totalMlKitSuccess)
        assertEquals(0L, snap.stats.totalMlKitFailure)
        assertEquals(0L, snap.stats.totalFramesWithoutQr)
        assertEquals(1L, snap.stats.totalQrFound)
        assertEquals(1L, snap.stats.totalCallbacksReceivedByViewModel)

        val recordedStages = snap.events.map { it.stage }.toSet()
        assertTrue(QrDiagnosticStage.CAMERA_PREVIEW_ACTIVE in recordedStages)
        assertTrue(QrDiagnosticStage.ANALYZER_FRAME_RECEIVED in recordedStages)
        assertTrue(QrDiagnosticStage.SCAN_GATE_STATE in recordedStages)
        assertTrue(QrDiagnosticStage.FRAME_MEDIA_CHECK in recordedStages)
        assertTrue(QrDiagnosticStage.FRAME_CONVERSION_START in recordedStages)
        assertTrue(QrDiagnosticStage.FRAME_CONVERSION_SUCCESS in recordedStages)
        assertTrue(QrDiagnosticStage.MLKIT_PROCESS_START in recordedStages)
        assertTrue(QrDiagnosticStage.MLKIT_PROCESS_SUCCESS in recordedStages)
        assertTrue(QrDiagnosticStage.QR_DETECTION_FOUND in recordedStages)
        assertTrue(QrDiagnosticStage.QR_CALLBACK_INVOKED in recordedStages)
        assertTrue(QrDiagnosticStage.VIEWMODEL_RECEIVED_QR in recordedStages)
        assertTrue(QrDiagnosticStage.FRAME_RELEASED in recordedStages)

        val report = QrDiagnosticAnalyzer.buildTextReport(snap)
        assertFalse(report.contains("POSQR-REQ"))
        assertFalse(report.contains("SECRET_TOKEN_ABCDEFGHIJKLMNOP"))
        assertFalse(report.contains("12345678-1234-4123-8123-123456789abc"))
        assertTrue(report.contains("[DIAGNOSIS OTOMATIS]"))
        assertTrue(report.contains("Total frame diterima: 1"))
    }

    @Test
    fun recorder_throttlesEventsToMax300_whileKeepingExactStats() {
        val recorder = QrDiagnosticsRecorder(
            clockMs = { 1_735_000_000_000L },
            maxEvents = 300,
            initialVerboseFrames = 5L,
            periodicLogInterval = 30L,
        )
        recorder.startRecording()

        val frameBusy = AtomicBoolean(false)
        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { false },
            isScanEnabled = { true },
            onQrCodeScanned = {},
            onDecodeError = {},
            extractMedia = {
                object : CameraFrameMedia<String> {
                    override val debugDescription: String = "path=MEDIA_IMAGE"
                    override fun toInputImage(): String = "ok"
                }
            },
            scanImage = { Tasks.forResult(emptyList()) },
            diagnostics = recorder,
        )

        repeat(150) {
            processor.analyze(FakeImageProxy())
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        recorder.stopRecording()

        val snap = recorder.currentSnapshot()
        assertEquals(150L, snap.stats.totalFramesReceived)
        assertEquals(150L, snap.stats.totalFramesSubmittedToMlKit)
        assertEquals(150L, snap.stats.totalMlKitSuccess)
        assertEquals(150L, snap.stats.totalFramesWithoutQr)
        assertTrue("Expected throttled event count <= 300, got ${snap.events.size}", snap.events.size <= 300)
        assertTrue(snap.diagnosticConclusion.contains("ML Kit memproses frame tetapi tidak menemukan QR"))
    }

    @Test
    fun recorder_capturesConversionAndMlKitFailures_andProducesAccurateDiagnoses() {
        // 1. Belum pernah merekam
        val idle = QrDiagnosticsRecorder()
        assertTrue(idle.currentSnapshot().diagnosticConclusion.startsWith("DIAGNOSIS BELUM DAPAT DIPASTIKAN"))

        // 2. Preview aktif tetapi frame tidak pernah masuk
        val noFrame = QrDiagnosticsRecorder()
        noFrame.startRecording()
        noFrame.onCameraPreviewActive("STREAMING")
        noFrame.stopRecording()
        assertTrue(noFrame.currentSnapshot().diagnosticConclusion.contains("Frame tidak pernah diterima analyzer"))

        // 3. Scan gate menonaktifkan pemindaian
        val gateBlocked = QrDiagnosticsRecorder()
        gateBlocked.startRecording()
        val busy1 = AtomicBoolean(false)
        val gateProcessor = OfflineQrFrameProcessor<String>(
            frameBusy = busy1,
            isDisposed = { false },
            isScanEnabled = { false },
            onQrCodeScanned = {},
            onDecodeError = {},
            extractMedia = { null },
            scanImage = { Tasks.forResult(emptyList()) },
            getScanDisabledReason = { "hasil QR sedang ditampilkan" },
            diagnostics = gateBlocked,
        )
        val gateProxy = FakeImageProxy()
        gateProcessor.analyze(gateProxy)
        gateBlocked.stopRecording()
        assertEquals(1, gateProxy.closeCount)
        assertTrue(gateBlocked.currentSnapshot().diagnosticConclusion.contains("Pemindaian dinonaktifkan oleh scan gate"))

        // 4. Konversi frame gagal (FRAME_CONVERSION_FAILURE)
        val convFail = QrDiagnosticsRecorder()
        convFail.startRecording()
        val busy2 = AtomicBoolean(false)
        val convProcessor = OfflineQrFrameProcessor<String>(
            frameBusy = busy2,
            isDisposed = { false },
            isScanEnabled = { true },
            onQrCodeScanned = {},
            onDecodeError = {},
            extractMedia = {
                object : CameraFrameMedia<String> {
                    override val debugDescription: String = "path=NV21_PACKED"
                    override fun toInputImage(): String = throw IllegalArgumentException("stride mismatch")
                }
            },
            scanImage = { Tasks.forResult(emptyList()) },
            diagnostics = convFail,
        )
        val convProxy = FakeImageProxy()
        convProcessor.analyze(convProxy)
        convFail.stopRecording()
        assertEquals(1, convProxy.closeCount)
        assertFalse(busy2.get())
        assertTrue(convFail.currentSnapshot().events.any { it.stage == QrDiagnosticStage.FRAME_CONVERSION_FAILURE && !it.success })
        assertTrue(convFail.currentSnapshot().diagnosticConclusion.contains("Konversi frame gagal"))

        // 5. ML Kit gagal memproses frame
        val mlkitFail = QrDiagnosticsRecorder()
        mlkitFail.startRecording()
        val busy3 = AtomicBoolean(false)
        val failedTask = TaskCompletionSource<List<Barcode>>()
        val mlkitProcessor = OfflineQrFrameProcessor<String>(
            frameBusy = busy3,
            isDisposed = { false },
            isScanEnabled = { true },
            onQrCodeScanned = {},
            onDecodeError = {},
            extractMedia = {
                object : CameraFrameMedia<String> {
                    override fun toInputImage(): String = "ok"
                }
            },
            scanImage = { failedTask.task },
            diagnostics = mlkitFail,
        )
        val mlkitProxy = FakeImageProxy()
        mlkitProcessor.analyze(mlkitProxy)
        failedTask.setException(MlKitException("decoder internal error", MlKitException.INTERNAL))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        mlkitFail.stopRecording()
        assertEquals(1, mlkitProxy.closeCount)
        assertFalse(busy3.get())
        assertTrue(mlkitFail.currentSnapshot().events.any { it.stage == QrDiagnosticStage.MLKIT_PROCESS_FAILURE && !it.success })
        assertTrue(mlkitFail.currentSnapshot().diagnosticConclusion.contains("ML Kit tidak berhasil memproses frame"))

        // 6. QR terdeteksi tetapi callback tidak sampai ke ViewModel
        val missingVmCallback = QrDiagnosticsRecorder()
        missingVmCallback.startRecording()
        val busy4 = AtomicBoolean(false)
        val foundProcessor = OfflineQrFrameProcessor<String>(
            frameBusy = busy4,
            isDisposed = { false },
            isScanEnabled = { true },
            onQrCodeScanned = { /* sengaja tidak meneruskan ke ViewModel */ },
            onDecodeError = {},
            extractMedia = {
                object : CameraFrameMedia<String> {
                    override fun toInputImage(): String = "ok"
                }
            },
            scanImage = { Tasks.forResult(listOf(Barcode(MinimalBarcodeSource("POSQR-REQ|v1|dummy")))) },
            diagnostics = missingVmCallback,
        )
        foundProcessor.analyze(FakeImageProxy())
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        missingVmCallback.stopRecording()
        assertTrue(
            missingVmCallback.currentSnapshot().diagnosticConclusion.contains(
                "QR terdeteksi tetapi callback tidak sampai ke ViewModel",
            ),
        )
    }

    @Test
    fun sanitizeText_scrubsWirePayloadsUuidsAndTokens() {
        val scrubbed = QrDiagnosticAnalyzer.buildTextReport(
            QrDiagnosticsRecorder().apply {
                startRecording()
                onCameraPreviewUnavailable(
                    stageLabel = "BINDING",
                    causeType = "IllegalStateException",
                    userMessage = "payload POSQR-REQ|v1|abc123 tenant aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee token ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789",
                )
                stopRecording()
            }.currentSnapshot(),
        )
        assertFalse(scrubbed.contains("POSQR-REQ|v1|abc123"))
        assertFalse(scrubbed.contains("aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"))
        assertFalse(scrubbed.contains("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"))
        assertTrue(scrubbed.contains("[REDACTED_QR]"))
        assertTrue(scrubbed.contains("[REDACTED_ID]"))
        assertTrue(scrubbed.contains("[REDACTED_TOKEN]"))
    }

    @Test
    fun diagnosticsScreen_supportsStartStopCopyAndNavigationFromQrScanner() {
        val recorder = QrDiagnosticsStore.recorder
        recorder.resetAllForTest()
        val vm = createViewModel(recorder)

        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("qr_scanner_diagnostics_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_diagnostics_scaffold").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_diag_conclusion_text")
            .assertTextContains("DIAGNOSIS BELUM DAPAT DIPASTIKAN", substring = true)

        composeRule.onNodeWithTag("qr_diag_start_button").performClick()
        composeRule.waitForIdle()
        assertTrue(recorder.isRecording)
        composeRule.onNodeWithTag("qr_diag_recording_status_text")
            .assertTextContains("Merekam diagnostik aktif", substring = true)

        composeRule.onNodeWithTag("qr_diag_stop_button").performClick()
        composeRule.waitForIdle()
        assertFalse(recorder.isRecording)

        composeRule.onNodeWithTag("qr_diag_copy_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_diag_feedback_banner_text")
            .assertTextContains("disalin", substring = true)

        composeRule.onNodeWithTag("qr_diagnostics_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_scanner_scaffold").assertIsDisplayed()
    }

    @Test
    fun diagnosticsScreen_rendersDuplicateTimestampEventsWithoutCrashing() {
        val recorder = QrDiagnosticsRecorder(clockMs = { 1_735_000_000_000L })
        recorder.startRecording()
        recorder.onCameraPreviewActive("sama")
        recorder.onCameraPreviewActive("sama")
        recorder.stopRecording()

        composeRule.setContent {
            AdminAppTheme {
                QrDiagnosticsScreen(
                    onNavigateBack = {},
                    recorder = recorder,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_diagnostics_scaffold").assertIsDisplayed()
    }

    private class FakeImageProxy(
        private val width: Int = 1280,
        private val height: Int = 960,
        private val rotationDegrees: Int = 90,
    ) : ImageProxy {
        var closeCount = 0
            private set

        private val info = object : ImageInfo {
            override fun getTagBundle(): TagBundle = TagBundle.emptyBundle()
            override fun getTimestamp(): Long = 1L
            override fun getRotationDegrees(): Int = this@FakeImageProxy.rotationDegrees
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
        override fun getImage(): Image? = null
    }

    private class MinimalBarcodeSource(
        private val raw: String?,
        private val barcodeFormat: Int = Barcode.FORMAT_QR_CODE,
    ) : BarcodeSource {
        override fun getFormat(): Int = barcodeFormat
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
