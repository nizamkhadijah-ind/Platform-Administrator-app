package com.sumberbarokah.adminapp

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseDecodeOutcome
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.security.AndroidKeystoreSigningService
import com.sumberbarokah.adminapp.core.security.PendingContractRootAuthorizationVerifier
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.data.local.entity.PaymentEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentMethod
import com.sumberbarokah.adminapp.data.local.entity.PaymentStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanEntitlementEntity
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.data.repository.AdminSecurityStateRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.DeviceRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.LicenseRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.PaymentRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.PlanRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.ProductRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.data.repository.SigningKeyRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.SubscriptionRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.TenantRepositoryImpl
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.BootstrapAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Base64

@RunWith(AndroidJUnit4::class)
class PosQrResponseTransactionTest {

    private lateinit var database: AppDatabase
    private lateinit var signingService: AndroidKeystoreSigningService
    private val createdAliases = mutableListOf<String>()

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        signingService = AndroidKeystoreSigningService(PendingContractRootAuthorizationVerifier())
    }

    @After
    fun tearDown() {
        createdAliases.forEach { signingService.deleteUncommittedKey(it) }
        createdAliases.clear()
        database.close()
    }

    @Test
    fun androidKeystoreAndRoom_issuePosQrResponse_verifiesWithX509Spki_idempotentAndRollbackSafe() = runTest {
        val nowMs = 1_735_000_100_000L
        val issuedAtMs = 1_735_000_000_000L
        val expiresAtMs = 1_735_000_600_000L
        val requestId = "11111111-2222-4333-8444-555555555555"
        val posTenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        val centralBusinessId = "cbid-room-internal-uuid-123"
        val posDeviceId = "pos-dev-room-01"
        val deviceFp = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val challengeB64 = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(ByteArray(32) { idx -> (idx + 11).toByte() })

        val txRunner = RoomTransactionRunner(database)
        val securityRepo = AdminSecurityStateRepositoryImpl(database.adminSecurityStateDao())
        val keyRepo = SigningKeyRepositoryImpl(database.signingKeyDao())
        val auditRepo = AuditRepositoryImpl(database.auditEventDao())
        val productRepo = ProductRepositoryImpl(database.productDao())
        val tenantRepo = TenantRepositoryImpl(database.productDao(), database.tenantDao())
        val deviceRepo = DeviceRepositoryImpl(database.productDao(), database.tenantDao(), database.deviceDao(), database.deviceBindingHistoryDao())
        val subRepo = SubscriptionRepositoryImpl(database.productDao(), database.tenantDao(), database.planDao(), database.subscriptionDao())
        val planRepo = PlanRepositoryImpl(database.productDao(), database.planDao(), database.planEntitlementDao())
        val paymentRepo = PaymentRepositoryImpl(database.productDao(), database.tenantDao(), database.paymentDao(), database.paymentAllocationDao())
        val licenseRepo = LicenseRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.deviceDao(),
            database.subscriptionDao(),
            database.planDao(),
            database.licenseRecordDao(),
            database.issuanceRequestDao(),
        )

        val policy = PinSecurityPolicy()
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs })
        val keyId = "adm-pos-it-${System.nanoTime()}"
        createdAliases += AndroidKeystoreSigningService.aliasFor(keyId)

        val bootstrap = BootstrapAdministratorUseCase(
            securityStateRepository = securityRepo,
            signingKeyRepository = keyRepo,
            signingService = signingService,
            auditService = auditService,
            pinSecurityPolicy = policy,
            clockEpochMs = { nowMs },
        )
        assertTrue(bootstrap("258963".toCharArray(), "258963".toCharArray(), requestedKeyId = keyId) is DomainResult.Success)

        val unlock = UnlockAdministratorUseCase(securityRepo, auditService, txRunner, policy, clockEpochMs = { nowMs })
        val unlocked = unlock("258963".toCharArray()).getOrNull() as PinVerificationResult.Unlocked

        // Seed POS_PARFUM ENABLED, tenant, device, plan, entitlements, subscription di Room.
        database.productDao().insert(
            ProductEntity(
                id = "prod-pos-it",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum Refill",
                applicationId = "com.sumberbarokah.posparfumrefill",
                androidNamespace = "com.sumberbarokah.posparfumrefill",
                currentContractVersion = "v1",
                status = ProductStatus.ACTIVE.toEntity(),
                adapterKey = "pos_parfum",
                integrationStatus = IntegrationStatus.ENABLED.toEntity(),
                metadataJson = "{}",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.tenantDao().insert(
            TenantEntity(
                id = centralBusinessId,
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                displayName = "Parfum Melati",
                ownerName = "Sari",
                contactPhone = null,
                email = null,
                businessReference = null,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION.toEntity(),
                status = TenantStatus.ACTIVE.toEntity(),
                notes = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.deviceDao().insert(
            Device(
                id = "dev-room-it",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                deviceId = posDeviceId,
                deviceLabel = "Kasir POS",
                appVersion = "1.0.0",
                contractVersion = "v1",
                status = DeviceStatus.ACTIVE,
                firstSeenAt = issuedAtMs,
                authorizedAt = issuedAtMs,
                revokedAt = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ).toEntity(),
        )
        database.planDao().insert(
            PlanEntity(
                id = "plan-pos-it",
                planId = "POS_PRO",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Pro",
                priceAmount = 200_000L,
                currency = "IDR",
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION.toEntity(),
                status = PlanStatus.ACTIVE.toEntity(),
                graceDays = 7,
                maxDevices = 3,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.planEntitlementDao().insert(
            PlanEntitlementEntity("pe-it-1", "plan-pos-it", "pos.sales", "true", issuedAtMs),
        )
        database.planEntitlementDao().insert(
            PlanEntitlementEntity("pe-it-2", "plan-pos-it", "analytics.basic", "enabled", issuedAtMs),
        )
        database.subscriptionDao().insert(
            SubscriptionEntity(
                id = "sub-pos-it",
                subscriptionId = "SUB-IT-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                planIdRef = "plan-pos-it",
                status = SubscriptionStatus.ACTIVE.toEntity(),
                startedAt = issuedAtMs,
                validUntil = issuedAtMs + 86_400_000L * 30L,
                graceUntil = issuedAtMs + 86_400_000L * 37L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT.toEntity(),
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.paymentDao().insert(
            PaymentEntity(
                id = "pay-pos-it",
                paymentId = "PAY-IT-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                amount = 200_000L,
                currency = "IDR",
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "TRF-IT-1",
                proofUri = "content://proof/it-1",
                paidAt = issuedAtMs,
                status = PaymentStatus.VERIFIED,
                verifiedAt = issuedAtMs,
                verificationNote = "Terverifikasi",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.paymentAllocationDao().insert(
            PaymentAllocationEntity(
                id = "alloc-pos-it",
                paymentIdRef = "pay-pos-it",
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-pos-it",
                allocatedAmount = 200_000L,
                createdAt = issuedAtMs,
            ),
        )

        val clock = QrClock { nowMs }
        val parser = MultiProductQrParser(LaundryQrParser(clock), PosLegacyQrParser(clock))
        val useCase = IssuePosQrResponseUseCase(
            multiProductQrParser = parser,
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            signingKeyRepository = keyRepo,
            adminSecurityStateRepository = securityRepo,
            signingService = signingService,
            posTrustedKeyProvisioningGate = object : PosTrustedKeyProvisioningGate {
                override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
            },
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
            reauthClockEpochMs = { unlocked.verifiedAtEpochMs + 100L },
            paymentRepository = paymentRepo,
        )

        val rawRequest = PosLegacyQrParser.encodeToWire(
            requestId = requestId,
            challengeId = challengeB64,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = posTenantId,
            deviceId = posDeviceId,
            deviceFingerprint = deviceFp,
            requestType = "LICENSE_REFRESH",
            currentSequence = "1",
        )

        val firstRes = useCase(rawRequest, unlocked.reauthenticationProof)
        assertTrue(firstRes is DomainResult.Success)
        val first = (firstRes as DomainResult.Success).value

        assertEquals(posTenantId, first.payload.tenantId)
        assertNotEquals(centralBusinessId, first.payload.tenantId)
        assertEquals(2L, first.payload.sequenceNumber)
        assertEquals(listOf("analytics.basic", "pos.sales"), first.payload.entitlements)

        val decoded = PosQrResponseCodec.decodeWire(first.wireResponse)
        assertTrue(decoded is PosQrResponseDecodeOutcome.Valid)
        val validDecoded = (decoded as PosQrResponseDecodeOutcome.Valid).decoded

        // Verifikasi ECDSA P-256 DER memakai public key X.509 SPKI yang diekspor dari Keystore.
        val exportedPem = signingService.exportPublicKey(keyId, AndroidKeystoreSigningService.aliasFor(keyId))
            .getOrNull()!!.publicKeyPem
        assertTrue(PosQrSignatureVerifier.verifyDecodedResponse(validDecoded, exportedPem))

        // Idempotent retry di Room mengembalikan wire yang identik tanpa record ganda.
        val retry = useCase(rawRequest, unlocked.reauthenticationProof).getOrNull()!!
        assertTrue(retry.isIdempotentRetry)
        assertEquals(first.wireResponse, retry.wireResponse)
        assertEquals(1, database.licenseRecordDao().count())
        assertEquals(1, database.issuanceRequestDao().count())

        // Replay request berbeda dengan request_id sama wajib ditolak & tidak menambah row.
        val replayChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 0x42 })
        val replayReq = PosLegacyQrParser.encodeToWire(
            requestId = requestId,
            challengeId = replayChallenge,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = posTenantId,
            deviceId = posDeviceId,
            deviceFingerprint = deviceFp,
            requestType = "LICENSE_REFRESH",
            currentSequence = "1",
        )
        val replayRes = useCase(replayReq, unlocked.reauthenticationProof)
        assertEquals(DomainErrorCode.REPLAY_DETECTED, replayRes.errorOrNull()?.code)
        assertEquals(1, database.licenseRecordDao().count())

        // Pastikan sign() umum T04 tetap fail-closed untuk kontrak lain.
        assertFalse(signingService.sign(keyId, AndroidKeystoreSigningService.aliasFor(keyId), "abc".toByteArray()) is DomainResult.Success)
    }
}
