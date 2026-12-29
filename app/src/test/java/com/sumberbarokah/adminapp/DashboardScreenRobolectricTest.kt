package com.sumberbarokah.adminapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.app.navigation.AdminNavigationShell
import com.sumberbarokah.adminapp.app.navigation.AppDestination
import com.sumberbarokah.adminapp.app.navigation.rememberMainNavigationState
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CreditLotStatusCounts
import com.sumberbarokah.adminapp.domain.model.DashboardSummary
import com.sumberbarokah.adminapp.domain.model.LicenseStatusCounts
import com.sumberbarokah.adminapp.domain.model.PaymentStatusCounts
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatusCounts
import com.sumberbarokah.adminapp.feature.dashboard.DashboardScreenContent
import com.sumberbarokah.adminapp.feature.dashboard.DashboardStatusLabels
import com.sumberbarokah.adminapp.feature.dashboard.DashboardUiState
import com.sumberbarokah.adminapp.feature.dashboard.singleProblematicStatusOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashboardScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleSummary(
        eventCount: Int = 1,
        pendingDevices: Int = 3,
        subscriptions: SubscriptionStatusCounts = SubscriptionStatusCounts(
            pending = 1,
            trial = 2,
            active = 3,
            grace = 1,
            expired = 2,
            suspended = 1,
            cancelled = 1,
        ),
    ): DashboardSummary = DashboardSummary(
        totalProducts = 2,
        activeProducts = 1,
        totalTenants = 5,
        activeTenants = 4,
        totalDevices = 9,
        activeDevices = 7,
        pendingDevices = pendingDevices,
        licensesByStatus = LicenseStatusCounts(issued = 1, active = 4, suspended = 1, revoked = 2, superseded = 3),
        subscriptionsByStatus = subscriptions,
        paymentsByStatus = PaymentStatusCounts(
            recorded = 1,
            pendingVerification = 2,
            verified = 5,
            rejected = 1,
            voided = 1,
        ),
        creditLotsByStatus = CreditLotStatusCounts(active = 2, exhausted = 1, expired = 1, revoked = 1),
        recentAuditEvents = (1..eventCount).map { idx ->
            AuditEvent(
                id = "a$idx",
                eventId = "EVT-D$idx",
                actorType = if (idx % 2 == 0) AuditActorType.SYSTEM else AuditActorType.ADMIN,
                actorId = if (idx % 2 == 0) "system" else "admin-local",
                action = if (idx == 1) "LICENSE_ISSUED" else "PAYMENT_VERIFIED",
                entityType = if (idx == 1) "license_record" else "payment",
                entityId = "ref-$idx",
                outcome = if (idx == 2) AuditOutcome.FAILURE else AuditOutcome.SUCCESS,
                reason = "Catatan uji $idx",
                occurredAt = 1_740_000_000_000L + idx * 60_000L,
                previousEventDigest = null,
                eventDigest = "hash-$idx",
            )
        },
        totalAuditEvents = maxOf(12, eventCount),
        computedAtEpochMs = 1_740_000_000_000L,
    )

    @Test
    fun `status label mapper returns exact Indonesian labels without changing internal codes`() {
        assertEquals("Diterbitkan", DashboardStatusLabels.statusLabel("ISSUED"))
        assertEquals("Aktif", DashboardStatusLabels.statusLabel("ACTIVE"))
        assertEquals("Ditangguhkan", DashboardStatusLabels.statusLabel("SUSPENDED"))
        assertEquals("Dicabut", DashboardStatusLabels.statusLabel("REVOKED"))
        assertEquals("Digantikan", DashboardStatusLabels.statusLabel("SUPERSEDED"))
        assertEquals("Masa Tenggang", DashboardStatusLabels.statusLabel("GRACE"))
        assertEquals("Kedaluwarsa", DashboardStatusLabels.statusLabel("EXPIRED"))
        assertEquals("Uji Coba", DashboardStatusLabels.statusLabel("TRIAL"))
        assertEquals("Menunggu", DashboardStatusLabels.statusLabel("PENDING"))
        assertEquals("Dibatalkan", DashboardStatusLabels.statusLabel("CANCELLED"))
        assertEquals("Habis", DashboardStatusLabels.statusLabel("EXHAUSTED"))
        assertEquals("Tercatat", DashboardStatusLabels.statusLabel("RECORDED"))
        assertEquals("Menunggu Verifikasi", DashboardStatusLabels.statusLabel("PENDING_VERIFICATION"))
        assertEquals("Terverifikasi", DashboardStatusLabels.statusLabel("VERIFIED"))
        assertEquals("Ditolak", DashboardStatusLabels.statusLabel("REJECTED"))
        assertEquals("Dibatalkan", DashboardStatusLabels.statusLabel("VOIDED"))
    }

    @Test
    fun `singleProblematicStatusOrNull returns exact filter only when one status is non-zero`() {
        assertNull(singleProblematicStatusOrNull(SubscriptionStatusCounts()))
        assertEquals(SubscriptionStatus.GRACE, singleProblematicStatusOrNull(SubscriptionStatusCounts(grace = 2)))
        assertEquals(SubscriptionStatus.EXPIRED, singleProblematicStatusOrNull(SubscriptionStatusCounts(expired = 1)))
        assertEquals(SubscriptionStatus.SUSPENDED, singleProblematicStatusOrNull(SubscriptionStatusCounts(suspended = 4)))
        assertNull(singleProblematicStatusOrNull(SubscriptionStatusCounts(grace = 1, expired = 1)))
        assertNull(singleProblematicStatusOrNull(SubscriptionStatusCounts(expired = 2, suspended = 1)))
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h800dp")
    fun `simplified beranda shows summary, 4 attention items, max 3 activities, and quick access`() {
        var openedAudit = false
        var openedProducts = false
        var openedQr = false
        var openedPendingActivations = false
        var openedPendingPayments = false
        var openedProblemSubs = false
        var receivedSubFilter: SubscriptionStatus? = SubscriptionStatus.ACTIVE
        var openedSuspendedLicenses = false
        var refreshed = false

        composeRule.setContent {
            AdminAppTheme {
                DashboardScreenContent(
                    state = DashboardUiState(isLoading = false, summary = sampleSummary(eventCount = 5)),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = { refreshed = true },
                    showBackButton = false,
                    onOpenAudit = { openedAudit = true },
                    onOpenProducts = { openedProducts = true },
                    onOpenQrScanner = { openedQr = true },
                    onOpenPendingActivations = { openedPendingActivations = true },
                    onOpenPendingPayments = { openedPendingPayments = true },
                    onOpenProblemSubscriptions = { filter ->
                        openedProblemSubs = true
                        receivedSubFilter = filter
                    },
                    onOpenSuspendedLicenses = { openedSuspendedLicenses = true },
                )
            }
        }

        composeRule.onNodeWithText("Beranda").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_offline_badge").assert(hasAnyDescendant(hasText("Data tersimpan di perangkat")))
        composeRule.onNodeWithText("Offline-first", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Langganan SaaS", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Sinkronisasi server", substring = true).assertDoesNotExist()

        // 1. Ringkasan (Produk, Usaha Terdaftar, Perangkat)
        composeRule.onNodeWithTag("dashboard_metric_products")
            .assert(hasAnyDescendant(hasText("Produk")))
            .assert(hasAnyDescendant(hasText("2")))
        composeRule.onNodeWithTag("dashboard_metric_tenants")
            .assert(hasAnyDescendant(hasText("Usaha Terdaftar")))
            .assert(hasAnyDescendant(hasText("5")))
        composeRule.onNodeWithTag("dashboard_metric_devices")
            .assert(hasAnyDescendant(hasText("Perangkat")))
            .assert(hasAnyDescendant(hasText("7")))

        // Rincian status lengkap sudah dipindahkan ke halaman modul masing-masing
        composeRule.onNodeWithTag("dashboard_licenses_card").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard_subscriptions_card").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard_payments_card").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard_credits_card").assertDoesNotExist()

        // 2. Perlu Perhatian (4 item)
        composeRule.onNodeWithTag("dashboard_section_attention").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_attention_pending_activations")
            .performScrollTo()
            .assert(hasText("Aktivasi menunggu diproses"))
            .assert(hasText("3"))
            .performClick()
        composeRule.onNodeWithTag("dashboard_attention_pending_payments")
            .performScrollTo()
            .assert(hasText("Pembayaran menunggu verifikasi"))
            .assert(hasText("2"))
            .performClick()
        composeRule.onNodeWithTag("dashboard_attention_problem_subscriptions")
            .performScrollTo()
            .assert(hasText("Langganan bermasalah"))
            .assert(hasText("4"))
            .performClick()
        composeRule.onNodeWithTag("dashboard_attention_suspended_licenses")
            .performScrollTo()
            .assert(hasText("Lisensi ditangguhkan"))
            .assert(hasText("1"))
            .performClick()

        // 3. Aktivitas Terbaru (maksimal 3 aktivitas aktual)
        composeRule.onNodeWithTag("dashboard_recent_audit_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Aktivitas Terbaru").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_recent_audit_EVT-D1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_recent_audit_EVT-D3").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_recent_audit_EVT-D4").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard_recent_audit_EVT-D5").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard_open_audit_button").performScrollTo().performClick()

        // 4. Akses Cepat (Aktivasi dan Produk)
        composeRule.onNodeWithTag("dashboard_nav_qr_scanner").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard_nav_products").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard_refresh_button").performClick()

        assertTrue(openedPendingActivations)
        assertTrue(openedPendingPayments)
        assertTrue(openedProblemSubs)
        assertNull(receivedSubFilter)
        assertTrue(openedSuspendedLicenses)
        assertTrue(openedAudit)
        assertTrue(openedQr)
        assertTrue(openedProducts)
        assertTrue(refreshed)
    }

    @Test
    fun `problem subscriptions attention card passes exact single status filter`() {
        var receivedFilter: SubscriptionStatus? = null
        composeRule.setContent {
            AdminAppTheme {
                DashboardScreenContent(
                    state = DashboardUiState(
                        isLoading = false,
                        summary = sampleSummary(
                            subscriptions = SubscriptionStatusCounts(active = 2, expired = 3),
                        ),
                    ),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = {},
                    onOpenProblemSubscriptions = { filter -> receivedFilter = filter },
                )
            }
        }

        composeRule.onNodeWithTag("dashboard_attention_problem_subscriptions")
            .performScrollTo()
            .assert(hasText("3"))
            .performClick()

        assertEquals(SubscriptionStatus.EXPIRED, receivedFilter)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h360dp")
    fun `phone landscape renders bottom bar and scrollable Beranda cleanly`() {
        composeRule.setContent {
            AdminAppTheme {
                val navState = rememberMainNavigationState()
                Box(modifier = Modifier.width(800.dp)) {
                    AdminNavigationShell(navState = navState) { destination ->
                        if (destination == AppDestination.DASHBOARD) {
                            DashboardScreenContent(
                                state = DashboardUiState(isLoading = false, summary = sampleSummary()),
                                onNavigateBack = {},
                                onLockApp = {},
                                onRefresh = {},
                                showBackButton = false,
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("admin_bottom_nav_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_navigation_rail").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard_offline_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_recent_audit_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h1280dp")
    fun `tablet portrait renders paired two-column attention cards`() {
        composeRule.setContent {
            AdminAppTheme {
                DashboardScreenContent(
                    state = DashboardUiState(isLoading = false, summary = sampleSummary()),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = {},
                    showBackButton = false,
                )
            }
        }

        val actBounds = composeRule.onNodeWithTag("dashboard_attention_pending_activations").getUnclippedBoundsInRoot()
        val payBounds = composeRule.onNodeWithTag("dashboard_attention_pending_payments").getUnclippedBoundsInRoot()
        assertTrue(actBounds.left < payBounds.left)
        assertEquals(actBounds.top.value, payBounds.top.value, 2f)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1280dp-h800dp")
    fun `tablet landscape shows navigation rail and paired two-column attention cards`() {
        composeRule.setContent {
            AdminAppTheme {
                val navState = rememberMainNavigationState()
                Box(modifier = Modifier.width(1280.dp)) {
                    AdminNavigationShell(navState = navState) { destination ->
                        if (destination == AppDestination.DASHBOARD) {
                            DashboardScreenContent(
                                state = DashboardUiState(isLoading = false, summary = sampleSummary()),
                                onNavigateBack = {},
                                onLockApp = {},
                                onRefresh = {},
                                showBackButton = false,
                                onOpenPendingActivations = {},
                                onOpenPendingPayments = {},
                                onOpenProblemSubscriptions = {},
                                onOpenSuspendedLicenses = {},
                                onOpenAudit = {},
                                onOpenQrScanner = {},
                                onOpenProducts = {},
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("admin_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_bottom_nav_bar").assertDoesNotExist()

        val actBounds = composeRule.onNodeWithTag("dashboard_attention_pending_activations").getUnclippedBoundsInRoot()
        val payBounds = composeRule.onNodeWithTag("dashboard_attention_pending_payments").getUnclippedBoundsInRoot()
        val subBounds = composeRule.onNodeWithTag("dashboard_attention_problem_subscriptions").getUnclippedBoundsInRoot()
        val licBounds = composeRule.onNodeWithTag("dashboard_attention_suspended_licenses").getUnclippedBoundsInRoot()

        assertTrue(actBounds.left < payBounds.left)
        assertTrue(subBounds.left < licBounds.left)
        assertEquals(actBounds.top.value, payBounds.top.value, 2f)
        assertEquals(subBounds.top.value, licBounds.top.value, 2f)
    }

    @Test
    fun `dashboard initial loading, refreshing, and empty states render accurately`() {
        composeRule.setContent {
            AdminAppTheme {
                DashboardScreenContent(
                    state = DashboardUiState(isLoading = true, summary = null),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = {},
                )
            }
        }
        composeRule.onNodeWithTag("dashboard_loading_state").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_refresh_button").assertIsNotEnabled()
    }

    @Test
    fun `dashboard refresh in progress keeps data visible and disables refresh button`() {
        composeRule.setContent {
            AdminAppTheme {
                DashboardScreenContent(
                    state = DashboardUiState(isLoading = true, summary = sampleSummary()),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = {},
                )
            }
        }
        composeRule.onNodeWithTag("dashboard_refresh_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_metric_products").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_refresh_button").assertIsNotEnabled()
    }

    @Test
    fun `dashboard empty state displays empty notice, zero attention counts, and empty activity message`() {
        composeRule.setContent {
            AdminAppTheme {
                DashboardScreenContent(
                    state = DashboardUiState(isLoading = false, summary = DashboardSummary()),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = {},
                )
            }
        }
        composeRule.onNodeWithTag("dashboard_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_attention_pending_activations")
            .performScrollTo()
            .assert(hasText("0"))
        composeRule.onNodeWithTag("dashboard_attention_pending_payments")
            .performScrollTo()
            .assert(hasText("0"))
        composeRule.onNodeWithTag("dashboard_attention_problem_subscriptions")
            .performScrollTo()
            .assert(hasText("0"))
        composeRule.onNodeWithTag("dashboard_attention_suspended_licenses")
            .performScrollTo()
            .assert(hasText("0"))
        composeRule.onNodeWithTag("dashboard_recent_audit_empty").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `dashboard error state triggers retry callback`() {
        var retried = false
        composeRule.setContent {
            AdminAppTheme {
                DashboardScreenContent(
                    state = DashboardUiState(isLoading = false, errorMessage = "Query gagal"),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = { retried = true },
                )
            }
        }
        composeRule.onNodeWithTag("dashboard_error_state").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_retry_button").performClick()
        assertTrue(retried)
    }
}
