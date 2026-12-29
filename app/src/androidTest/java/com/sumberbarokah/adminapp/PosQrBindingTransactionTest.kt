package com.sumberbarokah.adminapp

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseDecodeOutcome
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.security.AndroidKeystoreSigningService
import com.sumberbarokah.adminapp.core.security.PendingContractRootAuthorizationVerifier
import com.sumberbarokah.adminapp.core.security.PendingPosTrustedKeyProvisioningGate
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
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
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
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceFromQrUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.BootstrapAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequestUseCase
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
class PosQrBindingTransactionTest {

    private lateinit var database: AppDatabase
    private lateinit var signingService: AndroidKeystoreSigningService
    private val createdAliases = mutableListOf<String>()

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabaseCallback())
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
    fun roomEndToEnd_bindAuthorizeIssueIdempotentConflictAndRollback_andLaundryStaysDisabled() = runTest {
        val nowMs = 1_735_000_100_000L
        val issuedAtMs = 1_735_000_000_000L
        val expiresAtMs = 1_735_000_600_000L
        val req1 = "11111111-2222-4333-8444-555555555555"
        val req2 = "22222222-3333-4444-8555-666666666666"
        val tenant1 = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        val tenant2 = "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff"
        val device1 = "pos-room-dev-01"
        val deviceFp = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val challenge1 = Base64.getUrlEncoder().withoutPadding()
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
        val keyId = "adm-pos-m704c-${System.nanoTime()}"
        createdAliases += AndroidKeystoreSigningService.aliasFor(keyId)

        val bootstrap = BootstrapAdministratorUseCase(securityRepo, keyRepo, signingService, auditService, policy, clockEpochMs = { nowMs })
        assertTrue(bootstrap("258963".toCharArray(), "258963".toCharArray(), requestedKeyId = keyId) is DomainResult.Success)
        val unlock = UnlockAdministratorUseCase(securityRepo, auditService, txRunner, policy, clockEpochMs = { nowMs })
        val unlocked = unlock("258963".toCharArray()).getOrNull() as PinVerificationResult.Unlocked

        // Pastikan AppDatabaseCallback/DatabaseSeeder men-seed produk awal; Laundry tetap DISABLED_PENDING_CONTRACT.
        val seeded = database.productDao().count()
        assertEquals(2, seeded)
        val laundry = database.productDao().getByProductId(PlatformProductIds.LAUNDRY_MANAGEMENT)!!
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT.toEntity(), laundry.integrationStatus)

        val posEntity = database.productDao().getByProductId(PlatformProductIds.POS_PARFUM)!!
        database.productDao().update(posEntity.copy(integrationStatus = IntegrationStatus.ENABLED.toEntity()))

        val clock = QrClock { nowMs }
        val parser = MultiProductQrParser(LaundryQrParser(clock), PosLegacyQrParser(clock))
        val createOrResolveTenant = CreateOrResolveTenantFromProductRequestUseCase(productRepo, tenantRepo, auditService, txRunner, clockEpochMs = { nowMs })
        val registerOrResolveDevice = RegisterOrResolveDeviceUseCase(productRepo, tenantRepo, deviceRepo, auditService, txRunner, clockEpochMs = { nowMs })
        val bindUseCase = BindPosTenantAndDeviceFromQrUseCase(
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
        val authorizeUseCase = AuthorizeDeviceUseCase(productRepo, tenantRepo, deviceRepo, subRepo, planRepo, auditService, txRunner, clockEpochMs = { nowMs })
        val pendingIssueUseCase = IssuePosQrResponseUseCase(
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
            posTrustedKeyProvisioningGate = PendingPosTrustedKeyProvisioningGate(),
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
            reauthClockEpochMs = { unlocked.verifiedAtEpochMs + 100L },
            paymentRepository = paymentRepo,
        )
        val trustedIssueUseCase = IssuePosQrResponseUseCase(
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

        val wire1 = PosLegacyQrParser.encodeToWire(
            requestId = req1,
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = tenant1,
            deviceId = device1,
            deviceFingerprint = deviceFp,
            requestType = "REGISTER_TENANT",
            currentSequence = "0",
        )

        // 1. Bind baru di SQLite Room -> tenant1 dibuat dengan centralBusinessId != tenant1, device PENDING.
        val bind1 = (bindUseCase(BindPosTenantAndDeviceRequest(wire1, tenantDisplayName = "Toko Room 1")) as DomainResult.Success).value
        assertEquals(tenant1, bind1.tenantId)
        assertNotEquals(tenant1, bind1.centralBusinessId)
        assertEquals(DeviceStatus.PENDING, bind1.device.status)
        assertEquals(1, database.tenantDao().count())
        assertEquals(1, database.deviceDao().count())
        assertEquals(1, database.deviceBindingHistoryDao().count())

        // 2. Bind ulang idempotent -> tidak menduplikasi row.
        val bindRetry = (bindUseCase(BindPosTenantAndDeviceRequest(wire1)) as DomainResult.Success).value
        assertTrue(bindRetry.tenantResolvedExisting)
        assertTrue(bindRetry.deviceResolvedExisting)
        assertEquals(1, database.tenantDao().count())
        assertEquals(1, database.deviceDao().count())
        assertEquals(1, database.deviceBindingHistoryDao().count())

        // 3. Seed plan & subscription lalu otorisasi device PENDING -> ACTIVE.
        database.planDao().insert(
            PlanEntity("plan-it", "POS_PRO", PlatformProductIds.POS_PARFUM, "POS Pro", 200_000L, "IDR", 30, PlanType.SUBSCRIPTION.toEntity(), PlanStatus.ACTIVE.toEntity(), 7, 1, issuedAtMs, issuedAtMs),
        )
        database.planEntitlementDao().insert(PlanEntitlementEntity("pe-it", "plan-it", "pos.sales", "true", issuedAtMs))
        database.subscriptionDao().insert(
            SubscriptionEntity("sub-it", "SUB-IT", PlatformProductIds.POS_PARFUM, tenant1, "plan-it", SubscriptionStatus.ACTIVE.toEntity(), issuedAtMs, issuedAtMs + 86_400_000L * 30L, issuedAtMs + 86_400_000L * 37L, false, SubscriptionSource.MANUAL_PAYMENT.toEntity(), issuedAtMs, issuedAtMs),
        )
        database.paymentDao().insert(
            PaymentEntity(
                id = "pay-it",
                paymentId = "PAY-IT",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenant1,
                amount = 200_000L,
                currency = "IDR",
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "TRF-IT",
                proofUri = "content://proof/it",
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
                id = "alloc-it",
                paymentIdRef = "pay-it",
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-it",
                allocatedAmount = 200_000L,
                createdAt = issuedAtMs,
            ),
        )
        val authorized = (authorizeUseCase(bind1.device.id, "Aktivasi kasir POS", unlocked.reauthenticationProof) as DomainResult.Success).value
        assertEquals(DeviceStatus.ACTIVE, authorized.status)
        assertEquals(2, database.deviceBindingHistoryDao().count())

        // 4. Trusted gate fail-closed tetap memblokir jika key belum diprovision.
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, pendingIssueUseCase(wire1, unlocked.reauthenticationProof).errorOrNull()?.code)
        assertEquals(0, database.licenseRecordDao().count())

        // 5. Issue sukses dengan Android Keystore & Room + verifikasi ECDSA P-256 DER terhadap X.509 SPKI.
        val issued = (trustedIssueUseCase(wire1, unlocked.reauthenticationProof) as DomainResult.Success).value
        assertEquals(1L, issued.payload.sequenceNumber)
        assertEquals(tenant1, issued.payload.tenantId)
        val decoded = PosQrResponseCodec.decodeWire(issued.wireResponse) as PosQrResponseDecodeOutcome.Valid
        val storedKey = database.signingKeyDao().getByKeyId(keyId)!!
        assertTrue(PosQrSignatureVerifier.verifyDecodedResponse(decoded.decoded, storedKey.publicKeyPem!!))
        assertEquals(1, database.licenseRecordDao().count())
        assertEquals(1, database.issuanceRequestDao().count())

        // 6. Konflik binding lintas tenant dengan device1 yang sama -> BINDING_MISMATCH + audit FAILURE ter-commit.
        val auditBeforeConflict = database.auditEventDao().count()
        val conflictWire = PosLegacyQrParser.encodeToWire(
            requestId = req2,
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = tenant2,
            deviceId = device1,
            deviceFingerprint = deviceFp,
            requestType = "REGISTER_TENANT",
            currentSequence = "0",
        )
        assertEquals(DomainErrorCode.BINDING_MISMATCH, bindUseCase(BindPosTenantAndDeviceRequest(conflictWire)).errorOrNull()?.code)
        assertEquals(1, database.tenantDao().count())
        assertEquals(auditBeforeConflict + 1, database.auditEventDao().count())
        assertEquals(AuditOutcome.FAILURE.toEntity(), database.auditEventDao().getLatestEvent()!!.outcome)

        // 7. Rollback atomik SQLite saat device insert gagal setelah tenant baru dibuat di transaksi yang sama.
        val failingDeviceRepo = object : DeviceRepository by deviceRepo {
            override suspend fun insertIgnore(device: Device): DomainResult<Boolean> =
                DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulasi kegagalan SQLite device"))
        }
        val rollbackRegisterDevice = RegisterOrResolveDeviceUseCase(productRepo, tenantRepo, failingDeviceRepo, auditService, txRunner, clockEpochMs = { nowMs })
        val rollbackBinder = BindPosTenantAndDeviceFromQrUseCase(
            multiProductQrParser = parser,
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = failingDeviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            createOrResolveTenantUseCase = createOrResolveTenant,
            registerOrResolveDeviceUseCase = rollbackRegisterDevice,
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
        )
        val tenantCountBeforeRollback = database.tenantDao().count()
        val auditCountBeforeRollback = database.auditEventDao().count()
        val rollbackWire = PosLegacyQrParser.encodeToWire(
            requestId = "33333333-4444-4555-8666-777777777777",
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = tenant2,
            deviceId = "pos-room-dev-99",
            deviceFingerprint = deviceFp,
            requestType = "REGISTER_TENANT",
            currentSequence = "0",
        )
        assertEquals(DomainErrorCode.STORAGE_FAILURE, rollbackBinder(BindPosTenantAndDeviceRequest(rollbackWire)).errorOrNull()?.code)
        assertEquals(tenantCountBeforeRollback, database.tenantDao().count())
        assertEquals(auditCountBeforeRollback, database.auditEventDao().count())
        assertFalse(database.tenantDao().getByTenantId(tenant2) != null)
    }
}
