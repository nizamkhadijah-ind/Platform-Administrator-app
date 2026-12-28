package com.sumberbarokah.adminapp

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.CreditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.PaymentRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.ProductRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.data.repository.TenantRepositoryImpl
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.credit.AdjustCreditLotRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.AdjustCreditLotUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ConsumeCreditsFefoRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.ConsumeCreditsFefoUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ExpireCreditLotsUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.GrantCreditLotRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.GrantCreditLotUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ReverseCreditEntryRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.ReverseCreditEntryUseCase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CreditsRoomTest {

    private lateinit var database: AppDatabase
    private lateinit var creditRepo: CreditRepositoryImpl
    private lateinit var grantUseCase: GrantCreditLotUseCase
    private lateinit var consumeUseCase: ConsumeCreditsFefoUseCase
    private lateinit var adjustUseCase: AdjustCreditLotUseCase
    private lateinit var reverseUseCase: ReverseCreditEntryUseCase
    private lateinit var expireUseCase: ExpireCreditLotsUseCase

    private val nowMs = Instant.parse("2025-02-01T00:00:00Z").toEpochMilli()

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val txRunner = RoomTransactionRunner(database)
        val productRepo = ProductRepositoryImpl(database.productDao())
        val tenantRepo = TenantRepositoryImpl(database.productDao(), database.tenantDao())
        val paymentRepo = PaymentRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.paymentDao(),
            database.paymentAllocationDao(),
        )
        creditRepo = CreditRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.creditLotDao(),
            database.creditLedgerDao(),
        )
        val auditRepo = AuditRepositoryImpl(database.auditEventDao())
        val auditService = DefaultAuditService(auditRepo, txRunner, { nowMs })

        database.productDao().insert(
            ProductEntity(
                id = "p-lnd",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                name = "Laundry Management",
                applicationId = "com.sumberbarokah.laundry",
                androidNamespace = "com.sumberbarokah.laundry",
                currentContractVersion = "v1",
                adapterKey = "laundry_disabled",
                integrationStatus = IntegrationStatus.DISABLED,
                status = ProductStatus.ACTIVE,
                metadataJson = "{}",
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.productDao().insert(
            ProductEntity(
                id = "p-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum",
                applicationId = "com.sumberbarokah.pos",
                androidNamespace = "com.sumberbarokah.pos",
                currentContractVersion = "v1",
                adapterKey = "pos_v1",
                integrationStatus = IntegrationStatus.ENABLED,
                status = ProductStatus.ACTIVE,
                metadataJson = "{}",
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.tenantDao().insert(
            TenantEntity(
                id = "t-partner",
                tenantId = "partner-room-01",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
                displayName = "Mitra Room",
                ownerName = "Sari",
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
                id = "t-saas",
                tenantId = "saas-room-01",
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "SaaS Room",
                ownerName = "Dodi",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )

        grantUseCase = GrantCreditLotUseCase(productRepo, tenantRepo, paymentRepo, creditRepo, auditService, { nowMs })
        consumeUseCase = ConsumeCreditsFefoUseCase(tenantRepo, creditRepo, auditService, { nowMs })
        adjustUseCase = AdjustCreditLotUseCase(tenantRepo, creditRepo, auditService, { nowMs })
        reverseUseCase = ReverseCreditEntryUseCase(tenantRepo, creditRepo, auditService, { nowMs })
        expireUseCase = ExpireCreditLotsUseCase(creditRepo, auditService, { nowMs })
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `room persists FEFO lifecycle reversal and leaves subscriptions and licenses untouched`() = runTest {
        // SaaS tenant rejected
        val saasFail = grantUseCase(
            GrantCreditLotRequest("op-r-saas", "LOT-R-SAAS", "saas-room-01", 10, nowMs, reason = "Harus gagal"),
        )
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (saasFail as DomainResult.Failure).error.code)
        assertEquals("customerModel", saasFail.error.field)

        // Two active lots + one expired lot
        val receivedExpired = Instant.parse("2023-12-15T00:00:00Z").toEpochMilli()
        val receivedSoon = Instant.parse("2024-04-01T00:00:00Z").toEpochMilli()
        val receivedLater = Instant.parse("2024-08-01T00:00:00Z").toEpochMilli()

        val expLot = (grantUseCase(GrantCreditLotRequest("op-r-exp", "LOT-R-EXP", "partner-room-01", 40, receivedExpired, reason = "Expired")) as DomainResult.Success).value.lot
        val soonLot = (grantUseCase(GrantCreditLotRequest("op-r-soon", "LOT-R-SOON", "partner-room-01", 20, receivedSoon, reason = "Soon")) as DomainResult.Success).value.lot
        val laterLot = (grantUseCase(GrantCreditLotRequest("op-r-later", "LOT-R-LATER", "partner-room-01", 30, receivedLater, reason = "Later")) as DomainResult.Success).value.lot

        // Insufficient consumption rolls back atomically in Room
        val tooBig = consumeUseCase(ConsumeCreditsFefoRequest("op-r-fail", "partner-room-01", 55, "Melebihi"))
        assertEquals(DomainErrorCode.CREDIT_INSUFFICIENT, (tooBig as DomainResult.Failure).error.code)
        assertEquals(DomainResult.Success(20), creditRepo.calculateLotBalance(soonLot.lotId))
        assertEquals(DomainResult.Success(30), creditRepo.calculateLotBalance(laterLot.lotId))

        // Consume 25 -> drains soonLot (20 -> EXHAUSTED), takes 5 from laterLot (25 left)
        val consumed = consumeUseCase(ConsumeCreditsFefoRequest("op-r-c25", "partner-room-01", 25, "Konsumsi FEFO")) as DomainResult.Success
        assertEquals(25, consumed.value.totalConsumed)
        assertEquals(25, consumed.value.totalRemainingAfter)
        assertEquals(CreditLotStatus.EXHAUSTED, (creditRepo.getLotById(soonLot.id) as DomainResult.Success).value?.status)

        // Reverse consumption on soonLot -> balance 20, status ACTIVE again
        val soonConsumeEntry = consumed.value.ledgerEntries.first { it.lotIdRef == soonLot.id }
        val reversed = reverseUseCase(ReverseCreditEntryRequest("op-r-rev", soonConsumeEntry.id, "Pembatalan konsumsi")) as DomainResult.Success
        assertEquals(20, reversed.value.remainingBalanceAfter)
        assertEquals(CreditLotStatus.ACTIVE, reversed.value.lot.status)

        // Adjust laterLot -5 -> 20 remaining
        val adjusted = adjustUseCase(AdjustCreditLotRequest("op-r-adj", laterLot.id, -5, "Koreksi stok")) as DomainResult.Success
        assertEquals(20, adjusted.value.remainingBalanceAfter)

        // Replay lookup via sourceReference is persisted
        val replayEntries = creditRepo.getLedgerBySourceReference("op-r-c25") as DomainResult.Success
        assertEquals(2, replayEntries.value.size)

        // Expire evaluation idempotent
        assertEquals(CreditLotStatus.EXPIRED, (creditRepo.getLotById(expLot.id) as DomainResult.Success).value?.status)
        val expireSummary = expireUseCase() as DomainResult.Success
        assertEquals(0, expireSummary.value.expiredLotsCount)

        // Verify zero cross-contamination with subscriptions or license_records
        assertEquals(0, database.subscriptionDao().count())
        assertEquals(0, database.licenseRecordDao().count())
        assertTrue(database.auditEventDao().count() >= 5)
        assertEquals(
            1,
            (creditRepo.getLedgerByLot(soonLot.id) as DomainResult.Success).value.count { it.entryType == CreditLedgerEntryType.REVERSAL },
        )
    }
}
