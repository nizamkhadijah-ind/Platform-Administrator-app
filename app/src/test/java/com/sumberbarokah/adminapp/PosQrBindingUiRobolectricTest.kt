package com.sumberbarokah.adminapp

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosV2QrParser
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.core.security.PendingPosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditEvent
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
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceFromQrUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequestUseCase
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerScreen
import com.sumberbarokah.adminapp.feature.qrissuer.QrScannerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
class PosQrBindingUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_735_000_100_000L
    private val issuedAtMs = 1_735_000_000_000L
    private val expiresAtMs = 1_735_000_600_000L
    private val requestId = "11111111-2222-4333-8444-555555555555"
    private val posTenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val posDeviceId = "pos-dev-01"
    private val fingerprint = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val challengeB64 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { idx -> (idx + 7).toByte() })

    private fun posWire(
        requestId: String = this.requestId,
        challengeId: String = challengeB64,
    ): String = PosV2QrTestFactory.create(
        requestId = requestId,
        challengeId = challengeId,
        issuedAtEpochMs = issuedAtMs,
        expiresAtEpochMs = expiresAtMs,
        tenantId = posTenantId,
        deviceId = posDeviceId,
        deviceFingerprint = fingerprint,
        requestType = "REGISTER_TENANT",
        currentSequence = 0L,
    )

    private fun laundryWire(): String = LaundryQrParser.encodeToWire(
        requestId = requestId,
        challengeId = challengeB64,
        issuedAtEpochMs = issuedAtMs.toString(),
        expiresAtEpochMs = expiresAtMs.toString(),
        tenantId = posTenantId,
        deviceId = "dev-0123456789abcdef",
        deviceFingerprint = fingerprint,
    )

    private fun grantCameraPermission() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
    }

    @Test
    fun bindTenantAndDeviceFromQr_displaysCentralBusinessId_andRespectsTrustedKeyBlocker() {
        grantCameraPermission()
        val harness = UiBindingHarness(trustedGate = PendingPosTrustedKeyProvisioningGate())
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(viewModel = viewModel, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()
        viewModel.retryCamera()

        assertTrue(viewModel.onQrScanned(posWire()))
        composeRule.waitForIdle()

        // 1. Kartu binding muncul, belum terdaftar, tanpa form bebas tenant_id / device_id.
        composeRule.onNodeWithTag("qr_pos_binding_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_pos_binding_tenant_id").assertTextContains(posTenantId, substring = true)
        composeRule.onNodeWithTag("qr_pos_binding_device_id").assertTextContains(posDeviceId, substring = true)
        composeRule.onNodeWithTag("qr_pos_bind_button").performScrollTo().assertIsDisplayed()

        // 2. Operator wajib mencocokkan kode POS dan Admin sebelum binding.
        composeRule.onNodeWithTag("qr_pos_pairing_confirm_checkbox").performScrollTo().performClick()
        // Masukkan nama outlet opsional lalu bind tenant + device.
        composeRule.onNodeWithTag("qr_pos_tenant_display_name_input").performScrollTo().performTextInput("Outlet Mawar")
        composeRule.onNodeWithTag("qr_pos_bind_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        val savedTenant = harness.tenantRepo.tenants.values.single()
        assertEquals(posTenantId, savedTenant.tenantId)
        assertNotEquals(posTenantId, savedTenant.id)
        composeRule.onNodeWithTag("qr_summary_central_business_id").performScrollTo().assertTextContains(savedTenant.id, substring = true)
        composeRule.onNodeWithTag("qr_pos_binding_central_id").performScrollTo().assertTextContains(savedTenant.id, substring = true)
        composeRule.onNodeWithTag("qr_pos_binding_device_status").performScrollTo().assertTextContains(DeviceStatus.PENDING.name, substring = true)

        // 3. Trusted key gate belum terprovision -> bagian issuance tetap terblokir tanpa crash.
        composeRule.onNodeWithTag("qr_pos_blocked_card").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("qr_issue_pos_button").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun bindThenAuthorizeWithPinThenIssue_worksEndToEnd_andRevokedOrLaundryStaysBlocked() {
        grantCameraPermission()
        val harness = UiBindingHarness()
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                QrScannerScreen(viewModel = viewModel, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()
        viewModel.retryCamera()

        // 1. Bind baru, lalu simulasikan langganan POS aktif agar perangkat PENDING dapat diotorisasi di UI.
        assertTrue(viewModel.onQrScanned(posWire()))
        composeRule.waitForIdle()
        harness.seedActiveSubscriptionForPosTenant()
        composeRule.onNodeWithTag("qr_pos_pairing_confirm_checkbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("qr_pos_bind_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("qr_pos_authorize_device_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_pos_device_auth_pin_input").performTextInput("246810")
        composeRule.onNodeWithTag("qr_pos_device_auth_confirm_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("qr_pos_binding_active_badge").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_pos_ready_card").performScrollTo().assertIsDisplayed()

        // 2. Terbitkan QR Response POS.
        composeRule.onNodeWithTag("qr_issue_pos_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_pos_reauth_pin_input").performTextInput("246810")
        composeRule.onNodeWithTag("qr_pos_reauth_confirm_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_pos_issued_card").performScrollTo().assertIsDisplayed()
        assertNotNull(viewModel.uiState.value.posIssuedQr)

        // 3. Pindai Laundry -> tetap pratinjau saja tanpa tombol registrasi/binding/otorisasi/terbit.
        viewModel.rescan()
        composeRule.waitForIdle()
        viewModel.retryCamera()
        assertTrue(viewModel.onQrScanned(laundryWire()))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_adapter_boundary_notice").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("qr_pos_binding_card").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("qr_pos_bind_button").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Terbitkan", substring = true).fetchSemanticsNodes().isEmpty())

        // 4. Device REVOKED -> munculkan error card terblokir tanpa auto-aktivasi.
        viewModel.rescan()
        composeRule.waitForIdle()
        viewModel.retryCamera()
        val devKey = harness.deviceRepo.devices.keys.single()
        harness.deviceRepo.devices[devKey] = harness.deviceRepo.devices.getValue(devKey).copy(status = DeviceStatus.REVOKED)
        val revokedRequestId = "33333333-4444-4555-8666-777777777777"
        val revokedChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 91 })
        assertTrue(viewModel.onQrScanned(posWire(requestId = revokedRequestId, challengeId = revokedChallenge)))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_pos_binding_error_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("qr_pos_binding_error_code").assertTextContains(DomainErrorCode.DEVICE_NOT_AUTHORIZED.name, substring = true)
    }

    private inner class UiBindingHarness(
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
        val tenantRepo = FakeTenantRepo()
        val deviceRepo = FakeDeviceRepo()
        private val subRepo = FakeSubscriptionRepo()
        private val planRepo = FakePlanRepo()
        private val licenseRepo = FakeLicenseRepo()
        private val paymentRepo = FakePaymentRepo()
        private val productRepo: ProductRepository
        private val auditRepo = FakeAuditRepo()
        private val txRunner = object : TransactionRunner {
            override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> = block()
        }
        private val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs })
        private val binder: BindPosTenantAndDeviceFromQrUseCase
        private val authorizer: AuthorizeDeviceUseCase
        private val issuer: IssuePosQrResponseUseCase
        private val verifier: VerifyReauthenticationUseCase
        private val manager: AdministratorAuthManager

        init {
            val hash = pinPolicy.createVerifier("246810".toCharArray())
            val pem = "-----BEGIN PUBLIC KEY-----\n" +
                Base64.getEncoder().encodeToString(kp.public.encoded).chunked(64).joinToString("\n") +
                "\n-----END PUBLIC KEY-----"
            val key = SigningKey(
                id = "k-1",
                keyId = "adm-pos-ui-1",
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = "ECDSA_P256",
                publicKeyPem = pem,
                publicKeyFingerprint = MessageDigest.getInstance("SHA-256").digest(kp.public.encoded).joinToString("") { "%02x".format(it) },
                keystoreAlias = "alias-ui-1",
                status = SigningKeyStatus.ACTIVE,
                validFrom = issuedAtMs,
                validUntil = null,
                rootCertificate = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            val keyRepo = object : SigningKeyRepository {
                override suspend fun saveMetadata(signingKey: SigningKey) = DomainResult.Success(Unit)
                override suspend fun updateMetadata(signingKey: SigningKey) = DomainResult.Success(Unit)
                override suspend fun getByKeyId(keyId: String) = DomainResult.Success(key.takeIf { it.keyId == keyId })
                override suspend fun getByStatus(status: SigningKeyStatus) = DomainResult.Success(listOf(key))
                override fun observeAll() = flowOf(listOf(key))
                override suspend fun count() = DomainResult.Success(1)
            }
            val secState = AdminSecurityState(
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
            val secRepo = object : AdminSecurityStateRepository {
                var current = secState
                override suspend fun initialize(state: AdminSecurityState) = DomainResult.Success(Unit)
                override suspend fun update(state: AdminSecurityState) = DomainResult.Success(Unit).also { current = state }
                override suspend fun getSingleton() = DomainResult.Success(current)
                override fun observeSingleton(): Flow<AdminSecurityState?> = MutableStateFlow(current)
                override suspend fun count() = DomainResult.Success(1)
            }
            val posProd = Product(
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
                override suspend fun getById(id: String) = DomainResult.Success(posProd.takeIf { it.id == id })
                override suspend fun getByProductId(productId: String) = DomainResult.Success(posProd.takeIf { it.productId == productId })
                override fun observeByProductId(productId: String) = flowOf(posProd)
                override fun observeAll() = flowOf(listOf(posProd))
                override suspend fun count() = DomainResult.Success(1)
                override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts(0, 0, 0, 0))
            }

            val createOrResolveTenant = CreateOrResolveTenantFromProductRequestUseCase(productRepo, tenantRepo, auditService, txRunner, clockEpochMs = { nowMs })
            val registerOrResolveDevice = RegisterOrResolveDeviceUseCase(productRepo, tenantRepo, deviceRepo, auditService, txRunner, clockEpochMs = { nowMs })
            binder = BindPosTenantAndDeviceFromQrUseCase(
                multiProductQrParser = parser,
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                subscriptionRepository = subRepo,
                planRepository = planRepo,
                licenseRepository = licenseRepo,
                createOrResolveTenantUseCase = createOrResolveTenant,
                registerOrResolveDeviceUseCase = registerOrResolveDevice,
                auditService = auditService,
                transactionRunner = txRunner,
                qrClock = clock,
            )
            authorizer = AuthorizeDeviceUseCase(productRepo, tenantRepo, deviceRepo, subRepo, planRepo, auditService, txRunner, clockEpochMs = { nowMs })
            issuer = IssuePosQrResponseUseCase(
                multiProductQrParser = parser,
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                subscriptionRepository = subRepo,
                planRepository = planRepo,
                licenseRepository = licenseRepo,
                signingKeyRepository = keyRepo,
                adminSecurityStateRepository = secRepo,
                signingService = FakeEcSigningService(kp),
                posTrustedKeyProvisioningGate = trustedGate,
                auditService = auditService,
                transactionRunner = txRunner,
                qrClock = clock,
                reauthClockEpochMs = { nowMs },
                paymentRepository = paymentRepo,
            )
            val unlock = UnlockAdministratorUseCase(secRepo, auditService, txRunner, pinPolicy, clockEpochMs = { nowMs })
            verifier = VerifyReauthenticationUseCase(unlock, pinPolicy)
            manager = AdministratorAuthManager()
        }

        fun seedActiveSubscriptionForPosTenant() {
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
            planRepo.plans[plan.id] = plan
            planRepo.entitlements[plan.id] = listOf(PlanEntitlement("e-ui", plan.id, "pos.sales", "true", issuedAtMs))
            subRepo.subs["sub-ui"] = Subscription(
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
            paymentRepo.payments["pay-ui"] = Payment(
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
            paymentRepo.allocations += PaymentAllocation(
                id = "alloc-ui",
                paymentIdRef = "pay-ui",
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-ui",
                allocatedAmount = 150_000L,
                createdAt = issuedAtMs,
            )
        }

        fun createViewModel(): QrScannerViewModel = QrScannerViewModel(
            parseQrRequestUseCase = ParseQrRequestUseCase(parser),
            bindPosTenantAndDeviceFromQrUseCase = binder,
            authorizeDeviceUseCase = authorizer,
            issuePosQrResponseUseCase = issuer,
            verifyReauthenticationUseCase = verifier,
            authManager = manager,
            workDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    private class FakeEcSigningService(private val kp: KeyPair) : SigningService {
        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
        override fun isKeyAvailable(keystoreAlias: String): Boolean = true
        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "pending"))
        override fun signPosCanonicalResponse(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> {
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

    private class FakeTenantRepo : TenantRepository {
        val tenants = linkedMapOf<String, Tenant>()
        override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit).also { tenants[tenant.id] = tenant }
        override suspend fun insertIgnore(tenant: Tenant) = DomainResult.Success(true).also { tenants[tenant.id] = tenant }
        override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit).also { tenants[tenant.id] = tenant }
        override suspend fun getById(id: String) = DomainResult.Success(tenants[id])
        override suspend fun getByTenantId(tenantId: String) = DomainResult.Success(tenants.values.firstOrNull { it.tenantId == tenantId })
        override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
            DomainResult.Success(tenants.values.firstOrNull { it.productId == productId && it.tenantId == tenantId })
        override fun observeById(id: String) = flowOf(tenants[id])
        override fun observeAll() = flowOf(tenants.values.toList())
        override suspend fun count() = DomainResult.Success(tenants.size)
        override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts(0, 0, 0, 0, 0))
    }

    private class FakeDeviceRepo : DeviceRepository {
        val devices = linkedMapOf<String, Device>()
        val histories = mutableListOf<DeviceBindingHistory>()
        override suspend fun create(device: Device) = DomainResult.Success(Unit).also { devices[device.id] = device }
        override suspend fun insertIgnore(device: Device) = DomainResult.Success(true).also { devices[device.id] = device }
        override suspend fun update(device: Device) = DomainResult.Success(Unit).also { devices[device.id] = device }
        override suspend fun getById(id: String) = DomainResult.Success(devices[id])
        override suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String) =
            DomainResult.Success(devices.values.firstOrNull { it.productId == productId && it.tenantId == tenantId && it.deviceId == deviceId })
        override suspend fun getAllByDeviceId(deviceId: String) = DomainResult.Success(devices.values.filter { it.deviceId == deviceId })
        override suspend fun getByTenant(productId: String, tenantId: String) = DomainResult.Success(devices.values.filter { it.productId == productId && it.tenantId == tenantId })
        override suspend fun countActiveByBinding(productId: String, tenantId: String) =
            DomainResult.Success(devices.values.count { it.productId == productId && it.tenantId == tenantId && it.status == DeviceStatus.ACTIVE })
        override fun observeById(id: String) = flowOf(devices[id])
        override fun observeAll() = flowOf(devices.values.toList())
        override suspend fun count() = DomainResult.Success(devices.size)
        override suspend fun recordBindingHistory(history: DeviceBindingHistory) = DomainResult.Success(Unit).also { histories += history }
        override suspend fun getBindingHistoryById(id: String) = DomainResult.Success(histories.firstOrNull { it.id == id })
        override suspend fun getBindingHistoryForDevice(deviceIdRef: String) = DomainResult.Success(histories.filter { it.deviceIdRef == deviceIdRef })
        override fun observeBindingHistoryForDevice(deviceIdRef: String) = flowOf(histories.toList())
        override fun observeAllBindingHistory() = flowOf(histories.toList())
        override suspend fun countBindingHistory() = DomainResult.Success(histories.size)
        override suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String) =
            DomainResult.Success(histories.count { it.relatedDeviceIdRef == deviceIdRef && it.deviceIdRef != deviceIdRef })
        override suspend fun deleteOwnBindingHistory(deviceIdRef: String) =
            DomainResult.Success(histories.count { it.deviceIdRef == deviceIdRef }.also { histories.removeAll { h -> h.deviceIdRef == deviceIdRef } })
        override suspend fun deleteById(id: String) =
            if (devices.remove(id) != null) DomainResult.Success(Unit) else DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "missing"))
    }

    private class FakeSubscriptionRepo : SubscriptionRepository {
        val subs = linkedMapOf<String, Subscription>()
        override suspend fun create(subscription: Subscription) = DomainResult.Success(Unit).also { subs[subscription.id] = subscription }
        override suspend fun getBySubscriptionId(subscriptionId: String) = DomainResult.Success(subs.values.firstOrNull { it.subscriptionId == subscriptionId })
        override suspend fun getByProductAndTenant(productId: String, tenantId: String) =
            DomainResult.Success(subs.values.filter { it.productId == productId && it.tenantId == tenantId })
        override fun observeAll() = flowOf(subs.values.toList())
        override suspend fun count() = DomainResult.Success(subs.size)
    }

    private class FakePlanRepo : PlanRepository {
        val plans = linkedMapOf<String, Plan>()
        val entitlements = linkedMapOf<String, List<PlanEntitlement>>()
        override suspend fun createPlan(plan: Plan) = DomainResult.Success(Unit).also { plans[plan.id] = plan }
        override suspend fun getById(id: String) = DomainResult.Success(plans[id])
        override suspend fun getByPlanId(planId: String) = DomainResult.Success(plans.values.firstOrNull { it.planId == planId })
        override fun observeAllPlans() = flowOf(plans.values.toList())
        override suspend fun countPlans() = DomainResult.Success(plans.size)
        override suspend fun addEntitlement(entitlement: PlanEntitlement) = DomainResult.Success(Unit)
        override suspend fun getEntitlementById(id: String) = DomainResult.Success(null)
        override suspend fun getEntitlementsByPlan(planIdRef: String) = DomainResult.Success(entitlements[planIdRef].orEmpty())
        override fun observeEntitlementsByPlan(planIdRef: String) = flowOf(entitlements[planIdRef].orEmpty())
        override suspend fun countEntitlements() = DomainResult.Success(entitlements.values.sumOf { it.size })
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
        override suspend fun recordIssuanceRequest(request: IssuanceRequest) = DomainResult.Success(Unit).also { requests["${request.productId}|${request.requestId}"] = request }
        override suspend fun getIssuanceRequest(productId: String, requestId: String) = DomainResult.Success(requests["$productId|$requestId"])
        override fun observeAllIssuanceRequests() = flowOf(requests.values.toList())
        override suspend fun countIssuanceRequests() = DomainResult.Success(requests.size)
    }

    private class FakeAuditRepo : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        override suspend fun append(event: AuditEvent) = DomainResult.Success(Unit).also { events += event }
        override suspend fun getByEventId(eventId: String) = DomainResult.Success(events.firstOrNull { it.eventId == eventId })
        override suspend fun getLatestEvent() = DomainResult.Success(events.lastOrNull())
        override suspend fun query(filter: AuditQueryFilter) = DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))
        override fun observeAll() = flowOf(events.toList())
        override suspend fun count() = DomainResult.Success(events.size)
    }

    private class FakePaymentRepo : PaymentRepository {
        val payments = linkedMapOf<String, Payment>()
        val allocations = mutableListOf<PaymentAllocation>()
        override suspend fun recordPayment(payment: Payment) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(payments[id])
        override suspend fun getByPaymentId(paymentId: String) =
            DomainResult.Success(payments.values.firstOrNull { it.paymentId == paymentId })
        override fun observeAllPayments() = flowOf(payments.values.toList())
        override suspend fun countPayments() = DomainResult.Success(payments.size)
        override suspend fun createAllocation(allocation: PaymentAllocation) = DomainResult.Success(Unit)
        override suspend fun getAllocationById(id: String) = DomainResult.Success(allocations.firstOrNull { it.id == id })
        override fun observeAllocationsByPayment(paymentIdRef: String) =
            flowOf(allocations.filter { it.paymentIdRef == paymentIdRef })
        override suspend fun getAllocationsByPayment(paymentIdRef: String) =
            DomainResult.Success(allocations.filter { it.paymentIdRef == paymentIdRef })
        override suspend fun getAllocationsByTarget(targetType: PaymentAllocationTargetType, targetId: String) =
            DomainResult.Success(allocations.filter { it.targetType == targetType && it.targetId == targetId })
        override suspend fun countAllocations() = DomainResult.Success(allocations.size)
    }
}
