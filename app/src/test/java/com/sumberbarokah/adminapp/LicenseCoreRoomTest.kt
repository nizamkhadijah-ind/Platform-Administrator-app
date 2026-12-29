package com.sumberbarokah.adminapp

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosCatalogMetadata
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseDecodeOutcome
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.adapter.LaundryAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.PosParfumAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.ProductAdapterRegistry
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.data.local.entity.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.AdminSecurityStateEntity
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.DeviceEntity
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.data.local.entity.PaymentEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentMethod
import com.sumberbarokah.adminapp.data.local.entity.PaymentStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanEntitlementEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanType
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyEntity
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyRole
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyStatus
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionSource
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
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
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.LicenseCore
import com.sumberbarokah.adminapp.domain.service.LicenseIssuanceCommand
import com.sumberbarokah.adminapp.domain.usecase.license.GetLicenseHistoryRequest
import com.sumberbarokah.adminapp.domain.usecase.license.GetLicenseHistoryUseCase
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseModerationAction
import com.sumberbarokah.adminapp.domain.usecase.license.ObserveLicensesUseCase
import com.sumberbarokah.adminapp.domain.usecase.license.SuspendOrRevokeLicenseRequest
import com.sumberbarokah.adminapp.domain.usecase.license.SuspendOrRevokeLicenseUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LicenseCoreRoomTest {

    private lateinit var database: AppDatabase
    private lateinit var txRunner: RoomTransactionRunner
    private lateinit var productRepo: ProductRepositoryImpl
    private lateinit var tenantRepo: TenantRepositoryImpl
    private lateinit var deviceRepo: DeviceRepositoryImpl
    private lateinit var planRepo: PlanRepositoryImpl
    private lateinit var subscriptionRepo: SubscriptionRepositoryImpl
    private lateinit var paymentRepo: PaymentRepositoryImpl
    private lateinit var licenseRepo: LicenseRepositoryImpl
    private lateinit var signingKeyRepo: SigningKeyRepositoryImpl
    private lateinit var securityStateRepo: AdminSecurityStateRepositoryImpl
    private lateinit var auditRepo: AuditRepositoryImpl
    private lateinit var signingService: TestEcSigningService

    private var nowOffsetMs = 0L
    private val baseNowMs = 1_735_000_100_000L
    private val issuedAtMs = 1_735_000_000_000L
    private val expiresAtMs = 1_735_000_600_000L
    private val posTenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val centralBusinessId = "cbid-room-001"
    private val posDeviceId = "pos-room-dev-1"
    private val deviceFp = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val reqId1 = "11111111-2222-4333-8444-555555555555"
    private val reqId2 = "22222222-3333-4444-8555-666666666666"
    private val chal1 = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { (it + 1).toByte() })
    private val chal2 = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { (it + 21).toByte() })
    private lateinit var keyPem: String

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabaseCallback())
            .allowMainThreadQueries()
            .build()

        txRunner = RoomTransactionRunner(database)
        productRepo = ProductRepositoryImpl(database.productDao())
        tenantRepo = TenantRepositoryImpl(database.productDao(), database.tenantDao())
        deviceRepo = DeviceRepositoryImpl(database.productDao(), database.tenantDao(), database.deviceDao(), database.deviceBindingHistoryDao())
        planRepo = PlanRepositoryImpl(database.productDao(), database.planDao(), database.planEntitlementDao())
        subscriptionRepo = SubscriptionRepositoryImpl(database.productDao(), database.tenantDao(), database.planDao(), database.subscriptionDao())
        paymentRepo = PaymentRepositoryImpl(database.productDao(), database.tenantDao(), database.paymentDao(), database.paymentAllocationDao())
        licenseRepo = LicenseRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.deviceDao(),
            database.subscriptionDao(),
            database.planDao(),
            database.licenseRecordDao(),
            database.issuanceRequestDao(),
        )
        signingKeyRepo = SigningKeyRepositoryImpl(database.signingKeyDao())
        securityStateRepo = AdminSecurityStateRepositoryImpl(database.adminSecurityStateDao())
        auditRepo = AuditRepositoryImpl(database.auditEventDao())
        signingService = TestEcSigningService()
        seedRoomFixtures()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun seededDatabase_honorsDefaultDisabledStatus_thenIssuesMonotonically_preservesSnapshot_andModeratesInRoom() = runTest {
        // 1. DatabaseSeeder awalnya menandai POS_PARFUM & LAUNDRY_MANAGEMENT sebagai DISABLED_PENDING_CONTRACT.
        val seededPos = database.productDao().getByProductId(PlatformProductIds.POS_PARFUM)!!
        val seededLaundry = database.productDao().getByProductId(PlatformProductIds.LAUNDRY_MANAGEMENT)!!
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, seededPos.integrationStatus)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, seededLaundry.integrationStatus)

        val core = buildCore(auditRepo)
        val blockedInitial = core.issueFromQr(
            LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof()),
        )
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, blockedInitial.errorOrNull()?.code)
        assertEquals(0, database.licenseRecordDao().count())

        // 2. Aktifkan integrasi POS_PARFUM di Room; Laundry tetap DISABLED_PENDING_CONTRACT.
        database.productDao().update(seededPos.copy(integrationStatus = IntegrationStatus.ENABLED, currentContractVersion = "v1"))

        val firstRes = core.issueFromQr(
            LicenseIssuanceCommand(
                rawQrString = posWire(reqId1, chal1, 2L),
                reauthProof = proof(),
                catalogMetadata = PosCatalogMetadata(catalogVersion = "2026.03"),
            ),
        )
        assertTrue(firstRes is DomainResult.Success)
        val first = (firstRes as DomainResult.Success).value
        assertEquals(3L, first.payload.sequenceNumber)
        assertEquals(posTenantId, first.payload.tenantId)
        assertEquals(listOf("inventory.sync", "pos.sales"), first.payload.entitlements)

        val dec = (PosQrResponseCodec.decodeWire(first.wireResponse) as PosQrResponseDecodeOutcome.Valid).decoded
        assertTrue(PosQrSignatureVerifier.verifyDecodedResponse(dec, keyPem))

        // 3. Challenge reuse across different request_id must fail via Room DAO check.
        val challengeReplay = core.issueFromQr(
            LicenseIssuanceCommand(posWire(reqId2, chal1, 3L), proof()),
        )
        assertEquals(DomainErrorCode.REPLAY_DETECTED, challengeReplay.errorOrNull()?.code)

        // 4. Modify Plan code & add entitlement in Room after issuance #1; retry reqId1 keeps exact snapshot.
        val existingPlan = database.planDao().getById("plan-room-1")!!
        database.planDao().update(existingPlan.copy(planId = "PRO_V2"))
        database.planEntitlementDao().insert(
            PlanEntitlementEntity("pe-room-new", existingPlan.id, "multi.outlet", "true", baseNowMs),
        )

        val retry = core.issueFromQr(
            LicenseIssuanceCommand(posWire(reqId1, chal1, 2L), proof()),
        ).getOrNull()!!
        assertTrue(retry.isIdempotentRetry)
        assertEquals(first.wireResponse, retry.wireResponse)
        assertEquals("PRO_ANNUAL", retry.payload.planCode)
        assertEquals(listOf("inventory.sync", "pos.sales"), retry.payload.entitlements)

        // 5. Issue second license with new request & challenge -> monotonic seq=4 + updated plan/entitlements.
        nowOffsetMs = 10_000L
        val second = core.issueFromQr(
            LicenseIssuanceCommand(posWire(reqId2, chal2, 1L), proof()),
        ).getOrNull()!!
        assertEquals(4L, second.payload.sequenceNumber)
        assertEquals("PRO_V2", second.payload.planCode)
        assertEquals(listOf("inventory.sync", "multi.outlet", "pos.sales"), second.payload.entitlements)

        // 6. Suspend & Revoke in Room via UseCase + check History & Flow ordering.
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { baseNowMs + nowOffsetMs })
        val moderateUc = SuspendOrRevokeLicenseUseCase(
            licenseRepository = licenseRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            reauthClockEpochMs = { baseNowMs + nowOffsetMs },
        )
        val historyUc = GetLicenseHistoryUseCase(licenseRepo)
        val observeUc = ObserveLicensesUseCase(licenseRepo)

        val suspended = moderateUc(
            SuspendOrRevokeLicenseRequest(first.licenseRecord.licenseId, LicenseModerationAction.SUSPEND, "Audit lapangan", proof()),
        ).getOrNull()!!
        assertEquals(LicenseStatus.SUSPENDED, suspended.licenseRecord.status)

        val persistedLic1 = database.licenseRecordDao().getById(first.licenseRecord.id)!!
        assertEquals(first.licenseRecord.entitlementSnapshotJson, persistedLic1.entitlementSnapshotJson)
        assertEquals(first.licenseRecord.signature, persistedLic1.signature)
        assertEquals(first.licenseRecord.licenseSequence, persistedLic1.licenseSequence)

        val historyPage = historyUc(GetLicenseHistoryRequest(tenantId = posTenantId, page = 0, pageSize = 10)).getOrNull()!!
        assertEquals(listOf(second.licenseRecord.id, first.licenseRecord.id), historyPage.items.map { it.id })
        val observed = observeUc.observeByTenant(posTenantId, "dev-room-1").first()
        assertEquals(listOf(second.licenseRecord.id, first.licenseRecord.id), observed.map { it.id })
    }

    @Test
    fun roomTransaction_rollsBackAllTables_whenSigningOrAuditFails() = runTest {
        val pos = database.productDao().getByProductId(PlatformProductIds.POS_PARFUM)!!
        database.productDao().update(pos.copy(integrationStatus = IntegrationStatus.ENABLED, currentContractVersion = "v1"))

        // 1. Failure inside signing rolls back DB transaction completely.
        val core = buildCore(auditRepo)
        signingService.failNextSign = true
        val signFail = core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof()))
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, signFail.errorOrNull()?.code)
        assertEquals(0, database.licenseRecordDao().count())
        assertEquals(0, database.issuanceRequestDao().count())
        assertEquals(0, database.auditEventDao().count())

        // 2. Failure on audit append inside SQLite transaction rolls back inserted license_records & issuance_requests.
        val failingAuditRepo = object : AuditRepository by auditRepo {
            override suspend fun append(event: AuditEvent): DomainResult<Unit> =
                DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated SQLite audit failure"))
        }
        val auditFailCore = buildCore(failingAuditRepo)
        val auditFail = auditFailCore.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof()))
        assertEquals(DomainErrorCode.STORAGE_FAILURE, auditFail.errorOrNull()?.code)
        assertEquals(0, database.licenseRecordDao().count())
        assertEquals(0, database.issuanceRequestDao().count())
        assertEquals(0, database.auditEventDao().count())
    }

    @Test
    fun roomManualPaymentVerification_blocksUnallocatedOrPending_andAllowsVerifiedOrDemo() = runTest {
        val pos = database.productDao().getByProductId(PlatformProductIds.POS_PARFUM)!!
        database.productDao().update(pos.copy(integrationStatus = IntegrationStatus.ENABLED, currentContractVersion = "v1"))

        // 1. paymentRepository == null pada MANUAL_PAYMENT -> PAYMENT_NOT_VERIFIED
        val coreNoPayRepo = buildCore(auditRepo, includePaymentRepo = false)
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            coreNoPayRepo.assessReadiness(posWire(reqId1, chal1, 0L)).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            coreNoPayRepo.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof())).errorOrNull()?.code,
        )

        // 2. Hapus alokasi pada Room -> MANUAL_PAYMENT tanpa alokasi gagal PAYMENT_NOT_VERIFIED
        val core = buildCore(auditRepo)
        database.openHelper.writableDatabase.execSQL("DELETE FROM payment_allocations WHERE id = ?", arrayOf("alloc-room-1"))
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            core.assessReadiness(posWire(reqId1, chal1, 0L)).errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof())).errorOrNull()?.code,
        )
        assertEquals(0, database.licenseRecordDao().count())

        // 3. Alokasi ke payment PENDING_VERIFICATION -> tetap PAYMENT_NOT_VERIFIED
        database.paymentDao().insert(
            PaymentEntity(
                id = "pay-room-pending",
                paymentId = "PAY-ROOM-PEND",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                amount = 500_000L,
                currency = "IDR",
                method = PaymentMethod.CASH,
                referenceNumber = null,
                proofUri = null,
                paidAt = issuedAtMs,
                status = PaymentStatus.PENDING_VERIFICATION,
                verifiedAt = null,
                verificationNote = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.paymentAllocationDao().insert(
            PaymentAllocationEntity(
                id = "alloc-room-pending",
                paymentIdRef = "pay-room-pending",
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-room-1",
                allocatedAmount = 500_000L,
                createdAt = issuedAtMs,
            ),
        )
        assertEquals(
            DomainErrorCode.PAYMENT_NOT_VERIFIED,
            core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof())).errorOrNull()?.code,
        )

        // 4. Subscription DEMO / TRIAL tanpa pembayaran tetap berhasil walaupun tanpa alokasi pembayaran
        database.openHelper.writableDatabase.execSQL("DELETE FROM payment_allocations WHERE id = ?", arrayOf("alloc-room-pending"))
        val sub = database.subscriptionDao().getById("sub-room-1")!!
        database.subscriptionDao().update(
            sub.copy(
                status = SubscriptionStatus.TRIAL,
                source = SubscriptionSource.DEMO,
            ),
        )
        val demoIssued = coreNoPayRepo.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof()))
        assertTrue(demoIssued is DomainResult.Success)
        assertEquals(1, database.licenseRecordDao().count())
    }

    @Test
    fun roomIdempotentRetry_runsBeforeEligibility_andRejectsSuspendedRevokedSuperseded() = runTest {
        val pos = database.productDao().getByProductId(PlatformProductIds.POS_PARFUM)!!
        database.productDao().update(pos.copy(integrationStatus = IntegrationStatus.ENABLED, currentContractVersion = "v1"))

        val core = buildCore(auditRepo)
        val first = (core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof())) as DomainResult.Success).value
        val auditCountAfterFirst = database.auditEventDao().count()

        // Setelah lic1 terbit, buat state subscription EXPIRED dan hapus alokasi payment.
        val sub = database.subscriptionDao().getById("sub-room-1")!!
        database.subscriptionDao().update(
            sub.copy(
                status = SubscriptionStatus.EXPIRED,
                validUntil = baseNowMs - 10_000L,
                graceUntil = baseNowMs - 5_000L,
            ),
        )
        database.openHelper.writableDatabase.execSQL("DELETE FROM payment_allocations WHERE id = ?", arrayOf("alloc-room-1"))

        // Retry reqId1 tetap sukses sebelum loadVerifiedContext & tidak menambah row.
        val readyRetry = core.assessReadiness(posWire(reqId1, chal1, 0L))
        assertTrue(readyRetry is DomainResult.Success)
        assertTrue((readyRetry as DomainResult.Success).value.isIdempotentRetry)

        val retry = (core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof())) as DomainResult.Success).value
        assertTrue(retry.isIdempotentRetry)
        assertEquals(first.wireResponse, retry.wireResponse)
        assertEquals(first.signatureBase64Url, retry.signatureBase64Url)
        assertEquals(1, database.licenseRecordDao().count())
        assertEquals(1, database.issuanceRequestDao().count())
        assertEquals(auditCountAfterFirst, database.auditEventDao().count())

        // Moderasi ke SUSPENDED -> retry ditolak CONFLICT.
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { baseNowMs + nowOffsetMs })
        val moderateUc = SuspendOrRevokeLicenseUseCase(
            licenseRepository = licenseRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            reauthClockEpochMs = { baseNowMs + nowOffsetMs },
        )
        assertTrue(
            moderateUc(
                SuspendOrRevokeLicenseRequest(first.licenseRecord.licenseId, LicenseModerationAction.SUSPEND, "Audit", proof()),
            ) is DomainResult.Success,
        )
        assertEquals(DomainErrorCode.CONFLICT, core.assessReadiness(posWire(reqId1, chal1, 0L)).errorOrNull()?.code)
        assertEquals(DomainErrorCode.CONFLICT, core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof())).errorOrNull()?.code)

        // Moderasi ke REVOKED -> retry tetap ditolak CONFLICT.
        assertTrue(
            moderateUc(
                SuspendOrRevokeLicenseRequest(first.licenseRecord.licenseId, LicenseModerationAction.REVOKE, "Cabut", proof()),
            ) is DomainResult.Success,
        )
        assertEquals(DomainErrorCode.CONFLICT, core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof())).errorOrNull()?.code)

        // Status SUPERSEDED -> retry juga ditolak CONFLICT.
        assertTrue(licenseRepo.updateLicenseStatus(first.licenseRecord.id, LicenseStatus.SUPERSEDED) is DomainResult.Success)
        assertEquals(DomainErrorCode.CONFLICT, core.assessReadiness(posWire(reqId1, chal1, 0L)).errorOrNull()?.code)
        assertEquals(DomainErrorCode.CONFLICT, core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 0L), proof())).errorOrNull()?.code)
    }

    @Test
    fun roomIdempotentRetryAfterQrExpiry_succeedsForExactMatch_andRejectsUnissuedExpiredReplayOrBlockedStatuses() = runTest {
        val pos = database.productDao().getByProductId(PlatformProductIds.POS_PARFUM)!!
        database.productDao().update(pos.copy(integrationStatus = IntegrationStatus.ENABLED, currentContractVersion = "v1"))

        val core = buildCore(auditRepo)
        val issuedWire = posWire(reqId1, chal1, 0L)
        val first = (core.issueFromQr(LicenseIssuanceCommand(issuedWire, proof())) as DomainResult.Success).value
        val auditCountAfterFirst = database.auditEventDao().count()
        val firstResponseDigest = PosQrSignatureVerifier.sha256Hex(first.wireResponse.toByteArray(Charsets.UTF_8))

        // Majukan jam melewati expiry QR.
        nowOffsetMs = (expiresAtMs - baseNowMs) + 60_000L

        // A. Retry identik setelah expiry -> sukses dengan response, signature, sequence, licenseId, digest identik.
        val readyRetry = core.assessReadiness(issuedWire)
        assertTrue(readyRetry is DomainResult.Success)
        assertTrue((readyRetry as DomainResult.Success).value.isIdempotentRetry)
        assertEquals(first.licenseRecord.licenseSequence, readyRetry.value.nextSequence)

        val retry = (core.issueFromQr(LicenseIssuanceCommand(issuedWire, proof())) as DomainResult.Success).value
        assertTrue(retry.isIdempotentRetry)
        assertEquals(first.wireResponse, retry.wireResponse)
        assertEquals(first.signatureBase64Url, retry.signatureBase64Url)
        assertEquals(first.licenseRecord.licenseSequence, retry.licenseRecord.licenseSequence)
        assertEquals(first.licenseRecord.licenseId, retry.licenseRecord.licenseId)
        assertEquals(
            firstResponseDigest,
            PosQrSignatureVerifier.sha256Hex(retry.wireResponse.toByteArray(Charsets.UTF_8)),
        )
        assertEquals(first.issuanceRequest.responseDigest, retry.issuanceRequest.responseDigest)
        assertEquals(1, database.licenseRecordDao().count())
        assertEquals(1, database.issuanceRequestDao().count())
        assertEquals(auditCountAfterFirst, database.auditEventDao().count())

        // B. Request expired yang belum pernah diterbitkan -> ditolak REQUEST_EXPIRED tanpa perubahan DB.
        val unissuedExpiredWire = posWire(reqId2, chal2, 0L)
        assertEquals(DomainErrorCode.REQUEST_EXPIRED, core.assessReadiness(unissuedExpiredWire).errorOrNull()?.code)
        assertEquals(
            DomainErrorCode.REQUEST_EXPIRED,
            core.issueFromQr(LicenseIssuanceCommand(unissuedExpiredWire, proof())).errorOrNull()?.code,
        )
        assertEquals(1, database.licenseRecordDao().count())
        assertEquals(1, database.issuanceRequestDao().count())
        assertEquals(auditCountAfterFirst, database.auditEventDao().count())

        // C. Request ID sama tetapi requestDigest berbeda -> REPLAY_DETECTED.
        assertEquals(DomainErrorCode.REPLAY_DETECTED, core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal1, 5L), proof())).errorOrNull()?.code)

        // D. Request ID sama tetapi challengeDigest berbeda -> REPLAY_DETECTED.
        assertEquals(DomainErrorCode.REPLAY_DETECTED, core.issueFromQr(LicenseIssuanceCommand(posWire(reqId1, chal2, 0L), proof())).errorOrNull()?.code)

        // E. Request ID sama tetapi tenant_id atau device_id berbeda -> REPLAY_DETECTED.
        val otherTenantWire = PosLegacyQrParser.encodeToWire(
            requestId = reqId1,
            challengeId = chal1,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff",
            deviceId = posDeviceId,
            deviceFingerprint = deviceFp,
            requestType = "LICENSE_REFRESH",
            currentSequence = "0",
        )
        val otherDeviceWire = PosLegacyQrParser.encodeToWire(
            requestId = reqId1,
            challengeId = chal1,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = posTenantId,
            deviceId = "pos-room-dev-other",
            deviceFingerprint = deviceFp,
            requestType = "LICENSE_REFRESH",
            currentSequence = "0",
        )
        assertEquals(DomainErrorCode.REPLAY_DETECTED, core.issueFromQr(LicenseIssuanceCommand(otherTenantWire, proof())).errorOrNull()?.code)
        assertEquals(DomainErrorCode.REPLAY_DETECTED, core.issueFromQr(LicenseIssuanceCommand(otherDeviceWire, proof())).errorOrNull()?.code)

        // F. Lisensi SUSPENDED / REVOKED / SUPERSEDED tidak boleh dipulihkan melalui retry setelah expiry.
        for (blocked in listOf(LicenseStatus.SUSPENDED, LicenseStatus.REVOKED, LicenseStatus.SUPERSEDED)) {
            assertTrue(licenseRepo.updateLicenseStatus(first.licenseRecord.id, blocked) is DomainResult.Success)
            assertEquals(DomainErrorCode.CONFLICT, core.assessReadiness(issuedWire).errorOrNull()?.code)
            assertEquals(DomainErrorCode.CONFLICT, core.issueFromQr(LicenseIssuanceCommand(issuedWire, proof())).errorOrNull()?.code)
        }
        assertEquals(1, database.licenseRecordDao().count())
        assertEquals(1, database.issuanceRequestDao().count())
        assertEquals(auditCountAfterFirst, database.auditEventDao().count())
    }

    private fun buildCore(
        auditRepository: AuditRepository,
        includePaymentRepo: Boolean = true,
    ): LicenseCore {
        val clock = QrClock { baseNowMs + nowOffsetMs }
        val parser = MultiProductQrParser(LaundryQrParser(clock), PosLegacyQrParser(clock))
        val gate = object : PosTrustedKeyProvisioningGate {
            override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        }
        val auditService = DefaultAuditService(auditRepository, txRunner, clockEpochMs = { baseNowMs + nowOffsetMs })
        return LicenseCore(
            multiProductQrParser = parser,
            productAdapterRegistry = ProductAdapterRegistry(PosParfumAdapter(gate), LaundryAdapter()),
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subscriptionRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            signingKeyRepository = signingKeyRepo,
            adminSecurityStateRepository = securityStateRepo,
            signingService = signingService,
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
            paymentRepository = if (includePaymentRepo) paymentRepo else null,
            reauthClockEpochMs = { baseNowMs + nowOffsetMs },
        )
    }

    private fun posWire(reqId: String, chal: String, seq: Long): String = PosLegacyQrParser.encodeToWire(
        requestId = reqId,
        challengeId = chal,
        issuedAtEpochMs = issuedAtMs.toString(),
        expiresAtEpochMs = expiresAtMs.toString(),
        productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
        tenantId = posTenantId,
        deviceId = posDeviceId,
        deviceFingerprint = deviceFp,
        requestType = "LICENSE_REFRESH",
        currentSequence = seq.toString(),
    )

    private fun proof(): ReauthenticationProof =
        ReauthenticationProof(
            verifiedAtEpochMs = baseNowMs + nowOffsetMs - 1_000L,
            expiresAtEpochMs = baseNowMs + nowOffsetMs + 60_000L,
        )

    private suspend fun seedRoomFixtures() {
        val kp = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val alias = "admin_signing_adm-room-1"
        signingService.keysByAlias[alias] = kp
        val b64 = Base64.getEncoder().encodeToString(kp.public.encoded).chunked(64).joinToString("\n")
        keyPem = "-----BEGIN PUBLIC KEY-----\n$b64\n-----END PUBLIC KEY-----"
        val fp = MessageDigest.getInstance("SHA-256").digest(kp.public.encoded).joinToString("") { "%02x".format(it) }

        database.signingKeyDao().insert(
            SigningKeyEntity(
                id = "key-room-1",
                keyId = "adm-room-1",
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = "ECDSA_P256",
                publicKeyPem = keyPem,
                publicKeyFingerprint = fp,
                keystoreAlias = alias,
                status = SigningKeyStatus.ACTIVE,
                validFrom = issuedAtMs,
                validUntil = null,
                rootCertificate = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.adminSecurityStateDao().insert(
            AdminSecurityStateEntity(
                id = 1,
                pinVerifier = "hash",
                pinSalt = "salt",
                failedAttempts = 0,
                lockoutUntil = null,
                activeSigningKeyId = "adm-room-1",
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = issuedAtMs,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.tenantDao().insert(
            TenantEntity(
                id = centralBusinessId,
                tenantId = posTenantId,
                productId = PlatformProductIds.POS_PARFUM,
                displayName = "Toko Melati Room",
                ownerName = "Sari",
                contactPhone = "081200011122",
                email = null,
                businessReference = "Bandung",
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.deviceDao().insert(
            DeviceEntity(
                id = "dev-room-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                deviceId = posDeviceId,
                deviceLabel = "Kasir Room",
                appVersion = "1.0.0",
                contractVersion = "v1",
                status = DeviceStatus.ACTIVE,
                firstSeenAt = issuedAtMs,
                authorizedAt = issuedAtMs,
                revokedAt = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.planDao().insert(
            PlanEntity(
                id = "plan-room-1",
                planId = "PRO_ANNUAL",
                productId = PlatformProductIds.POS_PARFUM,
                name = "Pro Tahunan",
                priceAmount = 500_000L,
                currency = "IDR",
                durationDays = 365,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = 2,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.planEntitlementDao().insert(
            PlanEntitlementEntity("pe-room-1", "plan-room-1", "pos.sales", "true", issuedAtMs),
        )
        database.planEntitlementDao().insert(
            PlanEntitlementEntity("pe-room-2", "plan-room-1", "inventory.sync", "enabled", issuedAtMs),
        )
        database.subscriptionDao().insert(
            SubscriptionEntity(
                id = "sub-room-1",
                subscriptionId = "SUB-ROOM-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                planIdRef = "plan-room-1",
                status = SubscriptionStatus.ACTIVE,
                startedAt = issuedAtMs,
                validUntil = issuedAtMs + 31_536_000_000L,
                graceUntil = issuedAtMs + 32_140_800_000L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            ),
        )
        database.paymentDao().insert(
            PaymentEntity(
                id = "pay-room-1",
                paymentId = "PAY-ROOM-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                amount = 500_000L,
                currency = "IDR",
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "TRF-ROOM-1",
                proofUri = "content://room/proof/1",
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
                id = "alloc-room-1",
                paymentIdRef = "pay-room-1",
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-room-1",
                allocatedAmount = 500_000L,
                createdAt = issuedAtMs,
            ),
        )
    }

    private class TestEcSigningService : SigningService {
        val keysByAlias = linkedMapOf<String, KeyPair>()
        var failNextSign = false

        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
        override fun isKeyAvailable(keystoreAlias: String): Boolean = keysByAlias.containsKey(keystoreAlias)
        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "pending"))

        override fun signPosCanonicalResponse(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> {
            if (failNextSign) {
                failNextSign = false
                return DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Simulated signing failure"))
            }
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
}
