package com.sumberbarokah.adminapp

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CreditLotStatusCounts
import com.sumberbarokah.adminapp.domain.model.DashboardSummary
import com.sumberbarokah.adminapp.domain.model.LicenseStatusCounts
import com.sumberbarokah.adminapp.domain.model.PaymentStatusCounts
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatusCounts
import com.sumberbarokah.adminapp.feature.dashboard.DashboardScreenContent
import com.sumberbarokah.adminapp.feature.dashboard.DashboardUiState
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

    @Test
    fun `dashboard shows exact local counts, separate domains, and no server sync claim`() {
        var openedAudit = false
        val summary = DashboardSummary(
            totalProducts = 2,
            activeProducts = 1,
            totalTenants = 5,
            activeTenants = 4,
            totalDevices = 9,
            activeDevices = 7,
            licensesByStatus = LicenseStatusCounts(issued = 1, active = 4, suspended = 1, revoked = 2, superseded = 0),
            subscriptionsByStatus = SubscriptionStatusCounts(active = 3, grace = 1, expired = 2),
            paymentsByStatus = PaymentStatusCounts(recorded = 1, pendingVerification = 2, verified = 5, rejected = 1, voided = 0),
            creditLotsByStatus = CreditLotStatusCounts(active = 2, exhausted = 1, expired = 1, revoked = 0),
            recentAuditEvents = listOf(
                AuditEvent(
                    id = "a1",
                    eventId = "EVT-D1",
                    actorType = AuditActorType.ADMIN,
                    actorId = "admin-local",
                    action = "LICENSE_ISSUED",
                    entityType = "license_record",
                    entityId = "lic-1",
                    outcome = AuditOutcome.SUCCESS,
                    reason = "Terbit offline",
                    occurredAt = 1_740_000_000_000L,
                    previousEventDigest = null,
                    eventDigest = "hash-1",
                ),
            ),
            totalAuditEvents = 12,
            computedAtEpochMs = 1_740_000_000_000L,
        )

        composeRule.setContent {
            AdminAppTheme {
                DashboardScreenContent(
                    state = DashboardUiState(isLoading = false, summary = summary),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = {},
                    onOpenAudit = { openedAudit = true },
                )
            }
        }

        composeRule.onNodeWithTag("dashboard_offline_badge").assertIsDisplayed()
        composeRule.onNodeWithText("Sinkronisasi server", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard_metric_products").assert(hasAnyDescendant(hasText("2")))
        composeRule.onNodeWithTag("dashboard_metric_tenants").assert(hasAnyDescendant(hasText("5")))
        composeRule.onNodeWithTag("dashboard_metric_devices").assert(hasAnyDescendant(hasText("7")))

        composeRule.onNodeWithTag("dashboard_licenses_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_subscriptions_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_payments_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_credits_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_recent_audit_EVT-D1").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("dashboard_open_audit_button").performScrollTo().performClick()
        assertTrue(openedAudit)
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
