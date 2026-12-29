package com.sumberbarokah.adminapp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.IssuanceRequestStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseModerationAction
import com.sumberbarokah.adminapp.feature.licenses.LicenseActionDialogState
import com.sumberbarokah.adminapp.feature.licenses.LicensesScreenContent
import com.sumberbarokah.adminapp.feature.licenses.LicensesUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LicensesScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleLicense = LicenseRecord(
        id = "lic-internal-1",
        licenseId = "LIC-POS-001",
        productId = PlatformProductIds.POS_PARFUM,
        tenantId = "TEN-ALPHA",
        deviceIdRef = "DEV-KASIR-1",
        subscriptionIdRef = "SUB-001",
        planIdRef = "PLAN-PRO",
        licenseSequence = 7L,
        status = LicenseStatus.ACTIVE,
        issuedAt = 1_740_000_000_000L,
        validFrom = 1_740_000_000_000L,
        validUntil = 1_742_600_000_000L,
        entitlementSnapshotJson = """{"tier":"PRO","maxOutlets":2}""",
        contractVersion = "v1",
        schemaVersion = 1,
        keyId = "KEY-PROD-01",
        payloadDigest = "sha256:abcdef",
        signature = "sig-der",
        createdAt = 1_740_000_000_000L,
    )

    private val sampleIssuance = IssuanceRequest(
        id = "ir-1",
        requestId = "REQ-ISS-001",
        productId = PlatformProductIds.POS_PARFUM,
        tenantId = "TEN-ALPHA",
        deviceId = "DEV-KASIR-1",
        challengeDigest = "ch-1",
        requestDigest = "rd-1",
        contractVersion = "v1",
        receivedAt = 1_740_000_000_000L,
        expiresAt = 1_740_000_300_000L,
        status = IssuanceRequestStatus.ISSUED,
        rejectionCode = null,
        licenseRecordId = "lic-internal-1",
        responseDigest = "res-1",
        createdAt = 1_740_000_000_000L,
        updatedAt = 1_740_000_000_000L,
    )

    @Test
    fun `shows empty and error retry states properly`() {
        var retried = false
        composeRule.setContent {
            AdminAppTheme {
                LicensesScreenContent(
                    state = LicensesUiState(isLoading = false, loadError = "Gagal baca"),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRetryLoad = { retried = true },
                    onSearchChange = {},
                    onStatusFilterChange = {},
                    onProductFilterChange = {},
                    onClearFilters = {},
                    onSelectLicense = {},
                    onClearSelection = {},
                    onOpenAction = { _, _ -> },
                    onActionReasonChange = {},
                    onConfirmActionWithPin = {},
                    onDismissActionDialog = {},
                    onClearFeedback = {},
                )
            }
        }
        composeRule.onNodeWithTag("licenses_error_state").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_retry_button").performClick()
        assertTrue(retried)
    }

    @Test
    fun `detail displays required fields, read-only issuance history, and device separation note`() {
        var openedAction: LicenseModerationAction? = null
        composeRule.setContent {
            AdminAppTheme {
                LicensesScreenContent(
                    state = LicensesUiState(
                        isLoading = false,
                        allLicenses = listOf(sampleLicense),
                        allIssuanceRequests = listOf(sampleIssuance),
                        selectedLicenseInternalId = sampleLicense.id,
                    ),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRetryLoad = {},
                    onSearchChange = {},
                    onStatusFilterChange = {},
                    onProductFilterChange = {},
                    onClearFilters = {},
                    onSelectLicense = {},
                    onClearSelection = {},
                    onOpenAction = { _, action -> openedAction = action },
                    onActionReasonChange = {},
                    onConfirmActionWithPin = {},
                    onDismissActionDialog = {},
                    onClearFeedback = {},
                )
            }
        }

        composeRule.onNodeWithTag("license_detail_id").assertIsDisplayed()
        composeRule.onNodeWithText("DEV-KASIR-1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("KEY-PROD-01").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("license_device_separation_note").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("license_entitlement_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("issuance_history_row_REQ-ISS-001").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("license_suspend_button").performScrollTo().performClick()
        assertEquals(LicenseModerationAction.SUSPEND, openedAction)
    }

    @Test
    fun `revoked license hides suspend and revoke actions and shows final notice`() {
        val revoked = sampleLicense.copy(status = LicenseStatus.REVOKED)
        composeRule.setContent {
            AdminAppTheme {
                LicensesScreenContent(
                    state = LicensesUiState(
                        isLoading = false,
                        allLicenses = listOf(revoked),
                        selectedLicenseInternalId = revoked.id,
                    ),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRetryLoad = {},
                    onSearchChange = {},
                    onStatusFilterChange = {},
                    onProductFilterChange = {},
                    onClearFilters = {},
                    onSelectLicense = {},
                    onClearSelection = {},
                    onOpenAction = { _, _ -> },
                    onActionReasonChange = {},
                    onConfirmActionWithPin = {},
                    onDismissActionDialog = {},
                    onClearFeedback = {},
                )
            }
        }
        composeRule.onNodeWithTag("license_final_status_note").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("license_suspend_button").assertDoesNotExist()
        composeRule.onNodeWithTag("license_revoke_button").assertDoesNotExist()
    }

    @Test
    fun `confirmation dialog submits reason and pin to callback`() {
        var capturedPin = ""
        var capturedReason = ""
        composeRule.setContent {
            var reasonText by remember { mutableStateOf("Pelanggaran lisensi") }
            AdminAppTheme {
                LicensesScreenContent(
                    state = LicensesUiState(
                        isLoading = false,
                        allLicenses = listOf(sampleLicense),
                        selectedLicenseInternalId = sampleLicense.id,
                        actionDialogState = LicenseActionDialogState(
                            license = sampleLicense,
                            action = LicenseModerationAction.REVOKE,
                            reason = reasonText,
                        ),
                    ),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRetryLoad = {},
                    onSearchChange = {},
                    onStatusFilterChange = {},
                    onProductFilterChange = {},
                    onClearFilters = {},
                    onSelectLicense = {},
                    onClearSelection = {},
                    onOpenAction = { _, _ -> },
                    onActionReasonChange = {
                        reasonText = it
                        capturedReason = it
                    },
                    onConfirmActionWithPin = { capturedPin = it },
                    onDismissActionDialog = {},
                    onClearFeedback = {},
                )
            }
        }

        composeRule.onNodeWithTag("license_action_reason_input")
            .performScrollTo()
            .performTextReplacement("Pelanggaran lisensi akhir")
        composeRule.onNodeWithTag("license_action_pin_input")
            .performScrollTo()
            .performTextInput("135790")
        composeRule.onNodeWithTag("license_action_confirm_button").performClick()

        assertEquals("Pelanggaran lisensi akhir", capturedReason)
        assertEquals("135790", capturedPin)
    }
}
