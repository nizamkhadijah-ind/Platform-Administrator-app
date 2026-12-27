package com.sumberbarokah.adminapp

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.ProductRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.product.CreateProductRequest
import com.sumberbarokah.adminapp.domain.usecase.product.CreateProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.DeleteProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.GetProductDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ProductAuditActions
import com.sumberbarokah.adminapp.domain.usecase.product.SetProductStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.UpdateProductRequest
import com.sumberbarokah.adminapp.domain.usecase.product.UpdateProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ValidateProductForQrUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProductRegistryTransactionTest {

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
    fun roomProductRegistry_seedImmutabilityHistoryPreservationAndAuditRollback() = runTest {
        val productRepo = ProductRepositoryImpl(database.productDao())
        val realAuditRepo = AuditRepositoryImpl(database.auditEventDao())
        val controllableAuditRepo = ControllableAuditRepository(realAuditRepo)
        val txRunner = RoomTransactionRunner(database)
        val auditService = DefaultAuditService(controllableAuditRepo, txRunner)
        val validateForQr = ValidateProductForQrUseCase()

        val createProduct = CreateProductUseCase(productRepo, auditService)
        val updateProduct = UpdateProductUseCase(productRepo, auditService)
        val setStatus = SetProductStatusUseCase(productRepo, auditService)
        val deleteProduct = DeleteProductUseCase(productRepo, auditService)
        val getDetail = GetProductDetailUseCase(productRepo, validateForQr)

        // Trigger Room onCreate callback via first read.
        assertEquals(2, productRepo.count().getOrNull())
        val laundry = productRepo.getByProductId(PlatformProductIds.LAUNDRY_MANAGEMENT).getOrNull()!!
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, laundry.integrationStatus)
        assertTrue(validateForQr(laundry) is DomainResult.Failure)

        // Create produk baru + cek duplicate ditolak.
        val created = createProduct(
            CreateProductRequest(
                productId = "CUSTOM_POS",
                name = "Custom POS",
                applicationId = "com.sumberbarokah.custompos",
                androidNamespace = "com.sumberbarokah.custompos",
                currentContractVersion = "v0",
                adapterKey = "custom_pos",
            ),
        ).getOrNull()!!

        val duplicate = createProduct(
            CreateProductRequest(
                productId = "CUSTOM_POS",
                name = "Duplicate",
                currentContractVersion = "v0",
                adapterKey = "custom_pos_dup",
            ),
        )
        assertTrue(duplicate is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, duplicate.errorOrNull()?.code)

        // Tambah tenant terkait untuk membentuk histori relasional nyata di SQLite.
        database.tenantDao().insert(
            TenantEntity(
                id = "11111111-1111-4111-8111-111111111111",
                tenantId = "22222222-2222-4222-8222-222222222222",
                productId = created.productId,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Tenant Uji",
                ownerName = null,
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )

        val detail = getDetail(created.productId).getOrNull()!!
        assertEquals(1, detail.relatedCounts.tenantsCount)
        assertTrue(!detail.canEditProductId)
        assertTrue(!detail.canDeleteProduct)

        // Ganti product_id setelah ada tenant wajib ditolak.
        val renameBlocked = updateProduct(
            UpdateProductRequest(
                internalId = created.id,
                productId = "CUSTOM_POS_NEW",
                name = created.name,
                applicationId = created.applicationId,
                androidNamespace = created.androidNamespace,
                currentContractVersion = created.currentContractVersion,
                adapterKey = created.adapterKey,
                integrationStatus = created.integrationStatus,
                metadataJson = created.metadataJson,
                reason = "Uji immutability di SQLite",
            ),
        )
        assertTrue(renameBlocked is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, renameBlocked.errorOrNull()?.code)

        // Delete setelah ada tenant wajib ditolak.
        val deleteBlocked = deleteProduct(created.productId, "Uji tolak delete")
        assertTrue(deleteBlocked is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, deleteBlocked.errorOrNull()?.code)

        // Nonaktifkan produk mempertahankan tenant & tidak mengubah integration_status.
        val deactivated = setStatus(created.productId, ProductStatus.INACTIVE, "Uji nonaktif").getOrNull()!!
        assertEquals(ProductStatus.INACTIVE, deactivated.status)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, deactivated.integrationStatus)
        assertNotNull(database.tenantDao().getByTenantId("22222222-2222-4222-8222-222222222222"))
        assertEquals(ProductAuditActions.PRODUCT_DEACTIVATED, realAuditRepo.getLatestEvent().getOrNull()?.action)

        // Rollback transaksi SQLite ketika audit gagal.
        controllableAuditRepo.failNextAppend = true
        val failedCreate = createProduct(
            CreateProductRequest(
                productId = "ROLLED_BACK_DB",
                name = "Should Rollback",
                currentContractVersion = "v0",
                adapterKey = "rolled_back_db",
            ),
        )
        assertTrue(failedCreate is DomainResult.Failure)
        assertNull(productRepo.getByProductId("ROLLED_BACK_DB").getOrNull())
    }

    private class ControllableAuditRepository(
        private val delegate: AuditRepository,
    ) : AuditRepository {
        var failNextAppend = false

        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            if (failNextAppend) {
                failNextAppend = false
                return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Audit failure"))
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
