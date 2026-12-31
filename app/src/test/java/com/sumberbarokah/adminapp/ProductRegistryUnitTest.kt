package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.product.CreateProductRequest
import com.sumberbarokah.adminapp.domain.usecase.product.CreateProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.DeleteProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.GetProductDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.PosActivationPrerequisiteEvaluator
import com.sumberbarokah.adminapp.domain.usecase.product.PosActivationPrerequisites
import com.sumberbarokah.adminapp.domain.usecase.product.PosReleaseContractStatus
import com.sumberbarokah.adminapp.domain.usecase.product.PosReleaseContractVerifier
import com.sumberbarokah.adminapp.domain.usecase.product.ProductAuditActions
import com.sumberbarokah.adminapp.domain.usecase.product.SetProductStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.UnverifiedPosReleaseContractVerifier
import com.sumberbarokah.adminapp.domain.usecase.product.UpdateProductRequest
import com.sumberbarokah.adminapp.domain.usecase.product.UpdateProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ValidateProductForQrUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductRegistryUnitTest {

    @Test
    fun seededProducts_arePresent_andLaundryRemainsDisabledPendingContractForQr() = runBlocking {
        val env = TestProductEnv()
        val products = env.observeProducts().first()
        assertEquals(2, products.size)

        val pos = products.first { it.productId == PlatformProductIds.POS_PARFUM }
        val laundry = products.first { it.productId == PlatformProductIds.LAUNDRY_MANAGEMENT }
        assertEquals(ProductStatus.ACTIVE, pos.status)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, pos.integrationStatus)
        assertEquals(ProductStatus.ACTIVE, laundry.status)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, laundry.integrationStatus)

        // Keduanya tidak boleh menerbitkan QR / signing produksi pada T05.
        val laundryQr = env.validateForQr(laundry)
        assertTrue(laundryQr is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, laundryQr.errorOrNull()?.code)

        val posQr = env.validateForQr(pos)
        assertTrue(posQr is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, posQr.errorOrNull()?.code)
    }

    @Test
    fun createListDetailUpdate_succeedAndRejectDuplicateOrInvalidInput() = runBlocking {
        val env = TestProductEnv()

        // Create valid custom product.
        val createdRes = env.createProduct(
            CreateProductRequest(
                productId = "inventory_pro",
                name = "Inventory Pro",
                applicationId = "com.sumberbarokah.inventory",
                androidNamespace = "com.sumberbarokah.inventory",
                currentContractVersion = "v0-draft",
                adapterKey = "inventory_pro",
                integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
                metadataJson = "{\"tier\":\"pilot\"}",
            ),
        )
        assertTrue(createdRes is DomainResult.Success)
        val created = createdRes.getOrNull()!!
        assertEquals("INVENTORY_PRO", created.productId)
        assertEquals(ProductAuditActions.PRODUCT_CREATED, env.auditRepo.events.last().action)

        // Duplicate product_id ditolak.
        val duplicate = env.createProduct(
            CreateProductRequest(
                productId = "INVENTORY_PRO",
                name = "Duplicate",
                currentContractVersion = "v1",
                adapterKey = "inventory_dup",
            ),
        )
        assertTrue(duplicate is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, duplicate.errorOrNull()?.code)

        // Secret di metadata_json ditolak.
        val secretMeta = env.createProduct(
            CreateProductRequest(
                productId = "SECRET_TEST",
                name = "Secret Test",
                currentContractVersion = "v1",
                adapterKey = "secret_test",
                metadataJson = "{\"apiSecret\":\"should-be-blocked\"}",
            ),
        )
        assertTrue(secretMeta is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, secretMeta.errorOrNull()?.code)

        // Detail menampilkan jumlah relasi 0 & izin hapus/ubah ID untuk produk kustom baru.
        val detail = env.getDetail("INVENTORY_PRO").getOrNull()!!
        assertTrue(detail.canEditProductId)
        assertTrue(detail.canDeleteProduct)

        // Update metadata mencatat before/after aman di audit.
        val updated = env.updateProduct(
            UpdateProductRequest(
                internalId = created.id,
                productId = "INVENTORY_PRO",
                name = "Inventory Pro v2",
                applicationId = "com.sumberbarokah.inventory",
                androidNamespace = "com.sumberbarokah.inventory",
                currentContractVersion = "v1-draft",
                adapterKey = "inventory_pro",
                integrationStatus = IntegrationStatus.DISABLED,
                metadataJson = "{\"tier\":\"internal\"}",
                reason = "Pembaruan metadata versi draft",
            ),
        ).getOrNull()!!
        assertEquals("Inventory Pro v2", updated.name)
        assertEquals(IntegrationStatus.DISABLED, updated.integrationStatus)
        val updateAudit = env.auditRepo.events.last()
        assertEquals(ProductAuditActions.PRODUCT_UPDATED, updateAudit.action)
        assertTrue(updateAudit.metadataJson.contains("\"before\""))
        assertTrue(updateAudit.metadataJson.contains("\"after\""))
        assertTrue(updateAudit.metadataJson.contains("Inventory Pro v2"))
    }

    @Test
    fun productId_isImmutableAfterHistory_andCoreProductsCannotEnableAdapters() = runBlocking {
        val env = TestProductEnv()

        // Laundry tidak boleh diubah ke ENABLED maupun DISABLED.
        val laundry = env.productRepo.getByProductId(PlatformProductIds.LAUNDRY_MANAGEMENT).getOrNull()!!
        val enableLaundry = env.updateProduct(
            UpdateProductRequest(
                internalId = laundry.id,
                productId = laundry.productId,
                name = laundry.name,
                applicationId = laundry.applicationId,
                androidNamespace = laundry.androidNamespace,
                currentContractVersion = laundry.currentContractVersion,
                adapterKey = laundry.adapterKey,
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = "{}",
                reason = "Uji paksa aktifkan Laundry",
            ),
        )
        assertTrue(enableLaundry is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, enableLaundry.errorOrNull()?.code)

        val disableLaundryStatus = env.updateProduct(
            UpdateProductRequest(
                internalId = laundry.id,
                productId = laundry.productId,
                name = laundry.name,
                applicationId = laundry.applicationId,
                androidNamespace = laundry.androidNamespace,
                currentContractVersion = laundry.currentContractVersion,
                adapterKey = laundry.adapterKey,
                integrationStatus = IntegrationStatus.DISABLED,
                metadataJson = "{}",
                reason = "Uji ubah status integrasi Laundry",
            ),
        )
        assertTrue(disableLaundryStatus is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, disableLaundryStatus.errorOrNull()?.code)

        // POS_PARFUM juga tidak boleh ENABLED di T05 sebelum kontrak & kriptografi diverifikasi.
        val pos = env.productRepo.getByProductId(PlatformProductIds.POS_PARFUM).getOrNull()!!
        val enablePos = env.updateProduct(
            UpdateProductRequest(
                internalId = pos.id,
                productId = pos.productId,
                name = pos.name,
                applicationId = pos.applicationId,
                androidNamespace = pos.androidNamespace,
                currentContractVersion = "v1",
                adapterKey = pos.adapterKey,
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = "{}",
                reason = "Uji paksa aktifkan POS sebelum verifikasi",
            ),
        )
        assertTrue(enablePos is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, enablePos.errorOrNull()?.code)

        // Custom product dengan histori tidak boleh diubah product_id maupun dihapus.
        val custom = env.createProduct(
            CreateProductRequest(
                productId = "CUSTOM_APP",
                name = "Custom App",
                currentContractVersion = "v0",
                adapterKey = "custom_app",
            ),
        ).getOrNull()!!
        env.productRepo.counts["CUSTOM_APP"] = ProductRelatedCounts(tenantsCount = 2, plansCount = 1)

        val renameBlocked = env.updateProduct(
            UpdateProductRequest(
                internalId = custom.id,
                productId = "CUSTOM_APP_RENAMED",
                name = custom.name,
                currentContractVersion = custom.currentContractVersion,
                adapterKey = custom.adapterKey,
                integrationStatus = custom.integrationStatus,
                metadataJson = "{}",
                reason = "Uji ganti ID setelah histori",
            ),
        )
        assertTrue(renameBlocked is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, renameBlocked.errorOrNull()?.code)

        val deleteBlocked = env.deleteProduct("CUSTOM_APP", "Uji hapus produk berhistori")
        assertTrue(deleteBlocked is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, deleteBlocked.errorOrNull()?.code)
    }

    @Test
    fun deactivateAndActivate_keepStatusSeparateFromIntegration_andPreserveHistory() = runBlocking {
        val env = TestProductEnv()
        env.productRepo.counts[PlatformProductIds.LAUNDRY_MANAGEMENT] = ProductRelatedCounts(tenantsCount = 3)

        val deactivated = env.setStatus(
            PlatformProductIds.LAUNDRY_MANAGEMENT,
            ProductStatus.INACTIVE,
            "Menangguhkan sementara pendaftaran Laundry",
        ).getOrNull()!!
        assertEquals(ProductStatus.INACTIVE, deactivated.status)
        // integration_status tetap terpisah dan terkunci DISABLED_PENDING_CONTRACT.
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, deactivated.integrationStatus)
        // Histori tenant tetap ada.
        assertEquals(3, env.productRepo.counts[PlatformProductIds.LAUNDRY_MANAGEMENT]?.tenantsCount)
        assertEquals(ProductAuditActions.PRODUCT_DEACTIVATED, env.auditRepo.events.last().action)

        val reactivated = env.setStatus(
            PlatformProductIds.LAUNDRY_MANAGEMENT,
            ProductStatus.ACTIVE,
            "Mengaktifkan kembali katalog Laundry",
        ).getOrNull()!!
        assertEquals(ProductStatus.ACTIVE, reactivated.status)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, reactivated.integrationStatus)
        assertEquals(ProductAuditActions.PRODUCT_ACTIVATED, env.auditRepo.events.last().action)
    }

    @Test
    fun auditFailure_rollsBackCreateUpdateAndStatusChanges_andPropagatesCancellation() = runBlocking {
        val env = TestProductEnv()
        val initialEventCount = env.auditRepo.events.size

        // Audit failure saat create -> produk tidak tersimpan.
        env.auditRepo.failNextAppend = true
        val createFail = env.createProduct(
            CreateProductRequest(
                productId = "ROLLBACK_APP",
                name = "Rollback App",
                currentContractVersion = "v0",
                adapterKey = "rollback_app",
            ),
        )
        assertTrue(createFail is DomainResult.Failure)
        assertNull(env.productRepo.getByProductId("ROLLBACK_APP").getOrNull())
        assertEquals(initialEventCount, env.auditRepo.events.size)

        // Audit failure saat status change -> status tidak berubah.
        val posBefore = env.productRepo.getByProductId(PlatformProductIds.POS_PARFUM).getOrNull()!!
        env.auditRepo.failNextAppend = true
        val statusFail = env.setStatus(
            PlatformProductIds.POS_PARFUM,
            ProductStatus.INACTIVE,
            "Uji rollback audit",
        )
        assertTrue(statusFail is DomainResult.Failure)
        assertEquals(posBefore.status, env.productRepo.getByProductId(PlatformProductIds.POS_PARFUM).getOrNull()?.status)

        // CancellationException tidak ditelan.
        env.productRepo.throwCancellationOnCreate = true
        var cancelled = false
        try {
            env.createProduct(
                CreateProductRequest(
                    productId = "CANCEL_APP",
                    name = "Cancel App",
                    currentContractVersion = "v0",
                    adapterKey = "cancel_app",
                ),
            )
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertNull(env.productRepo.getByProductId("CANCEL_APP").getOrNull())

        // Delete core seeded product wajib ditolak.
        val deleteCore = env.deleteProduct(PlatformProductIds.POS_PARFUM, "Tidak boleh")
        assertTrue(deleteCore is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, deleteCore.errorOrNull()?.code)
        assertNotNull(env.productRepo.getByProductId(PlatformProductIds.POS_PARFUM).getOrNull())

        // Delete unused custom product berhasil dan tercatat audit.
        env.createProduct(
            CreateProductRequest(
                productId = "TEMP_UNUSED",
                name = "Temp Unused",
                currentContractVersion = "v0",
                adapterKey = "temp_unused",
            ),
        )
        val deleteUnused = env.deleteProduct("TEMP_UNUSED", "Dihapus karena salah input")
        assertTrue(deleteUnused is DomainResult.Success)
        assertFalse(env.productRepo.products.containsKey("TEMP_UNUSED"))
        assertEquals(ProductAuditActions.PRODUCT_DELETED, env.auditRepo.events.last().action)
    }

    @Test
    fun legacyDisabledPendingContractPos_transitionsToEnabledOnlyWhenContractAndAllPrerequisitesPass_andKeepsLaundryLocked() = runBlocking {
        // 1. Default UnverifiedPosReleaseContractVerifier menahan POS_PARFUM tetap fail-closed.
        val unverifiedVerifier: PosReleaseContractVerifier = UnverifiedPosReleaseContractVerifier()
        val unverifiedEnv = TestProductEnv()
        val unverifiedUpdate = UpdateProductUseCase(
            productRepository = unverifiedEnv.productRepo,
            auditService = unverifiedEnv.auditService,
            clockEpochMs = { unverifiedEnv.nowMs },
            posPrerequisiteEvaluator = PosActivationPrerequisiteEvaluator { product ->
                val status = unverifiedVerifier.verify(product)
                PosActivationPrerequisites(
                    contractVerified = status.verified,
                    adapterRegisteredAndEnabled = true,
                    activeSigningKeyAvailable = true,
                    trustedKeyVerifiedForPos = true,
                    blockerDetail = status.blockerReason,
                )
            },
        )
        val posLegacy = unverifiedEnv.productRepo.getByProductId(PlatformProductIds.POS_PARFUM).getOrNull()!!
        unverifiedEnv.productRepo.counts[PlatformProductIds.POS_PARFUM] = ProductRelatedCounts(tenantsCount = 2, devicesCount = 3)
        val blockedPos = unverifiedUpdate(
            UpdateProductRequest(
                internalId = posLegacy.id,
                productId = posLegacy.productId,
                name = posLegacy.name,
                applicationId = posLegacy.applicationId,
                androidNamespace = posLegacy.androidNamespace,
                currentContractVersion = "POSQR-V2",
                adapterKey = posLegacy.adapterKey,
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = posLegacy.metadataJson,
                reason = "Percobaan aktivasi tanpa verifikasi kontrak RELEASE",
            ),
        )
        assertTrue(blockedPos is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, blockedPos.errorOrNull()?.code)
        assertTrue(blockedPos.errorOrNull()!!.message.contains("Pos-parfum-refil"))
        assertEquals(
            IntegrationStatus.DISABLED_PENDING_CONTRACT,
            unverifiedEnv.productRepo.getByProductId(PlatformProductIds.POS_PARFUM).getOrNull()!!.integrationStatus,
        )

        // 2. Jika seluruh prasyarat lulus, row lama DISABLED_PENDING_CONTRACT dapat dinaikkan
        //    secara resmi lewat UpdateProductUseCase tanpa menghapus histori & dengan catatan audit.
        val verifiedVerifier = PosReleaseContractVerifier {
            PosReleaseContractStatus(verified = true, contractVersion = "POSQR-V2")
        }
        val verifiedUpdate = UpdateProductUseCase(
            productRepository = unverifiedEnv.productRepo,
            auditService = unverifiedEnv.auditService,
            clockEpochMs = { unverifiedEnv.nowMs + 1000L },
            posPrerequisiteEvaluator = PosActivationPrerequisiteEvaluator { product ->
                val status = verifiedVerifier.verify(product)
                PosActivationPrerequisites(
                    contractVerified = status.verified,
                    adapterRegisteredAndEnabled = true,
                    activeSigningKeyAvailable = true,
                    trustedKeyVerifiedForPos = true,
                    blockerDetail = status.blockerReason,
                )
            },
        )
        val activatedPos = verifiedUpdate(
            UpdateProductRequest(
                internalId = posLegacy.id,
                productId = posLegacy.productId,
                name = posLegacy.name,
                applicationId = posLegacy.applicationId,
                androidNamespace = posLegacy.androidNamespace,
                currentContractVersion = "POSQR-V2",
                adapterKey = posLegacy.adapterKey,
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = posLegacy.metadataJson,
                reason = "Aktivasi resmi setelah kontrak dan seluruh prasyarat lulus",
            ),
        )
        assertTrue(activatedPos is DomainResult.Success)
        val storedPos = unverifiedEnv.productRepo.getByProductId(PlatformProductIds.POS_PARFUM).getOrNull()!!
        assertEquals(IntegrationStatus.ENABLED, storedPos.integrationStatus)
        assertEquals("POSQR-V2", storedPos.currentContractVersion)
        assertEquals(ProductAuditActions.PRODUCT_UPDATED, unverifiedEnv.auditRepo.events.last().action)
        assertEquals(2, unverifiedEnv.productRepo.counts[PlatformProductIds.POS_PARFUM]?.tenantsCount)
        assertEquals(3, unverifiedEnv.productRepo.counts[PlatformProductIds.POS_PARFUM]?.devicesCount)

        // 3. LAUNDRY_MANAGEMENT tetap terkunci DISABLED_PENDING_CONTRACT walau evaluator mengembalikan true.
        val laundry = unverifiedEnv.productRepo.getByProductId(PlatformProductIds.LAUNDRY_MANAGEMENT).getOrNull()!!
        val blockedLaundry = verifiedUpdate(
            UpdateProductRequest(
                internalId = laundry.id,
                productId = laundry.productId,
                name = laundry.name,
                applicationId = laundry.applicationId,
                androidNamespace = laundry.androidNamespace,
                currentContractVersion = "v1",
                adapterKey = laundry.adapterKey,
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = laundry.metadataJson,
                reason = "Uji paksa aktifkan Laundry",
            ),
        )
        assertTrue(blockedLaundry is DomainResult.Failure)
        assertEquals(DomainErrorCode.ADAPTER_UNAVAILABLE, blockedLaundry.errorOrNull()?.code)
    }

    @Test
    fun getProductDetail_exposesPosPrerequisitesOnlyForPosParfum_andReportsMultipleBlockers() = runBlocking {
        val env = TestProductEnv()
        val combinedBlocker = "• Public key Admin belum diverifikasi.\n• Versi kontrak masih PENDING_VERIFICATION."
        val getDetailWithPrereq = GetProductDetailUseCase(
            productRepository = env.productRepo,
            validateProductForQrUseCase = env.validateForQr,
            posPrerequisiteEvaluator = PosActivationPrerequisiteEvaluator {
                PosActivationPrerequisites(
                    contractVerified = false,
                    adapterRegisteredAndEnabled = true,
                    activeSigningKeyAvailable = true,
                    trustedKeyVerifiedForPos = false,
                    blockerDetail = combinedBlocker,
                )
            },
        )

        val posDetail = getDetailWithPrereq(PlatformProductIds.POS_PARFUM).getOrNull()!!
        assertNotNull(posDetail.posPrerequisites)
        assertFalse(posDetail.posPrerequisites!!.allSatisfied)
        assertEquals(combinedBlocker, posDetail.posPrerequisites!!.blockerDetail)
        assertEquals(ProductStatus.ACTIVE, posDetail.product.status)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, posDetail.product.integrationStatus)

        val laundryDetail = getDetailWithPrereq(PlatformProductIds.LAUNDRY_MANAGEMENT).getOrNull()!!
        assertNull(laundryDetail.posPrerequisites)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, laundryDetail.product.integrationStatus)
    }

    private class TestProductEnv {
        var nowMs: Long = 1_700_000_000_000L
        private var idSeq = 0
        private fun nextId(): String = "uuid-${++idSeq}"

        val productRepo = InMemoryProductRepository()
        val auditRepo = InMemoryAuditRepository()
        val txRunner = RollbackTxRunner(productRepo, auditRepo)
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs }, idGenerator = ::nextId)

        val observeProducts = ObserveProductsUseCase(productRepo)
        val validateForQr = ValidateProductForQrUseCase()
        val getDetail = GetProductDetailUseCase(productRepo, validateForQr)
        val createProduct = CreateProductUseCase(productRepo, auditService, { nowMs }, ::nextId)
        val updateProduct = UpdateProductUseCase(productRepo, auditService, { nowMs })
        val setStatus = SetProductStatusUseCase(productRepo, auditService, { nowMs })
        val deleteProduct = DeleteProductUseCase(productRepo, auditService)
    }

    private class RollbackTxRunner(
        private val productRepo: InMemoryProductRepository,
        private val auditRepo: InMemoryAuditRepository,
    ) : TransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            val productSnap = productRepo.products.toMap()
            val auditSnap = auditRepo.events.toList()
            return try {
                val res = block()
                if (res is DomainResult.Failure) {
                    productRepo.restore(productSnap)
                    auditRepo.restore(auditSnap)
                }
                res
            } catch (t: Throwable) {
                productRepo.restore(productSnap)
                auditRepo.restore(auditSnap)
                throw t
            }
        }
    }

    private class InMemoryProductRepository : ProductRepository {
        val products = linkedMapOf<String, Product>()
        val counts = mutableMapOf<String, ProductRelatedCounts>()
        var throwCancellationOnCreate = false
        private val flow = MutableStateFlow<List<Product>>(emptyList())

        init {
            seed(
                Product(
                    id = "00000000-0000-4000-8000-000000000001",
                    productId = PlatformProductIds.POS_PARFUM,
                    name = "POS Parfum Refill",
                    applicationId = "com.sumberbarokah.parfummatrix",
                    androidNamespace = "com.sumberbarokah.posparfumrefill",
                    currentContractVersion = "PENDING_VERIFICATION",
                    adapterKey = "pos_parfum",
                    integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
                    status = ProductStatus.ACTIVE,
                    metadataJson = "{}",
                    createdAt = 0L,
                    updatedAt = 0L,
                ),
            )
            seed(
                Product(
                    id = "00000000-0000-4000-8000-000000000002",
                    productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                    name = "Laundry Management / Zamira Wash",
                    applicationId = "com.sumberbarokah.zamira",
                    androidNamespace = "com.nizamkhadijah.laundrymanagement",
                    currentContractVersion = "PENDING_CONTRACT",
                    adapterKey = "laundry_management",
                    integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
                    status = ProductStatus.ACTIVE,
                    metadataJson = "{}",
                    createdAt = 0L,
                    updatedAt = 0L,
                ),
            )
        }

        private fun seed(product: Product) {
            products[product.productId] = product
            flow.value = products.values.sortedBy { it.productId }
        }

        fun restore(snapshot: Map<String, Product>) {
            products.clear()
            products.putAll(snapshot)
            flow.value = products.values.sortedBy { it.productId }
        }

        override suspend fun create(product: Product): DomainResult<Unit> {
            if (throwCancellationOnCreate) {
                throwCancellationOnCreate = false
                throw CancellationException("cancelled")
            }
            if (products.containsKey(product.productId)) {
                return DomainResult.Failure(DomainError(DomainErrorCode.CONFLICT, "Duplicate"))
            }
            products[product.productId] = product
            flow.value = products.values.sortedBy { it.productId }
            return DomainResult.Success(Unit)
        }

        override suspend fun insertIgnore(product: Product): DomainResult<Boolean> {
            if (products.containsKey(product.productId)) return DomainResult.Success(false)
            products[product.productId] = product
            flow.value = products.values.sortedBy { it.productId }
            return DomainResult.Success(true)
        }

        override suspend fun update(product: Product): DomainResult<Unit> {
            val oldKey = products.entries.firstOrNull { it.value.id == product.id }?.key
                ?: return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "Not found"))
            if (oldKey != product.productId && products.containsKey(product.productId)) {
                return DomainResult.Failure(DomainError(DomainErrorCode.CONFLICT, "Duplicate"))
            }
            products.remove(oldKey)
            products[product.productId] = product
            flow.value = products.values.sortedBy { it.productId }
            return DomainResult.Success(Unit)
        }

        override suspend fun deleteById(id: String): DomainResult<Boolean> {
            val key = products.entries.firstOrNull { it.value.id == id }?.key ?: return DomainResult.Success(false)
            products.remove(key)
            flow.value = products.values.sortedBy { it.productId }
            return DomainResult.Success(true)
        }

        override suspend fun getById(id: String): DomainResult<Product?> =
            DomainResult.Success(products.values.firstOrNull { it.id == id })

        override suspend fun getByProductId(productId: String): DomainResult<Product?> =
            DomainResult.Success(products[productId])

        override fun observeByProductId(productId: String): Flow<Product?> =
            MutableStateFlow(products[productId])

        override fun observeAll(): Flow<List<Product>> = flow

        override suspend fun count(): DomainResult<Int> = DomainResult.Success(products.size)

        override suspend fun getRelatedCounts(productId: String): DomainResult<ProductRelatedCounts> =
            DomainResult.Success(counts[productId] ?: ProductRelatedCounts())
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
