package com.sumberbarokah.adminapp

import android.app.Application
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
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
import kotlin.coroutines.CoroutineContext

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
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
        composeRule.onNodeWithTag("qr_summary_issued_at").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_summary_expires_at").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_summary_status").performScrollTo().assertTextContains("QR valid")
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
        composeRule.onNodeWithTag("qr_summary_status").assertTextContains("Identitas tidak cocok")
    }
}
