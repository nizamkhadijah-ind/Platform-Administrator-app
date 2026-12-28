package com.sumberbarokah.adminapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.CreditEvidenceStatus
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.usecase.credit.CreditLotDetail
import com.sumberbarokah.adminapp.feature.credits.ConsumeCreditsFefoDialog
import com.sumberbarokah.adminapp.feature.credits.ConsumeFefoDialogState
import com.sumberbarokah.adminapp.feature.credits.CreditDetailPane
import com.sumberbarokah.adminapp.feature.credits.CreditsScreenContent
import com.sumberbarokah.adminapp.feature.credits.CreditsUiState
import com.sumberbarokah.adminapp.feature.credits.GrantCreditDialogState
import com.sumberbarokah.adminapp.feature.credits.GrantCreditLotDialog
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CreditsUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = Instant.parse("2025-02-01T00:00:00Z").toEpochMilli()

    private val laundryProduct = Product(
        id = "p-lnd",
        productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
        name = "Laundry Management",
        applicationId = "com.sumberbarokah.laundry",
        androidNamespace = "com.sumberbarokah.laundry",
        currentContractVersion = "v1",
        adapterKey = "laundry_disabled",
        integrationStatus = IntegrationStatus.DISABLED,
        status = ProductStatus.ACTIVE,
        createdAt = nowMs,
        updatedAt = nowMs,
    )

    private val partnerTenant = Tenant(
        id = "t-p",
        tenantId = "partner-ui-01",
        productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
        customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
        displayName = "Mitra UI",
        ownerName = "Ayu",
        contactPhone = null,
        email = null,
        businessReference = null,
        status = TenantStatus.ACTIVE,
        notes = null,
        createdAt = nowMs,
        updatedAt = nowMs,
    )

    private val standardTenant = Tenant(
        id = "t-s",
        tenantId = "saas-ui-01",
        productId = PlatformProductIds.POS_PARFUM,
        customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
        displayName = "SaaS UI",
        ownerName = "Budi",
        contactPhone = null,
        email = null,
        businessReference = null,
        status = TenantStatus.ACTIVE,
        notes = null,
        createdAt = nowMs,
        updatedAt = nowMs,
    )

    @Test
    fun `empty state shows disabled laundry banner and triggers grant callback`() {
        var grantOpened = false
        composeRule.setContent {
            AdminAppTheme {
                CreditsScreenContent(
                    uiState = CreditsUiState(
                        isLoading = false,
                        products = listOf(laundryProduct),
                        tenants = listOf(partnerTenant, standardTenant),
                    ),
                    onNavigateBack = {},
                    onLockApp = null,
                    onSearchQueryChanged = {},
                    onTenantFilterSelected = {},
                    onStatusFilterSelected = {},
                    onClearFilters = {},
                    onSelectLot = {},
                    onClearSelection = {},
                    onOpenGrant = { grantOpened = true },
                    onDismissGrant = {},
                    onUpdateGrant = {},
                    onSubmitGrant = {},
                    onOpenConsume = {},
                    onDismissConsume = {},
                    onUpdateConsume = {},
                    onSubmitConsume = {},
                    onOpenAdjust = { _, _ -> },
                    onDismissAdjust = {},
                    onUpdateAdjust = {},
                    onSubmitAdjust = {},
                    onOpenReverse = { _, _, _ -> },
                    onDismissReverse = {},
                    onUpdateReverse = {},
                    onSubmitReverse = {},
                    onEvaluateExpiries = {},
                    onClearFeedback = {},
                )
            }
        }

        composeRule.onNodeWithTag("laundry_reconciliation_disabled_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("credits_empty_state").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("grant_credit_fab").performClick()
        assertTrue(grantOpened)
    }

    @Test
    fun `grant dialog excludes standard subscription tenants and shows expiry preview`() {
        val state = CreditsUiState(
            isLoading = false,
            tenants = listOf(partnerTenant, standardTenant),
        )
        composeRule.setContent {
            AdminAppTheme {
                GrantCreditLotDialog(
                    state = GrantCreditDialogState(
                        operationId = "op-ui-grant",
                        tenantId = partnerTenant.tenantId,
                        receivedAtEpochMs = nowMs,
                    ),
                    eligiblePartnerTenants = state.eligiblePartnerTenants,
                    verifiedPayments = emptyList(),
                    isSubmitting = false,
                    onUpdate = {},
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("grant_tenant_chip_${partnerTenant.tenantId}").assertIsDisplayed()
        composeRule.onNodeWithTag("grant_tenant_chip_${standardTenant.tenantId}").assertDoesNotExist()
        composeRule.onNodeWithTag("grant_expiry_preview_box").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `consume fefo dialog disables confirm when balance insufficient`() {
        composeRule.setContent {
            AdminAppTheme {
                ConsumeCreditsFefoDialog(
                    state = ConsumeFefoDialogState(
                        operationId = "op-ui-c",
                        tenantId = partnerTenant.tenantId,
                        quantityInput = "50",
                        reason = "Coba konsumsi",
                        availableActiveBalance = 20,
                        previewPlan = null,
                        previewError = "Saldo kredit aktif tidak mencukupi.",
                    ),
                    eligiblePartnerTenants = listOf(partnerTenant),
                    isSubmitting = false,
                    onUpdate = {},
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("consume_preview_error").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("consume_confirm_button").assertIsNotEnabled()
    }

    @Test
    fun `detail pane disables mutation buttons while submitting`() {
        val lot = CreditLot(
            id = "lot-ui-1",
            lotId = "LOT-UI-001",
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            tenantId = partnerTenant.tenantId,
            grantedQuantity = 30,
            receivedAt = nowMs,
            expiresAt = Instant.parse("2026-02-01T00:00:00Z").toEpochMilli(),
            sourcePaymentIdRef = null,
            status = CreditLotStatus.ACTIVE,
            createdAt = nowMs,
            updatedAt = nowMs,
        )
        val consumeEntry = CreditLedgerEntry(
            id = "led-ui-1",
            entryId = "LED-UI-001",
            lotIdRef = lot.id,
            tenantId = partnerTenant.tenantId,
            entryType = CreditLedgerEntryType.CONSUME,
            quantityDelta = -5,
            occurredAt = nowMs,
            sourceReference = "op-1",
            evidenceDigest = null,
            evidenceStatus = CreditEvidenceStatus.NOT_REQUIRED,
            note = "Konsumsi",
            createdAt = nowMs,
        )
        composeRule.setContent {
            AdminAppTheme {
                CreditDetailPane(
                    detail = CreditLotDetail(
                        lot = lot,
                        product = laundryProduct,
                        tenant = partnerTenant,
                        remainingBalance = 25,
                        ledgerEntries = listOf(consumeEntry),
                        isExpiredByClock = false,
                        reversedEntryIds = emptySet(),
                    ),
                    isLoading = false,
                    errorMessage = null,
                    isSubmitting = true,
                    onOpenAdjust = { _, _ -> },
                    onOpenReverse = { _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("credit_detail_remaining_balance").assertIsDisplayed()
        composeRule.onNodeWithTag("credit_adjust_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("credit_reverse_entry_button_${consumeEntry.entryId}").assertIsNotEnabled()
    }
}
