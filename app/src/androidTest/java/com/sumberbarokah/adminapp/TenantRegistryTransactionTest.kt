package com.sumberbarokah.adminapp

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.data.local.entity.CreditLotEntity
import com.sumberbarokah.adminapp.data.local.entity.CreditLotStatus
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus as DbIntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanType
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionSource
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.ProductRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.data.repository.TenantRepositoryImpl
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.tenant.ChangeTenantCustomerModelUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.ChangeTenantStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequest
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequestUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.TenantAuditActions
import com.sumberbarokah.adminapp.domain.usecase.tenant.UpdateTenantMetadataRequest
import com.sumberbarokah.adminapp.domain.usecase.tenant.UpdateTenantMetadataUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TenantRegistryTransactionTest {

    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabaseCallback())
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun roomTenantRegistry_constraintsIdempotencyConflictAuditLifecycleBlockAndRollback() = runTest {
        val productRepo = ProductRepositoryImpl(database.productDao())
        val tenantRepo = TenantRepositoryImpl(database.productDao(), database.tenantDao())
        val realAuditRepo = AuditRepositoryImpl(database.auditEventDao())
        val controllableAuditRepo = ControllableAuditRepository(realAuditRepo)
        val txRunner = RoomTransactionRunner(database)
        val auditService = DefaultAuditService(controllableAuditRepo, txRunner)

        val createOrResolve = CreateOrResolveTenantFromProductRequestUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            auditService = auditService,
            transactionRunner = txRunner,
        )
        val changeStatus = ChangeTenantStatusUseCase(tenantRepo, auditService)
        val updateMetadata = UpdateTenantMetadataUseCase(tenantRepo, auditService)
        val changeModel = ChangeTenantCustomerModelUseCase(tenantRepo, auditService)

        // Pastikan produk seed resmi tetap DISABLED_PENDING_CONTRACT dan menolak registrasi QR.
        assertEquals(2, requireSuccess("productRepo.count()", productRepo.count()))
        val seededPos = requireNotNull(requireSuccess("get POS_PARFUM", productRepo.getByProductId(PlatformProductIds.POS_PARFUM))) {
            "Seeded POS_PARFUM must exist"
        }
        val seededLaundry = requireNotNull(requireSuccess("get LAUNDRY_MANAGEMENT", productRepo.getByProductId(PlatformProductIds.LAUNDRY_MANAGEMENT))) {
            "Seeded LAUNDRY_MANAGEMENT must exist"
        }
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, seededPos.integrationStatus)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, seededLaundry.integrationStatus)

        val blockedSeedAttempt = createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = "10000000-0000-4000-8000-000000000001",
                customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
                displayName = "Harus Ditolak",
                validatedRequestId = "req-seed-blocked",
            ),
        )
        assertFailureCode("blockedSeedAttempt LAUNDRY_MANAGEMENT", blockedSeedAttempt, DomainErrorCode.ADAPTER_UNAVAILABLE)

        // Khusus fixture database in-memory test ini saja (tanpa mengubah DatabaseSeeder maupun menambah duplikat product_id),
        // perbarui status integrasi record resmi menjadi ENABLED agar alur domain dapat diuji penuh.
        val posEntity = requireNotNull(database.productDao().getByProductId(PlatformProductIds.POS_PARFUM)) {
            "POS_PARFUM entity missing from in-memory DB"
        }
        val laundryEntity = requireNotNull(database.productDao().getByProductId(PlatformProductIds.LAUNDRY_MANAGEMENT)) {
            "LAUNDRY_MANAGEMENT entity missing from in-memory DB"
        }
        assertEquals(1, database.productDao().update(posEntity.copy(integrationStatus = DbIntegrationStatus.ENABLED)))
        assertEquals(1, database.productDao().update(laundryEntity.copy(integrationStatus = DbIntegrationStatus.ENABLED)))
        assertEquals(2, requireSuccess("productRepo.count() after fixture update", productRepo.count()))

        // Insert tenant baru + verifikasi pemisahan centralBusinessId vs tenant_id + idempotent retry.
        val tenantUuid = "20000000-0000-4000-8000-000000000002"
        val first = requireSuccess(
            "create POS_PARFUM tenant",
            createOrResolve(
                CreateOrResolveTenantFromProductRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenantUuid,
                    customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                    displayName = "Tenant SQLite",
                    validatedRequestId = "req-sqlite-1",
                ),
            ),
        )
        assertNotEquals(first.tenantId, first.centralBusinessId)

        val retry = requireSuccess(
            "retry POS_PARFUM tenant",
            createOrResolve(
                CreateOrResolveTenantFromProductRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenantUuid,
                    customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                    displayName = "Retry SQLite",
                    validatedRequestId = "req-sqlite-2",
                ),
            ),
        )
        assertTrue(retry.resolvedExisting)
        assertEquals(first.centralBusinessId, retry.centralBusinessId)
        assertEquals(1, requireSuccess("tenantRepo.count() after retry", tenantRepo.count()))

        // Konflik product_id pada SQLite (tenant_id sama pada dua produk berbeda) wajib ditolak CONFLICT dan meng-commit audit FAILURE.
        val crossProduct = createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = tenantUuid,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Collision",
                validatedRequestId = "req-sqlite-conflict",
            ),
        )
        assertFailureCode("crossProduct collision", crossProduct, DomainErrorCode.CONFLICT)
        val conflictAudit = requireNotNull(requireSuccess("latest conflict audit", realAuditRepo.getLatestEvent())) {
            "Conflict audit event must be committed"
        }
        assertEquals(TenantAuditActions.TENANT_IDENTITY_CONFLICT, conflictAudit.action)
        assertEquals(AuditOutcome.FAILURE, conflictAudit.outcome)

        // Update metadata & status change tercatat.
        val edited = requireSuccess(
            "update tenant metadata",
            updateMetadata(
                UpdateTenantMetadataRequest(
                    centralBusinessId = first.centralBusinessId,
                    displayName = "Tenant SQLite Updated",
                    ownerName = "Andi",
                    reason = "Pembaruan uji SQLite",
                ),
            ),
        )
        assertEquals("Tenant SQLite Updated", edited.displayName)
        assertEquals(TenantStatus.ACTIVE, edited.status)

        val suspended = requireSuccess(
            "suspend tenant",
            changeStatus(first.centralBusinessId, TenantStatus.SUSPENDED, "Uji suspend SQLite"),
        )
        assertEquals(TenantStatus.SUSPENDED, suspended.status)

        // Tambah subscription nyata di SQLite -> getRelatedCounts & blokir perubahan customer_model.
        database.planDao().insert(
            PlanEntity(
                id = "plan-test-1",
                planId = "PLAN_TEST_MONTHLY",
                productId = PlatformProductIds.POS_PARFUM,
                name = "Bulanan",
                priceAmount = 50_000L,
                currency = "IDR",
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = 2,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )
        database.subscriptionDao().insert(
            SubscriptionEntity(
                id = "sub-row-1",
                subscriptionId = "sub-test-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenantUuid,
                planIdRef = "plan-test-1",
                status = SubscriptionStatus.ACTIVE,
                startedAt = 1_000L,
                validUntil = 2_000_000L,
                graceUntil = null,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )
        val countsAfterSub = requireSuccess("counts after subscription", tenantRepo.getRelatedCounts(tenantUuid))
        assertEquals(1, countsAfterSub.subscriptionsCount)
        assertTrue(countsAfterSub.hasLifecycleHistory)

        // Tambah credit lot pada tenant LAUNDRY_MANAGEMENT (PERFUME_PARTNER_CREDIT) dan pastikan customerModel terkunci.
        val laundryUuid = "30000000-0000-4000-8000-000000000003"
        val laundryTenant = requireSuccess(
            "create LAUNDRY_MANAGEMENT PERFUME_PARTNER_CREDIT tenant",
            createOrResolve(
                CreateOrResolveTenantFromProductRequest(
                    productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                    tenantId = laundryUuid,
                    customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
                    displayName = "Zamira SQLite",
                    validatedRequestId = "req-laundry-sqlite",
                ),
            ),
        )
        assertEquals(PlatformProductIds.LAUNDRY_MANAGEMENT, laundryTenant.productId)
        assertEquals(CustomerModel.PERFUME_PARTNER_CREDIT, laundryTenant.customerModel)
        database.creditLotDao().insert(
            CreditLotEntity(
                id = "lot-row-1",
                lotId = "lot-test-1",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = laundryUuid,
                grantedQuantity = 100,
                receivedAt = 1_000L,
                expiresAt = 31_536_001_000L,
                sourcePaymentIdRef = null,
                status = CreditLotStatus.ACTIVE,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )
        val countsAfterLot = requireSuccess("counts after credit lot", tenantRepo.getRelatedCounts(laundryUuid))
        assertEquals(1, countsAfterLot.creditLotsCount)
        assertTrue(countsAfterLot.hasLifecycleHistory)

        val blockedModelChange = changeModel(
            centralBusinessId = laundryTenant.centralBusinessId,
            newCustomerModel = CustomerModel.STANDARD_SUBSCRIPTION,
            reason = "Harus ditolak karena sudah ada credit lot",
        )
        assertFailureCode("blockedModelChange after credit lot", blockedModelChange, DomainErrorCode.CONFLICT)
        assertEquals(
            CustomerModel.PERFUME_PARTNER_CREDIT,
            requireSuccess("reload laundry tenant", tenantRepo.getById(laundryTenant.centralBusinessId))?.customerModel,
        )
        assertEquals(
            TenantAuditActions.TENANT_CUSTOMER_MODEL_CHANGE_BLOCKED,
            requireSuccess("latest blocked model audit", realAuditRepo.getLatestEvent())?.action,
        )

        // Rollback transaksi SQLite ketika audit gagal saat create tenant baru.
        val rollbackUuid = "40000000-0000-4000-8000-000000000004"
        controllableAuditRepo.failNextAppend = true
        val failedCreate = createOrResolve(
            CreateOrResolveTenantFromProductRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = rollbackUuid,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Should Rollback",
                validatedRequestId = "req-rb-sqlite",
            ),
        )
        assertFailureCode("failedCreate rollback", failedCreate, DomainErrorCode.STORAGE_FAILURE)
        assertNull(requireSuccess("verify rollback tenant absent", tenantRepo.getByTenantId(rollbackUuid)))
        assertNotNull(database.tenantDao().getByProductAndTenantId(PlatformProductIds.LAUNDRY_MANAGEMENT, laundryUuid))
    }

    private fun <T> requireSuccess(label: String, result: DomainResult<T>): T {
        when (result) {
            is DomainResult.Success -> return result.value
            is DomainResult.Failure -> throw AssertionError(
                "$label expected DomainResult.Success, got Failure(code=${result.error.code}, field=${result.error.field}, message=${result.error.message})",
            )
        }
    }

    private fun assertFailureCode(label: String, result: DomainResult<*>, expectedCode: DomainErrorCode) {
        assertTrue(
            "$label expected DomainResult.Failure($expectedCode), got $result",
            result is DomainResult.Failure,
        )
        val actual = (result as DomainResult.Failure).error
        assertEquals(
            "$label unexpected error code (field=${actual.field}, message=${actual.message})",
            expectedCode,
            actual.code,
        )
    }

    private class ControllableAuditRepository(
        private val delegate: AuditRepository,
    ) : AuditRepository {
        var failNextAppend = false

        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            if (failNextAppend) {
                failNextAppend = false
                return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated audit failure"))
            }
            return delegate.append(event)
        }

        override suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?> =
            delegate.getByEventId(eventId)

        override suspend fun getLatestEvent(): DomainResult<AuditEvent?> =
            delegate.getLatestEvent()

        override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> =
            delegate.query(filter)

        override fun observeAll(): Flow<List<AuditEvent>> = delegate.observeAll()
        override suspend fun count(): DomainResult<Int> = delegate.count()
    }
}
