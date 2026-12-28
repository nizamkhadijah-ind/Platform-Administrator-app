package com.sumberbarokah.adminapp

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.data.local.entity.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.AdminSecurityStateEntity
import com.sumberbarokah.adminapp.data.local.entity.CreditLotEntity
import com.sumberbarokah.adminapp.data.local.entity.CreditLotStatus
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanType
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionSource
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import com.sumberbarokah.adminapp.data.repository.AdminSecurityStateRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.CreditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.PaymentRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.ProductRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.data.repository.SubscriptionRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.TenantRepositoryImpl
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.payment.AllocatePaymentRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.AllocatePaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentVerificationDecision
import com.sumberbarokah.adminapp.domain.usecase.payment.RecordPaymentRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.RecordPaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.VerifyOrRejectPaymentRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.VerifyOrRejectPaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PaymentsRoomTest {

    private lateinit var database: AppDatabase
    private lateinit var productRepo: ProductRepositoryImpl
    private lateinit var tenantRepo: TenantRepositoryImpl
    private lateinit var subscriptionRepo: SubscriptionRepositoryImpl
    private lateinit var creditRepo: CreditRepositoryImpl
    private lateinit var paymentRepo: PaymentRepositoryImpl
    private lateinit var auditRepo: AuditRepositoryImpl
    private lateinit var auditService: DefaultAuditService
    private lateinit var verifyReauth: VerifyReauthenticationUseCase

    private val nowMs = 1_735_000_000_000L

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val txRunner = RoomTransactionRunner(database)
        productRepo = ProductRepositoryImpl(database.productDao())
        tenantRepo = TenantRepositoryImpl(database.productDao(), database.tenantDao())
        subscriptionRepo = SubscriptionRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.planDao(),
            database.subscriptionDao(),
        )
        creditRepo = CreditRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.creditLotDao(),
            database.creditLedgerDao(),
        )
        paymentRepo = PaymentRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.paymentDao(),
            database.paymentAllocationDao(),
        )
        auditRepo = AuditRepositoryImpl(database.auditEventDao())
        auditService = DefaultAuditService(auditRepo, txRunner, { nowMs })

        val pinPolicy = PinSecurityPolicy()
        val hash = pinPolicy.createVerifier("246810".toCharArray())
        database.adminSecurityStateDao().insert(
            AdminSecurityStateEntity(
                id = 1,
                pinVerifier = hash.verifier,
                pinSalt = hash.saltBase64,
                failedAttempts = 0,
                lockoutUntil = null,
                activeSigningKeyId = null,
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = nowMs,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        val secRepo = AdminSecurityStateRepositoryImpl(database.adminSecurityStateDao())
        val unlock = UnlockAdministratorUseCase(secRepo, auditService, txRunner, pinPolicy)
        verifyReauth = VerifyReauthenticationUseCase(unlock, pinPolicy)

        database.productDao().insert(
            ProductEntity(
                id = "p-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum",
                applicationId = "com.sumberbarokah.pos",
                androidNamespace = "com.sumberbarokah.pos",
                currentContractVersion = "1.0",
                adapterKey = "pos_v1",
                integrationStatus = IntegrationStatus.ENABLED,
                status = ProductStatus.ACTIVE,
                metadataJson = "{}",
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.productDao().insert(
            ProductEntity(
                id = "p-laundry",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                name = "Laundry",
                applicationId = "com.sumberbarokah.laundry",
                androidNamespace = "com.sumberbarokah.laundry",
                currentContractVersion = "1.0",
                adapterKey = "laundry_v1",
                integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
                status = ProductStatus.ACTIVE,
                metadataJson = "{}",
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.tenantDao().insert(
            TenantEntity(
                id = "t-pos",
                tenantId = "tenant-pos-room",
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Toko POS Room",
                ownerName = "Owner",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.tenantDao().insert(
            TenantEntity(
                id = "t-laundry",
                tenantId = "tenant-laundry-room",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
                displayName = "Mitra Laundry Room",
                ownerName = "Mitra",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.planDao().insert(
            PlanEntity(
                id = "plan-pos-1",
                planId = "POS_PRO",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Pro",
                priceAmount = 200_000L,
                currency = "IDR",
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = 2,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.subscriptionDao().insert(
            SubscriptionEntity(
                id = "sub-room-1",
                subscriptionId = "SUB-ROOM-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos-room",
                planIdRef = "plan-pos-1",
                status = SubscriptionStatus.ACTIVE,
                startedAt = nowMs,
                validUntil = nowMs + 30L * 86_400_000L,
                graceUntil = nowMs + 37L * 86_400_000L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.creditLotDao().insert(
            CreditLotEntity(
                id = "lot-room-1",
                lotId = "LOT-ROOM-1",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = "tenant-laundry-room",
                grantedQuantity = 50,
                receivedAt = nowMs,
                expiresAt = nowMs + 365L * 86_400_000L,
                sourcePaymentIdRef = null,
                status = CreditLotStatus.ACTIVE,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `record verify and idempotently allocate payment in Room without auto license issuance`() = runTest {
        val record = RecordPaymentUseCase(productRepo, tenantRepo, paymentRepo, auditService, { nowMs })
        val verify = VerifyOrRejectPaymentUseCase(paymentRepo, verifyReauth, auditService, { nowMs })
        val allocate = AllocatePaymentUseCase(
            paymentRepository = paymentRepo,
            tenantRepository = tenantRepo,
            subscriptionRepository = subscriptionRepo,
            creditRepository = creditRepo,
            auditRepository = auditRepo,
            auditService = auditService,
            clockEpochMs = { nowMs },
        )

        val payment = (record(
            RecordPaymentRequest(
                paymentId = "PAY-ROOM-01",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos-room",
                amount = 200_000L,
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "BANK-999",
            ),
        ) as DomainResult.Success).value
        assertEquals(PaymentStatus.PENDING_VERIFICATION, payment.status)

        val verified = (verify(
            VerifyOrRejectPaymentRequest(
                paymentInternalId = payment.id,
                decision = PaymentVerificationDecision.VERIFY,
                note = "Terverifikasi di mutasi",
                adminPin = "246810".toCharArray(),
            ),
        ) as DomainResult.Success).value
        assertEquals(PaymentStatus.VERIFIED, verified.payment.status)

        // First allocation
        val alloc1 = (allocate(
            AllocatePaymentRequest(
                operationId = "room-alloc-op-1",
                paymentInternalId = payment.id,
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-room-1",
                allocatedAmount = 150_000L,
            ),
        ) as DomainResult.Success).value
        assertEquals(150_000L, alloc1.totalAllocatedAfter)
        assertEquals(150_000L, database.paymentAllocationDao().getAllocatedTotalForPayment(payment.id))

        // Idempotent replay with real Room AuditRepositoryImpl
        val replay = (allocate(
            AllocatePaymentRequest(
                operationId = "room-alloc-op-1",
                paymentInternalId = payment.id,
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-room-1",
                allocatedAmount = 150_000L,
            ),
        ) as DomainResult.Success).value
        assertTrue(replay.idempotentReplay)
        assertEquals(1, database.paymentAllocationDao().count())

        // Payment and verification MUST NOT auto-issue licenses
        assertEquals(0, database.licenseRecordDao().count())

        // Laundry CreditLot lookup by internal ID works
        val lot = creditRepo.getLotById("lot-room-1")
        assertTrue(lot is DomainResult.Success && lot.value?.lotId == "LOT-ROOM-1")
    }
}
