package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.common.EntitlementBoundary
import com.sumberbarokah.adminapp.domain.usecase.common.RightDomain
import com.sumberbarokah.adminapp.domain.usecase.tenant.ChangeTenantCustomerModelUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.ChangeTenantStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequest
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequestUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.GetTenantDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.ObserveTenantsUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.TenantAuditActions
import com.sumberbarokah.adminapp.domain.usecase.tenant.UpdateTenantMetadataRequest
import com.sumberbarokah.adminapp.domain.usecase.tenant.UpdateTenantMetadataUseCase
import com.sumberbarokah.adminapp.feature.tenants.TenantsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class TenantRegistryUnitTest {

    @Test
    fun createOrResolve_separatesCentralBusinessIdFromProductTenantId_andIsIdempotent() = runBlocking {
        val env = TestTenantEnv()
        val productTenantUuid = "A1B2C3D4-E5F6-4A7B-8C9D-0E1F2A3B4C5D"

        val first = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = productTenantUuid,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Toko Parfum Melati",
                ownerName = "Budi",
                contactPhone = "08123456789",
                email = "budi@melati.id",
                businessReference = "POS-001",
                notes = "Cabang utama",
                validatedRequestId = "req-001",
            ),
        )
        assertTrue(first is DomainResult.Success)
        val firstRes = first.getOrNull()!!
        assertFalse(firstRes.resolvedExisting)
        assertEquals(productTenantUuid.lowercase(), firstRes.tenantId)
        assertNotEquals(firstRes.tenantId, firstRes.centralBusinessId)
        assertEquals(PlatformProductIds.POS_PARFUM, firstRes.productId)
        assertEquals(CustomerModel.STANDARD_SUBSCRIPTION, firstRes.customerModel)
        assertEquals(TenantStatus.ACTIVE, firstRes.status)
        assertEquals(1, env.tenantRepo.tenants.size)
        assertEquals(TenantAuditActions.TENANT_CREATED_FROM_PRODUCT_REQUEST, env.auditRepo.events.last().action)

        // Retry dengan productId + tenantId sama wajib idempotent, tanpa row duplikat.
        val retry = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = productTenantUuid.lowercase(),
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Nama Berbeda Saat Retry",
                validatedRequestId = "req-002",
            ),
        )
        assertTrue(retry is DomainResult.Success)
        val retryRes = retry.getOrNull()!!
        assertTrue(retryRes.resolvedExisting)
        assertEquals(firstRes.centralBusinessId, retryRes.centralBusinessId)
        assertEquals(firstRes.tenantId, retryRes.tenantId)
        assertEquals(1, env.tenantRepo.tenants.size)
        // Tidak membuat audit create ganda saat retry idempotent.
        assertEquals(1, env.auditRepo.events.size)

        // List & detail mengembalikan tenant yang sama dengan hak domain sesuai model.
        val list = env.observeTenants().first()
        assertEquals(1, list.size)
        val detail = env.getDetail(firstRes.centralBusinessId).getOrNull()!!
        assertEquals("Toko Parfum Melati", detail.tenant.displayName)
        assertTrue(detail.canUseSubscription)
        assertFalse(detail.canUseCredit)
    }

    @Test
    fun invalidUuid_andPendingContractProducts_areRejected() = runBlocking {
        val env = TestTenantEnv()

        val invalidUuid = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "bukan-uuid-valid",
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Invalid UUID Tenant",
                validatedRequestId = "req-bad-uuid",
            ),
        )
        assertTrue(invalidUuid is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, invalidUuid.errorOrNull()?.code)
        assertEquals(0, env.tenantRepo.tenants.size)

        val pendingLaundry = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = "LAUNDRY_PENDING_TEST",
                tenantId = "11111111-1111-4111-8111-111111111111",
                customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
                displayName = "Zamira Pending",
                validatedRequestId = "req-pending",
            ),
        )
        assertTrue(pendingLaundry is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, pendingLaundry.errorOrNull()?.code)
        assertEquals(0, env.tenantRepo.tenants.size)

        val inactiveProduct = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = "INACTIVE_PRODUCT_TEST",
                tenantId = "22222222-2222-4222-8222-222222222222",
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Inactive Product Tenant",
                validatedRequestId = "req-inactive",
            ),
        )
        assertTrue(inactiveProduct is DomainResult.Failure)
        assertEquals(DomainErrorCode.PRODUCT_DISABLED, inactiveProduct.errorOrNull()?.code)
        assertEquals(0, env.tenantRepo.tenants.size)
    }

    @Test
    fun productMismatch_andCustomerModelMismatch_returnConflictAndCommitFailureAudit() = runBlocking {
        val env = TestTenantEnv()
        val sharedUuid = "33333333-3333-4333-8333-333333333333"

        val created = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = sharedUuid,
                customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
                displayName = "Zamira Mitra 1",
                validatedRequestId = "req-laundry-1",
            ),
        )
        assertTrue(created is DomainResult.Success)
        val initialEvents = env.auditRepo.events.size

        // Mismatch product_id: tenant lintas produk tidak pernah digabung.
        val productConflict = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = sharedUuid,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "POS Cross Collision",
                validatedRequestId = "req-collision-product",
            ),
        )
        assertTrue(productConflict is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, productConflict.errorOrNull()?.code)
        assertEquals(1, env.tenantRepo.tenants.size)
        assertEquals(PlatformProductIds.LAUNDRY_MANAGEMENT, env.tenantRepo.tenants.values.first().productId)
        assertEquals(initialEvents + 1, env.auditRepo.events.size)
        val productAudit = env.auditRepo.events.last()
        assertEquals(TenantAuditActions.TENANT_IDENTITY_CONFLICT, productAudit.action)
        assertEquals(AuditOutcome.FAILURE, productAudit.outcome)
        assertTrue(productAudit.metadataJson.contains("PRODUCT_MISMATCH"))

        // Mismatch customer_model pada produk sama wajib CONFLICT + audit FAILURE ter-commit.
        val modelConflict = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = sharedUuid,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Zamira Mitra Salah Model",
                validatedRequestId = "req-collision-model",
            ),
        )
        assertTrue(modelConflict is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, modelConflict.errorOrNull()?.code)
        assertEquals(CustomerModel.PERFUME_PARTNER_CREDIT, env.tenantRepo.tenants.values.first().customerModel)
        assertEquals(initialEvents + 2, env.auditRepo.events.size)
        val modelAudit = env.auditRepo.events.last()
        assertEquals(TenantAuditActions.TENANT_IDENTITY_CONFLICT, modelAudit.action)
        assertEquals(AuditOutcome.FAILURE, modelAudit.outcome)
        assertTrue(modelAudit.metadataJson.contains("CUSTOMER_MODEL_MISMATCH"))
    }

    @Test
    fun entitlementBoundary_strictlySeparatesSubscriptionCreditAndLoyaltyPoints() {
        // STANDARD_SUBSCRIPTION tidak boleh memakai credit atau loyalty points.
        assertTrue(
            EntitlementBoundary.validateRightDomainUsage(
                CustomerModel.STANDARD_SUBSCRIPTION,
                RightDomain.SUBSCRIPTION,
            ) is DomainResult.Success,
        )
        assertTrue(
            EntitlementBoundary.validateRightDomainUsage(
                CustomerModel.STANDARD_SUBSCRIPTION,
                RightDomain.CREDIT,
            ) is DomainResult.Failure,
        )
        assertTrue(
            EntitlementBoundary.validateRightDomainUsage(
                CustomerModel.STANDARD_SUBSCRIPTION,
                RightDomain.LOYALTY_POINTS,
            ) is DomainResult.Failure,
        )

        // PERFUME_PARTNER_CREDIT tidak boleh memakai SaaS subscription atau loyalty points.
        assertTrue(
            EntitlementBoundary.validateRightDomainUsage(
                CustomerModel.PERFUME_PARTNER_CREDIT,
                RightDomain.CREDIT,
            ) is DomainResult.Success,
        )
        assertTrue(
            EntitlementBoundary.validateRightDomainUsage(
                CustomerModel.PERFUME_PARTNER_CREDIT,
                RightDomain.SUBSCRIPTION,
            ) is DomainResult.Failure,
        )
        assertTrue(
            EntitlementBoundary.validateRightDomainUsage(
                CustomerModel.PERFUME_PARTNER_CREDIT,
                RightDomain.LOYALTY_POINTS,
            ) is DomainResult.Failure,
        )

        // POS_PARFUM hanya mengizinkan STANDARD_SUBSCRIPTION; Laundry mengizinkan kedua model.
        assertFalse(
            EntitlementBoundary.isCustomerModelAllowed(
                PlatformProductIds.POS_PARFUM,
                CustomerModel.PERFUME_PARTNER_CREDIT,
            ),
        )
        assertTrue(
            EntitlementBoundary.isCustomerModelAllowed(
                PlatformProductIds.LAUNDRY_MANAGEMENT,
                CustomerModel.STANDARD_SUBSCRIPTION,
            ),
        )
        assertTrue(
            EntitlementBoundary.isCustomerModelAllowed(
                PlatformProductIds.LAUNDRY_MANAGEMENT,
                CustomerModel.PERFUME_PARTNER_CREDIT,
            ),
        )
    }

    @Test
    fun statusChange_andMetadataUpdate_auditBeforeAfterAndProtectImmutableFields() = runBlocking {
        val env = TestTenantEnv()
        val created = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "44444444-4444-4444-8444-444444444444",
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Parfum Awal",
                ownerName = "Sari",
                validatedRequestId = "req-status-1",
            ),
        ).getOrNull()!!

        // Alasan kosong ditolak.
        val missingReason = env.changeStatus(created.centralBusinessId, TenantStatus.SUSPENDED, "   ")
        assertTrue(missingReason is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, missingReason.errorOrNull()?.code)

        // Edit metadata tidak mengubah tenantId, centralBusinessId, productId, customerModel.
        val edited = env.updateMetadata(
            UpdateTenantMetadataRequest(
                centralBusinessId = created.centralBusinessId,
                displayName = "Parfum Baru",
                ownerName = "Sari Wijaya",
                contactPhone = "081111111",
                email = "sari@parfum.id",
                businessReference = "REF-99",
                notes = "Catatan aman",
                reason = "Pembaruan kontak pemilik",
            ),
        ).getOrNull()!!
        assertEquals(created.centralBusinessId, edited.id)
        assertEquals(created.tenantId, edited.tenantId)
        assertEquals(created.productId, edited.productId)
        assertEquals(created.customerModel, edited.customerModel)
        assertEquals("Parfum Baru", edited.displayName)
        val metaAudit = env.auditRepo.events.last()
        assertEquals(TenantAuditActions.TENANT_METADATA_UPDATED, metaAudit.action)
        assertTrue(metaAudit.metadataJson.contains("\"before\""))
        assertTrue(metaAudit.metadataJson.contains("\"after\""))

        // Suspend -> Reactivate -> Close -> blokir reaktivasi setelah CLOSED.
        val suspended = env.changeStatus(created.centralBusinessId, TenantStatus.SUSPENDED, "Tunggakan konfirmasi").getOrNull()!!
        assertEquals(TenantStatus.SUSPENDED, suspended.status)
        val suspendAudit = env.auditRepo.events.last()
        assertEquals(TenantAuditActions.TENANT_STATUS_CHANGED, suspendAudit.action)
        assertTrue(suspendAudit.metadataJson.contains("ACTIVE"))
        assertTrue(suspendAudit.metadataJson.contains("SUSPENDED"))

        val reactivated = env.changeStatus(created.centralBusinessId, TenantStatus.ACTIVE, "Sudah dikonfirmasi").getOrNull()!!
        assertEquals(TenantStatus.ACTIVE, reactivated.status)

        val closed = env.changeStatus(created.centralBusinessId, TenantStatus.CLOSED, "Tenant berhenti permanen").getOrNull()!!
        assertEquals(TenantStatus.CLOSED, closed.status)

        val reopenBlocked = env.changeStatus(created.centralBusinessId, TenantStatus.ACTIVE, "Coba aktifkan lagi")
        assertTrue(reopenBlocked is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, reopenBlocked.errorOrNull()?.code)
    }

    @Test
    fun customerModelChange_isBlockedAfterLifecycleHistory_andCommitsFailureAudit() = runBlocking {
        val env = TestTenantEnv()
        val created = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = "55555555-5555-4555-8555-555555555555",
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Zamira Model Test",
                validatedRequestId = "req-model-1",
            ),
        ).getOrNull()!!

        // Tanpa histori lifecycle, perubahan model yang valid di Laundry boleh dilakukan dan mencatat before/after.
        val switched = env.changeCustomerModel(
            centralBusinessId = created.centralBusinessId,
            newCustomerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
            reason = "Koreksi awal sebelum ada transaksi",
        ).getOrNull()!!
        assertEquals(CustomerModel.PERFUME_PARTNER_CREDIT, switched.customerModel)
        val changeAudit = env.auditRepo.events.last()
        assertEquals(TenantAuditActions.TENANT_CUSTOMER_MODEL_CHANGED, changeAudit.action)
        assertTrue(changeAudit.metadataJson.contains("STANDARD_SUBSCRIPTION"))
        assertTrue(changeAudit.metadataJson.contains("PERFUME_PARTNER_CREDIT"))

        // Setelah ada histori kredit/subscription/issuance, perubahan wajib ditolak CONFLICT + audit FAILURE ter-commit.
        env.tenantRepo.counts[created.tenantId] = TenantRelatedCounts(creditLotsCount = 1)
        val blocked = env.changeCustomerModel(
            centralBusinessId = created.centralBusinessId,
            newCustomerModel = CustomerModel.STANDARD_SUBSCRIPTION,
            reason = "Coba ubah model setelah ada lot kredit",
        )
        assertTrue(blocked is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, blocked.errorOrNull()?.code)
        assertEquals(CustomerModel.PERFUME_PARTNER_CREDIT, env.tenantRepo.getById(created.centralBusinessId).getOrNull()?.customerModel)
        val blockedAudit = env.auditRepo.events.last()
        assertEquals(TenantAuditActions.TENANT_CUSTOMER_MODEL_CHANGE_BLOCKED, blockedAudit.action)
        assertEquals(AuditOutcome.FAILURE, blockedAudit.outcome)
    }

    @Test
    fun auditFailure_rollsBackMutations_andCancellationIsPropagated() = runBlocking {
        val env = TestTenantEnv()
        val tenantUuid = "66666666-6666-4666-8666-666666666666"

        // Audit failure pada create -> tenant tidak tersimpan.
        env.auditRepo.failNextAppend = true
        val createFail = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenantUuid,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Rollback Create",
                validatedRequestId = "req-rb-1",
            ),
        )
        assertTrue(createFail is DomainResult.Failure)
        assertNull(env.tenantRepo.getByTenantId(tenantUuid).getOrNull())

        // Buat tenant normal untuk uji rollback status & metadata.
        val created = env.createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenantUuid,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Tenant Stabil",
                validatedRequestId = "req-rb-2",
            ),
        ).getOrNull()!!

        env.auditRepo.failNextAppend = true
        val statusFail = env.changeStatus(created.centralBusinessId, TenantStatus.SUSPENDED, "Uji rollback")
        assertTrue(statusFail is DomainResult.Failure)
        assertEquals(TenantStatus.ACTIVE, env.tenantRepo.getById(created.centralBusinessId).getOrNull()?.status)

        env.auditRepo.failNextAppend = true
        val metaFail = env.updateMetadata(
            UpdateTenantMetadataRequest(
                centralBusinessId = created.centralBusinessId,
                displayName = "Nama Seharusnya Rollback",
                reason = "Uji rollback metadata",
            ),
        )
        assertTrue(metaFail is DomainResult.Failure)
        assertEquals("Tenant Stabil", env.tenantRepo.getById(created.centralBusinessId).getOrNull()?.displayName)

        // CancellationException tidak ditelan.
        env.tenantRepo.throwCancellationOnInsert = true
        var cancelled = false
        try {
            env.createOrResolve(
                CreateOrResolveTenantFromProductRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = "77777777-7777-4777-8777-777777777777",
                    customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                    displayName = "Cancelled",
                    validatedRequestId = "req-cancel",
                ),
            )
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertNull(env.tenantRepo.getByTenantId("77777777-7777-4777-8777-777777777777").getOrNull())
    }

    @Test
    fun concurrentCreateOrResolve_returnsSingleRowAndSameCentralBusinessId() = runBlocking {
        val env = TestTenantEnv()
        val concurrentUuid = "88888888-8888-4888-8888-888888888888"

        val results = (1..8).map { idx ->
            async(Dispatchers.Default) {
                env.createOrResolve(
                    CreateOrResolveTenantFromProductRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = concurrentUuid,
                        customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                        displayName = "Concurrent Tenant $idx",
                        validatedRequestId = "req-concurrent-$idx",
                    ),
                )
            }
        }.awaitAll()

        assertTrue(results.all { it is DomainResult.Success })
        val responses = results.map { it.getOrNull()!! }
        assertEquals(1, env.tenantRepo.tenants.size)
        assertEquals(1, responses.map { it.centralBusinessId }.toSet().size)
        assertEquals(1, responses.count { !it.resolvedExisting })
        assertEquals(7, responses.count { it.resolvedExisting })
    }

    @Test
    fun tenantsViewModel_doesNotAcceptCreateOrResolveUseCase() {
        val ctorParams = TenantsViewModel::class.java.constructors
            .flatMap { it.parameterTypes.toList() }
        assertFalse(
            ctorParams.contains(CreateOrResolveTenantFromProductRequestUseCase::class.java),
        )
    }

    private class TestTenantEnv {
        var nowMs: Long = 1_700_000_000_000L
        private var seq = 0
        private fun nextId(): String {
            seq++
            return "90000000-0000-4000-8000-${seq.toString().padStart(12, '0')}"
        }

        val productRepo = InMemoryProductRepository()
        val tenantRepo = InMemoryTenantRepository()
        val auditRepo = InMemoryAuditRepository()
        val txRunner = SerializedRollbackTxRunner(tenantRepo, auditRepo)
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs }, idGenerator = ::nextId)

        val observeTenants = ObserveTenantsUseCase(tenantRepo)
        val getDetail = GetTenantDetailUseCase(tenantRepo, productRepo)
        val createOrResolve = CreateOrResolveTenantFromProductRequestUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
        val changeStatus = ChangeTenantStatusUseCase(tenantRepo, auditService, clockEpochMs = { nowMs })
        val updateMetadata = UpdateTenantMetadataUseCase(tenantRepo, auditService, clockEpochMs = { nowMs })
        val changeCustomerModel = ChangeTenantCustomerModelUseCase(tenantRepo, auditService, clockEpochMs = { nowMs })
    }

    private class SerializedRollbackTxRunner(
        private val tenantRepo: InMemoryTenantRepository,
        private val auditRepo: InMemoryAuditRepository,
    ) : TransactionRunner {
        private val mutex = Mutex()

        private class TxElement(val runner: SerializedRollbackTxRunner) :
            AbstractCoroutineContextElement(Key) {
            companion object Key : CoroutineContext.Key<TxElement>
        }

        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            val active = coroutineContext[TxElement]
            if (active != null && active.runner === this) {
                return block()
            }
            return mutex.withLock {
                val tenantSnap = tenantRepo.tenants.toMap()
                val auditSnap = auditRepo.events.toList()
                try {
                    val result = withContext(TxElement(this)) { block() }
                    if (result is DomainResult.Failure) {
                        tenantRepo.restore(tenantSnap)
                        auditRepo.restore(auditSnap)
                    }
                    result
                } catch (t: Throwable) {
                    tenantRepo.restore(tenantSnap)
                    auditRepo.restore(auditSnap)
                    throw t
                }
            }
        }
    }

    private class InMemoryProductRepository : ProductRepository {
        val products = linkedMapOf<String, Product>()
        private val flow = MutableStateFlow<List<Product>>(emptyList())

        init {
            // Khusus fixture unit test — DatabaseSeeder di src/main tetap DISABLED_PENDING_CONTRACT.
            put(
                Product(
                    id = UUID.randomUUID().toString(),
                    productId = PlatformProductIds.POS_PARFUM,
                    name = "POS Parfum (Test Enabled)",
                    applicationId = "com.sumberbarokah.parfummatrix",
                    androidNamespace = "com.sumberbarokah.posparfumrefill",
                    currentContractVersion = "v1-test",
                    adapterKey = "pos_parfum",
                    integrationStatus = IntegrationStatus.ENABLED,
                    status = ProductStatus.ACTIVE,
                    createdAt = 0L,
                    updatedAt = 0L,
                ),
            )
            put(
                Product(
                    id = UUID.randomUUID().toString(),
                    productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                    name = "Laundry (Test Enabled)",
                    applicationId = "com.sumberbarokah.zamira",
                    androidNamespace = "com.nizamkhadijah.laundrymanagement",
                    currentContractVersion = "v1-test",
                    adapterKey = "laundry_management",
                    integrationStatus = IntegrationStatus.ENABLED,
                    status = ProductStatus.ACTIVE,
                    createdAt = 0L,
                    updatedAt = 0L,
                ),
            )
            put(
                Product(
                    id = UUID.randomUUID().toString(),
                    productId = "LAUNDRY_PENDING_TEST",
                    name = "Laundry Pending",
                    applicationId = null,
                    androidNamespace = null,
                    currentContractVersion = "PENDING_CONTRACT",
                    adapterKey = "laundry_pending",
                    integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
                    status = ProductStatus.ACTIVE,
                    createdAt = 0L,
                    updatedAt = 0L,
                ),
            )
            put(
                Product(
                    id = UUID.randomUUID().toString(),
                    productId = "INACTIVE_PRODUCT_TEST",
                    name = "Inactive Product",
                    applicationId = null,
                    androidNamespace = null,
                    currentContractVersion = "v1-test",
                    adapterKey = "inactive_test",
                    integrationStatus = IntegrationStatus.ENABLED,
                    status = ProductStatus.INACTIVE,
                    createdAt = 0L,
                    updatedAt = 0L,
                ),
            )
        }

        private fun put(product: Product) {
            products[product.productId] = product
            flow.value = products.values.toList()
        }

        override suspend fun create(product: Product): DomainResult<Unit> {
            put(product)
            return DomainResult.Success(Unit)
        }

        override suspend fun insertIgnore(product: Product): DomainResult<Boolean> =
            if (products.containsKey(product.productId)) DomainResult.Success(false)
            else {
                put(product)
                DomainResult.Success(true)
            }

        override suspend fun update(product: Product): DomainResult<Unit> {
            put(product)
            return DomainResult.Success(Unit)
        }

        override suspend fun deleteById(id: String): DomainResult<Boolean> = DomainResult.Success(false)
        override suspend fun getById(id: String): DomainResult<Product?> =
            DomainResult.Success(products.values.firstOrNull { it.id == id })

        override suspend fun getByProductId(productId: String): DomainResult<Product?> =
            DomainResult.Success(products[productId])

        override fun observeByProductId(productId: String): Flow<Product?> = MutableStateFlow(products[productId])
        override fun observeAll(): Flow<List<Product>> = flow
        override suspend fun count(): DomainResult<Int> = DomainResult.Success(products.size)
        override suspend fun getRelatedCounts(productId: String): DomainResult<ProductRelatedCounts> =
            DomainResult.Success(ProductRelatedCounts())
    }

    private class InMemoryTenantRepository : TenantRepository {
        val tenants = linkedMapOf<String, Tenant>() // key = id (centralBusinessId)
        val counts = mutableMapOf<String, TenantRelatedCounts>() // key = tenantId
        var throwCancellationOnInsert = false
        private val flow = MutableStateFlow<List<Tenant>>(emptyList())

        fun restore(snapshot: Map<String, Tenant>) {
            tenants.clear()
            tenants.putAll(snapshot)
            flow.value = tenants.values.toList()
        }

        override suspend fun create(tenant: Tenant): DomainResult<Unit> {
            if (throwCancellationOnInsert) {
                throwCancellationOnInsert = false
                throw CancellationException("cancelled")
            }
            if (tenants.values.any { it.tenantId == tenant.tenantId }) {
                return DomainResult.Failure(DomainError(DomainErrorCode.CONFLICT, "Duplicate tenant_id"))
            }
            tenants[tenant.id] = tenant
            flow.value = tenants.values.toList()
            return DomainResult.Success(Unit)
        }

        override suspend fun insertIgnore(tenant: Tenant): DomainResult<Boolean> {
            if (throwCancellationOnInsert) {
                throwCancellationOnInsert = false
                throw CancellationException("cancelled")
            }
            if (tenants.containsKey(tenant.id) || tenants.values.any { it.tenantId == tenant.tenantId }) {
                return DomainResult.Success(false)
            }
            tenants[tenant.id] = tenant
            flow.value = tenants.values.toList()
            return DomainResult.Success(true)
        }

        override suspend fun update(tenant: Tenant): DomainResult<Unit> {
            if (!tenants.containsKey(tenant.id)) {
                return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "Not found"))
            }
            tenants[tenant.id] = tenant
            flow.value = tenants.values.toList()
            return DomainResult.Success(Unit)
        }

        override suspend fun getById(id: String): DomainResult<Tenant?> = DomainResult.Success(tenants[id])

        override suspend fun getByTenantId(tenantId: String): DomainResult<Tenant?> =
            DomainResult.Success(tenants.values.firstOrNull { it.tenantId == tenantId })

        override suspend fun getByProductAndTenantId(productId: String, tenantId: String): DomainResult<Tenant?> =
            DomainResult.Success(tenants.values.firstOrNull { it.productId == productId && it.tenantId == tenantId })

        override fun observeById(id: String): Flow<Tenant?> = MutableStateFlow(tenants[id])
        override fun observeAll(): Flow<List<Tenant>> = flow
        override suspend fun count(): DomainResult<Int> = DomainResult.Success(tenants.size)
        override suspend fun getRelatedCounts(tenantId: String): DomainResult<TenantRelatedCounts> =
            DomainResult.Success(counts[tenantId] ?: TenantRelatedCounts())
    }

    private class InMemoryAuditRepository : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        var failNextAppend = false
        private val flow = MutableStateFlow<List<AuditEvent>>(emptyList())

        fun restore(snapshot: List<AuditEvent>) {
            events.clear()
            events.addAll(snapshot)
            flow.value = events.toList()
        }

        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            if (failNextAppend) {
                failNextAppend = false
                return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated audit failure"))
            }
            events.add(event)
            flow.value = events.toList()
            return DomainResult.Success(Unit)
        }

        override suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?> =
            DomainResult.Success(events.firstOrNull { it.eventId == eventId })

        override suspend fun getLatestEvent(): DomainResult<AuditEvent?> =
            DomainResult.Success(events.lastOrNull())

        override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> =
            DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))

        override fun observeAll(): Flow<List<AuditEvent>> = flow
        override suspend fun count(): DomainResult<Int> = DomainResult.Success(events.size)
    }
}
