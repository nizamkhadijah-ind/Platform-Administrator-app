package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.PosCatalogMetadata
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseDecodeOutcome
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.adapter.AdapterIssuanceContext
import com.sumberbarokah.adminapp.core.qr.adapter.LaundryAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.PosParfumAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.ProductAdapterRegistry
import com.sumberbarokah.adminapp.core.security.PendingPosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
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
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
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
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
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
import com.sumberbarokah.adminapp.domain.service.LicenseCore
import com.sumberbarokah.adminapp.domain.service.LicenseIssuanceCommand
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.license.GetLicenseHistoryRequest
import com.sumberbarokah.adminapp.domain.usecase.license.GetLicenseHistoryUseCase
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseAuditActions
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseModerationAction
import com.sumberbarokah.adminapp.domain.usecase.license.SuspendOrRevokeLicenseRequest
import com.sumberbarokah.adminapp.domain.usecase.license.SuspendOrRevokeLicenseUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class LicenseCoreUnitTest {

    private val nowMs = 1_735_000_100_000L
    private val issuedAtMs = 1_735_000_000_000L
    private val expiresAtMs = 1_735_000_600_000L
    private val reqId1 = "11111111-2222-4333-8444-555555555555"
    private val reqId2 = "22222222-3333-4444-8555-666666666666"
    private val posTenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val centralBusinessId = "cbid-internal-uuid-999999999999"
    private val posDeviceId = "pos-dev-01"
    private val deviceFp = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val chal1 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { i -> (i + 3).toByte() })
    private val chal2 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { i -> (i + 17).toByte() })

    private fun posWire(
        requestId: String = reqId1,
        challengeId: String = chal1,
        seq: Long = 0L,
        tenantId: String = posTenantId,
        deviceId: String = posDeviceId,
        expMs: Long = expiresAtMs,
    ): String = PosLegacyQrParser.encodeToWire(
        requestId = requestId,
        challengeId = challengeId,
        issuedAtEpochMs = issuedAtMs.toString(),
        expiresAtEpochMs = expMs.toString(),
        productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
        tenantId = tenantId,
        deviceId = deviceId,
        deviceFingerprint = deviceFp,
        requestType = "LICENSE_REFRESH",
        currentSequence = seq.toString(),
    )

    private fun proof(now: Long = nowMs): ReauthenticationProof =
        ReauthenticationProof(verifiedAtEpochMs = now - 1_000L, expiresAtEpochMs = now + 60_000L)

    @Test
    fun productAdapterRegistry_andLaundryAdapter_enforceStrictFailClosedBoundary() {
        val posAdapter = PosParfumAdapter(
            object : PosTrustedKeyProvisioningGate {
                override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
            },
        )
        val laundryAdapter = LaundryAdapter()
        val registry = ProductAdapterRegistry(posAdapter, laundryAdapter)

        assertTrue(posAdapter.isEnabled())
        assertEquals(PlatformProductIds.POS_PARFUM, posAdapter.productId)
        assertEquals(QrProtocol.POS_LEGACY_V1, posAdapter.protocol)

        assertFalse(laundryAdapter.isEnabled())
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, laundryAdapter.integrationStatus)
        assertEquals(PlatformProductIds.LAUNDRY_MANAGEMENT, laundryAdapter.productId)
        assertEquals(QrProtocol.LAUNDRY_V1, laundryAdapter.protocol)

        val clock = QrClock { nowMs }
        val posParsed = PosLegacyQrParser(clock).parse(posWire())
        assertTrue(posParsed is com.sumberbarokah.adminapp.core.qr.QrParseOutcome.Valid)
        val posReq = (posParsed as com.sumberbarokah.adminapp.core.qr.QrParseOutcome.Valid).request
        assertTrue(registry.resolveForRequest(posReq) is DomainResult.Success)

        val laundryWire = LaundryQrParser.encodeToWire(
            requestId = reqId1,
            challengeId = chal1,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            tenantId = posTenantId,
            deviceId = "dev-${deviceFp.substring(0, 16)}",
            deviceFingerprint = deviceFp,
        )
        val laundryParsed = LaundryQrParser(clock).parse(laundryWire)
        assertTrue(laundryParsed is com.sumberbarokah.adminapp.core.qr.QrParseOutcome.Valid)
        val laundryReq = (laundryParsed as com.sumberbarokah.adminapp.core.qr.QrParseOutcome.Valid).request
        val resolvedLaundry = registry.resolveForRequest(laundryReq)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, resolvedLaundry.errorOrNull()?.code)

        // Mismatch protocol on request must reject with BINDING_MISMATCH
        val forgedMismatchReq = posReq.copy(canonicalProductId = PlatformProductIds.LAUNDRY_MANAGEMENT)
        assertEquals(DomainErrorCode.BINDING_MISMATCH, registry.resolveForRequest(forgedMismatchReq).errorOrNull()?.code)

        // All LaundryAdapter methods stay DISABLED_PENDING_CONTRACT -> ADAPTER_UNAVAILABLE
        val env = CoreTestEnv()
        env.seedFixture()
        val dummyProduct = env.productRepo.products.getValue(PlatformProductIds.POS_PARFUM)
        val dummyTenant = env.tenantRepo.tenants.getValue(posTenantId)
        val dummyDevice = env.deviceRepo.devices.getValue("dev-1")
        val dummySub = env.subRepo.subs.getValue("sub-1")
        val dummyPlan = env.planRepo.plans.getValue("plan-1")

        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, laundryAdapter.validateProductBinding(dummyProduct, dummyTenant).errorOrNull()?.code)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, laundryAdapter.verifyTrustedKeyProvisioning(env.activeKey).errorOrNull()?.code)
        assertEquals(
            DomainErrorCode.ADAPTER_UNAVAILABLE,
            laundryAdapter.buildCanonicalResponsePayload(
                AdapterIssuanceContext(
                    request = laundryReq,
                    responseId = "res-1",
                    licenseId = "lic-1",
                    product = dummyProduct,
                    tenant = dummyTenant,
                    device = dummyDevice,
                    subscription = dummySub,
                    plan = dummyPlan,
                    normalizedEntitlements = emptyList(),
                    issuedAtEpochMs = nowMs,
                    validFromEpochMs = issuedAtMs,
                    validUntilEpochMs = expiresAtMs,
                    sequenceNumber = 1L,
                    keyId = env.activeKey.keyId,
                ),
            ).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.ADAPTER_UNAVAILABLE,
            laundryAdapter.signCanonicalResponse(env.signingService, env.activeKey.keyId, env.activeKey.keystoreAlias!!, byteArrayOf(1)).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.ADAPTER_UNAVAILABLE,
            laundryAdapter.encodeAndVerifyWireResponse(byteArrayOf(1), "sig", env.activeKey.publicKeyPem).errorOrNull()?.code,
        )
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, laundryAdapter.reconcileCreditConsumptionStub().errorOrNull()?.code)
    }

    @Test
    fun eligibilityGuards_enforceDeviceLimit_tenantStatus_model_subStatus_andKeyReadiness() = runBlocking {
        // 1. max_devices exceeded -> CONFLICT
        val overLimitEnv = CoreTestEnv()
        overLimitEnv.seedFixture(maxDevices = 1, activeDevicesCount = 2)
        val overLimitRes = overLimitEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof()))
        assertEquals(DomainErrorCode.CONFLICT, overLimitRes.errorOrNull()?.code)
        assertTrue(overLimitEnv.licenseRepo.licenses.isEmpty())

        // 2. max_devices missing/null on plan & entitlements -> VALIDATION_ERROR (fail-closed)
        val noLimitEnv = CoreTestEnv()
        noLimitEnv.seedFixture(maxDevices = null, activeDevicesCount = 1)
        val noLimitRes = noLimitEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof()))
        assertEquals(DomainErrorCode.VALIDATION_ERROR, noLimitRes.errorOrNull()?.code)

        // 3. max_devices configured via PlanEntitlement max_devices passes when activeDevicesCount <= maxDevices
        val entLimitEnv = CoreTestEnv()
        entLimitEnv.seedFixture(
            maxDevices = null,
            activeDevicesCount = 2,
            extraEntitlements = listOf(PlanEntitlement("pe-max", "plan-1", "max_devices", "2", issuedAtMs)),
        )
        val entLimitRes = entLimitEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof()))
        assertTrue(entLimitRes is DomainResult.Success)

        // 4. Inactive product -> PRODUCT_DISABLED
        val inactiveProdEnv = CoreTestEnv()
        inactiveProdEnv.seedFixture(productStatus = ProductStatus.INACTIVE)
        assertEquals(
            DomainErrorCode.PRODUCT_DISABLED,
            inactiveProdEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof())).errorOrNull()?.code,
        )

        // 5. Suspended tenant -> CONFLICT
        val suspTenantEnv = CoreTestEnv()
        suspTenantEnv.seedFixture(tenantStatus = TenantStatus.SUSPENDED)
        assertEquals(
            DomainErrorCode.CONFLICT,
            suspTenantEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof())).errorOrNull()?.code,
        )

        // 6. PERFUME_PARTNER_CREDIT tenant on POS_PARFUM -> VALIDATION_ERROR (pemisahan model pelanggan)
        val wrongModelEnv = CoreTestEnv()
        wrongModelEnv.seedFixture(customerModel = CustomerModel.PERFUME_PARTNER_CREDIT)
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            wrongModelEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof())).errorOrNull()?.code,
        )

        // 7. Expired subscription -> SUBSCRIPTION_INACTIVE
        val expSubEnv = CoreTestEnv()
        expSubEnv.seedFixture(subValidUntil = nowMs - 1L, subGraceUntil = nowMs - 1L)
        assertEquals(
            DomainErrorCode.SUBSCRIPTION_INACTIVE,
            expSubEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof())).errorOrNull()?.code,
        )

        // 8. GRACE subscription within graceUntil -> SUCCEEDS
        val graceEnv = CoreTestEnv()
        graceEnv.seedFixture(
            subStatus = SubscriptionStatus.GRACE,
            subValidUntil = nowMs - 10_000L,
            subGraceUntil = nowMs + 86_400_000L,
        )
        val graceRes = graceEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof()))
        assertTrue(graceRes is DomainResult.Success)
        assertEquals("GRACE", (graceRes as DomainResult.Success).value.payload.subscriptionStatus)

        // 9. Revoked/missing signing key or pending gate -> SIGNING_UNAVAILABLE
        val pendingGateEnv = CoreTestEnv(trustedGate = PendingPosTrustedKeyProvisioningGate())
        pendingGateEnv.seedFixture()
        assertEquals(
            DomainErrorCode.SIGNING_UNAVAILABLE,
            pendingGateEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof())).errorOrNull()?.code,
        )

        val retiredKeyEnv = CoreTestEnv()
        retiredKeyEnv.seedFixture(signingKeyStatus = SigningKeyStatus.RETIRED)
        assertEquals(
            DomainErrorCode.SIGNING_UNAVAILABLE,
            retiredKeyEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof())).errorOrNull()?.code,
        )

        // 10. Invalid / missing ReauthenticationProof -> VALIDATION_ERROR
        val unauthEnv = CoreTestEnv()
        unauthEnv.seedFixture()
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            unauthEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), reauthProof = null)).errorOrNull()?.code,
        )
    }

    @Test
    fun paymentVerification_enforcesVerifiedStatus_andAllocationChecks() = runBlocking {
        // 1. MANUAL_PAYMENT dengan paymentRepository == null -> PAYMENT_NOT_VERIFIED (assessReadiness & issueFromQr)
        val noRepoEnv = CoreTestEnv(includePaymentRepo = false)
        noRepoEnv.seedFixture(seedVerifiedPayment = false)
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            noRepoEnv.core.assessReadiness(posWire()).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            noRepoEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof())).errorOrNull()?.code,
        )

        val env = CoreTestEnv()
        env.seedFixture(seedVerifiedPayment = false)

        val verifiedPayment = Payment(
            id = "pay-int-ok",
            paymentId = "PAY-2026-001",
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = posTenantId,
            amount = 500_000L,
            method = PaymentMethod.BANK_TRANSFER,
            referenceNumber = "TRF-001",
            proofUri = "content://proof/1",
            paidAt = issuedAtMs,
            status = PaymentStatus.VERIFIED,
            verifiedAt = issuedAtMs,
            verificationNote = "Valid",
            createdAt = issuedAtMs,
            updatedAt = issuedAtMs,
        )
        val pendingPayment = verifiedPayment.copy(
            id = "pay-int-pending",
            paymentId = "PAY-2026-002",
            status = PaymentStatus.PENDING_VERIFICATION,
            verifiedAt = null,
        )
        val rejectedPayment = verifiedPayment.copy(
            id = "pay-int-rejected",
            paymentId = "PAY-2026-003",
            status = PaymentStatus.REJECTED,
        )
        val voidedPayment = verifiedPayment.copy(
            id = "pay-int-voided",
            paymentId = "PAY-2026-004",
            status = PaymentStatus.VOIDED,
        )
        val wrongTenantPayment = verifiedPayment.copy(
            id = "pay-int-other-tenant",
            paymentId = "PAY-2026-005",
            tenantId = "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff",
        )
        env.paymentRepo.payments[verifiedPayment.id] = verifiedPayment
        env.paymentRepo.payments[pendingPayment.id] = pendingPayment
        env.paymentRepo.payments[rejectedPayment.id] = rejectedPayment
        env.paymentRepo.payments[voidedPayment.id] = voidedPayment
        env.paymentRepo.payments[wrongTenantPayment.id] = wrongTenantPayment

        // 2. MANUAL_PAYMENT tanpa alokasi & tanpa verifiedPaymentId -> PAYMENT_NOT_VERIFIED
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            env.core.assessReadiness(posWire()).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            env.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof())).errorOrNull()?.code,
        )

        // 3. Explicit PENDING_VERIFICATION / REJECTED / VOIDED -> PAYMENT_NOT_VERIFIED
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            env.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof(), verifiedPaymentId = pendingPayment.paymentId)).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            env.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof(), verifiedPaymentId = rejectedPayment.paymentId)).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            env.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof(), verifiedPaymentId = voidedPayment.paymentId)).errorOrNull()?.code,
        )

        // 4. Pembayaran milik tenant lain -> BINDING_MISMATCH
        assertEquals(
            DomainErrorCode.BINDING_MISMATCH,
            env.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof(), verifiedPaymentId = wrongTenantPayment.paymentId)).errorOrNull()?.code,
        )

        // 5. Pembayaran VERIFIED tetapi dialokasikan ke subscription lain -> BINDING_MISMATCH
        env.paymentRepo.allocations += PaymentAllocation(
            id = "alloc-other-sub",
            paymentIdRef = verifiedPayment.id,
            targetType = PaymentAllocationTargetType.SUBSCRIPTION,
            targetId = "sub-other",
            allocatedAmount = 500_000L,
            createdAt = issuedAtMs,
        )
        assertEquals(
            DomainErrorCode.BINDING_MISMATCH,
            env.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof(), verifiedPaymentId = verifiedPayment.paymentId)).errorOrNull()?.code,
        )

        // 6. Subscription dialokasikan ke pembayaran non-VERIFIED -> PAYMENT_NOT_VERIFIED
        env.paymentRepo.allocations.clear()
        env.paymentRepo.allocations += PaymentAllocation(
            id = "alloc-1",
            paymentIdRef = pendingPayment.id,
            targetType = PaymentAllocationTargetType.SUBSCRIPTION,
            targetId = "sub-1",
            allocatedAmount = 500_000L,
            createdAt = issuedAtMs,
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            env.core.assessReadiness(posWire()).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            env.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof())).errorOrNull()?.code,
        )

        // 7. Ganti alokasi dengan pembayaran VERIFIED -> sukses pada assessReadiness & issueFromQr tanpa verifiedPaymentId eksplisit
        env.paymentRepo.allocations.clear()
        env.paymentRepo.allocations += PaymentAllocation(
            id = "alloc-2",
            paymentIdRef = verifiedPayment.id,
            targetType = PaymentAllocationTargetType.SUBSCRIPTION,
            targetId = "sub-1",
            allocatedAmount = 500_000L,
            createdAt = issuedAtMs,
        )
        val readiness = env.core.assessReadiness(posWire())
        assertTrue(readiness is DomainResult.Success)
        val okRes = env.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof()))
        assertTrue(okRes is DomainResult.Success)
        val issued = (okRes as DomainResult.Success).value
        assertNotNull(issued.auditEvent)
        assertTrue(issued.auditEvent!!.metadataJson.contains(verifiedPayment.paymentId))

        // 8. Subscription DEMO / TRIAL diperbolehkan tanpa pembayaran walaupun paymentRepository == null
        val demoEnv = CoreTestEnv(includePaymentRepo = false)
        demoEnv.seedFixture(
            subStatus = SubscriptionStatus.TRIAL,
            subSource = SubscriptionSource.DEMO,
            seedVerifiedPayment = false,
        )
        val demoRes = demoEnv.core.issueFromQr(LicenseIssuanceCommand(posWire(), proof()))
        assertTrue(demoRes is DomainResult.Success)
        assertEquals("TRIAL", (demoRes as DomainResult.Success).value.payload.subscriptionStatus)
    }

    @Test
    fun idempotentRetry_runsBeforeEligibility_preservesSignature_andRejectsSuspendedRevokedSupersededOrMismatch() = runBlocking {
        val env = CoreTestEnv()
        env.seedFixture()

        val firstRes = env.core.issueFromQr(
            LicenseIssuanceCommand(
                rawQrString = posWire(requestId = reqId1, challengeId = chal1, seq = 1L),
                reauthProof = proof(),
            ),
        )
        assertTrue(firstRes is DomainResult.Success)
        val first = (firstRes as DomainResult.Success).value
        val auditCountAfterFirst = env.auditRepo.events.size

        // Mutasi state eligibility sehingga issuance BARU seharusnya gagal:
        // subscription expired, device melebihi max_devices, dan alokasi pembayaran dihapus.
        env.subRepo.subs["sub-1"] = env.subRepo.subs.getValue("sub-1").copy(
            status = SubscriptionStatus.EXPIRED,
            validUntil = nowMs - 10_000L,
            graceUntil = nowMs - 5_000L,
        )
        env.deviceRepo.activeCount = 99
        env.paymentRepo.allocations.clear()

        // Retry reqId1 HARUS tetap terdeteksi sebelum loadVerifiedContext & mengembalikan wire/signature identik.
        val readinessRetry = env.core.assessReadiness(posWire(requestId = reqId1, challengeId = chal1, seq = 1L))
        assertTrue(readinessRetry is DomainResult.Success)
        assertTrue((readinessRetry as DomainResult.Success).value.isIdempotentRetry)
        assertEquals(first.licenseRecord.licenseSequence, readinessRetry.value.nextSequence)

        val retryRes = env.core.issueFromQr(
            LicenseIssuanceCommand(
                rawQrString = posWire(requestId = reqId1, challengeId = chal1, seq = 1L),
                reauthProof = proof(),
            ),
        )
        assertTrue(retryRes is DomainResult.Success)
        val retry = (retryRes as DomainResult.Success).value
        assertTrue(retry.isIdempotentRetry)
        assertEquals(first.wireResponse, retry.wireResponse)
        assertEquals(first.signatureBase64Url, retry.signatureBase64Url)
        assertEquals(first.licenseRecord.licenseSequence, retry.licenseRecord.licenseSequence)
        assertNull(retry.auditEvent)
        assertEquals(1, env.licenseRepo.licenses.size)
        assertEquals(1, env.licenseRepo.requests.size)
        assertEquals(auditCountAfterFirst, env.auditRepo.events.size)

        // Konflik request_id sama dengan digest / device_id / tenant_id berbeda -> REPLAY_DETECTED.
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.assessReadiness(posWire(requestId = reqId1, challengeId = chal1, seq = 9L)).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.issueFromQr(LicenseIssuanceCommand(posWire(requestId = reqId1, challengeId = chal1, deviceId = "pos-dev-other", seq = 1L), proof())).errorOrNull()?.code,
        )

        // Lisensi SUSPENDED, REVOKED, maupun SUPERSEDED tidak boleh dikembalikan sebagai lisensi aktif pada retry.
        for (blockedStatus in listOf(LicenseStatus.SUSPENDED, LicenseStatus.REVOKED, LicenseStatus.SUPERSEDED)) {
            env.licenseRepo.updateLicenseStatus(first.licenseRecord.id, blockedStatus)
            assertEquals(
                DomainErrorCode.CONFLICT,
                env.core.assessReadiness(posWire(requestId = reqId1, challengeId = chal1, seq = 1L)).errorOrNull()?.code,
            )
            assertEquals(
                DomainErrorCode.CONFLICT,
                env.core.issueFromQr(LicenseIssuanceCommand(posWire(requestId = reqId1, challengeId = chal1, seq = 1L), proof())).errorOrNull()?.code,
            )
        }
    }

    @Test
    fun idempotentRetryAfterQrExpiry_succeedsForExactMatch_andRejectsUnissuedExpiredReplayOrBlockedStatuses() = runBlocking {
        val env = CoreTestEnv()
        env.seedFixture()

        val issuedWire = posWire(requestId = reqId1, challengeId = chal1, seq = 1L, expMs = expiresAtMs)
        val firstRes = env.core.issueFromQr(LicenseIssuanceCommand(issuedWire, proof(nowMs)))
        assertTrue(firstRes is DomainResult.Success)
        val first = (firstRes as DomainResult.Success).value
        val auditCountAfterFirst = env.auditRepo.events.size
        val firstResponseDigest = PosQrSignatureVerifier.sha256Hex(first.wireResponse.toByteArray(Charsets.UTF_8))

        // Majukan waktu melewati expiry QR (dan juga mutasi state eligibility agar issuance baru pasti gagal).
        env.clockOffsetMs = (expiresAtMs - nowMs) + 60_000L
        val afterExpiryNow = nowMs + env.clockOffsetMs

        // A. Retry identik setelah QR expired -> assessReadiness & issueFromQr tetap sukses dengan hasil identik.
        val readinessRetry = env.core.assessReadiness(issuedWire)
        assertTrue(readinessRetry is DomainResult.Success)
        val readiness = (readinessRetry as DomainResult.Success).value
        assertTrue(readiness.isIdempotentRetry)
        assertEquals(first.licenseRecord.licenseSequence, readiness.nextSequence)
        assertEquals(first.licenseRecord.keyId, readiness.signingKeyId)

        val retryRes = env.core.issueFromQr(LicenseIssuanceCommand(issuedWire, proof(afterExpiryNow)))
        assertTrue(retryRes is DomainResult.Success)
        val retry = (retryRes as DomainResult.Success).value
        assertTrue(retry.isIdempotentRetry)
        assertEquals(first.wireResponse, retry.wireResponse)
        assertEquals(first.signatureBase64Url, retry.signatureBase64Url)
        assertEquals(first.payload.sequenceNumber, retry.payload.sequenceNumber)
        assertEquals(first.licenseRecord.licenseSequence, retry.licenseRecord.licenseSequence)
        assertEquals(first.payload.licenseId, retry.payload.licenseId)
        assertEquals(first.licenseRecord.licenseId, retry.licenseRecord.licenseId)
        assertEquals(
            firstResponseDigest,
            PosQrSignatureVerifier.sha256Hex(retry.wireResponse.toByteArray(Charsets.UTF_8)),
        )
        assertEquals(first.issuanceRequest.responseDigest, retry.issuanceRequest.responseDigest)
        assertNull(retry.auditEvent)
        assertEquals(1, env.licenseRepo.licenses.size)
        assertEquals(1, env.licenseRepo.requests.size)
        assertEquals(auditCountAfterFirst, env.auditRepo.events.size)

        // B. Request expired yang belum pernah diterbitkan -> ditolak REQUEST_EXPIRED tanpa mutasi DB/audit.
        val unissuedExpiredWire = posWire(requestId = reqId2, challengeId = chal2, seq = 0L, expMs = expiresAtMs)
        assertEquals(
            DomainErrorCode.REQUEST_EXPIRED,
            env.core.assessReadiness(unissuedExpiredWire).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.REQUEST_EXPIRED,
            env.core.issueFromQr(LicenseIssuanceCommand(unissuedExpiredWire, proof(afterExpiryNow))).errorOrNull()?.code,
        )
        assertEquals(1, env.licenseRepo.licenses.size)
        assertEquals(1, env.licenseRepo.requests.size)
        assertEquals(auditCountAfterFirst, env.auditRepo.events.size)

        // C. Request ID sama tetapi requestDigest berbeda (seq berbeda) -> REPLAY_DETECTED.
        val diffDigestWire = posWire(requestId = reqId1, challengeId = chal1, seq = 9L, expMs = expiresAtMs)
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.assessReadiness(diffDigestWire).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.issueFromQr(LicenseIssuanceCommand(diffDigestWire, proof(afterExpiryNow))).errorOrNull()?.code,
        )

        // D. Request ID sama tetapi challengeDigest berbeda -> REPLAY_DETECTED.
        val diffChallengeWire = posWire(requestId = reqId1, challengeId = chal2, seq = 1L, expMs = expiresAtMs)
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.assessReadiness(diffChallengeWire).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.issueFromQr(LicenseIssuanceCommand(diffChallengeWire, proof(afterExpiryNow))).errorOrNull()?.code,
        )

        // E. Request ID sama tetapi tenant/device binding berbeda -> REPLAY_DETECTED (dan produk Laundry tetap ADAPTER_UNAVAILABLE).
        val diffTenantWire = posWire(
            requestId = reqId1,
            challengeId = chal1,
            seq = 1L,
            tenantId = "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff",
            expMs = expiresAtMs,
        )
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.assessReadiness(diffTenantWire).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.issueFromQr(LicenseIssuanceCommand(diffTenantWire, proof(afterExpiryNow))).errorOrNull()?.code,
        )

        val diffDeviceWire = posWire(
            requestId = reqId1,
            challengeId = chal1,
            seq = 1L,
            deviceId = "pos-dev-other",
            expMs = expiresAtMs,
        )
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.assessReadiness(diffDeviceWire).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.issueFromQr(LicenseIssuanceCommand(diffDeviceWire, proof(afterExpiryNow))).errorOrNull()?.code,
        )

        // Produk berbeda pada IssuanceRequest tersimpan -> REPLAY_DETECTED.
        val storedReqKey = "${PlatformProductIds.POS_PARFUM}|$reqId1"
        val originalReq = env.licenseRepo.requests.getValue(storedReqKey)
        env.licenseRepo.requests[storedReqKey] = originalReq.copy(productId = PlatformProductIds.LAUNDRY_MANAGEMENT)
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.assessReadiness(issuedWire).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.REPLAY_DETECTED,
            env.core.issueFromQr(LicenseIssuanceCommand(issuedWire, proof(afterExpiryNow))).errorOrNull()?.code,
        )
        env.licenseRepo.requests[storedReqKey] = originalReq

        // F. Lisensi SUSPENDED, REVOKED, atau SUPERSEDED tidak boleh dipulihkan melalui retry setelah expiry.
        for (blockedStatus in listOf(LicenseStatus.SUSPENDED, LicenseStatus.REVOKED, LicenseStatus.SUPERSEDED)) {
            env.licenseRepo.updateLicenseStatus(first.licenseRecord.id, blockedStatus)
            assertEquals(
                DomainErrorCode.CONFLICT,
                env.core.assessReadiness(issuedWire).errorOrNull()?.code,
            )
            assertEquals(
                DomainErrorCode.CONFLICT,
                env.core.issueFromQr(LicenseIssuanceCommand(issuedWire, proof(afterExpiryNow))).errorOrNull()?.code,
            )
        }
        assertEquals(1, env.licenseRepo.licenses.size)
        assertEquals(1, env.licenseRepo.requests.size)
        assertEquals(auditCountAfterFirst, env.auditRepo.events.size)
    }

    @Test
    fun challengeReuseAcrossDifferentRequestId_isRejected_andSnapshotRemainsImmutableAfterPlanEdit() = runBlocking {
        val env = CoreTestEnv()
        env.seedFixture()

        val firstRes = env.core.issueFromQr(
            LicenseIssuanceCommand(
                rawQrString = posWire(requestId = reqId1, challengeId = chal1, seq = 1L),
                reauthProof = proof(),
                catalogMetadata = PosCatalogMetadata(catalogVersion = "2026.01"),
            ),
        )
        assertTrue(firstRes is DomainResult.Success)
        val first = (firstRes as DomainResult.Success).value
        assertEquals(2L, first.payload.sequenceNumber)

        // Challenge reuse under a NEW request_id must be rejected with REPLAY_DETECTED
        val challengeReplay = env.core.issueFromQr(
            LicenseIssuanceCommand(
                rawQrString = posWire(requestId = reqId2, challengeId = chal1, seq = 2L),
                reauthProof = proof(),
            ),
        )
        assertEquals(DomainErrorCode.REPLAY_DETECTED, challengeReplay.errorOrNull()?.code)
        assertEquals(1, env.licenseRepo.licenses.size)

        // Mutate plan code & entitlements in repository AFTER license #1 is issued
        env.planRepo.plans["plan-1"] = env.planRepo.plans.getValue("plan-1").copy(planId = "ENTERPRISE_EDITED")
        env.planRepo.entitlements["plan-1"] = listOf(
            PlanEntitlement("pe-new", "plan-1", "analytics.pro", "true", nowMs + 100),
        )

        // Retry reqId1 -> reconstructs EXACT immutable wire & snapshot from stored license
        val retryRes = env.core.issueFromQr(
            LicenseIssuanceCommand(
                rawQrString = posWire(requestId = reqId1, challengeId = chal1, seq = 1L),
                reauthProof = proof(),
            ),
        )
        assertTrue(retryRes is DomainResult.Success)
        val retry = (retryRes as DomainResult.Success).value
        assertTrue(retry.isIdempotentRetry)
        assertEquals(first.wireResponse, retry.wireResponse)
        assertEquals("PRO_ANNUAL", retry.payload.planCode)
        assertEquals(listOf("inventory.sync", "pos.sales"), retry.payload.entitlements)
        assertEquals("2026.01", retry.payload.catalogVersion)
        assertNull(retry.auditEvent)

        // New request reqId2 + chal2 gets updated plan & entitlements and monotonic sequence 3
        val secondRes = env.core.issueFromQr(
            LicenseIssuanceCommand(
                rawQrString = posWire(requestId = reqId2, challengeId = chal2, seq = 2L),
                reauthProof = proof(),
            ),
        )
        assertTrue(secondRes is DomainResult.Success)
        val second = (secondRes as DomainResult.Success).value
        assertEquals(3L, second.payload.sequenceNumber)
        assertEquals("ENTERPRISE_EDITED", second.payload.planCode)
        assertEquals(listOf("analytics.pro"), second.payload.entitlements)

        // Verify signature of both issued wire responses
        val dec1 = (PosQrResponseCodec.decodeWire(first.wireResponse) as PosQrResponseDecodeOutcome.Valid).decoded
        val dec2 = (PosQrResponseCodec.decodeWire(second.wireResponse) as PosQrResponseDecodeOutcome.Valid).decoded
        assertTrue(PosQrSignatureVerifier.verifyDecodedResponse(dec1, env.activeKey.publicKeyPem!!))
        assertTrue(PosQrSignatureVerifier.verifyDecodedResponse(dec2, env.activeKey.publicKeyPem!!))
    }

    @Test
    fun suspendAndRevoke_enforceTransitions_preserveSnapshotAndHistory_andPaginateHistory() = runBlocking {
        val env = CoreTestEnv()
        env.seedFixture()

        val lic1 = env.core.issueFromQr(
            LicenseIssuanceCommand(posWire(reqId1, chal1, seq = 0L), proof()),
        ).getOrNull()!!.licenseRecord

        env.clockOffsetMs = 5_000L
        val lic2 = env.core.issueFromQr(
            LicenseIssuanceCommand(posWire(reqId2, chal2, seq = 1L), proof(nowMs + 5_000L)),
        ).getOrNull()!!.licenseRecord

        val suspendUc = SuspendOrRevokeLicenseUseCase(
            licenseRepository = env.licenseRepo,
            auditService = env.auditService,
            transactionRunner = env.txRunner,
            reauthClockEpochMs = { nowMs + 5_000L },
        )
        val historyUc = GetLicenseHistoryUseCase(env.licenseRepo)

        // Blank reason -> VALIDATION_ERROR
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            suspendUc(
                SuspendOrRevokeLicenseRequest(lic1.licenseId, LicenseModerationAction.SUSPEND, "   ", proof(nowMs + 5_000L)),
            ).errorOrNull()?.code,
        )

        // Missing/expired reauth -> VALIDATION_ERROR
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            suspendUc(
                SuspendOrRevokeLicenseRequest(lic1.licenseId, LicenseModerationAction.SUSPEND, "Pelanggaran perangkat", null),
            ).errorOrNull()?.code,
        )

        // Suspend lic1: ISSUED -> SUSPENDED
        val suspRes = suspendUc(
            SuspendOrRevokeLicenseRequest(lic1.licenseId, LicenseModerationAction.SUSPEND, "Perangkat diganti", proof(nowMs + 5_000L)),
        )
        assertTrue(suspRes is DomainResult.Success)
        val susp = (suspRes as DomainResult.Success).value
        assertFalse(susp.isIdempotentRetry)
        assertEquals(LicenseStatus.ISSUED, susp.previousStatus)
        assertEquals(LicenseStatus.SUSPENDED, susp.newStatus)
        assertEquals(LicenseAuditActions.LICENSE_SUSPENDED, susp.auditEvent?.action)
        assertEquals(lic1.entitlementSnapshotJson, susp.licenseRecord.entitlementSnapshotJson)
        assertEquals(lic1.signature, susp.licenseRecord.signature)
        assertEquals(lic1.licenseSequence, susp.licenseRecord.licenseSequence)

        // Idempotent retry suspend -> no new audit
        val auditCountBeforeRetry = env.auditRepo.events.size
        val suspRetry = suspendUc(
            SuspendOrRevokeLicenseRequest(lic1.licenseId, LicenseModerationAction.SUSPEND, "Perangkat diganti", proof(nowMs + 5_000L)),
        ).getOrNull()!!
        assertTrue(suspRetry.isIdempotentRetry)
        assertNull(suspRetry.auditEvent)
        assertEquals(auditCountBeforeRetry, env.auditRepo.events.size)

        // Revoke lic1: SUSPENDED -> REVOKED
        val revRes = suspendUc(
            SuspendOrRevokeLicenseRequest(lic1.id, LicenseModerationAction.REVOKE, "Pembatalan permanen", proof(nowMs + 5_000L)),
        ).getOrNull()!!
        assertEquals(LicenseStatus.SUSPENDED, revRes.previousStatus)
        assertEquals(LicenseStatus.REVOKED, revRes.newStatus)
        assertEquals(LicenseAuditActions.LICENSE_REVOKED, revRes.auditEvent?.action)

        // Attempting to suspend a REVOKED license -> CONFLICT
        val revToSusp = suspendUc(
            SuspendOrRevokeLicenseRequest(lic1.id, LicenseModerationAction.SUSPEND, "Re-suspend", proof(nowMs + 5_000L)),
        )
        assertEquals(DomainErrorCode.CONFLICT, revToSusp.errorOrNull()?.code)

        // History returns both records ordered newest first (lic2 then lic1) & supports pagination
        val page0 = historyUc(GetLicenseHistoryRequest(tenantId = posTenantId, page = 0, pageSize = 1)).getOrNull()!!
        assertEquals(2, page0.totalCount)
        assertEquals(listOf(lic2.id), page0.items.map { it.id })

        val page1 = historyUc(GetLicenseHistoryRequest(tenantId = posTenantId, deviceIdRef = "dev-1", page = 1, pageSize = 1)).getOrNull()!!
        assertEquals(2, page1.totalCount)
        assertEquals(listOf(lic1.id), page1.items.map { it.id })
        assertEquals(LicenseStatus.REVOKED, page1.items.single().status)
    }

    private inner class CoreTestEnv(
        private val trustedGate: PosTrustedKeyProvisioningGate = object : PosTrustedKeyProvisioningGate {
            override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        },
        includePaymentRepo: Boolean = true,
    ) {
        var clockOffsetMs: Long = 0L
        private val clock = QrClock { nowMs + clockOffsetMs }
        private val parser = MultiProductQrParser(LaundryQrParser(clock), PosLegacyQrParser(clock))
        val productRepo = InMemoryProductRepo()
        val tenantRepo = InMemoryTenantRepo()
        val deviceRepo = InMemoryDeviceRepo()
        val subRepo = InMemorySubscriptionRepo()
        val planRepo = InMemoryPlanRepo()
        val licenseRepo = InMemoryLicenseRepo()
        val paymentRepo = InMemoryPaymentRepo()
        val keyRepo = InMemorySigningKeyRepo()
        val secRepo = InMemorySecurityStateRepo()
        val auditRepo = InMemoryAuditRepo()
        val txRunner = RollbackTransactionRunner(licenseRepo, auditRepo)
        val signingService = InMemoryEcSigningService()
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs + clockOffsetMs })

        lateinit var activeKey: SigningKey

        val core = LicenseCore(
            multiProductQrParser = parser,
            productAdapterRegistry = ProductAdapterRegistry(
                posParfumAdapter = PosParfumAdapter(trustedGate),
                laundryAdapter = LaundryAdapter(),
            ),
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            signingKeyRepository = keyRepo,
            adminSecurityStateRepository = secRepo,
            signingService = signingService,
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
            paymentRepository = if (includePaymentRepo) paymentRepo else null,
            reauthClockEpochMs = { nowMs + clockOffsetMs },
        )

        fun seedFixture(
            productStatus: ProductStatus = ProductStatus.ACTIVE,
            tenantStatus: TenantStatus = TenantStatus.ACTIVE,
            customerModel: CustomerModel = CustomerModel.STANDARD_SUBSCRIPTION,
            maxDevices: Int? = 3,
            activeDevicesCount: Int = 1,
            subStatus: SubscriptionStatus = SubscriptionStatus.ACTIVE,
            subSource: SubscriptionSource = SubscriptionSource.MANUAL_PAYMENT,
            subValidUntil: Long = issuedAtMs + 31_536_000_000L,
            subGraceUntil: Long? = issuedAtMs + 32_140_800_000L,
            signingKeyStatus: SigningKeyStatus = SigningKeyStatus.ACTIVE,
            extraEntitlements: List<PlanEntitlement> = emptyList(),
            seedVerifiedPayment: Boolean = (subSource == SubscriptionSource.MANUAL_PAYMENT),
        ) {
            val kp = KeyPairGenerator.getInstance("EC").apply {
                initialize(ECGenParameterSpec("secp256r1"))
            }.generateKeyPair()
            val alias = "admin_signing_adm-pos-1"
            signingService.keysByAlias[alias] = kp
            val b64 = Base64.getEncoder().encodeToString(kp.public.encoded).chunked(64).joinToString("\n")
            val pem = "-----BEGIN PUBLIC KEY-----\n$b64\n-----END PUBLIC KEY-----"
            val fp = MessageDigest.getInstance("SHA-256").digest(kp.public.encoded).joinToString("") { "%02x".format(it) }

            activeKey = SigningKey(
                id = "key-uuid-1",
                keyId = "adm-pos-1",
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = "ECDSA_P256",
                publicKeyPem = pem,
                publicKeyFingerprint = fp,
                keystoreAlias = alias,
                status = signingKeyStatus,
                validFrom = issuedAtMs,
                validUntil = null,
                rootCertificate = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            keyRepo.keys[activeKey.keyId] = activeKey
            secRepo.state = AdminSecurityState(
                pinVerifier = "hash",
                pinSalt = "salt",
                failedAttempts = 0,
                lockoutUntil = null,
                activeSigningKeyId = activeKey.keyId,
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = issuedAtMs,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )

            productRepo.products[PlatformProductIds.POS_PARFUM] = Product(
                id = "prod-pos-1",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum Refill",
                applicationId = "com.sumberbarokah.posparfumrefill",
                androidNamespace = "com.sumberbarokah.posparfumrefill",
                currentContractVersion = "v1",
                status = productStatus,
                adapterKey = "pos_parfum",
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = "{}",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            tenantRepo.tenants[posTenantId] = Tenant(
                id = centralBusinessId,
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                displayName = "Toko Parfum Melati",
                ownerName = "Budi",
                contactPhone = "08123456789",
                email = null,
                businessReference = "Bandung",
                customerModel = customerModel,
                status = tenantStatus,
                notes = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            deviceRepo.devices["dev-1"] = Device(
                id = "dev-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                deviceId = posDeviceId,
                deviceLabel = "Kasir Utama",
                appVersion = "1.0.0",
                contractVersion = "v1",
                status = DeviceStatus.ACTIVE,
                firstSeenAt = issuedAtMs,
                authorizedAt = issuedAtMs,
                revokedAt = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            deviceRepo.activeCount = activeDevicesCount

            val plan = Plan(
                id = "plan-1",
                planId = "PRO_ANNUAL",
                productId = PlatformProductIds.POS_PARFUM,
                name = "Pro Tahunan",
                priceAmount = 500_000L,
                currency = "IDR",
                durationDays = 365,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = maxDevices,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            planRepo.plans[plan.id] = plan
            planRepo.entitlements[plan.id] = listOf(
                PlanEntitlement("pe-1", plan.id, "pos.sales", "true", issuedAtMs),
                PlanEntitlement("pe-2", plan.id, "inventory.sync", "enabled", issuedAtMs),
                PlanEntitlement("pe-3", plan.id, "offline.debug", "false", issuedAtMs),
            ) + extraEntitlements
            subRepo.subs["sub-1"] = Subscription(
                id = "sub-1",
                subscriptionId = "SUB-POS-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                planIdRef = plan.id,
                status = subStatus,
                startedAt = issuedAtMs,
                validUntil = subValidUntil,
                graceUntil = subGraceUntil,
                autoRenew = false,
                source = subSource,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            if (seedVerifiedPayment) {
                paymentRepo.payments["pay-fixture"] = Payment(
                    id = "pay-fixture",
                    paymentId = "PAY-FIXTURE-1",
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = posTenantId,
                    amount = 500_000L,
                    method = PaymentMethod.BANK_TRANSFER,
                    referenceNumber = "TRF-FIXTURE-1",
                    proofUri = "content://proof/fixture-1",
                    paidAt = issuedAtMs,
                    status = PaymentStatus.VERIFIED,
                    verifiedAt = issuedAtMs,
                    verificationNote = "Terverifikasi",
                    createdAt = issuedAtMs,
                    updatedAt = issuedAtMs,
                )
                paymentRepo.allocations += PaymentAllocation(
                    id = "alloc-fixture",
                    paymentIdRef = "pay-fixture",
                    targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                    targetId = "sub-1",
                    allocatedAmount = 500_000L,
                    createdAt = issuedAtMs,
                )
            }
        }
    }

    private class RollbackTransactionRunner(
        private val licenseRepo: InMemoryLicenseRepo,
        private val auditRepo: InMemoryAuditRepo,
    ) : TransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            val savedLicenses = licenseRepo.licenses.toMap()
            val savedRequests = licenseRepo.requests.toMap()
            val savedEvents = auditRepo.events.toList()
            return try {
                val res = block()
                if (res is DomainResult.Failure) {
                    licenseRepo.restore(savedLicenses, savedRequests)
                    auditRepo.restore(savedEvents)
                }
                res
            } catch (t: Throwable) {
                licenseRepo.restore(savedLicenses, savedRequests)
                auditRepo.restore(savedEvents)
                throw t
            }
        }
    }

    private class InMemoryEcSigningService : SigningService {
        val keysByAlias = linkedMapOf<String, KeyPair>()
        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
        override fun isKeyAvailable(keystoreAlias: String): Boolean = keysByAlias.containsKey(keystoreAlias)
        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "pending"))

        override fun signPosCanonicalResponse(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> {
            val kp = keysByAlias[keystoreAlias]
                ?: return DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Missing key"))
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initSign(kp.private)
            sig.update(canonicalPayload)
            return DomainResult.Success(
                SigningPayloadResult(
                    keyId = keyId,
                    signatureBase64 = Base64.getUrlEncoder().withoutPadding().encodeToString(sig.sign()),
                    algorithm = "ECDSA_P256",
                    digestAlgorithm = "SHA256withECDSA",
                ),
            )
        }

        override fun verifyRootAuthorization(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> = error("unused")
        override fun activateNewAdministratorKey(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<PublicKeyExport> = error("unused")
        override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    private class InMemoryProductRepo : ProductRepository {
        val products = linkedMapOf<String, Product>()
        override suspend fun create(product: Product) = DomainResult.Success(Unit)
        override suspend fun insertIgnore(product: Product) = DomainResult.Success(true)
        override suspend fun update(product: Product) = DomainResult.Success(Unit)
        override suspend fun deleteById(id: String) = DomainResult.Success(false)
        override suspend fun getById(id: String) = DomainResult.Success(products.values.firstOrNull { it.id == id })
        override suspend fun getByProductId(productId: String) = DomainResult.Success(products[productId])
        override fun observeByProductId(productId: String) = flowOf(products[productId])
        override fun observeAll() = flowOf(products.values.toList())
        override suspend fun count() = DomainResult.Success(products.size)
        override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts(0, 0, 0, 0))
    }

    private class InMemoryTenantRepo : TenantRepository {
        val tenants = linkedMapOf<String, Tenant>()
        override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit)
        override suspend fun insertIgnore(tenant: Tenant) = DomainResult.Success(true)
        override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(tenants.values.firstOrNull { it.id == id })
        override suspend fun getByTenantId(tenantId: String) = DomainResult.Success(tenants[tenantId])
        override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
            DomainResult.Success(tenants.values.firstOrNull { it.productId == productId && it.tenantId == tenantId })
        override fun observeById(id: String) = flowOf(null)
        override fun observeAll() = flowOf(tenants.values.toList())
        override suspend fun count() = DomainResult.Success(tenants.size)
        override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts(0, 0, 0, 0, 0))
    }

    private class InMemoryDeviceRepo : DeviceRepository {
        val devices = linkedMapOf<String, Device>()
        var activeCount = 1
        override suspend fun create(device: Device) = DomainResult.Success(Unit)
        override suspend fun insertIgnore(device: Device) = DomainResult.Success(true)
        override suspend fun update(device: Device) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(devices[id])
        override suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String) =
            DomainResult.Success(devices.values.firstOrNull { it.productId == productId && it.tenantId == tenantId && it.deviceId == deviceId })
        override suspend fun getAllByDeviceId(deviceId: String) = DomainResult.Success(emptyList<Device>())
        override suspend fun getByTenant(productId: String, tenantId: String) = DomainResult.Success(emptyList<Device>())
        override suspend fun countActiveByBinding(productId: String, tenantId: String) = DomainResult.Success(activeCount)
        override fun observeById(id: String) = flowOf(null)
        override fun observeAll() = flowOf(devices.values.toList())
        override suspend fun count() = DomainResult.Success(devices.size)
        override suspend fun recordBindingHistory(history: DeviceBindingHistory) = DomainResult.Success(Unit)
        override suspend fun getBindingHistoryById(id: String) = DomainResult.Success(null)
        override suspend fun getBindingHistoryForDevice(deviceIdRef: String) = DomainResult.Success(emptyList<DeviceBindingHistory>())
        override fun observeBindingHistoryForDevice(deviceIdRef: String) = flowOf(emptyList<DeviceBindingHistory>())
        override fun observeAllBindingHistory() = flowOf(emptyList<DeviceBindingHistory>())
        override suspend fun countBindingHistory() = DomainResult.Success(0)
        override suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String) = DomainResult.Success(0)
        override suspend fun deleteOwnBindingHistory(deviceIdRef: String) = DomainResult.Success(0)
        override suspend fun deleteById(id: String) =
            if (devices.remove(id) != null) DomainResult.Success(Unit) else DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "missing"))
    }

    private class InMemorySubscriptionRepo : SubscriptionRepository {
        val subs = linkedMapOf<String, Subscription>()
        override suspend fun create(subscription: Subscription) = DomainResult.Success(Unit)
        override suspend fun getBySubscriptionId(subscriptionId: String) = DomainResult.Success(null)
        override suspend fun getByProductAndTenant(productId: String, tenantId: String) =
            DomainResult.Success(subs.values.filter { it.productId == productId && it.tenantId == tenantId })
        override fun observeAll() = flowOf(subs.values.toList())
        override suspend fun count() = DomainResult.Success(subs.size)
    }

    private class InMemoryPlanRepo : PlanRepository {
        val plans = linkedMapOf<String, Plan>()
        val entitlements = linkedMapOf<String, List<PlanEntitlement>>()
        override suspend fun createPlan(plan: Plan) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(plans[id])
        override suspend fun getByPlanId(planId: String) = DomainResult.Success(plans.values.firstOrNull { it.planId == planId })
        override fun observeAllPlans() = flowOf(plans.values.toList())
        override suspend fun countPlans() = DomainResult.Success(plans.size)
        override suspend fun addEntitlement(entitlement: PlanEntitlement) = DomainResult.Success(Unit)
        override suspend fun getEntitlementById(id: String) = DomainResult.Success(null)
        override suspend fun getEntitlementsByPlan(planIdRef: String) = DomainResult.Success(entitlements[planIdRef].orEmpty())
        override fun observeEntitlementsByPlan(planIdRef: String) = flowOf(entitlements[planIdRef].orEmpty())
        override suspend fun countEntitlements() = DomainResult.Success(0)
    }

    private class InMemoryPaymentRepo : PaymentRepository {
        val payments = linkedMapOf<String, Payment>()
        val allocations = mutableListOf<PaymentAllocation>()

        override suspend fun recordPayment(payment: Payment) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(payments[id])
        override suspend fun getByPaymentId(paymentId: String) = DomainResult.Success(payments.values.firstOrNull { it.paymentId == paymentId })
        override fun observeAllPayments() = flowOf(payments.values.toList())
        override suspend fun countPayments() = DomainResult.Success(payments.size)
        override suspend fun createAllocation(allocation: PaymentAllocation) = DomainResult.Success(Unit)
        override suspend fun getAllocationById(id: String) = DomainResult.Success(allocations.firstOrNull { it.id == id })
        override fun observeAllocationsByPayment(paymentIdRef: String) = flowOf(allocations.filter { it.paymentIdRef == paymentIdRef })
        override suspend fun getAllocationsByPayment(paymentIdRef: String) =
            DomainResult.Success(allocations.filter { it.paymentIdRef == paymentIdRef })
        override suspend fun getAllocationsByTarget(targetType: PaymentAllocationTargetType, targetId: String) =
            DomainResult.Success(allocations.filter { it.targetType == targetType && it.targetId == targetId })
        override suspend fun countAllocations() = DomainResult.Success(allocations.size)
    }

    private class InMemoryLicenseRepo : LicenseRepository {
        val licenses = linkedMapOf<String, LicenseRecord>()
        val requests = linkedMapOf<String, IssuanceRequest>()

        fun restore(savedLicenses: Map<String, LicenseRecord>, savedRequests: Map<String, IssuanceRequest>) {
            licenses.clear(); licenses.putAll(savedLicenses)
            requests.clear(); requests.putAll(savedRequests)
        }

        override suspend fun recordLicense(license: LicenseRecord): DomainResult<Unit> {
            licenses[license.id] = license
            return DomainResult.Success(Unit)
        }

        override suspend fun updateLicenseStatus(id: String, status: LicenseStatus): DomainResult<Unit> {
            val current = licenses[id]
                ?: return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "missing"))
            licenses[id] = current.copy(status = status)
            return DomainResult.Success(Unit)
        }

        override suspend fun getLicenseById(id: String) = DomainResult.Success(licenses[id])
        override suspend fun getByLicenseId(licenseId: String) = DomainResult.Success(licenses.values.firstOrNull { it.licenseId == licenseId })
        override suspend fun getLicenseHistory(tenantId: String, deviceIdRef: String?): DomainResult<List<LicenseRecord>> =
            DomainResult.Success(
                licenses.values
                    .filter { it.tenantId == tenantId && (deviceIdRef == null || it.deviceIdRef == deviceIdRef) }
                    .sortedWith(compareByDescending<LicenseRecord> { it.issuedAt }.thenByDescending { it.licenseSequence }),
            )
        override fun observeLicensesByTenant(tenantId: String, deviceIdRef: String?) =
            flowOf(
                licenses.values
                    .filter { it.tenantId == tenantId && (deviceIdRef == null || it.deviceIdRef == deviceIdRef) }
                    .sortedWith(compareByDescending<LicenseRecord> { it.issuedAt }.thenByDescending { it.licenseSequence }),
            )
        override suspend fun getMaxSequenceForBinding(productId: String, tenantId: String, deviceIdRef: String): DomainResult<Long> =
            DomainResult.Success(
                licenses.values
                    .filter { it.productId == productId && it.tenantId == tenantId && it.deviceIdRef == deviceIdRef }
                    .maxOfOrNull { it.licenseSequence } ?: 0L,
            )
        override fun observeAllLicenses() = flowOf(licenses.values.toList())
        override suspend fun countLicenses() = DomainResult.Success(licenses.size)
        override suspend fun countLicensesForDevice(deviceIdRef: String) =
            DomainResult.Success(licenses.values.count { it.deviceIdRef == deviceIdRef })
        override suspend fun recordIssuanceRequest(request: IssuanceRequest): DomainResult<Unit> {
            requests["${request.productId}|${request.requestId}"] = request
            return DomainResult.Success(Unit)
        }
        override suspend fun getIssuanceRequest(productId: String, requestId: String) =
            DomainResult.Success(requests["$productId|$requestId"])
        override suspend fun getIssuanceRequestByChallengeDigest(productId: String, challengeDigest: String) =
            DomainResult.Success(requests.values.firstOrNull { it.productId == productId && it.challengeDigest == challengeDigest })
        override fun observeAllIssuanceRequests() = flowOf(requests.values.toList())
        override suspend fun countIssuanceRequests() = DomainResult.Success(requests.size)
    }

    private class InMemorySigningKeyRepo : SigningKeyRepository {
        val keys = linkedMapOf<String, SigningKey>()
        override suspend fun saveMetadata(signingKey: SigningKey) = DomainResult.Success(Unit)
        override suspend fun updateMetadata(signingKey: SigningKey) = DomainResult.Success(Unit)
        override suspend fun getByKeyId(keyId: String) = DomainResult.Success(keys[keyId])
        override suspend fun getByStatus(status: SigningKeyStatus) = DomainResult.Success(keys.values.filter { it.status == status })
        override fun observeAll() = flowOf(keys.values.toList())
        override suspend fun count() = DomainResult.Success(keys.size)
    }

    private class InMemorySecurityStateRepo : AdminSecurityStateRepository {
        var state: AdminSecurityState? = null
        override suspend fun initialize(state: AdminSecurityState) = DomainResult.Success(Unit)
        override suspend fun update(state: AdminSecurityState) = DomainResult.Success(Unit)
        override suspend fun getSingleton() = DomainResult.Success(state)
        override fun observeSingleton(): Flow<AdminSecurityState?> = MutableStateFlow(state)
        override suspend fun count() = DomainResult.Success(if (state == null) 0 else 1)
    }

    private class InMemoryAuditRepo : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        fun restore(saved: List<AuditEvent>) { events.clear(); events.addAll(saved) }
        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            events += event
            return DomainResult.Success(Unit)
        }
        override suspend fun getByEventId(eventId: String) = DomainResult.Success(events.firstOrNull { it.eventId == eventId })
        override suspend fun getLatestEvent() = DomainResult.Success(events.lastOrNull())
        override suspend fun query(filter: AuditQueryFilter) = DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))
        override fun observeAll() = flowOf(events.toList())
        override suspend fun count() = DomainResult.Success(events.size)
    }
}
