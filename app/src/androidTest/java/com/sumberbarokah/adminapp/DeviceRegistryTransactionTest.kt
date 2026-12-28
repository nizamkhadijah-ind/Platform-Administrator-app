package com.sumberbarokah.adminapp

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel as DbCustomerModel
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanType
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionSource
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.DeviceRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.PlanRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.ProductRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.data.repository.SubscriptionRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.TenantRepositoryImpl
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingAction
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceAuditActions
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RevokeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.SuspendDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceRegistryTransactionTest {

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
    fun roomDeviceRegistry_idempotencyReauthHistoryAtomicTransferAndFullRollback() = runTest {
        val now = 1_750_000_000_000L
        val productRepo = ProductRepositoryImpl(database.productDao())
        val tenantRepo = TenantRepositoryImpl(database.productDao(), database.tenantDao())
        val realDeviceRepo = DeviceRepositoryImpl(
            productDao = database.productDao(),
            tenantDao = database.tenantDao(),
            deviceDao = database.deviceDao(),
            deviceBindingHistoryDao = database.deviceBindingHistoryDao(),
        )
        val controllableDeviceRepo = ControllableDeviceRepository(realDeviceRepo)
        val planRepo = PlanRepositoryImpl(database.productDao(), database.planDao(), database.planEntitlementDao())
        val subRepo = SubscriptionRepositoryImpl(
            productDao = database.productDao(),
            tenantDao = database.tenantDao(),
            planDao = database.planDao(),
            subscriptionDao = database.subscriptionDao(),
        )
        val realAuditRepo = AuditRepositoryImpl(database.auditEventDao())
        val controllableAuditRepo = ControllableAuditRepository(realAuditRepo)
        val txRunner = RoomTransactionRunner(database)
        val auditService = DefaultAuditService(controllableAuditRepo, txRunner, clockEpochMs = { now })

        // Pastikan DatabaseSeeder resmi tetap DISABLED_PENDING_CONTRACT.
        val seededPos = requireNotNull(requireSuccess("get POS_PARFUM", productRepo.getByProductId(PlatformProductIds.POS_PARFUM)))
        val seededLaundry = requireNotNull(requireSuccess("get LAUNDRY_MANAGEMENT", productRepo.getByProductId(PlatformProductIds.LAUNDRY_MANAGEMENT)))
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, seededPos.integrationStatus)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, seededLaundry.integrationStatus)

        // Fixture tenant, plan (max_devices = 1), dan subscription aktif pada SQLite nyata.
        val tenant1Id = "10000000-0000-4000-8000-000000000011"
        val tenant2Id = "10000000-0000-4000-8000-000000000022"
        database.tenantDao().insert(
            TenantEntity(
                id = "tenant-db-1",
                tenantId = tenant1Id,
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = DbCustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Parfum Barokah 1",
                ownerName = "Pemilik 1",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
        database.tenantDao().insert(
            TenantEntity(
                id = "tenant-db-2",
                tenantId = tenant2Id,
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = DbCustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Parfum Barokah 2",
                ownerName = "Pemilik 2",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
        database.planDao().insert(
            PlanEntity(
                id = "plan-db-1",
                planId = "POS_SINGLE_DB",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Single Device",
                priceAmount = 150_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 5,
                maxDevices = 1,
                createdAt = now,
                updatedAt = now,
            ),
        )
        database.subscriptionDao().insert(
            SubscriptionEntity(
                id = "sub-db-1",
                subscriptionId = "SUB-DB-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenant1Id,
                planIdRef = "plan-db-1",
                status = SubscriptionStatus.ACTIVE,
                startedAt = now - 1_000L,
                validUntil = now + 86_400_000L,
                graceUntil = null,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = now,
                updatedAt = now,
            ),
        )

        val registerOrResolve = RegisterOrResolveDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = controllableDeviceRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { now },
        )
        val authorize = AuthorizeDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = controllableDeviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { now },
        )
        val suspend = SuspendDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = controllableDeviceRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { now },
        )
        val revoke = RevokeDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = controllableDeviceRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { now },
        )
        val transfer = TransferDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = controllableDeviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { now },
        )
        val proof = ReauthenticationProof(verifiedAtEpochMs = now - 100L, expiresAtEpochMs = now + 60_000L)

        // 1. Register + idempotent retry pada SQLite nyata
        val regA = requireSuccess(
            "register dev A",
            registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenant1Id,
                    deviceId = "android-inst-a",
                    deviceLabel = "Kasir A",
                    validatedRequestId = "qr-inst-1",
                ),
            ),
        )
        assertFalse(regA.resolvedExisting)
        assertEquals(DeviceStatus.PENDING, regA.device.status)

        val retryA = requireSuccess(
            "retry dev A",
            registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenant1Id,
                    deviceId = "android-inst-a",
                    validatedRequestId = "qr-inst-2",
                ),
            ),
        )
        assertTrue(retryA.resolvedExisting)
        assertEquals(regA.device.id, retryA.device.id)
        assertEquals(1, requireSuccess("device count", realDeviceRepo.count()))

        // 2. Konflik tenant mismatch dicatat audit FAILURE & ditolak
        val conflict = registerOrResolve(
            RegisterOrResolveDeviceRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenant2Id,
                deviceId = "android-inst-a",
                validatedRequestId = "qr-inst-conflict",
            ),
        )
        assertFailureCode("tenant conflict", conflict, DomainErrorCode.BINDING_MISMATCH)
        val conflictAudit = requireNotNull(requireSuccess("latest audit", realAuditRepo.getLatestEvent()))
        assertEquals(DeviceAuditActions.DEVICE_BINDING_CONFLICT, conflictAudit.action)
        assertEquals(AuditOutcome.FAILURE, conflictAudit.outcome)

        // 3. Authorize A membutuhkan reauth + reason -> ACTIVE & histori FK audit_id terhubung
        assertFailureCode("auth without proof", authorize(regA.device.id, "Aktivasi", null), DomainErrorCode.VALIDATION_ERROR)
        assertFailureCode("auth blank reason", authorize(regA.device.id, " ", proof), DomainErrorCode.VALIDATION_ERROR)
        val activeA = requireSuccess("auth A", authorize(regA.device.id, "Aktivasi kasir SQLite", proof))
        assertEquals(DeviceStatus.ACTIVE, activeA.status)

        // 4. Register B (PENDING) -> Authorize B ditolak karena melebihi max_devices = 1
        val devB = requireSuccess(
            "register B",
            registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenant1Id,
                    deviceId = "android-inst-b",
                    deviceLabel = "Kasir B",
                    validatedRequestId = "qr-inst-3",
                ),
            ),
        ).device
        assertFailureCode("over max_devices", authorize(devB.id, "Melebihi kuota", proof), DomainErrorCode.CONFLICT)

        // 5. Suspend & Revoke B -> histori lama tetap utuh & tidak auto-reaktif
        val suspendedB = requireSuccess("suspend B", suspend(devB.id, "Tunda unit cadangan", proof))
        assertEquals(DeviceStatus.SUSPENDED, suspendedB.status)
        val revokedB = requireSuccess("revoke B", revoke(devB.id, "Unit cadangan dibatalkan", proof))
        assertEquals(DeviceStatus.REVOKED, revokedB.status)
        val historiesB = requireSuccess("history B", realDeviceRepo.getBindingHistoryForDevice(devB.id))
        assertEquals(3, historiesB.size)
        val resolveRevokedB = requireSuccess(
            "resolve revoked B",
            registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenant1Id,
                    deviceId = "android-inst-b",
                    validatedRequestId = "qr-inst-revoked",
                ),
            ),
        )
        assertEquals(DeviceStatus.REVOKED, resolveRevokedB.device.status)
        assertFailureCode("auth revoked B", authorize(devB.id, "Reactivate", proof), DomainErrorCode.DEVICE_NOT_AUTHORIZED)

        // 6. Register target C (PENDING) pada tenant 1 & foreign F pada tenant 2
        val targetC = requireSuccess(
            "register C",
            registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenant1Id,
                    deviceId = "android-inst-c",
                    deviceLabel = "Kasir Baru C",
                    validatedRequestId = "qr-inst-4",
                ),
            ),
        ).device
        val foreignF = requireSuccess(
            "register F",
            registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenant2Id,
                    deviceId = "android-inst-foreign",
                    validatedRequestId = "qr-inst-5",
                ),
            ),
        ).device

        // Transfer lintas tenant ditolak
        assertFailureCode(
            "transfer cross-tenant",
            transfer(
                TransferDeviceRequest(
                    sourceDeviceInternalId = activeA.id,
                    targetDeviceId = foreignF.deviceId,
                    reason = "Pindah tenant",
                ),
                proof,
            ),
            DomainErrorCode.BINDING_MISMATCH,
        )

        // 7. Uji ROLLBACK penuh saat kegagalan di tengah transfer (langkah ke-9: history target gagal di SQLite)
        val auditBeforeFail = requireSuccess("audit before rollback", realAuditRepo.count())
        val histBeforeFail = requireSuccess("hist before rollback", realDeviceRepo.countBindingHistory())
        controllableDeviceRepo.failOnHistoryOrdinal = 2
        val rolledBack = transfer(
            TransferDeviceRequest(
                sourceDeviceInternalId = activeA.id,
                targetDeviceId = targetC.deviceId,
                reason = "Uji rollback atomik SQLite",
            ),
            proof,
        )
        assertFailureCode("mid-transfer SQLite rollback", rolledBack, DomainErrorCode.STORAGE_FAILURE)
        assertEquals(DeviceStatus.ACTIVE, requireSuccess("source still ACTIVE", realDeviceRepo.getById(activeA.id))?.status)
        assertEquals(DeviceStatus.PENDING, requireSuccess("target still PENDING", realDeviceRepo.getById(targetC.id))?.status)
        assertEquals(auditBeforeFail, requireSuccess("audit rolled back", realAuditRepo.count()))
        assertEquals(histBeforeFail, requireSuccess("history rolled back", realDeviceRepo.countBindingHistory()))

        // 8. Transfer atomik valid A (ACTIVE) -> C (PENDING) pada SQLite nyata
        val transferred = requireSuccess(
            "atomic transfer A -> C",
            transfer(
                TransferDeviceRequest(
                    sourceDeviceInternalId = activeA.id,
                    targetDeviceId = targetC.deviceId,
                    targetDeviceLabel = targetC.deviceLabel,
                    reason = "Penggantian perangkat resmi",
                ),
                proof,
            ),
        )
        assertEquals(DeviceStatus.REVOKED, transferred.sourceDevice.status)
        assertEquals(DeviceStatus.ACTIVE, transferred.targetDevice.status)
        assertEquals(transferred.targetDevice.id, transferred.sourceHistory.relatedDeviceIdRef)
        assertEquals(transferred.sourceDevice.id, transferred.targetHistory.relatedDeviceIdRef)
        assertEquals(DeviceBindingAction.TRANSFERRED, transferred.sourceHistory.action)
        assertEquals(DeviceBindingAction.TRANSFERRED, transferred.targetHistory.action)
        assertEquals(transferred.sourceHistory.auditId, transferred.targetHistory.auditId)

        // Source lama ditolak setelah transfer
        assertFailureCode(
            "old source rejected after transfer",
            authorize(transferred.sourceDevice.id, "Retry source", proof),
            DomainErrorCode.DEVICE_NOT_AUTHORIZED,
        )
    }

    private fun <T> requireSuccess(label: String, result: DomainResult<T>): T {
        return when (result) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> throw AssertionError(
                "$label expected Success, got Failure(code=${result.error.code}, field=${result.error.field}, message=${result.error.message})",
            )
        }
    }

    private fun assertFailureCode(label: String, result: DomainResult<*>, expectedCode: DomainErrorCode) {
        assertTrue("$label expected Failure($expectedCode), got $result", result is DomainResult.Failure)
        val err = (result as DomainResult.Failure).error
        assertEquals("$label unexpected code (${err.message})", expectedCode, err.code)
    }

    private class ControllableDeviceRepository(
        private val delegate: DeviceRepository,
    ) : DeviceRepository by delegate {
        var failOnHistoryOrdinal: Int? = null

        override suspend fun recordBindingHistory(history: DeviceBindingHistory): DomainResult<Unit> {
            val targetFail = failOnHistoryOrdinal
            if (targetFail != null) {
                if (targetFail <= 1) {
                    failOnHistoryOrdinal = null
                    return DomainResult.Failure(
                        DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated SQLite history insert failure"),
                    )
                }
                failOnHistoryOrdinal = targetFail - 1
            }
            return delegate.recordBindingHistory(history)
        }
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

        override suspend fun getByEventId(eventId: String) = delegate.getByEventId(eventId)
        override suspend fun getLatestEvent() = delegate.getLatestEvent()
        override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> = delegate.query(filter)
        override fun observeAll(): Flow<List<AuditEvent>> = delegate.observeAll()
        override suspend fun count() = delegate.count()
    }
}
