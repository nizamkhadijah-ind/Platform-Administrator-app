package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosCatalogMetadata
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseDecodeOutcome
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrClock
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
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID

class PosQrResponseIssuanceUnitTest {

    private val nowMs = 1_735_000_100_000L
    private val issuedAtMs = 1_735_000_000_000L
    private val expiresAtMs = 1_735_000_600_000L
    private val requestId = "11111111-2222-4333-8444-555555555555"
    private val requestId2 = "22222222-3333-4444-8555-666666666666"
    private val posTenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val centralBusinessId = "cbid-internal-uuid-999999999999"
    private val posDeviceId = "pos-dev-01"
    private val deviceFingerprint = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val challengeB64 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { i -> (i + 3).toByte() })
    private val challengeB64Alt = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { i -> (i + 9).toByte() })

    private fun validPosWire(
        reqId: String = requestId,
        chal: String = challengeB64,
        seq: Long = 3L,
        tenant: String = posTenantId,
        devId: String = posDeviceId,
        fp: String = deviceFingerprint,
        expMs: Long = expiresAtMs,
    ): String = PosLegacyQrParser.encodeToWire(
        requestId = reqId,
        challengeId = chal,
        issuedAtEpochMs = issuedAtMs.toString(),
        expiresAtEpochMs = expMs.toString(),
        productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
        tenantId = tenant,
        deviceId = devId,
        deviceFingerprint = fp,
        requestType = "LICENSE_REFRESH",
        currentSequence = seq.toString(),
    )

    private fun validProof(): ReauthenticationProof =
        ReauthenticationProof(verifiedAtEpochMs = nowMs - 1_000L, expiresAtEpochMs = nowMs + 60_000L)

    @Test
    fun issuance_succeedsWithRealP256DerSignature_preservesPosTenantId_andDetectsTamper() = runBlocking {
        val env = PosTestEnv()
        env.seedValidPosFixture()

        val rawReq = validPosWire(seq = 3L)
        val result = env.useCase(
            rawQrString = rawReq,
            reauthProof = validProof(),
            catalogMetadata = PosCatalogMetadata(catalogVersion = "2026.02"),
        )
        assertTrue(result is DomainResult.Success)
        val issued = (result as DomainResult.Success).value

        // 1. Wajib prefix POSQR-RES|v1| dengan tenant_id POS persis (bukan centralBusinessId).
        assertTrue(issued.wireResponse.startsWith("POSQR-RES|v1|"))
        assertEquals(posTenantId, issued.payload.tenantId)
        assertNotEquals(centralBusinessId, issued.payload.tenantId)
        assertEquals(PosLegacyQrParser.POS_WIRE_PRODUCT_ID, issued.payload.wireProductId)
        assertEquals(posDeviceId, issued.payload.deviceId)
        assertEquals(4L, issued.payload.sequenceNumber)
        assertEquals("PRO_ANNUAL", issued.payload.planCode)
        assertEquals("ACTIVE", issued.payload.subscriptionStatus)
        assertEquals(listOf("inventory.sync", "pos.sales"), issued.payload.entitlements)
        assertEquals(env.activeKey.keyId, issued.payload.keyId)
        assertEquals("2026.02", issued.payload.catalogVersion)
        assertFalse(issued.isIdempotentRetry)

        // 2. Verifikasi ECDSA P-256 DER memakai public key X.509 SPKI PEM.
        val decodedOutcome = PosQrResponseCodec.decodeWire(issued.wireResponse)
        assertTrue(decodedOutcome is PosQrResponseDecodeOutcome.Valid)
        val decoded = (decodedOutcome as PosQrResponseDecodeOutcome.Valid).decoded
        assertTrue(PosQrSignatureVerifier.verifyDecodedResponse(decoded, env.activeKey.publicKeyPem!!))

        // 3. Tamper 1 byte pada canonical payload wajib gagal verifikasi.
        val tamperedPayload = decoded.canonicalPayloadBytes.clone()
        tamperedPayload[tamperedPayload.lastIndex - 3] = (tamperedPayload[tamperedPayload.lastIndex - 3].toInt() xor 0x01).toByte()
        val spkiKey = PosQrSignatureVerifier.decodeX509SpkiPublicKey(env.activeKey.publicKeyPem!!)!!
        assertFalse(PosQrSignatureVerifier.verifyCanonicalPayload(tamperedPayload, decoded.signatureDerBytes, spkiKey))

        // 4. Tamper signature wajib gagal verifikasi.
        val tamperedSig = decoded.signatureDerBytes.clone()
        tamperedSig[tamperedSig.lastIndex] = (tamperedSig[tamperedSig.lastIndex].toInt() xor 0x01).toByte()
        assertFalse(PosQrSignatureVerifier.verifyCanonicalPayload(decoded.canonicalPayloadBytes, tamperedSig, spkiKey))

        // 5. Public key lain yang salah wajib gagal verifikasi.
        val wrongKp = generateEcP256KeyPair()
        val wrongPem = encodePublicKeyPem(wrongKp.public.encoded)
        assertFalse(PosQrSignatureVerifier.verifyDecodedResponse(decoded, wrongPem))

        // 6. Database & Audit tercatat atomik dan aman (tidak ada challenge/fingerprint mentah di audit).
        assertEquals(1, env.licenseRepo.licenses.size)
        assertEquals(1, env.licenseRepo.requests.size)
        assertEquals(1, env.auditRepo.events.size)
        val auditMeta = env.auditRepo.events.single().metadataJson
        assertFalse(auditMeta.contains(challengeB64))
        assertFalse(auditMeta.contains(deviceFingerprint))
    }

    @Test
    fun idempotentRetry_returnsExactSameWireAndSequence_andReplayConflictFails() = runBlocking {
        val env = PosTestEnv()
        env.seedValidPosFixture()

        val rawReq = validPosWire(seq = 2L)
        val first = env.useCase(rawReq, validProof()).getOrNull()!!
        assertEquals(3L, first.payload.sequenceNumber)

        // Retry dengan request sama persis: tidak membuat license baru dan tidak menaikkan sequence.
        val retry = env.useCase(rawReq, validProof()).getOrNull()!!
        assertTrue(retry.isIdempotentRetry)
        assertEquals(first.wireResponse, retry.wireResponse)
        assertEquals(first.payload.licenseId, retry.payload.licenseId)
        assertEquals(first.payload.responseId, retry.payload.responseId)
        assertEquals(3L, retry.payload.sequenceNumber)
        assertEquals(1, env.licenseRepo.licenses.size)
        assertEquals(1, env.auditRepo.events.size)

        // Replay dengan request_id sama tetapi challenge berbeda: ditolak REPLAY_DETECTED.
        val replay = env.useCase(validPosWire(reqId = requestId, chal = challengeB64Alt, seq = 2L), validProof())
        assertTrue(replay is DomainResult.Failure)
        assertEquals(DomainErrorCode.REPLAY_DETECTED, replay.errorOrNull()?.code)

        // Request baru dengan current_sequence lebih rendah tetap monotonik lebih besar dari max sequence (3 -> 4).
        val next = env.useCase(validPosWire(reqId = requestId2, chal = challengeB64Alt, seq = 1L), validProof()).getOrNull()!!
        assertEquals(4L, next.payload.sequenceNumber)
        assertEquals(2, env.licenseRepo.licenses.size)
    }

    @Test
    fun failClosedGates_blockProductionPendingKeyProvisioning_disabledAdapter_laundry_andMismatch() = runBlocking {
        // 1. Default PendingPosTrustedKeyProvisioningGate wajib fail-closed.
        val pendingGateEnv = PosTestEnv(trustedGate = PendingPosTrustedKeyProvisioningGate())
        pendingGateEnv.seedValidPosFixture()
        val blockedByGate = pendingGateEnv.useCase(validPosWire(), validProof())
        assertTrue(blockedByGate is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, blockedByGate.errorOrNull()?.code)
        assertTrue(pendingGateEnv.licenseRepo.licenses.isEmpty())

        // 2. Adapter POS_PARFUM DISABLED_PENDING_CONTRACT diblokir ADAPTER_UNAVAILABLE.
        val disabledAdapterEnv = PosTestEnv()
        disabledAdapterEnv.seedValidPosFixture(integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT)
        val blockedAdapter = disabledAdapterEnv.useCase(validPosWire(), validProof())
        assertTrue(blockedAdapter is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, blockedAdapter.errorOrNull()?.code)

        // 3. Laundry QR request (SBQR-REQ) ditolak ADAPTER_UNAVAILABLE.
        val laundryEnv = PosTestEnv()
        laundryEnv.seedValidPosFixture()
        val laundryFp = deviceFingerprint
        val laundryWire = LaundryQrParser.encodeToWire(
            requestId = requestId,
            challengeId = challengeB64,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            tenantId = posTenantId,
            deviceId = "dev-${laundryFp.substring(0, 16)}",
            deviceFingerprint = laundryFp,
        )
        val laundryResult = laundryEnv.useCase(laundryWire, validProof())
        assertTrue(laundryResult is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, laundryResult.errorOrNull()?.code)

        // 4. Device SUSPENDED ditolak DEVICE_NOT_AUTHORIZED.
        val suspendedEnv = PosTestEnv()
        suspendedEnv.seedValidPosFixture(deviceStatus = DeviceStatus.SUSPENDED)
        val suspendedRes = suspendedEnv.useCase(validPosWire(), validProof())
        assertEquals(DomainErrorCode.DEVICE_NOT_AUTHORIZED, suspendedRes.errorOrNull()?.code)

        // 5. Device belonging to another tenant returns BINDING_MISMATCH; unknown device returns DEVICE_NOT_AUTHORIZED.
        val mismatchEnv = PosTestEnv()
        mismatchEnv.seedValidPosFixture()
        mismatchEnv.deviceRepo.forcedBindingDevice =
            mismatchEnv.deviceRepo.devices.getValue("dev-int-1").copy(tenantId = "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff")
        val mismatchRes = mismatchEnv.useCase(validPosWire(), validProof())
        assertEquals(DomainErrorCode.BINDING_MISMATCH, mismatchRes.errorOrNull()?.code)

        val unknownDevEnv = PosTestEnv()
        unknownDevEnv.seedValidPosFixture()
        val unknownDevRes = unknownDevEnv.useCase(validPosWire(devId = "pos-dev-unknown"), validProof())
        assertEquals(DomainErrorCode.DEVICE_NOT_AUTHORIZED, unknownDevRes.errorOrNull()?.code)

        // 6. Expired QR Request ditolak REQUEST_EXPIRED.
        val expiredEnv = PosTestEnv(nowEpochMs = expiresAtMs + 1_000L)
        expiredEnv.seedValidPosFixture()
        val expiredRes = expiredEnv.useCase(validPosWire(), validProof())
        assertEquals(DomainErrorCode.REQUEST_EXPIRED, expiredRes.errorOrNull()?.code)
    }

    @Test
    fun rollbackAtomicity_clearsLicensesRequestsAndAudit_whenSigningOrAuditFails() = runBlocking {
        // 1. Kegagalan signing -> transaksi rollback penuh.
        val signFailEnv = PosTestEnv()
        signFailEnv.seedValidPosFixture()
        signFailEnv.signingService.failNextSign = true
        val signFailRes = signFailEnv.useCase(validPosWire(), validProof())
        assertTrue(signFailRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, signFailRes.errorOrNull()?.code)
        assertTrue(signFailEnv.licenseRepo.licenses.isEmpty())
        assertTrue(signFailEnv.licenseRepo.requests.isEmpty())
        assertTrue(signFailEnv.auditRepo.events.isEmpty())

        // 2. Kegagalan audit commit -> license & issuance_request ikut di-rollback.
        val auditFailEnv = PosTestEnv()
        auditFailEnv.seedValidPosFixture()
        auditFailEnv.auditRepo.failNextAppend = true
        val auditFailRes = auditFailEnv.useCase(validPosWire(), validProof())
        assertTrue(auditFailRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.STORAGE_FAILURE, auditFailRes.errorOrNull()?.code)
        assertTrue(auditFailEnv.licenseRepo.licenses.isEmpty())
        assertTrue(auditFailEnv.licenseRepo.requests.isEmpty())
        assertTrue(auditFailEnv.auditRepo.events.isEmpty())
    }

    private inner class PosTestEnv(
        nowEpochMs: Long = nowMs,
        private val trustedGate: PosTrustedKeyProvisioningGate = object : PosTrustedKeyProvisioningGate {
            override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        },
    ) {
        private val clock = QrClock { nowEpochMs }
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
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowEpochMs })

        lateinit var activeKey: SigningKey

        val useCase = IssuePosQrResponseUseCase(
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
            reauthClockEpochMs = { nowEpochMs },
            paymentRepository = paymentRepo,
        )

        fun seedValidPosFixture(
            integrationStatus: IntegrationStatus = IntegrationStatus.ENABLED,
            deviceStatus: DeviceStatus = DeviceStatus.ACTIVE,
        ) {
            val kp = generateEcP256KeyPair()
            val alias = "admin_signing_adm-pos-1"
            signingService.keysByAlias[alias] = kp
            val pem = encodePublicKeyPem(kp.public.encoded)
            val fp = MessageDigest.getInstance("SHA-256").digest(kp.public.encoded).joinToString("") { "%02x".format(it) }

            activeKey = SigningKey(
                id = "key-uuid-1",
                keyId = "adm-pos-1",
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = "ECDSA_P256",
                publicKeyPem = pem,
                publicKeyFingerprint = fp,
                keystoreAlias = alias,
                status = SigningKeyStatus.ACTIVE,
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
                status = ProductStatus.ACTIVE,
                adapterKey = "pos_parfum",
                integrationStatus = integrationStatus,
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
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            deviceRepo.devices["dev-int-1"] = Device(
                id = "dev-int-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                deviceId = posDeviceId,
                deviceLabel = "Kasir Utama",
                appVersion = "1.0.0",
                contractVersion = "v1",
                status = deviceStatus,
                firstSeenAt = issuedAtMs,
                authorizedAt = issuedAtMs,
                revokedAt = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            val plan = Plan(
                id = "plan-int-1",
                planId = "PRO_ANNUAL",
                productId = PlatformProductIds.POS_PARFUM,
                name = "Pro Tahunan",
                priceAmount = 500_000L,
                currency = "IDR",
                durationDays = 365,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = 3,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            planRepo.plans[plan.id] = plan
            planRepo.entitlements[plan.id] = listOf(
                PlanEntitlement("pe-1", plan.id, "pos.sales", "true", issuedAtMs),
                PlanEntitlement("pe-2", plan.id, "inventory.sync", "enabled", issuedAtMs),
                PlanEntitlement("pe-3", plan.id, "offline.debug", "false", issuedAtMs),
            )
            subRepo.subs["sub-int-1"] = Subscription(
                id = "sub-int-1",
                subscriptionId = "SUB-POS-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                planIdRef = plan.id,
                status = SubscriptionStatus.ACTIVE,
                startedAt = issuedAtMs,
                validUntil = issuedAtMs + 31_536_000_000L,
                graceUntil = issuedAtMs + 32_140_800_000L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            paymentRepo.payments["pay-int-1"] = Payment(
                id = "pay-int-1",
                paymentId = "PAY-POS-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                amount = 500_000L,
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "TRF-POS-001",
                proofUri = "content://proof/pos-1",
                paidAt = issuedAtMs,
                status = PaymentStatus.VERIFIED,
                verifiedAt = issuedAtMs,
                verificationNote = "Terverifikasi",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            paymentRepo.allocations += PaymentAllocation(
                id = "alloc-int-1",
                paymentIdRef = "pay-int-1",
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-int-1",
                allocatedAmount = 500_000L,
                createdAt = issuedAtMs,
            )
        }
    }

    private fun generateEcP256KeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()

    private fun encodePublicKeyPem(encoded: ByteArray): String {
        val b64 = Base64.getEncoder().encodeToString(encoded).chunked(64).joinToString("\n")
        return "-----BEGIN PUBLIC KEY-----\n$b64\n-----END PUBLIC KEY-----"
    }

    private class RollbackTransactionRunner(
        private val licenseRepo: InMemoryLicenseRepo,
        private val auditRepo: InMemoryAuditRepo,
    ) : TransactionRunner {
        private var depth = 0

        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            val isOuter = depth == 0
            depth++
            val savedLicenses = if (isOuter) licenseRepo.licenses.toMap() else emptyMap()
            val savedRequests = if (isOuter) licenseRepo.requests.toMap() else emptyMap()
            val savedEvents = if (isOuter) auditRepo.events.toList() else emptyList()
            return try {
                val res = block()
                if (isOuter && res is DomainResult.Failure) {
                    licenseRepo.restore(savedLicenses, savedRequests)
                    auditRepo.restore(savedEvents)
                }
                res
            } catch (t: Throwable) {
                if (isOuter) {
                    licenseRepo.restore(savedLicenses, savedRequests)
                    auditRepo.restore(savedEvents)
                }
                throw t
            } finally {
                depth--
            }
        }
    }

    private class InMemoryEcSigningService : SigningService {
        val keysByAlias = linkedMapOf<String, KeyPair>()
        var failNextSign = false

        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
        override fun isKeyAvailable(keystoreAlias: String): Boolean = keysByAlias.containsKey(keystoreAlias)
        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "pending"))

        override fun signPosCanonicalResponse(
            keyId: String,
            keystoreAlias: String,
            canonicalPayload: ByteArray,
        ): DomainResult<SigningPayloadResult> {
            if (failNextSign) {
                failNextSign = false
                return DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Simulated signing failure"))
            }
            val kp = keysByAlias[keystoreAlias]
                ?: return DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Missing key"))
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initSign(kp.private)
            sig.update(canonicalPayload)
            val der = sig.sign()
            return DomainResult.Success(
                SigningPayloadResult(
                    keyId = keyId,
                    signatureBase64 = Base64.getUrlEncoder().withoutPadding().encodeToString(der),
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
        var forcedBindingDevice: Device? = null
        override suspend fun create(device: Device) = DomainResult.Success(Unit)
        override suspend fun insertIgnore(device: Device) = DomainResult.Success(true)
        override suspend fun update(device: Device) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(devices[id])
        override suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String) =
            DomainResult.Success(
                forcedBindingDevice
                    ?: devices.values.firstOrNull { it.productId == productId && it.tenantId == tenantId && it.deviceId == deviceId },
            )
        override suspend fun getAllByDeviceId(deviceId: String) = DomainResult.Success(emptyList<Device>())
        override suspend fun getByTenant(productId: String, tenantId: String) = DomainResult.Success(emptyList<Device>())
        override suspend fun countActiveByBinding(productId: String, tenantId: String) = DomainResult.Success(0)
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

        override suspend fun getLicenseById(id: String) = DomainResult.Success(licenses[id])
        override suspend fun getByLicenseId(licenseId: String) = DomainResult.Success(licenses.values.firstOrNull { it.licenseId == licenseId })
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
        var failNextAppend = false

        fun restore(saved: List<AuditEvent>) {
            events.clear(); events.addAll(saved)
        }

        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            if (failNextAppend) {
                failNextAppend = false
                return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated audit append failure"))
            }
            events += event
            return DomainResult.Success(Unit)
        }

        override suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?> =
            DomainResult.Success(events.firstOrNull { it.eventId == eventId })

        override suspend fun getLatestEvent(): DomainResult<AuditEvent?> = DomainResult.Success(events.lastOrNull())
        override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> =
            DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))
        override fun observeAll() = flowOf(events.toList())
        override suspend fun count() = DomainResult.Success(events.size)
    }

    private class InMemoryPaymentRepo : PaymentRepository {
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
