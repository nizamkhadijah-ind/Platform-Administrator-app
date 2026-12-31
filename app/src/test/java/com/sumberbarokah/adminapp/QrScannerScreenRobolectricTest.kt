package com.sumberbarokah.adminapp

import android.app.Application
import android.content.pm.PackageManager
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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.barcode.common.internal.BarcodeSource
import com.sumberbarokah.adminapp.core.qr.CameraFrameMedia
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.OfflineQrFrameProcessor
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrValidationStatus
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import com.sumberbarokah.adminapp.feature.qrissuer.CameraHardwareState
import com.sumberbarokah.adminapp.feature.qrissuer.CameraPermissionStatus
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerScreen
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QrScannerScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_735_000_100_000L
    private val issuedAtMs = 1_735_000_000_000L
    private val expiresAtMs = 1_735_000_600_000L
    private val requestId = "11111111-2222-4333-8444-555555555555"
    private val tenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val fingerprint = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val deviceId = "dev-0123456789abcdef"
    private val challengeB64 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { idx -> (idx + 5).toByte() })

    private fun validLaundryWire(): String = LaundryQrParser.encodeToWire(
        requestId = requestId,
        challengeId = challengeB64,
        issuedAtEpochMs = issuedAtMs.toString(),
        expiresAtEpochMs = expiresAtMs.toString(),
        tenantId = tenantId,
        deviceId = deviceId,
        deviceFingerprint = fingerprint,
    )

    private fun createViewModel(
        clockNowMs: Long = nowMs,
        dispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    ): QrScannerViewModel {
        val clock = QrClock { clockNowMs }
        val parser = MultiProductQrParser(
            laundryParser = LaundryQrParser(clock),
            posLegacyParser = PosLegacyQrParser(clock),
        )
        return QrScannerViewModel(
            parseQrRequestUseCase = ParseQrRequestUseCase(parser),
            workDispatcher = dispatcher,
        )
    }

    @Test
    fun permissionDeniedAndPermanentlyDenied_renderRecoveryStatesWithoutCrashing() {
        val viewModel = createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }
        }

        // Default izin ditolak di Robolectric.
        viewModel.onPermissionResult(granted = false, shouldShowRationale = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_permission_denied_card").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_grant_camera_button").assertIsDisplayed()

        // Ditolak permanen menampilkan tombol Pengaturan Aplikasi.
        viewModel.onPermissionResult(granted = false, shouldShowRationale = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_open_settings_button").assertIsDisplayed()

        // Kamera tidak tersedia menampilkan fallback card & tombol coba lagi.
        viewModel.onPermissionResult(granted = true, shouldShowRationale = false)
        viewModel.onCameraUnavailable("Kamera belakang tidak ditemukan")
        composeRule.waitForIdle()
        assertEquals(CameraHardwareState.UNAVAILABLE, viewModel.uiState.value.cameraState)
        composeRule.onNodeWithTag("qr_camera_unavailable_card").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_retry_camera_button").assertIsDisplayed()
    }

    @Test
    fun repeatScanWhileProcessingOrDisplayingPreview_isSuppressedUntilRescan() {
        val deferredQueue = ArrayDeque<Runnable>()
        val controllableDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                deferredQueue.addLast(block)
            }
        }
        val viewModel = createViewModel(dispatcher = controllableDispatcher)
        viewModel.syncPermissionGranted(true)
        assertTrue(viewModel.uiState.value.canAcceptCameraFrame)

        // Frame pertama diterima dan masuk fase processing.
        val wire = validLaundryWire()
        assertTrue(viewModel.onQrScanned(wire))
        assertTrue(viewModel.uiState.value.isProcessingScan)
        assertFalse(viewModel.uiState.value.canAcceptCameraFrame)

        // Frame kedua saat masih processing harus ditolak.
        assertFalse(viewModel.onQrScanned(wire))
        assertEquals(1, deferredQueue.size)

        // Selesaikan tugas parse frame pertama.
        deferredQueue.removeFirst().run()
        composeRule.waitForIdle()

        assertFalse(viewModel.uiState.value.isProcessingScan)
        assertNotNull(viewModel.uiState.value.preview)
        assertFalse(viewModel.uiState.value.canAcceptCameraFrame)

        // Frame ketiga saat preview sedang ditampilkan tetap ditolak hingga `rescan()`.
        assertFalse(viewModel.onQrScanned(wire))

        // Administrator menekan Pindai Ulang -> scanner aktif kembali.
        viewModel.rescan()
        assertNull(viewModel.uiState.value.preview)
        assertTrue(viewModel.uiState.value.canAcceptCameraFrame)
        assertTrue(viewModel.onQrScanned(wire))
    }

    @Test
    fun previewUi_displaysRequiredSafeFields_hidesChallengeAndFingerprint_andHasNoIssuanceOrMutationControls() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.CAMERA)
        assertEquals(
            PackageManager.PERMISSION_GRANTED,
            app.checkSelfPermission(android.Manifest.permission.CAMERA),
        )

        val viewModel = createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals(CameraPermissionStatus.GRANTED, viewModel.uiState.value.permissionStatus)
        // Di JVM Robolectric tanpa MlKitContext, OfflineQrCameraPreview gagal dengan aman ke fallback card.
        assertEquals(CameraHardwareState.UNAVAILABLE, viewModel.uiState.value.cameraState)
        composeRule.onNodeWithTag("qr_camera_unavailable_card").assertIsDisplayed()

        // Simulasikan kamera kembali siap lalu terima frame QR valid.
        viewModel.retryCamera()
        assertTrue(viewModel.onQrScanned(validLaundryWire()))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("qr_preview_result_card").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_validation_status_label").assertTextContains("QR valid")
        composeRule.onNodeWithTag("qr_summary_product").assertTextContains(PlatformProductIds.LAUNDRY_MANAGEMENT)
        composeRule.onNodeWithTag("qr_summary_tenant_id").assertTextContains(tenantId)
        composeRule.onNodeWithTag("qr_summary_device_id").assertTextContains(deviceId)
        composeRule.onNodeWithTag("qr_summary_request_id").assertTextContains(requestId)
        composeRule.onNodeWithTag("qr_summary_challenge").performScrollTo().assertTextContains("disembunyikan", substring = true)
        composeRule.onNodeWithTag("qr_summary_contract_version").performScrollTo().assertTextContains("v1")
        composeRule.onNodeWithTag("qr_summary_issued_at").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_summary_expires_at").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_summary_status").performScrollTo().assertTextContains("QR valid")
        composeRule.onNodeWithTag("qr_summary_adapter_status").performScrollTo().assertTextContains("DISABLED_PENDING_CONTRACT")
        composeRule.onNodeWithTag("qr_adapter_boundary_notice").performScrollTo().assertIsDisplayed()
        assertFalse(
            composeRule.onAllNodesWithText("DISABLED_PENDING_CONTRACT", substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        // Pastikan challenge_id dan device_fingerprint TIDAK pernah muncul di UI.
        assertTrue(composeRule.onAllNodesWithText(challengeB64, substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText(fingerprint, substring = true).fetchSemanticsNodes().isEmpty())

        // Pastikan tidak ada aksi penerbitan/signing/pembuatan tenant.
        assertTrue(composeRule.onAllNodesWithText("Terbitkan", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Sign", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Daftarkan Tenant", substring = true).fetchSemanticsNodes().isEmpty())

        // Pindai ulang membersihkan preview.
        composeRule.onNodeWithTag("qr_rescan_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertNull(viewModel.uiState.value.preview)

        // Cek status kedaluwarsa di UI.
        val expiredVm = createViewModel(clockNowMs = expiresAtMs + 1000L)
        expiredVm.syncPermissionGranted(true)
        assertTrue(expiredVm.onQrScanned(validLaundryWire()))
        assertEquals(QrValidationStatus.EXPIRED, expiredVm.uiState.value.preview?.status)
    }

    @Test
    fun qrScannerCopyAndBadge_doNotDisplayPreviewModeOnlyLabels() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val entryButtonLabel = app.getString(R.string.qr_scanner_entry_button)
        val boundaryBadge = app.getString(R.string.qr_scanner_offline_boundary_badge)
        val viewfinderSubtitle = app.getString(R.string.qr_viewfinder_subtitle)

        assertFalse(entryButtonLabel.contains("pratinjau", ignoreCase = true))
        assertFalse(boundaryBadge.contains("mode pratinjau", ignoreCase = true))
        assertFalse(boundaryBadge.contains("nonaktif", ignoreCase = true))
        assertTrue(viewfinderSubtitle.contains("POSQR-REQ|v2|"))

        val viewModel = createViewModel()
        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(viewModel = viewModel, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        assertTrue(
            composeRule.onAllNodesWithText("mode pratinjau saja", substring = true, ignoreCase = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
        assertTrue(
            composeRule.onAllNodesWithText("Mode pratinjau", substring = true, ignoreCase = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
        assertFalse(
            composeRule.onAllNodesWithText("Validasi bertahap", substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun uiStatusMapping_showsDistinctLabelsForUnknownAndMismatchStates() {
        val viewModel = createViewModel()
        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(viewModel = viewModel, onNavigateBack = {})
            }
        }

        // Format tidak dikenal
        viewModel.syncPermissionGranted(true)
        assertTrue(viewModel.onQrScanned("UNKNOWN-QR|v9|abc"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_validation_status_label").assertTextContains("Format tidak dikenal")
        viewModel.rescan()

        // Identitas tidak cocok
        val mismatchWire = LaundryQrParser.encodeToWire(
            requestId = requestId,
            challengeId = challengeB64,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            tenantId = tenantId,
            deviceId = "dev-9999999999999999",
            deviceFingerprint = fingerprint,
        )
        assertTrue(viewModel.onQrScanned(mismatchWire))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_validation_status_label").assertTextContains("Identitas tidak cocok")
        composeRule.onNodeWithTag("qr_summary_status").performScrollTo().assertTextContains("Identitas tidak cocok")
        viewModel.rescan()

        // Versi kontrak tidak didukung
        assertTrue(viewModel.onQrScanned("POSQR-REQ|v2|payload"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_validation_status_label").assertTextContains("Format tidak dikenal")
        viewModel.rescan()

        // Payload terlalu besar
        val oversizedWire = "POSQR-REQ|v1|" + "a".repeat(LengthPrefixedUtf8Codec.MAX_WIRE_LENGTH_CHARS + 100)
        assertTrue(viewModel.onQrScanned(oversizedWire))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_validation_status_label").assertTextContains("Request tidak valid")
        viewModel.rescan()

        // Malformed QR (empty string)
        assertTrue(viewModel.onQrScanned(""))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_validation_status_label").assertTextContains("Format tidak dikenal")
    }

    @Test
    fun frameLifecycle_normalFrameStaysOpenUntilAsyncTaskCompletesAndClosesExactlyOnce() {
        val frameBusy = AtomicBoolean(false)
        val disposed = AtomicBoolean(false)
        val scanEnabled = AtomicBoolean(true)
        val scannedResults = mutableListOf<String>()
        val decodeErrors = mutableListOf<String>()
        val pendingTask = TaskCompletionSource<List<Barcode>>()
        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { disposed.get() },
            isScanEnabled = { scanEnabled.get() },
            onQrCodeScanned = { scannedResults += it },
            onDecodeError = { decodeErrors += it },
            extractMedia = ::mediaOrNull,
            scanImage = { pendingTask.task },
        )

        val frame = FakeImageProxy(hasMedia = true)
        processor.analyze(frame)

        // Task masih berjalan asinkron: frameBusy tetap true dan ImageProxy belum ditutup.
        assertTrue(frameBusy.get())
        assertEquals(0, frame.closeCount)

        // Frame kedua saat frameBusy aktif harus langsung ditutup tanpa mereset frameBusy.
        val skippedBusyFrame = FakeImageProxy(hasMedia = true)
        processor.analyze(skippedBusyFrame)
        assertEquals(1, skippedBusyFrame.closeCount)
        assertTrue(frameBusy.get())
        assertEquals(0, frame.closeCount)

        // Selesaikan Task ML Kit secara asinkron.
        val wire = validLaundryWire()
        pendingTask.setResult(listOf(Barcode(FakeBarcodeSource(wire))))
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf(wire), scannedResults)
        assertTrue(decodeErrors.isEmpty())
        assertEquals(1, frame.closeCount)
        assertFalse(frameBusy.get())
    }

    @Test
    fun frameLifecycle_skippedFramesWhenDisposedDisabledOrNullMediaImageAreClosedOnce() {
        val frameBusy = AtomicBoolean(false)
        val disposed = AtomicBoolean(false)
        val scanEnabled = AtomicBoolean(true)
        val scanCalls = AtomicInteger(0)
        val scannedResults = mutableListOf<String>()
        val decodeErrors = mutableListOf<String>()
        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { disposed.get() },
            isScanEnabled = { scanEnabled.get() },
            onQrCodeScanned = { scannedResults += it },
            onDecodeError = { decodeErrors += it },
            extractMedia = ::mediaOrNull,
            scanImage = {
                scanCalls.incrementAndGet()
                TaskCompletionSource<List<Barcode>>().task
            },
        )

        // 1. Scan disabled
        scanEnabled.set(false)
        val disabledFrame = FakeImageProxy(hasMedia = true)
        processor.analyze(disabledFrame)
        assertEquals(1, disabledFrame.closeCount)
        assertFalse(frameBusy.get())

        // 2. Disposed
        scanEnabled.set(true)
        disposed.set(true)
        val disposedFrame = FakeImageProxy(hasMedia = true)
        processor.analyze(disposedFrame)
        assertEquals(1, disposedFrame.closeCount)
        assertFalse(frameBusy.get())

        // 3. mediaImage null via defaultExtractMedia (imageProxy.image == null)
        disposed.set(false)
        val defaultExtractorProcessor = OfflineQrFrameProcessor(
            frameBusy = frameBusy,
            isDisposed = { disposed.get() },
            isScanEnabled = { scanEnabled.get() },
            onQrCodeScanned = { scannedResults += it },
            onDecodeError = { decodeErrors += it },
            extractMedia = OfflineQrFrameProcessor.Companion::defaultExtractMedia,
            scanImage = {
                scanCalls.incrementAndGet()
                TaskCompletionSource<List<Barcode>>().task
            },
        )
        val nullMediaFrame = FakeImageProxy(hasMedia = false)
        defaultExtractorProcessor.analyze(nullMediaFrame)
        assertEquals(1, nullMediaFrame.closeCount)
        assertFalse(frameBusy.get())

        assertEquals(0, scanCalls.get())
        assertTrue(scannedResults.isEmpty())
        assertTrue(decodeErrors.isEmpty())
    }

    @Test
    fun frameLifecycle_syncInputImageFailure_resetsBusyClosesOnceAndAllowsNextFrame() {
        val frameBusy = AtomicBoolean(false)
        val scannedResults = mutableListOf<String>()
        val decodeErrors = mutableListOf<String>()
        var failInputImageConversion = true
        val wire = validLaundryWire()

        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { false },
            isScanEnabled = { true },
            onQrCodeScanned = { scannedResults += it },
            onDecodeError = { decodeErrors += it },
            extractMedia = { _ ->
                object : CameraFrameMedia<String> {
                    override fun toInputImage(): String {
                        if (failInputImageConversion) {
                            throw IllegalArgumentException("InputImage.fromMediaImage failed synchronously")
                        }
                        return "frame-ready"
                    }
                }
            },
            scanImage = {
                TaskCompletionSource<List<Barcode>>().apply {
                    setResult(listOf(Barcode(FakeBarcodeSource(wire))))
                }.task
            },
        )

        val brokenFrame = FakeImageProxy(hasMedia = true)
        processor.analyze(brokenFrame)

        assertEquals(1, brokenFrame.closeCount)
        assertFalse(frameBusy.get())
        assertEquals(1, decodeErrors.size)
        assertTrue(scannedResults.isEmpty())

        // Frame berikutnya tetap dapat diproses setelah kegagalan sinkron InputImage.
        failInputImageConversion = false
        val nextFrame = FakeImageProxy(hasMedia = true)
        processor.analyze(nextFrame)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, nextFrame.closeCount)
        assertFalse(frameBusy.get())
        assertEquals(listOf(wire), scannedResults)
    }

    @Test
    fun frameLifecycle_syncProcessFailureAndAsyncTaskFailure_recoverWithoutLockingScanner() {
        val frameBusy = AtomicBoolean(false)
        val scannedResults = mutableListOf<String>()
        val decodeErrors = mutableListOf<String>()
        var mode = 0
        val asyncFailureTask = TaskCompletionSource<List<Barcode>>()
        val wire = validLaundryWire()

        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { false },
            isScanEnabled = { true },
            onQrCodeScanned = { scannedResults += it },
            onDecodeError = { decodeErrors += it },
            extractMedia = ::mediaOrNull,
            scanImage = {
                when (mode) {
                    0 -> throw IllegalStateException("ML Kit process() sync failure")
                    1 -> asyncFailureTask.task
                    else -> TaskCompletionSource<List<Barcode>>().apply {
                        setResult(listOf(Barcode(FakeBarcodeSource(wire))))
                    }.task
                }
            },
        )

        // 1. barcodeScanner.process() melempar exception sinkron.
        val syncFailFrame = FakeImageProxy(hasMedia = true)
        processor.analyze(syncFailFrame)
        assertEquals(1, syncFailFrame.closeCount)
        assertFalse(frameBusy.get())
        assertEquals(1, decodeErrors.size)

        // 2. Task ML Kit gagal asinkron tetap membersihkan frame.
        mode = 1
        val asyncFailFrame = FakeImageProxy(hasMedia = true)
        processor.analyze(asyncFailFrame)
        assertTrue(frameBusy.get())
        assertEquals(0, asyncFailFrame.closeCount)

        asyncFailureTask.setException(RuntimeException("ML Kit async decode failed"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, asyncFailFrame.closeCount)
        assertFalse(frameBusy.get())
        assertEquals(2, decodeErrors.size)

        // 3. Frame berikutnya berhasil diproses setelah kegagalan sinkron & asinkron.
        mode = 2
        val recoveryFrame = FakeImageProxy(hasMedia = true)
        processor.analyze(recoveryFrame)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, recoveryFrame.closeCount)
        assertFalse(frameBusy.get())
        assertEquals(listOf(wire), scannedResults)
    }

    @Test
    fun frameLifecycle_disposedMidFlightAndCancellationException_cleanUpSafely() {
        val frameBusy = AtomicBoolean(false)
        val disposed = AtomicBoolean(false)
        val scannedResults = mutableListOf<String>()
        val decodeErrors = mutableListOf<String>()
        val midFlightTask = TaskCompletionSource<List<Barcode>>()
        var throwCancellation = false

        val processor = OfflineQrFrameProcessor<String>(
            frameBusy = frameBusy,
            isDisposed = { disposed.get() },
            isScanEnabled = { true },
            onQrCodeScanned = { scannedResults += it },
            onDecodeError = { decodeErrors += it },
            extractMedia = ::mediaOrNull,
            scanImage = {
                if (throwCancellation) {
                    throw CancellationException("Coroutines cancelled")
                }
                midFlightTask.task
            },
        )

        val midFlightFrame = FakeImageProxy(hasMedia = true)
        processor.analyze(midFlightFrame)
        assertTrue(frameBusy.get())
        assertEquals(0, midFlightFrame.closeCount)

        // Scanner di-dispose sebelum Task selesai -> callback UI tidak dipanggil, frame tetap bersih.
        disposed.set(true)
        midFlightTask.setResult(listOf(Barcode(FakeBarcodeSource(validLaundryWire()))))
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, midFlightFrame.closeCount)
        assertFalse(frameBusy.get())
        assertTrue(scannedResults.isEmpty())
        assertTrue(decodeErrors.isEmpty())

        // CancellationException tidak boleh ditelan, namun tetap menutup frame dan mereset frameBusy.
        disposed.set(false)
        throwCancellation = true
        val cancelledFrame = FakeImageProxy(hasMedia = true)
        var caughtCancellation = false
        try {
            processor.analyze(cancelledFrame)
        } catch (_: CancellationException) {
            caughtCancellation = true
        }
        assertTrue(caughtCancellation)
        assertEquals(1, cancelledFrame.closeCount)
        assertFalse(frameBusy.get())
    }

    private fun mediaOrNull(proxy: ImageProxy): CameraFrameMedia<String>? {
        val fake = proxy as? FakeImageProxy
        if (fake != null && !fake.hasMedia) return null
        return object : CameraFrameMedia<String> {
            override fun toInputImage(): String = "frame-ready"
        }
    }

    private class FakeImageProxy(
        val hasMedia: Boolean,
        private val rotationDegrees: Int = 0,
    ) : ImageProxy {
        var closeCount: Int = 0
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

        override fun getCropRect(): Rect = Rect(0, 0, 4, 4)
        override fun setCropRect(rect: Rect?) {}
        override fun getFormat(): Int = ImageFormat.YUV_420_888
        override fun getHeight(): Int = 4
        override fun getWidth(): Int = 4
        override fun getPlanes(): Array<ImageProxy.PlaneProxy> = emptyArray()
        override fun getImageInfo(): ImageInfo = info
        override fun getImage(): Image? = null
    }

    private class FakeBarcodeSource(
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
