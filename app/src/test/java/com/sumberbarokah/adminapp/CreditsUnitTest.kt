package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.CreditAllocationPlan
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.CreditRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditMetadataValidator
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.common.CreditPolicy
import com.sumberbarokah.adminapp.domain.usecase.credit.AdjustCreditLotRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.AdjustCreditLotUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ConsumeCreditsFefoRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.ConsumeCreditsFefoUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.CreditAuditActions
import com.sumberbarokah.adminapp.domain.usecase.credit.ExpireCreditLotsUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.GrantCreditLotRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.GrantCreditLotUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ReconcileLaundryCreditConsumptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ReverseCreditEntryRequest
import com.sumberbarokah.adminapp.domain.usecase.credit.ReverseCreditEntryUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class CreditsUnitTest {

    private var clockMs: Long = Instant.parse("2025-01-15T10:00:00Z").toEpochMilli()
    private lateinit var products: FakeProductRepository
    private lateinit var tenants: FakeTenantRepository
    private lateinit var payments: FakePaymentRepository
    private lateinit var credits: FakeCreditRepository
    private lateinit var audits: FakeAuditRepository
    private lateinit var txRunner: RollbackTransactionRunner
    private lateinit var auditService: DefaultAuditService

    private lateinit var grantUseCase: GrantCreditLotUseCase
    private lateinit var consumeUseCase: ConsumeCreditsFefoUseCase
    private lateinit var adjustUseCase: AdjustCreditLotUseCase
    private lateinit var reverseUseCase: ReverseCreditEntryUseCase
    private lateinit var expireUseCase: ExpireCreditLotsUseCase
    private val reconcileUseCase = ReconcileLaundryCreditConsumptionUseCase()

    private val laundryProduct = Product(
        id = "p-lnd",
        productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
        name = "Laundry Management",
        applicationId = "com.sumberbarokah.laundry",
        androidNamespace = "com.sumberbarokah.laundry",
        currentContractVersion = "v1",
        adapterKey = "laundry_disabled",
        integrationStatus = IntegrationStatus.DISABLED,
        status = ProductStatus.ACTIVE,
        createdAt = clockMs,
        updatedAt = clockMs,
    )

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
        createdAt = clockMs,
        updatedAt = clockMs,
    )

    private val partnerTenant = Tenant(
        id = "t-partner",
        tenantId = "partner-01",
        productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
        customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
        displayName = "Mitra Wangi",
        ownerName = "Ayu",
        contactPhone = null,
        email = null,
        businessReference = null,
        status = TenantStatus.ACTIVE,
        notes = null,
        createdAt = clockMs,
        updatedAt = clockMs,
    )

    private val standardTenant = Tenant(
        id = "t-std",
        tenantId = "std-01",
        productId = PlatformProductIds.POS_PARFUM,
        customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
        displayName = "Toko SaaS",
        ownerName = "Budi",
        contactPhone = null,
        email = null,
        businessReference = null,
        status = TenantStatus.ACTIVE,
        notes = null,
        createdAt = clockMs,
        updatedAt = clockMs,
    )

    @Before
    fun setUp() {
        clockMs = Instant.parse("2025-01-15T10:00:00Z").toEpochMilli()
        products = FakeProductRepository(listOf(laundryProduct, posProduct))
        tenants = FakeTenantRepository(listOf(partnerTenant, standardTenant))
        payments = FakePaymentRepository()
        credits = FakeCreditRepository(tenants)
        audits = FakeAuditRepository()
        txRunner = RollbackTransactionRunner(credits, audits)
        auditService = DefaultAuditService(audits, txRunner, { clockMs })

        grantUseCase = GrantCreditLotUseCase(products, tenants, payments, credits, auditService, { clockMs })
        consumeUseCase = ConsumeCreditsFefoUseCase(tenants, credits, auditService, { clockMs })
        adjustUseCase = AdjustCreditLotUseCase(tenants, credits, auditService, { clockMs })
        reverseUseCase = ReverseCreditEntryUseCase(tenants, credits, auditService, { clockMs })
        expireUseCase = ExpireCreditLotsUseCase(credits, auditService, { clockMs })
    }

    @Test
    fun `grant allowed for partner credit and rejected for standard subscription`() = runTest {
        val rejected = grantUseCase(
            GrantCreditLotRequest(
                operationId = "op-grant-std-1",
                lotId = "LOT-STD-01",
                tenantId = standardTenant.tenantId,
                quantity = 50,
                receivedAt = clockMs,
                reason = "Harus ditolak",
            ),
        )
        assertTrue(rejected is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (rejected as DomainResult.Failure).error.code)
        assertEquals("customerModel", rejected.error.field)
        assertTrue(credits.lots.isEmpty())

        val accepted = grantUseCase(
            GrantCreditLotRequest(
                operationId = "op-grant-p-1",
                lotId = "LOT-P-01",
                tenantId = partnerTenant.tenantId,
                quantity = 100,
                receivedAt = clockMs,
                reason = "Grant awal mitra",
            ),
        )
        assertTrue(accepted is DomainResult.Success)
        val lot = (accepted as DomainResult.Success).value.lot
        assertEquals(100, lot.grantedQuantity)
        assertEquals(CreditLotStatus.ACTIVE, lot.status)
        // GRANT ledger entry must not double-count balance.
        val bal = credits.calculateLotBalance(lot.id)
        assertEquals(DomainResult.Success(100), bal)
    }

    @Test
    fun `12 calendar month expiry handles end of month and leap year in UTC`() = runTest {
        val leapDay = Instant.parse("2024-02-29T12:00:00Z").toEpochMilli()
        val leapExpiry = CreditPolicy.calculatePartnerCreditExpiryEpochMs(leapDay, 12L)
        val leapDate = Instant.ofEpochMilli(leapExpiry).atZone(ZoneOffset.UTC).toLocalDate()
        assertEquals("2025-02-28", leapDate.toString())

        val jan31 = Instant.parse("2024-01-31T08:30:00Z").toEpochMilli()
        val jan31Expiry = CreditPolicy.calculatePartnerCreditExpiryEpochMs(jan31, 12L)
        val jan31Date = Instant.ofEpochMilli(jan31Expiry).atZone(ZoneOffset.UTC).toLocalDate()
        assertEquals("2025-01-31", jan31Date.toString())
    }

    @Test
    fun `grant with sourcePaymentId requires VERIFIED matching payment`() = runTest {
        val pendingPay = Payment(
            id = "pay-1",
            paymentId = "PAY-P-01",
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            tenantId = partnerTenant.tenantId,
            amount = 500_000L,
            currency = "IDR",
            method = PaymentMethod.BANK_TRANSFER,
            referenceNumber = null,
            proofUri = null,
            paidAt = clockMs,
            status = PaymentStatus.PENDING_VERIFICATION,
            verifiedAt = null,
            verificationNote = null,
            createdAt = clockMs,
            updatedAt = clockMs,
        )
        val mismatchPay = pendingPay.copy(
            id = "pay-2",
            paymentId = "PAY-POS-01",
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = standardTenant.tenantId,
            status = PaymentStatus.VERIFIED,
        )
        val verifiedPay = pendingPay.copy(
            id = "pay-3",
            paymentId = "PAY-V-01",
            status = PaymentStatus.VERIFIED,
            verifiedAt = clockMs,
        )
        payments.seed(pendingPay, mismatchPay, verifiedPay)

        val failPending = grantUseCase(
            GrantCreditLotRequest("op-pay-1", "LOT-PAY-1", partnerTenant.tenantId, 20, clockMs, sourcePaymentId = "PAY-P-01"),
        )
        assertEquals(DomainErrorCode.PAYMENT_NOT_VERIFIED, (failPending as DomainResult.Failure).error.code)

        val failMismatch = grantUseCase(
            GrantCreditLotRequest("op-pay-2", "LOT-PAY-2", partnerTenant.tenantId, 20, clockMs, sourcePaymentId = "PAY-POS-01"),
        )
        assertEquals(DomainErrorCode.BINDING_MISMATCH, (failMismatch as DomainResult.Failure).error.code)

        val okVerified = grantUseCase(
            GrantCreditLotRequest("op-pay-3", "LOT-PAY-3", partnerTenant.tenantId, 20, clockMs, sourcePaymentId = "PAY-V-01"),
        )
        assertTrue(okVerified is DomainResult.Success)
        assertEquals("pay-3", (okVerified as DomainResult.Success).value.lot.sourcePaymentIdRef)
    }

    @Test
    fun `manual grant requires reason and retries are idempotent`() = runTest {
        val noReason = grantUseCase(
            GrantCreditLotRequest("op-noreason-1", "LOT-NR-1", partnerTenant.tenantId, 10, clockMs, reason = "   "),
        )
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (noReason as DomainResult.Failure).error.code)

        val first = grantUseCase(
            GrantCreditLotRequest("op-idem-grant", "LOT-IDEM-1", partnerTenant.tenantId, 40, clockMs, reason = "Grant idempotent"),
        ) as DomainResult.Success
        assertFalse(first.value.idempotentReplay)

        val retry = grantUseCase(
            GrantCreditLotRequest("op-idem-grant", "LOT-IDEM-1", partnerTenant.tenantId, 40, clockMs, reason = "Grant idempotent"),
        ) as DomainResult.Success
        assertTrue(retry.value.idempotentReplay)
        assertEquals(first.value.lot.id, retry.value.lot.id)
        assertEquals(1, credits.lots.size)
        assertEquals(1, credits.ledger.size)
    }

    @Test
    fun `multi-lot FEFO consumption orders by earliest expiry skips expired and rolls back on insufficient balance`() = runTest {
        val receivedOld = Instant.parse("2024-03-01T00:00:00Z").toEpochMilli() // expires 2025-03-01
        val receivedNew = Instant.parse("2024-06-01T00:00:00Z").toEpochMilli() // expires 2025-06-01
        val receivedExpired = Instant.parse("2023-12-01T00:00:00Z").toEpochMilli() // expires 2024-12-01

        grantUseCase(GrantCreditLotRequest("op-g-exp", "LOT-EXP", partnerTenant.tenantId, 50, receivedExpired, reason = "Expired lot"))
        grantUseCase(GrantCreditLotRequest("op-g-new", "LOT-NEW", partnerTenant.tenantId, 60, receivedNew, reason = "Newer lot"))
        grantUseCase(GrantCreditLotRequest("op-g-old", "LOT-OLD", partnerTenant.tenantId, 30, receivedOld, reason = "Older lot"))

        // Insufficient active balance (only 90 active; expired 50 must be skipped)
        val failInsufficient = consumeUseCase(
            ConsumeCreditsFefoRequest("op-c-fail", partnerTenant.tenantId, 95, reason = "Terlalu besar"),
        )
        assertEquals(DomainErrorCode.CREDIT_INSUFFICIENT, (failInsufficient as DomainResult.Failure).error.code)
        assertEquals(0, credits.ledger.count { it.entryType == CreditLedgerEntryType.CONSUME })

        // Consume 50: must drain LOT-OLD (30) -> EXHAUSTED, then LOT-NEW (20) -> 40 remaining
        val ok = consumeUseCase(
            ConsumeCreditsFefoRequest("op-c-50", partnerTenant.tenantId, 50, reason = "Konsumsi operasional"),
        ) as DomainResult.Success
        assertEquals(50, ok.value.totalConsumed)
        assertEquals(40, ok.value.totalRemainingAfter)
        assertEquals(2, ok.value.ledgerEntries.size)

        val lotOld = credits.lots.first { it.lotId == "LOT-OLD" }
        val lotNew = credits.lots.first { it.lotId == "LOT-NEW" }
        assertEquals(CreditLotStatus.EXHAUSTED, lotOld.status)
        assertEquals(DomainResult.Success(0), credits.calculateLotBalance(lotOld.id))
        assertEquals(CreditLotStatus.ACTIVE, lotNew.status)
        assertEquals(DomainResult.Success(40), credits.calculateLotBalance(lotNew.id))

        // Idempotent replay of consume
        val replay = consumeUseCase(
            ConsumeCreditsFefoRequest("op-c-50", partnerTenant.tenantId, 50, reason = "Konsumsi operasional"),
        ) as DomainResult.Success
        assertTrue(replay.value.idempotentReplay)
        assertEquals(2, credits.ledger.count { it.entryType == CreditLedgerEntryType.CONSUME })
    }

    @Test
    fun `adjustment and reversal require reason prevent negative balance and block double reversal`() = runTest {
        val granted = (grantUseCase(
            GrantCreditLotRequest("op-ar-g", "LOT-AR", partnerTenant.tenantId, 20, clockMs, reason = "Lot uji"),
        ) as DomainResult.Success).value.lot

        // Missing reason rejected
        val noReasonAdj = adjustUseCase(AdjustCreditLotRequest("op-adj-nr", granted.id, -5, " "))
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (noReasonAdj as DomainResult.Failure).error.code)

        // Negative balance rejected
        val tooLowAdj = adjustUseCase(AdjustCreditLotRequest("op-adj-neg", granted.id, -25, "Melebihi saldo"))
        assertEquals(DomainErrorCode.CREDIT_INSUFFICIENT, (tooLowAdj as DomainResult.Failure).error.code)

        // Valid adjustment -10
        val adjOk = adjustUseCase(AdjustCreditLotRequest("op-adj-ok", granted.id, -10, "Koreksi hitung")) as DomainResult.Success
        assertEquals(10, adjOk.value.remainingBalanceAfter)

        // Reversal of adjustment restores balance to 20
        val revOk = reverseUseCase(
            ReverseCreditEntryRequest("op-rev-1", adjOk.value.ledgerEntry.id, "Batalkan koreksi"),
        ) as DomainResult.Success
        assertEquals(20, revOk.value.remainingBalanceAfter)

        // Double reversal blocked
        val doubleRev = reverseUseCase(
            ReverseCreditEntryRequest("op-rev-2", adjOk.value.ledgerEntry.id, "Coba balik lagi"),
        )
        assertEquals(DomainErrorCode.CONFLICT, (doubleRev as DomainResult.Failure).error.code)

        // Idempotent replay of first reversal succeeds
        val replayRev = reverseUseCase(
            ReverseCreditEntryRequest("op-rev-1", adjOk.value.ledgerEntry.id, "Batalkan koreksi"),
        ) as DomainResult.Success
        assertTrue(replayRev.value.idempotentReplay)
    }

    @Test
    fun `laundry reconciliation remains disabled and returns ADAPTER_UNAVAILABLE`() = runTest {
        val stub = reconcileUseCase(partnerTenant.tenantId, "sig-dummy", "v1")
        assertTrue(stub is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, (stub as DomainResult.Failure).error.code)

        val viaConsume = consumeUseCase(
            ConsumeCreditsFefoRequest("op-lnd-rec", partnerTenant.tenantId, 1, "Sync Laundry", isReconciliationFromLaundry = true),
        )
        assertTrue(viaConsume is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, (viaConsume as DomainResult.Failure).error.code)
    }

    @Test
    fun `expire use case marks past-due lots expired idempotently`() = runTest {
        val oldDate = Instant.parse("2023-10-01T00:00:00Z").toEpochMilli()
        val granted = (grantUseCase(
            GrantCreditLotRequest("op-ex-g", "LOT-EX-1", partnerTenant.tenantId, 25, oldDate, reason = "Lot lama"),
        ) as DomainResult.Success).value.lot
        // Simulate lot stored as ACTIVE before expiry job ran
        credits.updateLot(granted.copy(status = CreditLotStatus.ACTIVE))

        val firstRun = expireUseCase() as DomainResult.Success
        assertEquals(1, firstRun.value.expiredLotsCount)
        assertEquals(25L, firstRun.value.expiredQuantityTotal)
        assertEquals(CreditLotStatus.EXPIRED, credits.lots.first().status)
        assertEquals(DomainResult.Success(0), credits.calculateLotBalance(granted.id))

        val secondRun = expireUseCase() as DomainResult.Success
        assertEquals(0, secondRun.value.expiredLotsCount)
        assertEquals(1, credits.ledger.count { it.entryType == CreditLedgerEntryType.EXPIRE })
    }

    @Test
    fun `audit failure rolls back credit mutation and metadata passes validator`() = runTest {
        audits.failNextAppend = true
        val res = grantUseCase(
            GrantCreditLotRequest("op-rb-1", "LOT-RB-1", partnerTenant.tenantId, 30, clockMs, reason = "Harus rollback"),
        )
        assertTrue(res is DomainResult.Failure)
        assertTrue(credits.lots.isEmpty())
        assertTrue(credits.ledger.isEmpty())

        audits.failNextAppend = false
        val ok = grantUseCase(
            GrantCreditLotRequest("op-rb-2", "LOT-RB-2", partnerTenant.tenantId, 30, clockMs, reason = "Audit valid"),
        )
        assertTrue(ok is DomainResult.Success)
        assertEquals(1, audits.events.size)
        assertEquals(CreditAuditActions.CREDIT_LOT_GRANTED, audits.events.first().action)
        val validation = AuditMetadataValidator.validateMetadataJson(audits.events.first().metadataJson)
        assertTrue(validation is DomainResult.Success)
    }

    @Test
    fun `cancellation exception propagates from credit mutation`() = runTest {
        audits.throwOnNextAppend = CancellationException("cancelled-by-test")
        var caught = false
        try {
            grantUseCase(
                GrantCreditLotRequest("op-cancel-1", "LOT-CANCEL", partnerTenant.tenantId, 10, clockMs, reason = "Cancel"),
            )
        } catch (_: CancellationException) {
            caught = true
        }
        assertTrue(caught)
    }

    private class FakeProductRepository(initial: List<Product>) : ProductRepository {
        private val items = initial.associateBy { it.productId }.toMutableMap()
        override suspend fun create(product: Product) = DomainResult.Success(Unit).also { items[product.productId] = product }
        override suspend fun insertIgnore(product: Product) = DomainResult.Success(false)
        override suspend fun update(product: Product) = DomainResult.Success(Unit).also { items[product.productId] = product }
        override suspend fun deleteById(id: String) = DomainResult.Success(false)
        override suspend fun getById(id: String) = DomainResult.Success(items.values.firstOrNull { it.id == id })
        override suspend fun getByProductId(productId: String) = DomainResult.Success(items[productId])
        override fun observeByProductId(productId: String): Flow<Product?> = MutableStateFlow(items[productId])
        override fun observeAll(): Flow<List<Product>> = MutableStateFlow(items.values.toList())
        override suspend fun count() = DomainResult.Success(items.size)
        override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts())
    }

    private class FakeTenantRepository(initial: List<Tenant>) : TenantRepository {
        private val items = initial.associateBy { it.tenantId }.toMutableMap()
        override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit).also { items[tenant.tenantId] = tenant }
        override suspend fun insertIgnore(tenant: Tenant) = DomainResult.Success(false)
        override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit).also { items[tenant.tenantId] = tenant }
        override suspend fun getById(id: String) = DomainResult.Success(items.values.firstOrNull { it.id == id })
        override suspend fun getByTenantId(tenantId: String) = DomainResult.Success(items[tenantId])
        override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
            DomainResult.Success(items[tenantId]?.takeIf { it.productId == productId })
        override fun observeById(id: String): Flow<Tenant?> = MutableStateFlow(items.values.firstOrNull { it.id == id })
        override fun observeAll(): Flow<List<Tenant>> = MutableStateFlow(items.values.toList())
        override suspend fun count() = DomainResult.Success(items.size)
        override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts())
    }

    private class FakePaymentRepository : PaymentRepository {
        private val items = mutableMapOf<String, Payment>()
        fun seed(vararg list: Payment) { list.forEach { items[it.paymentId] = it } }
        override suspend fun recordPayment(payment: Payment) = DomainResult.Success(Unit).also { items[payment.paymentId] = payment }
        override suspend fun getByPaymentId(paymentId: String) = DomainResult.Success(items[paymentId])
        override fun observeAllPayments(): Flow<List<Payment>> = MutableStateFlow(items.values.toList())
        override suspend fun countPayments() = DomainResult.Success(items.size)
        override suspend fun createAllocation(allocation: PaymentAllocation) = DomainResult.Success(Unit)
        override suspend fun getAllocationById(id: String) = DomainResult.Success(null)
        override fun observeAllocationsByPayment(paymentIdRef: String): Flow<List<PaymentAllocation>> = MutableStateFlow(emptyList())
        override suspend fun countAllocations() = DomainResult.Success(0)
    }

    private class FakeCreditRepository(private val tenantRepo: FakeTenantRepository) : CreditRepository {
        val lots = mutableListOf<CreditLot>()
        val ledger = mutableListOf<CreditLedgerEntry>()
        private val lotsFlow = MutableStateFlow<List<CreditLot>>(emptyList())
        private val ledgerFlow = MutableStateFlow<List<CreditLedgerEntry>>(emptyList())

        fun snapshot(): Pair<List<CreditLot>, List<CreditLedgerEntry>> = lots.toList() to ledger.toList()
        fun restore(snap: Pair<List<CreditLot>, List<CreditLedgerEntry>>) {
            lots.clear(); lots.addAll(snap.first)
            ledger.clear(); ledger.addAll(snap.second)
            lotsFlow.value = lots.toList()
            ledgerFlow.value = ledger.toList()
        }

        override suspend fun createLot(lot: CreditLot): DomainResult<Unit> {
            lots += lot
            lotsFlow.value = lots.toList()
            return DomainResult.Success(Unit)
        }
        override suspend fun updateLot(lot: CreditLot): DomainResult<Unit> {
            val idx = lots.indexOfFirst { it.id == lot.id }
            if (idx < 0) return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "not found"))
            lots[idx] = lot
            lotsFlow.value = lots.toList()
            return DomainResult.Success(Unit)
        }
        override suspend fun getLotById(id: String) = DomainResult.Success(lots.firstOrNull { it.id == id })
        override suspend fun getLotByLotId(lotId: String) = DomainResult.Success(lots.firstOrNull { it.lotId == lotId })
        override suspend fun getAllLots() = DomainResult.Success(lots.toList())
        override suspend fun getLotsByTenant(tenantId: String) = DomainResult.Success(lots.filter { it.tenantId == tenantId })
        override fun observeAllLots(): Flow<List<CreditLot>> = lotsFlow
        override suspend fun countLots() = DomainResult.Success(lots.size)
        override suspend fun appendLedgerEntry(entry: CreditLedgerEntry, nowEpochMs: Long): DomainResult<Unit> {
            val lot = lots.firstOrNull { it.id == entry.lotIdRef }
            val tenant = (tenantRepo.getByTenantId(entry.tenantId) as DomainResult.Success).value
            val currentBal = if (lot != null) {
                when (val b = CreditPolicy.calculateLotBalance(lot, ledger.filter { it.lotIdRef == lot.id })) {
                    is DomainResult.Success -> b.value
                    is DomainResult.Failure -> return b
                }
            } else {
                0
            }
            val check = CreditPolicy.validateLedgerEntry(entry, lot, tenant, currentBal, nowEpochMs)
            if (check is DomainResult.Failure) return check
            ledger += entry
            ledgerFlow.value = ledger.toList()
            return DomainResult.Success(Unit)
        }
        override suspend fun getLedgerEntryById(id: String) = DomainResult.Success(ledger.firstOrNull { it.id == id })
        override suspend fun getLedgerEntryByEntryId(entryId: String) = DomainResult.Success(ledger.firstOrNull { it.entryId == entryId })
        override fun observeLedgerByLot(lotIdRef: String): Flow<List<CreditLedgerEntry>> =
            ledgerFlow.map { list -> list.filter { it.lotIdRef == lotIdRef } }
        override suspend fun getLedgerByLot(lotIdRef: String) = DomainResult.Success(ledger.filter { it.lotIdRef == lotIdRef })
        override suspend fun getLedgerBySourceReference(sourceReference: String) =
            DomainResult.Success(ledger.filter { it.sourceReference == sourceReference })
        override fun observeAllLedgerEntries(): Flow<List<CreditLedgerEntry>> = ledgerFlow
        override suspend fun countLedgerEntries() = DomainResult.Success(ledger.size)
        override suspend fun calculateLotBalance(lotId: String): DomainResult<Int> {
            val lot = lots.firstOrNull { it.id == lotId }
                ?: return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "not found"))
            return CreditPolicy.calculateLotBalance(lot, ledger.filter { it.lotIdRef == lot.id })
        }
        override suspend fun planFefoConsumption(
            tenantId: String,
            quantityToConsume: Int,
            nowEpochMs: Long,
            isReconciliationFromLaundry: Boolean,
        ): DomainResult<CreditAllocationPlan> =
            DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, "unused"))
    }

    private class FakeAuditRepository : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        var failNextAppend = false
        var throwOnNextAppend: Throwable? = null
        fun snapshot(): List<AuditEvent> = events.toList()
        fun restore(snap: List<AuditEvent>) { events.clear(); events.addAll(snap) }
        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            throwOnNextAppend?.let { throwOnNextAppend = null; throw it }
            if (failNextAppend) {
                failNextAppend = false
                return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "forced audit error"))
            }
            events += event
            return DomainResult.Success(Unit)
        }
        override suspend fun getByEventId(eventId: String) = DomainResult.Success(events.firstOrNull { it.eventId == eventId })
        override suspend fun getLatestEvent() = DomainResult.Success(events.lastOrNull())
        override suspend fun query(filter: AuditQueryFilter) =
            DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))
        override fun observeAll(): Flow<List<AuditEvent>> = MutableStateFlow(events.toList())
        override suspend fun count() = DomainResult.Success(events.size)
    }

    private class RollbackTransactionRunner(
        private val credits: FakeCreditRepository,
        private val audits: FakeAuditRepository,
    ) : TransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            val creditSnap = credits.snapshot()
            val auditSnap = audits.snapshot()
            return try {
                val res = block()
                if (res is DomainResult.Failure) {
                    credits.restore(creditSnap)
                    audits.restore(auditSnap)
                }
                res
            } catch (t: Throwable) {
                credits.restore(creditSnap)
                audits.restore(auditSnap)
                throw t
            }
        }
    }
}
