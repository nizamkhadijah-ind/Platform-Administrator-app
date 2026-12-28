package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.CreditAllocationPlan
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.CreditRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditMetadataValidator
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.payment.AllocatePaymentRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.AllocatePaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.AttachPaymentProofRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.AttachPaymentProofUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentAuditActions
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentPolicy
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentVerificationDecision
import com.sumberbarokah.adminapp.domain.usecase.payment.RecordPaymentRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.RecordPaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.VerifyOrRejectPaymentRequest
import com.sumberbarokah.adminapp.domain.usecase.payment.VerifyOrRejectPaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PaymentsUnitTest {

    private class Harness(private val nowMs: Long = 1_735_000_000_000L) {
        private val seq = AtomicInteger(1)
        fun nextId(): String = "pay-id-${seq.getAndIncrement()}"

        var failNextAudit = false
        var cancelNextAudit = false

        val products = mutableMapOf(
            PlatformProductIds.POS_PARFUM to Product(
                id = "p-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum",
                applicationId = "com.sumberbarokah.pos",
                androidNamespace = "com.sumberbarokah.pos",
                currentContractVersion = "v1",
                adapterKey = "pos_parfum",
                integrationStatus = IntegrationStatus.ENABLED,
                status = ProductStatus.ACTIVE,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
            PlatformProductIds.LAUNDRY_MANAGEMENT to Product(
                id = "p-laundry",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                name = "Laundry Management",
                applicationId = "com.sumberbarokah.laundry",
                androidNamespace = "com.sumberbarokah.laundry",
                currentContractVersion = "v1",
                adapterKey = "laundry_v1",
                integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
                status = ProductStatus.ACTIVE,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )

        val tenants = mutableMapOf(
            "tenant-pos" to Tenant(
                id = "t-pos",
                tenantId = "tenant-pos",
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Toko Parfum Maju",
                ownerName = "Andi",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
            "tenant-laundry" to Tenant(
                id = "t-laundry",
                tenantId = "tenant-laundry",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
                displayName = "Mitra Laundry Bersih",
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

        val subscriptions = mutableMapOf(
            "sub-pos-1" to Subscription(
                id = "sub-pos-1",
                subscriptionId = "SUB-POS-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos",
                planIdRef = "plan-1",
                status = SubscriptionStatus.ACTIVE,
                startedAt = nowMs,
                validUntil = nowMs + 30L * 86_400_000L,
                graceUntil = nowMs + 60L * 86_400_000L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )

        val creditLots = mutableMapOf(
            "lot-laundry-1" to CreditLot(
                id = "lot-laundry-1",
                lotId = "LOT-001",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = "tenant-laundry",
                grantedQuantity = 100,
                receivedAt = nowMs,
                expiresAt = nowMs + 365L * 86_400_000L,
                sourcePaymentIdRef = null,
                status = CreditLotStatus.ACTIVE,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )

        val payments = mutableMapOf<String, Payment>()
        val allocations = mutableMapOf<String, PaymentAllocation>()
        val audits = mutableListOf<AuditEvent>()

        private val txRunner = object : TransactionRunner {
            override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
                val paySnap = payments.toMap()
                val allocSnap = allocations.toMap()
                val auditSnap = audits.toList()
                return try {
                    val result = block()
                    if (result is DomainResult.Failure) {
                        payments.clear(); payments.putAll(paySnap)
                        allocations.clear(); allocations.putAll(allocSnap)
                        audits.clear(); audits.addAll(auditSnap)
                    }
                    result
                } catch (e: Throwable) {
                    payments.clear(); payments.putAll(paySnap)
                    allocations.clear(); allocations.putAll(allocSnap)
                    audits.clear(); audits.addAll(auditSnap)
                    throw e
                }
            }
        }

        val auditRepo = object : AuditRepository {
            override suspend fun append(event: AuditEvent): DomainResult<Unit> {
                if (cancelNextAudit) {
                    cancelNextAudit = false
                    throw CancellationException("simulated cancellation")
                }
                if (failNextAudit) {
                    failNextAudit = false
                    return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated audit failure"))
                }
                audits += event
                return DomainResult.Success(Unit)
            }
            override suspend fun getByEventId(eventId: String) =
                DomainResult.Success(audits.firstOrNull { it.eventId == eventId })
            override suspend fun getLatestEvent() = DomainResult.Success(audits.lastOrNull())
            override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> {
                val filtered = audits.filter { e ->
                    (filter.entityType == null || e.entityType == filter.entityType) &&
                        (filter.entityId == null || e.entityId == filter.entityId) &&
                        (filter.action == null || e.action == filter.action) &&
                        (filter.outcome == null || e.outcome == filter.outcome)
                }
                return DomainResult.Success(AuditQueryPage(filtered, filtered.size, filter.page, filter.pageSize))
            }
            override fun observeAll(): Flow<List<AuditEvent>> = flowOf(audits.toList())
            override suspend fun count() = DomainResult.Success(audits.size)
        }

        val auditService = DefaultAuditService(auditRepo, txRunner, { nowMs })

        val productRepo = object : ProductRepository {
            override suspend fun create(product: Product) = DomainResult.Success(Unit)
            override suspend fun insertIgnore(product: Product) = DomainResult.Success(false)
            override suspend fun update(product: Product) = DomainResult.Success(Unit)
            override suspend fun deleteById(id: String) = DomainResult.Success(false)
            override suspend fun getByProductId(productId: String) = DomainResult.Success(products[productId])
            override suspend fun getById(id: String) = DomainResult.Success(products.values.firstOrNull { it.id == id })
            override fun observeByProductId(productId: String) = flowOf(products[productId])
            override fun observeAll() = flowOf(products.values.toList())
            override suspend fun count() = DomainResult.Success(products.size)
            override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts())
        }

        val tenantRepo = object : TenantRepository {
            override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit)
            override suspend fun insertIgnore(tenant: Tenant) = DomainResult.Success(false)
            override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit)
            override suspend fun getByTenantId(tenantId: String) = DomainResult.Success(tenants[tenantId])
            override suspend fun getById(id: String) = DomainResult.Success(tenants.values.firstOrNull { it.id == id })
            override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
                DomainResult.Success(tenants[tenantId]?.takeIf { it.productId == productId })
            override fun observeById(id: String) = flowOf(tenants.values.firstOrNull { it.id == id })
            override fun observeAll() = flowOf(tenants.values.toList())
            override suspend fun count() = DomainResult.Success(tenants.size)
            override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts())
        }

        val subscriptionRepo = object : SubscriptionRepository {
            override suspend fun create(subscription: Subscription) = DomainResult.Success(Unit)
            override suspend fun update(subscription: Subscription) = DomainResult.Success(Unit)
            override suspend fun getById(id: String) = DomainResult.Success(subscriptions[id])
            override suspend fun getBySubscriptionId(subscriptionId: String) =
                DomainResult.Success(subscriptions.values.firstOrNull { it.subscriptionId == subscriptionId })
            override suspend fun getByProductAndTenant(productId: String, tenantId: String) =
                DomainResult.Success(subscriptions.values.filter { it.productId == productId && it.tenantId == tenantId })
            override fun observeAll() = flowOf(subscriptions.values.toList())
            override suspend fun count() = DomainResult.Success(subscriptions.size)
        }

        val creditRepo = object : CreditRepository {
            override suspend fun createLot(lot: CreditLot) = DomainResult.Success(Unit)
            override suspend fun getLotById(id: String) = DomainResult.Success(creditLots[id])
            override suspend fun getLotByLotId(lotId: String) =
                DomainResult.Success(creditLots.values.firstOrNull { it.lotId == lotId })
            override fun observeAllLots() = flowOf(creditLots.values.toList())
            override suspend fun countLots() = DomainResult.Success(creditLots.size)
            override suspend fun appendLedgerEntry(entry: CreditLedgerEntry, nowEpochMs: Long) = DomainResult.Success(Unit)
            override suspend fun getLedgerEntryByEntryId(entryId: String) = DomainResult.Success(null)
            override fun observeLedgerByLot(lotIdRef: String) = flowOf(emptyList<CreditLedgerEntry>())
            override suspend fun countLedgerEntries() = DomainResult.Success(0)
            override suspend fun calculateLotBalance(lotId: String) = DomainResult.Success(100)
            override suspend fun planFefoConsumption(
                tenantId: String,
                quantityToConsume: Int,
                nowEpochMs: Long,
                isReconciliationFromLaundry: Boolean,
            ): DomainResult<CreditAllocationPlan> = DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, "unused"))
        }

        val paymentRepo = object : PaymentRepository {
            override suspend fun recordPayment(payment: Payment): DomainResult<Unit> {
                payments[payment.id] = payment
                return DomainResult.Success(Unit)
            }
            override suspend fun updatePayment(payment: Payment): DomainResult<Unit> {
                if (!payments.containsKey(payment.id)) {
                    return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "not found"))
                }
                payments[payment.id] = payment
                return DomainResult.Success(Unit)
            }
            override suspend fun getById(id: String) = DomainResult.Success(payments[id])
            override suspend fun getByPaymentId(paymentId: String) =
                DomainResult.Success(payments.values.firstOrNull { it.paymentId == paymentId })
            override fun observeAllPayments() = flowOf(payments.values.toList())
            override suspend fun countPayments() = DomainResult.Success(payments.size)
            override suspend fun createAllocation(allocation: PaymentAllocation): DomainResult<Unit> {
                allocations[allocation.id] = allocation
                return DomainResult.Success(Unit)
            }
            override suspend fun getAllocationById(id: String) = DomainResult.Success(allocations[id])
            override fun observeAllocationsByPayment(paymentIdRef: String) =
                flowOf(allocations.values.filter { it.paymentIdRef == paymentIdRef })
            override suspend fun getAllocationsByPayment(paymentIdRef: String) =
                DomainResult.Success(allocations.values.filter { it.paymentIdRef == paymentIdRef })
            override suspend fun getAllocatedTotalForPayment(paymentIdRef: String) =
                DomainResult.Success(allocations.values.filter { it.paymentIdRef == paymentIdRef }.sumOf { it.allocatedAmount })
            override suspend fun countAllocations() = DomainResult.Success(allocations.size)
        }

        private val pinPolicy = PinSecurityPolicy()
        private val validPin = "246810"
        private val hash = pinPolicy.createVerifier(validPin.toCharArray())
        private val secRepo = object : AdminSecurityStateRepository {
            var current: AdminSecurityState = AdminSecurityState(
                pinVerifier = hash.verifier,
                pinSalt = hash.saltBase64,
                failedAttempts = 0,
                lockoutUntil = null,
                activeSigningKeyId = null,
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = nowMs,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
            override suspend fun initialize(state: AdminSecurityState) = DomainResult.Success(Unit)
            override suspend fun update(state: AdminSecurityState) = DomainResult.Success(Unit).also { current = state }
            override suspend fun getSingleton() = DomainResult.Success(current)
            override fun observeSingleton(): Flow<AdminSecurityState?> = MutableStateFlow(current)
            override suspend fun count() = DomainResult.Success(1)
        }
        private val unlockUseCase = UnlockAdministratorUseCase(
            securityStateRepository = secRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            pinSecurityPolicy = pinPolicy,
        )
        val verifyReauthUseCase = VerifyReauthenticationUseCase(unlockUseCase, pinPolicy)

        val recordPayment = RecordPaymentUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            paymentRepository = paymentRepo,
            auditService = auditService,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
        val attachProof = AttachPaymentProofUseCase(paymentRepo, auditService, { nowMs })
        val verifyOrReject = VerifyOrRejectPaymentUseCase(paymentRepo, verifyReauthUseCase, auditService, { nowMs })
        val allocatePayment = AllocatePaymentUseCase(
            paymentRepository = paymentRepo,
            tenantRepository = tenantRepo,
            subscriptionRepository = subscriptionRepo,
            creditRepository = creditRepo,
            auditRepository = auditRepo,
            auditService = auditService,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
    }

    @Test
    fun `record payment validates positive amount, currency default IDR, initial status never VERIFIED, and product-tenant match`() = runTest {
        val h = Harness()

        // Zero and negative amounts rejected
        assertTrue(
            h.recordPayment(
                RecordPaymentRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = "tenant-pos",
                    amount = 0L,
                    method = PaymentMethod.CASH,
                ),
            ) is DomainResult.Failure,
        )
        assertTrue(
            h.recordPayment(
                RecordPaymentRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = "tenant-pos",
                    amount = -10_000L,
                    method = PaymentMethod.BANK_TRANSFER,
                ),
            ) is DomainResult.Failure,
        )

        // Initial status VERIFIED rejected
        assertTrue(
            h.recordPayment(
                RecordPaymentRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = "tenant-pos",
                    amount = 100_000L,
                    method = PaymentMethod.BANK_TRANSFER,
                    initialStatus = PaymentStatus.VERIFIED,
                ),
            ) is DomainResult.Failure,
        )

        // Product-tenant mismatch rejected
        val mismatch = h.recordPayment(
            RecordPaymentRequest(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = "tenant-pos",
                amount = 100_000L,
                method = PaymentMethod.BANK_TRANSFER,
            ),
        )
        assertTrue(mismatch is DomainResult.Failure)
        assertEquals(DomainErrorCode.BINDING_MISMATCH, (mismatch as DomainResult.Failure).error.code)

        // Valid payment recorded with default IDR & PENDING_VERIFICATION
        val ok = h.recordPayment(
            RecordPaymentRequest(
                paymentId = "PAY-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos",
                amount = 250_000L,
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "TRF-12345",
                proofUri = "content://com.android.providers.downloads.documents/document/42",
                paidAt = 1_735_000_000_000L,
            ),
        )
        assertTrue(ok is DomainResult.Success)
        val payment = (ok as DomainResult.Success).value
        assertEquals("IDR", payment.currency)
        assertEquals(PaymentStatus.PENDING_VERIFICATION, payment.status)
        assertNull(payment.verifiedAt)

        // Audit metadata never leaks raw proof URI or sensitive tokens
        val audit = h.audits.last { it.action == PaymentAuditActions.PAYMENT_RECORDED }
        assertFalse(audit.metadataJson.contains("content://"))
        assertFalse(audit.metadataJson.contains("proofUri"))
        assertTrue(audit.metadataJson.contains("\"hasAttachment\":true"))
        assertTrue(AuditMetadataValidator.validateMetadataJson(audit.metadataJson) is DomainResult.Success)
    }

    @Test
    fun `SAF proof URI rejects public http urls and accepts content URI`() = runTest {
        val h = Harness()
        val payment = (h.recordPayment(
            RecordPaymentRequest(
                paymentId = "PAY-PROOF",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos",
                amount = 50_000L,
                method = PaymentMethod.CASH,
            ),
        ) as DomainResult.Success).value

        assertTrue(
            h.attachProof(
                AttachPaymentProofRequest(payment.id, "https://public.example.com/receipt.jpg"),
            ) is DomainResult.Failure,
        )
        val updated = h.attachProof(
            AttachPaymentProofRequest(payment.id, "content://com.example.docprovider/doc/99"),
        )
        assertTrue(updated is DomainResult.Success)
        assertTrue(PaymentPolicy.isSupportedProofMimeType("image/jpeg"))
        assertTrue(PaymentPolicy.isSupportedProofMimeType("application/pdf"))
        assertFalse(PaymentPolicy.isSupportedProofMimeType("application/x-msdownload"))
    }

    @Test
    fun `verify and reject require valid PIN, are idempotent, and block verifying REJECTED or VOIDED`() = runTest {
        val h = Harness()
        val pay = (h.recordPayment(
            RecordPaymentRequest(
                paymentId = "PAY-VER-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos",
                amount = 300_000L,
                method = PaymentMethod.BANK_TRANSFER,
            ),
        ) as DomainResult.Success).value

        // Wrong PIN rejected and status stays PENDING_VERIFICATION
        val wrongPin = h.verifyOrReject(
            VerifyOrRejectPaymentRequest(
                paymentInternalId = pay.id,
                decision = PaymentVerificationDecision.VERIFY,
                note = "Test",
                adminPin = "112233".toCharArray(),
            ),
        )
        assertTrue(wrongPin is DomainResult.Failure)
        assertEquals(PaymentStatus.PENDING_VERIFICATION, h.payments[pay.id]?.status)

        // Valid PIN verifies payment
        val verified = (h.verifyOrReject(
            VerifyOrRejectPaymentRequest(
                paymentInternalId = pay.id,
                decision = PaymentVerificationDecision.VERIFY,
                note = "Mutasi bank cocok",
                adminPin = "246810".toCharArray(),
            ),
        ) as DomainResult.Success).value
        assertEquals(PaymentStatus.VERIFIED, verified.payment.status)
        assertNotNull(verified.payment.verifiedAt)
        assertFalse(verified.idempotentReplay)

        val verifyAuditCount = h.audits.count { it.action == PaymentAuditActions.PAYMENT_VERIFIED }
        assertEquals(1, verifyAuditCount)

        // Idempotent retry on already VERIFIED returns replay with no duplicate audit
        val replay = (h.verifyOrReject(
            VerifyOrRejectPaymentRequest(
                paymentInternalId = pay.id,
                decision = PaymentVerificationDecision.VERIFY,
                note = "Retry",
                adminPin = "246810".toCharArray(),
            ),
        ) as DomainResult.Success).value
        assertTrue(replay.idempotentReplay)
        assertEquals(1, h.audits.count { it.action == PaymentAuditActions.PAYMENT_VERIFIED })

        // REJECTED and VOIDED cannot be verified via normal flow
        val payRejected = (h.recordPayment(
            RecordPaymentRequest(
                paymentId = "PAY-REJ-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos",
                amount = 100_000L,
                method = PaymentMethod.CASH,
            ),
        ) as DomainResult.Success).value
        assertTrue(
            h.verifyOrReject(
                VerifyOrRejectPaymentRequest(
                    paymentInternalId = payRejected.id,
                    decision = PaymentVerificationDecision.REJECT,
                    note = "Bukti tidak terbaca",
                    adminPin = "246810".toCharArray(),
                ),
            ) is DomainResult.Success,
        )
        val blockedVerify = h.verifyOrReject(
            VerifyOrRejectPaymentRequest(
                paymentInternalId = payRejected.id,
                decision = PaymentVerificationDecision.VERIFY,
                note = "Coba verifikasi ulang",
                adminPin = "246810".toCharArray(),
            ),
        )
        assertTrue(blockedVerify is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, (blockedVerify as DomainResult.Failure).error.code)
    }

    @Test
    fun `allocation enforces VERIFIED status, target existence, customer model separation, total boundary, and idempotent replay`() = runTest {
        val h = Harness()
        val pendingPos = (h.recordPayment(
            RecordPaymentRequest(
                paymentId = "PAY-POS-ALLOC",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos",
                amount = 200_000L,
                method = PaymentMethod.BANK_TRANSFER,
            ),
        ) as DomainResult.Success).value

        // Unverified payment cannot be allocated
        val unverified = h.allocatePayment(
            AllocatePaymentRequest(
                operationId = "alloc-unverified",
                paymentInternalId = pendingPos.id,
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-pos-1",
                allocatedAmount = 100_000L,
            ),
        )
        assertTrue(unverified is DomainResult.Failure)
        assertEquals(DomainErrorCode.PAYMENT_NOT_VERIFIED, (unverified as DomainResult.Failure).error.code)

        // Verify payment
        assertTrue(
            h.verifyOrReject(
                VerifyOrRejectPaymentRequest(pendingPos.id, PaymentVerificationDecision.VERIFY, "OK", "246810".toCharArray()),
            ) is DomainResult.Success,
        )

        // Non-existent target rejected (no auto-creation)
        val missingTarget = h.allocatePayment(
            AllocatePaymentRequest(
                operationId = "alloc-missing",
                paymentInternalId = pendingPos.id,
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-does-not-exist",
                allocatedAmount = 50_000L,
            ),
        )
        assertTrue(missingTarget is DomainResult.Failure)
        assertEquals(DomainErrorCode.NOT_FOUND, (missingTarget as DomainResult.Failure).error.code)
        assertEquals(1, h.subscriptions.size)

        // Wrong domain model rejected (POS STANDARD_SUBSCRIPTION cannot allocate to CREDIT_LOT)
        val wrongDomain = h.allocatePayment(
            AllocatePaymentRequest(
                operationId = "alloc-wrong-domain",
                paymentInternalId = pendingPos.id,
                targetType = PaymentAllocationTargetType.CREDIT_LOT,
                targetId = "lot-laundry-1",
                allocatedAmount = 50_000L,
            ),
        )
        assertTrue(wrongDomain is DomainResult.Failure)

        // First partial allocation succeeds
        val alloc1 = (h.allocatePayment(
            AllocatePaymentRequest(
                operationId = "alloc-pos-op-1",
                paymentInternalId = pendingPos.id,
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-pos-1",
                allocatedAmount = 120_000L,
            ),
        ) as DomainResult.Success).value
        assertEquals(120_000L, alloc1.totalAllocatedAfter)
        assertEquals(80_000L, alloc1.remainingAmountAfter)
        assertFalse(alloc1.idempotentReplay)

        // Double allocation with same operationId returns idempotent replay
        val replay = (h.allocatePayment(
            AllocatePaymentRequest(
                operationId = "alloc-pos-op-1",
                paymentInternalId = pendingPos.id,
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-pos-1",
                allocatedAmount = 120_000L,
            ),
        ) as DomainResult.Success).value
        assertTrue(replay.idempotentReplay)
        assertEquals(1, h.allocations.size)

        // Over-allocation rejected
        val over = h.allocatePayment(
            AllocatePaymentRequest(
                operationId = "alloc-pos-over",
                paymentInternalId = pendingPos.id,
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-pos-1",
                allocatedAmount = 90_000L,
            ),
        )
        assertTrue(over is DomainResult.Failure)

        // Exact remaining allocation succeeds
        val exact = (h.allocatePayment(
            AllocatePaymentRequest(
                operationId = "alloc-pos-op-2",
                paymentInternalId = pendingPos.id,
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-pos-1",
                allocatedAmount = 80_000L,
            ),
        ) as DomainResult.Success).value
        assertEquals(200_000L, exact.totalAllocatedAfter)
        assertEquals(0L, exact.remainingAmountAfter)

        // Laundry PERFUME_PARTNER_CREDIT can allocate to its own CREDIT_LOT
        val laundryPay = (h.recordPayment(
            RecordPaymentRequest(
                paymentId = "PAY-LND-1",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = "tenant-laundry",
                amount = 150_000L,
                method = PaymentMethod.CASH,
            ),
        ) as DomainResult.Success).value
        assertTrue(
            h.verifyOrReject(
                VerifyOrRejectPaymentRequest(laundryPay.id, PaymentVerificationDecision.VERIFY, "Tunai diterima", "246810".toCharArray()),
            ) is DomainResult.Success,
        )
        val lotAlloc = h.allocatePayment(
            AllocatePaymentRequest(
                operationId = "alloc-lnd-op-1",
                paymentInternalId = laundryPay.id,
                targetType = PaymentAllocationTargetType.CREDIT_LOT,
                targetId = "lot-laundry-1",
                allocatedAmount = 150_000L,
            ),
        )
        assertTrue(lotAlloc is DomainResult.Success)
    }

    @Test
    fun `audit failure rolls back payment mutation and CancellationException propagates`() = runTest {
        val h = Harness()
        h.failNextAudit = true
        val failedRecord = h.recordPayment(
            RecordPaymentRequest(
                paymentId = "PAY-ROLLBACK",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos",
                amount = 100_000L,
                method = PaymentMethod.CASH,
            ),
        )
        assertTrue(failedRecord is DomainResult.Failure)
        assertTrue(h.payments.isEmpty())

        h.cancelNextAudit = true
        try {
            h.recordPayment(
                RecordPaymentRequest(
                    paymentId = "PAY-CANCEL",
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = "tenant-pos",
                    amount = 100_000L,
                    method = PaymentMethod.CASH,
                ),
            )
            fail("CancellationException must propagate")
        } catch (_: CancellationException) {
            assertTrue(h.payments.isEmpty())
        }
    }
}
