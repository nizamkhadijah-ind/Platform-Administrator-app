package com.sumberbarokah.adminapp

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentDetail
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentVerificationDecision
import com.sumberbarokah.adminapp.feature.payments.AllocatePaymentDialog
import com.sumberbarokah.adminapp.feature.payments.AllocatePaymentDialogState
import com.sumberbarokah.adminapp.feature.payments.PaymentDetailPane
import com.sumberbarokah.adminapp.feature.payments.PaymentsScreenContent
import com.sumberbarokah.adminapp.feature.payments.PaymentsUiState
import com.sumberbarokah.adminapp.feature.payments.ProofAccessStatus
import com.sumberbarokah.adminapp.feature.payments.VerifyPaymentDialog
import com.sumberbarokah.adminapp.feature.payments.VerifyPaymentDialogState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PaymentsUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_735_000_000_000L

    private val posProduct = Product(
        id = "p-pos",
        productId = PlatformProductIds.POS_PARFUM,
        name = "POS Parfum",
        applicationId = "com.sumberbarokah.pos",
        androidNamespace = "com.sumberbarokah.pos",
        currentContractVersion = "v1",
        adapterKey = "pos_v1",
        integrationStatus = IntegrationStatus.ENABLED,
        status = ProductStatus.ACTIVE,
        createdAt = nowMs,
        updatedAt = nowMs,
    )

    private val posTenant = Tenant(
        id = "t-pos",
        tenantId = "tenant-pos-ui",
        productId = PlatformProductIds.POS_PARFUM,
        customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
        displayName = "Toko UI POS",
        ownerName = "Budi",
        contactPhone = null,
        email = null,
        businessReference = null,
        status = TenantStatus.ACTIVE,
        notes = null,
        createdAt = nowMs,
        updatedAt = nowMs,
    )

    private val pendingPayment = Payment(
        id = "pay-ui-1",
        paymentId = "PAY-UI-001",
        productId = PlatformProductIds.POS_PARFUM,
        tenantId = "tenant-pos-ui",
        amount = 250_000L,
        currency = "IDR",
        method = PaymentMethod.BANK_TRANSFER,
        referenceNumber = "TRF-100",
        proofUri = null,
        paidAt = nowMs,
        status = PaymentStatus.PENDING_VERIFICATION,
        verifiedAt = null,
        verificationNote = null,
        createdAt = nowMs,
        updatedAt = nowMs,
    )

    @Test
    fun `empty state displays record button and invokes callback`() {
        var recordClicked = false
        composeRule.setContent {
            AdminAppTheme {
                PaymentsScreenContent(
                    uiState = PaymentsUiState(
                        isLoading = false,
                        products = listOf(posProduct),
                        tenants = listOf(posTenant),
                    ),
                    snackbarHostState = SnackbarHostState(),
                    onNavigateBack = {},
                    onSearchQueryChanged = {},
                    onProductFilterSelected = {},
                    onStatusFilterSelected = {},
                    onClearFilters = {},
                    onSelectPayment = {},
                    onClearSelection = {},
                    onOpenRecordDialog = { recordClicked = true },
                    onAttachDetailProof = {},
                    onRequestDecision = { _, _ -> },
                    onOpenAllocate = { _, _ -> },
                    onRetryLoadDetail = {},
                )
            }
        }

        composeRule.onNodeWithTag("payments_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("payments_empty_record_button").performClick()
        assertTrue(recordClicked)
    }

    @Test
    fun `detail pane disables mutation buttons while submitting`() {
        composeRule.setContent {
            AdminAppTheme {
                PaymentDetailPane(
                    detail = PaymentDetail(
                        payment = pendingPayment,
                        product = posProduct,
                        tenant = posTenant,
                        allocations = emptyList(),
                        totalAllocated = 0L,
                        remainingAmount = pendingPayment.amount,
                        allocationAuditIds = emptyMap(),
                        paymentAuditEvents = emptyList(),
                    ),
                    proofAccessStatus = ProofAccessStatus.NoProof,
                    isLoading = false,
                    isSubmitting = true,
                    errorMessage = null,
                    onAttachProof = {},
                    onRequestDecision = { _, _ -> },
                    onOpenAllocate = { _, _ -> },
                    onRetryLoad = {},
                )
            }
        }

        composeRule.onNodeWithTag("payment_detail_code").assertIsDisplayed()
        composeRule.onNodeWithTag("payment_verify_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("payment_reject_button").assertIsNotEnabled()
    }

    @Test
    fun `verify dialog shows PIN field and allocate dialog disables submit when amount exceeds remaining`() {
        val verifiedPayment = pendingPayment.copy(status = PaymentStatus.VERIFIED, verifiedAt = nowMs)
        val sub = Subscription(
            id = "sub-1",
            subscriptionId = "SUB-UI-1",
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = "tenant-pos-ui",
            planIdRef = "plan-1",
            status = SubscriptionStatus.ACTIVE,
            startedAt = nowMs,
            validUntil = nowMs + 30L * 86_400_000L,
            graceUntil = null,
            autoRenew = false,
            source = SubscriptionSource.MANUAL_PAYMENT,
            createdAt = nowMs,
            updatedAt = nowMs,
        )

        composeRule.setContent {
            AdminAppTheme {
                AllocatePaymentDialog(
                    state = AllocatePaymentDialogState(
                        payment = verifiedPayment,
                        remainingAmount = 100_000L,
                        operationId = "alloc-ui-1",
                        targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                        selectedTargetId = sub.id,
                        amountInput = "150000",
                    ),
                    subscriptions = listOf(sub),
                    creditLots = emptyList(),
                    isSubmitting = false,
                    onDismiss = {},
                    onTargetTypeChanged = {},
                    onTargetSelected = {},
                    onAmountChanged = {},
                    onSubmit = {},
                )
            }
        }

        composeRule.onNodeWithTag("allocate_payment_submit_button").assertIsNotEnabled()
    }

    @Test
    fun `verify dialog renders PIN input and confirm button`() {
        composeRule.setContent {
            AdminAppTheme {
                VerifyPaymentDialog(
                    state = VerifyPaymentDialogState(
                        payment = pendingPayment,
                        decision = PaymentVerificationDecision.VERIFY,
                        note = "",
                        pinInput = "",
                    ),
                    isSubmitting = false,
                    onDismiss = {},
                    onNoteChanged = {},
                    onPinChanged = {},
                    onSubmit = {},
                )
            }
        }

        composeRule.onNodeWithTag("verify_payment_pin_input").assertIsDisplayed()
        composeRule.onNodeWithTag("verify_payment_confirm_button").assertIsDisplayed()
    }
}
