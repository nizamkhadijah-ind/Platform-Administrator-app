package com.sumberbarokah.adminapp

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosV2QrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseDecodeOutcome
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.core.security.PendingPosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerScreen
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PosQrScannerUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_735_000_100_000L
    private val issuedAtMs = 1_735_000_000_000L
    private val expiresAtMs = 1_735_000_600_000L
    private val requestId = "11111111-2222-4333-8444-555555555555"
    private val posTenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val posDeviceId = "pos-dev-01"
    private val deviceFingerprint = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val challengeB64 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { idx -> (idx + 7).toByte() })

    private fun validPosWire(): String = PosV2QrTestFactory.create(
        requestId = requestId,
        challengeId = challengeB64,
        issuedAtEpochMs = issuedAtMs,
        expiresAtEpochMs = expiresAtMs,
        tenantId = posTenantId,
        deviceId = posDeviceId,
        deviceFingerprint = deviceFingerprint,
        requestType = "LICENSE_REFRESH",
        currentSequence = 2L,
    )

    private fun grantCameraPermission() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
    }

    @Test
    fun pendingTrustedKeyProvisioning_showsFailClosedBlocker_withoutIssueButtonOrBitmap() {
        grantCameraPermission()
        val harness = UiTestHarness(trustedGate = PendingPosTrustedKeyProvisioningGate())
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(viewModel = viewModel, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()
        viewModel.retryCamera()

        assertTrue(viewModel.onQrScanned(validPosWire()))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("qr_summary_adapter_status").performScrollTo().assertTextContains("trusted key tertunda", substring = true)
        composeRule.onNodeWithTag("qr_pos_blocked_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_pos_blocked_code").assertTextContains(DomainErrorCode.SIGNING_UNAVAILABLE.name, substring = true)
        assertTrue(composeRule.onAllNodesWithTag("qr_issue_pos_button").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("qr_response_bitmap_image").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("qr_response_wire_text").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun validPosIssuance_requiresPinReauth_thenRendersVerifiedQrBitmapAndCopyableWire() {
        grantCameraPermission()
        val harness = UiTestHarness()
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(viewModel = viewModel, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()
        viewModel.retryCamera()

        assertTrue(viewModel.onQrScanned(validPosWire()))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("qr_pos_ready_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_pos_ready_tenant").performScrollTo().assertTextContains("Toko Mawar")
        composeRule.onNodeWithTag("qr_pos_ready_device").performScrollTo().assertTextContains(posDeviceId)
        composeRule.onNodeWithTag("qr_pos_ready_plan_status").performScrollTo().assertTextContains("POS_PRO", substring = true)
        composeRule.onNodeWithTag("qr_pos_ready_plan_status").performScrollTo().assertTextContains("ACTIVE", substring = true)
        composeRule.onNodeWithTag("qr_pos_ready_sequence").performScrollTo().assertTextContains("3")
        composeRule.onNodeWithTag("qr_pos_ready_key_id").performScrollTo().assertTextContains("adm-pos-ui-1")
        composeRule.onNodeWithTag("qr_issue_pos_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // PIN salah tetap menolak & tidak menerbitkan QR.
        composeRule.onNodeWithTag("qr_pos_reauth_pin_input").performTextInput("000000")
        composeRule.onNodeWithTag("qr_pos_reauth_confirm_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_pos_reauth_error").assertIsDisplayed()
        assertNull(viewModel.uiState.value.posIssuedQr)

        // Tutup & buka ulang dialog lalu masukkan PIN benar.
        composeRule.onNodeWithTag("qr_pos_reauth_cancel_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_issue_pos_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_pos_reauth_pin_input").performTextInput("246810")
        composeRule.onNodeWithTag("qr_pos_reauth_confirm_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("qr_pos_issued_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_response_bitmap_image").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_response_wire_text").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_response_sequence").performScrollTo().assertTextContains("3")

        val issued = viewModel.uiState.value.posIssuedQr
        assertNotNull(issued)
        composeRule.onNodeWithTag("qr_response_response_id").performScrollTo().assertTextContains(issued!!.responseId)
        composeRule.onNodeWithTag("qr_response_license_id").performScrollTo().assertTextContains(issued.licenseId)
        composeRule.onNodeWithTag("qr_response_key_id").performScrollTo().assertTextContains(issued.keyId)
        composeRule.onNodeWithTag("qr_response_valid_until").performScrollTo().assertIsDisplayed()
        val decoded = PosQrResponseCodec.decodeWire(issued.wireResponse)
        assertTrue(decoded is PosQrResponseDecodeOutcome.Valid)
        assertTrue(
            PosQrSignatureVerifier.verifyDecodedResponse(
                (decoded as PosQrResponseDecodeOutcome.Valid).decoded,
                harness.publicKeyPem,
            ),
        )

        composeRule.onNodeWithTag("qr_copy_wire_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_wire_copied_notice").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signingFailureDuringCommit_showsErrorCard_andHidesQrBitmapAndWire() {
        grantCameraPermission()
        val harness = UiTestHarness()
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(viewModel = viewModel, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()
        viewModel.retryCamera()

        assertTrue(viewModel.onQrScanned(validPosWire()))
        composeRule.waitForIdle()

        harness.signingService.failNextSign = true
        composeRule.onNodeWithTag("qr_issue_pos_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_pos_reauth_pin_input").performTextInput("246810")
        composeRule.onNodeWithTag("qr_pos_reauth_confirm_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("qr_pos_issuance_error_card").performScrollTo().assertIsDisplayed()
        assertNull(viewModel.uiState.value.posIssuedQr)
        assertTrue(composeRule.onAllNodesWithTag("qr_response_bitmap_image").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("qr_response_wire_text").fetchSemanticsNodes().isEmpty())
        assertEquals(0, harness.licenseRepo.licenses.size)
    }

    private inner class UiTestHarness(
        trustedGate: PosTrustedKeyProvisioningGate = object : PosTrustedKeyProvisioningGate {
            override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        },
    ) {
        private val clock = QrClock { nowMs }
        private val parser = MultiProductQrParser(LaundryQrParser(clock), PosLegacyQrParser(clock), PosV2QrParser(clock))
        private val pinPolicy = PinSecurityPolicy()
        private val kp: KeyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val publicKeyPem: String = encodePem(kp.public.encoded)
        val licenseRepo = FakeLicenseRepo()
        val signingService = FakeEcSigningService(kp)

        private val txRunner = object : TransactionRunner {
            override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> = block()
        }

        private val secRepo: AdminSecurityStateRepository
        private val keyRepo: SigningKeyRepository
        private val auditRepo = object : AuditRepository {
            val events = mutableListOf<AuditEvent>()
            override suspend fun append(event: AuditEvent) = DomainResult.Success(Unit).also { events += event }
            override suspend fun getByEventId(eventId: String) = DomainResult.Success(events.firstOrNull { it.eventId == eventId })
            override suspend fun getLatestEvent() = DomainResult.Success(events.lastOrNull())
            override suspend fun query(filter: AuditQueryFilter) =
                DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))
            override fun observeAll() = flowOf(events.toList())
            override suspend fun count() = DomainResult.Success(events.size)
        }
        private val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs })
        private val productRepo: ProductRepository
        private val tenantRepo: TenantRepository
        private val deviceRepo: DeviceRepository
        private val subRepo: SubscriptionRepository
        private val planRepo: PlanRepository
        private val paymentRepo: PaymentRepository
        private val issuer: IssuePosQrResponseUseCase
        private val verifier: VerifyReauthenticationUseCase
        private val manager: AdministratorAuthManager

        init {
            val hash = pinPolicy.createVerifier("246810".toCharArray())
            val key = SigningKey(
                id = "k-1",
                keyId = "adm-pos-ui-1",
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = "ECDSA_P256",
                publicKeyPem = publicKeyPem,
                publicKeyFingerprint = MessageDigest.getInstance("SHA-256").digest(kp.public.encoded).joinToString("") { "%02x".format(it) },
                keystoreAlias = "admin_signing_adm-pos-ui-1",
                status = SigningKeyStatus.ACTIVE,
                validFrom = issuedAtMs,
                validUntil = null,
                rootCertificate = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            keyRepo = object : SigningKeyRepository {
                override suspend fun saveMetadata(signingKey: SigningKey) = DomainResult.Success(Unit)
                override suspend fun updateMetadata(signingKey: SigningKey) = DomainResult.Success(Unit)
                override suspend fun getByKeyId(keyId: String) = DomainResult.Success(key.takeIf { it.keyId == keyId })
                override suspend fun getByStatus(status: SigningKeyStatus) = DomainResult.Success(listOf(key).filter { it.status == status })
                override fun observeAll() = flowOf(listOf(key))
                override suspend fun count() = DomainResult.Success(1)
            }
            val adminState = AdminSecurityState(
                pinVerifier = hash.verifier,
                pinSalt = hash.saltBase64,
                failedAttempts = 0,
                lockoutUntil = null,
                activeSigningKeyId = key.keyId,
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = issuedAtMs,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            secRepo = object : AdminSecurityStateRepository {
                var current: AdminSecurityState = adminState
                override suspend fun initialize(state: AdminSecurityState) = DomainResult.Success(Unit)
                override suspend fun update(state: AdminSecurityState) = DomainResult.Success(Unit).also { current = state }
                override suspend fun getSingleton() = DomainResult.Success(current)
                override fun observeSingleton(): Flow<AdminSecurityState?> = MutableStateFlow(current)
                override suspend fun count() = DomainResult.Success(1)
            }
            val product = Product(
                id = "prod-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum Refill",
                applicationId = "com.sumberbarokah.posparfumrefill",
                androidNamespace = "com.sumberbarokah.posparfumrefill",
                currentContractVersion = "v1",
                status = ProductStatus.ACTIVE,
                adapterKey = "pos_parfum",
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = "{}",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            productRepo = object : ProductRepository {
                override suspend fun create(product: Product) = DomainResult.Success(Unit)
                override suspend fun insertIgnore(product: Product) = DomainResult.Success(true)
                override suspend fun update(product: Product) = DomainResult.Success(Unit)
                override suspend fun deleteById(id: String) = DomainResult.Success(false)
                override suspend fun getById(id: String) = DomainResult.Success(product.takeIf { it.id == id })
                override suspend fun getByProductId(productId: String) = DomainResult.Success(product.takeIf { it.productId == productId })
                override fun observeByProductId(productId: String) = flowOf(product)
                override fun observeAll() = flowOf(listOf(product))
                override suspend fun count() = DomainResult.Success(1)
                override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts(0, 0, 0, 0))
            }
            val tenant = Tenant(
                id = "cbid-ui-99",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                displayName = "Toko Mawar",
                ownerName = "Andi",
                contactPhone = null,
                email = null,
                businessReference = null,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            tenantRepo = object : TenantRepository {
                override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit)
                override suspend fun insertIgnore(tenant: Tenant) = DomainResult.Success(true)
                override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit)
                override suspend fun getById(id: String) = DomainResult.Success(tenant.takeIf { it.id == id })
                override suspend fun getByTenantId(tenantId: String) = DomainResult.Success(tenant.takeIf { it.tenantId == tenantId })
                override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
                    DomainResult.Success(tenant.takeIf { it.productId == productId && it.tenantId == tenantId })
                override fun observeById(id: String) = flowOf(tenant)
                override fun observeAll() = flowOf(listOf(tenant))
                override suspend fun count() = DomainResult.Success(1)
                override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts(0, 0, 0, 0, 0))
            }
            val device = Device(
                id = "dev-int-ui",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                deviceId = posDeviceId,
                deviceLabel = "Kasir",
                appVersion = "1.0.0",
                contractVersion = "v1",
                status = DeviceStatus.ACTIVE,
                firstSeenAt = issuedAtMs,
                authorizedAt = issuedAtMs,
                revokedAt = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            deviceRepo = object : DeviceRepository {
                override suspend fun create(device: Device) = DomainResult.Success(Unit)
                override suspend fun insertIgnore(device: Device) = DomainResult.Success(true)
                override suspend fun update(device: Device) = DomainResult.Success(Unit)
                override suspend fun getById(id: String) = DomainResult.Success(device.takeIf { it.id == id })
                override suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String) =
                    DomainResult.Success(device.takeIf { it.productId == productId && it.tenantId == tenantId && it.deviceId == deviceId })
                override suspend fun getAllByDeviceId(deviceId: String) = DomainResult.Success(listOf(device))
                override suspend fun getByTenant(productId: String, tenantId: String) = DomainResult.Success(listOf(device))
                override suspend fun countActiveByBinding(productId: String, tenantId: String) = DomainResult.Success(1)
                override fun observeById(id: String) = flowOf(device)
                override fun observeAll() = flowOf(listOf(device))
                override suspend fun count() = DomainResult.Success(1)
                override suspend fun recordBindingHistory(history: DeviceBindingHistory) = DomainResult.Success(Unit)
                override suspend fun getBindingHistoryById(id: String) = DomainResult.Success(null)
                override suspend fun getBindingHistoryForDevice(deviceIdRef: String) = DomainResult.Success(emptyList<DeviceBindingHistory>())
                override fun observeBindingHistoryForDevice(deviceIdRef: String) = flowOf(emptyList<DeviceBindingHistory>())
                override fun observeAllBindingHistory() = flowOf(emptyList<DeviceBindingHistory>())
                override suspend fun countBindingHistory() = DomainResult.Success(0)
                override suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String) = DomainResult.Success(0)
                override suspend fun deleteOwnBindingHistory(deviceIdRef: String) = DomainResult.Success(0)
                override suspend fun deleteById(id: String) = DomainResult.Success(Unit)
            }
            val plan = Plan(
                id = "plan-ui",
                planId = "POS_PRO",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Pro",
                priceAmount = 150_000L,
                currency = "IDR",
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = 2,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            val entitlement = PlanEntitlement("ent-ui", plan.id, "pos.sales", "true", issuedAtMs)
            planRepo = object : PlanRepository {
                override suspend fun createPlan(plan: Plan) = DomainResult.Success(Unit)
                override suspend fun getById(id: String) = DomainResult.Success(plan.takeIf { it.id == id })
                override suspend fun getByPlanId(planId: String) = DomainResult.Success(plan.takeIf { it.planId == planId })
                override fun observeAllPlans() = flowOf(listOf(plan))
                override suspend fun countPlans() = DomainResult.Success(1)
                override suspend fun addEntitlement(entitlement: PlanEntitlement) = DomainResult.Success(Unit)
                override suspend fun getEntitlementById(id: String) = DomainResult.Success(null)
                override suspend fun getEntitlementsByPlan(planIdRef: String) = DomainResult.Success(listOf(entitlement))
                override fun observeEntitlementsByPlan(planIdRef: String) = flowOf(listOf(entitlement))
                override suspend fun countEntitlements() = DomainResult.Success(1)
            }
            val subscription = Subscription(
                id = "sub-ui",
                subscriptionId = "SUB-UI-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                planIdRef = plan.id,
                status = SubscriptionStatus.ACTIVE,
                startedAt = issuedAtMs,
                validUntil = issuedAtMs + 86_400_000L * 30L,
                graceUntil = issuedAtMs + 86_400_000L * 37L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            subRepo = object : SubscriptionRepository {
                override suspend fun create(subscription: Subscription) = DomainResult.Success(Unit)
                override suspend fun getBySubscriptionId(subscriptionId: String) = DomainResult.Success(subscription)
                override suspend fun getByProductAndTenant(productId: String, tenantId: String) = DomainResult.Success(listOf(subscription))
                override fun observeAll() = flowOf(listOf(subscription))
                override suspend fun count() = DomainResult.Success(1)
            }
            val verifiedPayment = Payment(
                id = "pay-ui",
                paymentId = "PAY-UI-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                amount = 150_000L,
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "TRF-UI-1",
                proofUri = "content://proof/ui-1",
                paidAt = issuedAtMs,
                status = PaymentStatus.VERIFIED,
                verifiedAt = issuedAtMs,
                verificationNote = "Terverifikasi",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            val paymentAllocation = PaymentAllocation(
                id = "alloc-ui",
                paymentIdRef = verifiedPayment.id,
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = subscription.id,
                allocatedAmount = 150_000L,
                createdAt = issuedAtMs,
            )
            paymentRepo = object : PaymentRepository {
                override suspend fun recordPayment(payment: Payment) = DomainResult.Success(Unit)
                override suspend fun getById(id: String) = DomainResult.Success(verifiedPayment.takeIf { it.id == id })
                override suspend fun getByPaymentId(paymentId: String) = DomainResult.Success(verifiedPayment.takeIf { it.paymentId == paymentId })
                override fun observeAllPayments() = flowOf(listOf(verifiedPayment))
                override suspend fun countPayments() = DomainResult.Success(1)
                override suspend fun createAllocation(allocation: PaymentAllocation) = DomainResult.Success(Unit)
                override suspend fun getAllocationById(id: String) = DomainResult.Success(paymentAllocation.takeIf { it.id == id })
                override fun observeAllocationsByPayment(paymentIdRef: String) = flowOf(listOf(paymentAllocation).filter { it.paymentIdRef == paymentIdRef })
                override suspend fun getAllocationsByPayment(paymentIdRef: String) = DomainResult.Success(listOf(paymentAllocation).filter { it.paymentIdRef == paymentIdRef })
                override suspend fun getAllocationsByTarget(targetType: PaymentAllocationTargetType, targetId: String) =
                    DomainResult.Success(listOf(paymentAllocation).filter { it.targetType == targetType && it.targetId == targetId })
                override suspend fun countAllocations() = DomainResult.Success(1)
            }

            val issueUseCase = IssuePosQrResponseUseCase(
                multiProductQrParser = parser,
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                subscriptionRepository = subRepo,
                planRepository = planRepo,
                licenseRepository = licenseRepo,
                signingKeyRepository = keyRepo,
                adminSecurityStateRepository = secRepo,
                signingService = signingService,
                posTrustedKeyProvisioningGate = trustedGate,
                auditService = auditService,
                transactionRunner = txRunner,
                qrClock = clock,
                paymentRepository = paymentRepo,
            )
            val unlockUseCase = UnlockAdministratorUseCase(
                securityStateRepository = secRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                pinSecurityPolicy = pinPolicy,
            )
            val verifyReauthUseCase = VerifyReauthenticationUseCase(unlockUseCase, pinPolicy)
            val authManager = AdministratorAuthManager()

            this.issuer = issueUseCase
            this.verifier = verifyReauthUseCase
            this.manager = authManager
        }

        fun createViewModel(): QrScannerViewModel = QrScannerViewModel(
            parseQrRequestUseCase = ParseQrRequestUseCase(parser),
            issuePosQrResponseUseCase = issuer,
            verifyReauthenticationUseCase = verifier,
            authManager = manager,
            workDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
        )

        private fun encodePem(encoded: ByteArray): String {
            val b64 = Base64.getEncoder().encodeToString(encoded).chunked(64).joinToString("\n")
            return "-----BEGIN PUBLIC KEY-----\n$b64\n-----END PUBLIC KEY-----"
        }
    }

    private class FakeEcSigningService(private val kp: KeyPair) : SigningService {
        var failNextSign = false
        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
        override fun isKeyAvailable(keystoreAlias: String): Boolean = true
        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "pending"))

        override fun signPosCanonicalResponse(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> {
            if (failNextSign) {
                failNextSign = false
                return DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Signing error simulated"))
            }
            val sig = Signature.getInstance("SHA256withECDSA").apply {
                initSign(kp.private)
                update(canonicalPayload)
            }.sign()
            return DomainResult.Success(
                SigningPayloadResult(
                    keyId = keyId,
                    signatureBase64 = Base64.getUrlEncoder().withoutPadding().encodeToString(sig),
                    algorithm = "ECDSA_P256",
                    digestAlgorithm = "SHA256withECDSA",
                ),
            )
        }

        override fun verifyRootAuthorization(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> = error("unused")
        override fun activateNewAdministratorKey(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<PublicKeyExport> = error("unused")
        override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    private class FakeLicenseRepo : LicenseRepository {
        val licenses = linkedMapOf<String, LicenseRecord>()
        val requests = linkedMapOf<String, IssuanceRequest>()
        override suspend fun recordLicense(license: LicenseRecord) = DomainResult.Success(Unit).also { licenses[license.id] = license }
        override suspend fun getLicenseById(id: String) = DomainResult.Success(licenses[id])
        override suspend fun getByLicenseId(licenseId: String) = DomainResult.Success(licenses.values.firstOrNull { it.licenseId == licenseId })
        override suspend fun getMaxSequenceForBinding(productId: String, tenantId: String, deviceIdRef: String) =
            DomainResult.Success(licenses.values.maxOfOrNull { it.licenseSequence } ?: 0L)
        override fun observeAllLicenses() = flowOf(licenses.values.toList())
        override suspend fun countLicenses() = DomainResult.Success(licenses.size)
        override suspend fun countLicensesForDevice(deviceIdRef: String) =
            DomainResult.Success(licenses.values.count { it.deviceIdRef == deviceIdRef })
        override suspend fun recordIssuanceRequest(request: IssuanceRequest) =
            DomainResult.Success(Unit).also { requests["${request.productId}|${request.requestId}"] = request }
        override suspend fun getIssuanceRequest(productId: String, requestId: String) =
            DomainResult.Success(requests["$productId|$requestId"])
        override fun observeAllIssuanceRequests() = flowOf(requests.values.toList())
        override suspend fun countIssuanceRequests() = DomainResult.Success(requests.size)
    }
}
