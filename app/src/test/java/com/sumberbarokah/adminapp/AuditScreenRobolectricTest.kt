package com.sumberbarokah.adminapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.usecase.audit.SafeAuditMetadataFormatter
import com.sumberbarokah.adminapp.feature.audit.AuditScreenContent
import com.sumberbarokah.adminapp.feature.audit.AuditUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuditScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val eventWithSensitiveData = AuditEvent(
        id = "aud-1",
        eventId = "EVT-001",
        actorType = AuditActorType.ADMIN,
        actorId = "admin-local",
        action = "LICENSE_REVOKED",
        entityType = "license_record",
        entityId = "lic-1",
        outcome = AuditOutcome.SUCCESS,
        reason = "Penyalahgunaan",
        metadataJson = """
            {
              "before": {"status": "ACTIVE"},
              "after": {"status": "REVOKED"},
              "pin": "998877",
              "proofUri": "content://secret/receipt.jpg"
            }
        """.trimIndent(),
        occurredAt = 1_740_000_000_000L,
        previousEventDigest = "prev-hash-001",
        eventDigest = "event-hash-001",
    )

    @Test
    fun `audit list is strictly read-only and supports pagination`() {
        var nextClicked = false
        composeRule.setContent {
            AdminAppTheme {
                AuditScreenContent(
                    state = AuditUiState(
                        isLoading = false,
                        events = listOf(eventWithSensitiveData),
                        totalCount = 45,
                        page = 0,
                        pageSize = 20,
                        availableEntityTypes = listOf("license_record"),
                        availableActions = listOf("LICENSE_REVOKED"),
                    ),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = {},
                    onRetry = {},
                    onSearchChange = {},
                    onOutcomeChange = {},
                    onEntityTypeChange = {},
                    onActionChange = {},
                    onTimeRangeChange = {},
                    onClearFilters = {},
                    onPreviousPage = {},
                    onNextPage = { nextClicked = true },
                    onSelectEvent = {},
                    onClearSelection = {},
                )
            }
        }

        composeRule.onNodeWithTag("audit_readonly_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("audit_event_card_EVT-001").assertIsDisplayed()
        composeRule.onNodeWithText("Edit").assertDoesNotExist()
        composeRule.onNodeWithText("Hapus").assertDoesNotExist()

        composeRule.onNodeWithTag("audit_next_page_button").performClick()
        assertTrue(nextClicked)
    }

    @Test
    fun `audit detail displays before and after while redacting sensitive values`() {
        composeRule.setContent {
            AdminAppTheme {
                AuditScreenContent(
                    state = AuditUiState(
                        isLoading = false,
                        events = listOf(eventWithSensitiveData),
                        totalCount = 1,
                        selectedEventId = eventWithSensitiveData.id,
                    ),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = {},
                    onRetry = {},
                    onSearchChange = {},
                    onOutcomeChange = {},
                    onEntityTypeChange = {},
                    onActionChange = {},
                    onTimeRangeChange = {},
                    onClearFilters = {},
                    onPreviousPage = {},
                    onNextPage = {},
                    onSelectEvent = {},
                    onClearSelection = {},
                )
            }
        }

        composeRule.onNodeWithTag("audit_detail_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("audit_redaction_notice").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("audit_metadata_before_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("audit_metadata_after_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("998877").assertDoesNotExist()
        composeRule.onNodeWithText("content://secret/receipt.jpg").assertDoesNotExist()
        val redactedCount = composeRule
            .onAllNodesWithText(SafeAuditMetadataFormatter.REDACTED_PLACEHOLDER, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .size
        assertTrue("Expected at least 2 redacted fields, got $redactedCount", redactedCount >= 2)
    }

    @Test
    fun `empty audit state renders cleanly`() {
        composeRule.setContent {
            AdminAppTheme {
                AuditScreenContent(
                    state = AuditUiState(isLoading = false, events = emptyList(), totalCount = 0),
                    onNavigateBack = {},
                    onLockApp = {},
                    onRefresh = {},
                    onRetry = {},
                    onSearchChange = {},
                    onOutcomeChange = {},
                    onEntityTypeChange = {},
                    onActionChange = {},
                    onTimeRangeChange = {},
                    onClearFilters = {},
                    onPreviousPage = {},
                    onNextPage = {},
                    onSelectEvent = {},
                    onClearSelection = {},
                )
            }
        }
        composeRule.onNodeWithTag("audit_empty_state").assertIsDisplayed()
    }
}
