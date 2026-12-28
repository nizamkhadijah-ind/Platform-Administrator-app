package com.sumberbarokah.adminapp

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.data.local.entity.DeviceEntity
import com.sumberbarokah.adminapp.data.local.entity.LicenseRecordEntity
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.PaymentRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.PlanRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.ProductRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.data.repository.SubscriptionRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.TenantRepositoryImpl
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.LicenseStatus
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.plan.AddPlanEntitlementRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.CreatePlanRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.CreatePlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.DeleteUnusedPlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.ManagePlanEntitlementsUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ActivateSubscriptionRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.ActivateSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewSubscriptionRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionActivationType
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionLifecyclePolicy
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
@Config(sdk = [36])
class PlansAndSubscriptionsRoomTest {

    private lateinit var database: AppDatabase
    private lateinit var productRepo: ProductRepositoryImpl
    private lateinit var tenantRepo: TenantRepositoryImpl
    private lateinit var planRepo: PlanRepositoryImpl
    private lateinit var subscriptionRepo: SubscriptionRepositoryImpl
    private lateinit var paymentRepo: PaymentRepositoryImpl
    private lateinit var auditRepo: AuditRepositoryImpl
    private lateinit var auditService: DefaultAuditService

    private var nowMs = 1_735_000_000_000L

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        productRepo = ProductRepositoryImpl(database.productDao())
        tenantRepo = TenantRepositoryImpl(database.productDao(), database.tenantDao())
        planRepo = PlanRepositoryImpl(database.productDao(), database.planDao(), database.planEntitlementDao())
        subscriptionRepo = SubscriptionRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.planDao(),
            database.subscriptionDao(),
        )
        paymentRepo = PaymentRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.paymentDao(),
            database.paymentAllocationDao(),
        )
        auditRepo = AuditRepositoryImpl(database.auditEventDao())
        auditService = DefaultAuditService(auditRepo, RoomTransactionRunner(database), { nowMs })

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
        database.tenantDao().insert(
            TenantEntity(
                id = "t-pos-int",
                tenantId = "tenant-pos-room",
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Toko Room POS",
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
        database.deviceDao().insert(
            DeviceEntity(
                id = "dev-pos-int",
                deviceId = "device-01",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos-room",
                deviceLabel = "Kasir 1",
                appVersion = "1.0.0",
                contractVersion = "1.0",
                status = DeviceStatus.ACTIVE,
                firstSeenAt = nowMs,
                authorizedAt = nowMs,
                revokedAt = null,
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
    fun `plan update and entitlement mutation preserve immutable historical license_records snapshot and counts`() = runTest {
        val createPlan = CreatePlanUseCase(productRepo, planRepo, auditService, { nowMs })
        val updatePlan = UpdatePlanUseCase(planRepo, auditService, { nowMs })
        val manageEnt = ManagePlanEntitlementsUseCase(planRepo, auditService, { nowMs })
        val deletePlan = DeleteUnusedPlanUseCase(planRepo, auditService)
        val activateSub = ActivateSubscriptionUseCase(
            productRepo, tenantRepo, planRepo, subscriptionRepo, paymentRepo, auditRepo, auditService, { nowMs },
        )
        val renewSub = RenewSubscriptionUseCase(
            tenantRepo, planRepo, subscriptionRepo, paymentRepo, auditRepo, auditService, { nowMs },
        )

        val plan = (createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_ROOM_PRO",
                name = "POS Pro Room",
                priceAmount = 150_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 30,
                maxDevices = 2,
                initialEntitlements = listOf("max_devices" to "2"),
            ),
        ) as DomainResult.Success).value

        val sub = (activateSub(
            ActivateSubscriptionRequest(
                operationId = "room-op-act-1",
                tenantId = "tenant-pos-room",
                planIdRef = plan.id,
                activationType = SubscriptionActivationType.ADMIN_ADJUSTMENT,
                reason = "Aktivasi awal Room",
            ),
        ) as DomainResult.Success).value.subscription

        val originalSnapshot = """{"max_devices":"2","plan_id":"POS_ROOM_PRO"}"""
        database.licenseRecordDao().insert(
            LicenseRecordEntity(
                id = "lic-1",
                licenseId = "LIC-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "tenant-pos-room",
                deviceIdRef = "dev-pos-int",
                subscriptionIdRef = sub.id,
                planIdRef = plan.id,
                licenseSequence = 1L,
                status = LicenseStatus.ACTIVE,
                issuedAt = nowMs,
                validFrom = sub.startedAt,
                validUntil = sub.validUntil,
                entitlementSnapshotJson = originalSnapshot,
                contractVersion = "1.0",
                schemaVersion = 1,
                keyId = "key-1",
                payloadDigest = "digest-1",
                signature = "sig-1",
                createdAt = nowMs,
            ),
        )

        // Related counts reflect both subscription and license record
        val counts = database.planDao().getRelatedCounts(plan.id)
        assertEquals(1, counts.subscriptionsCount)
        assertEquals(1, counts.licenseRecordsCount)
        assertEquals(1, counts.entitlementsCount)

        // Delete is rejected by policy & foreign key protection
        val deleteRes = deletePlan(plan.id, "Tidak boleh terhapus")
        assertTrue(deleteRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, (deleteRes as DomainResult.Failure).error.code)

        // Mutate plan and add entitlement
        assertTrue(
            updatePlan(
                UpdatePlanRequest(
                    id = plan.id,
                    name = "POS Pro Room v2",
                    priceAmount = 250_000L,
                    durationDays = 60,
                    planType = PlanType.SUBSCRIPTION,
                    graceDays = 10,
                    maxDevices = 5,
                    reason = "Pembaruan paket v2",
                ),
            ) is DomainResult.Success,
        )
        assertTrue(
            manageEnt.add(
                AddPlanEntitlementRequest(plan.id, "cloud_sync", "true", "Fitur baru"),
            ) is DomainResult.Success,
        )

        // Historical license snapshot MUST remain 100% immutable
        val persistedLicense = database.licenseRecordDao().getByLicenseId("LIC-001")
        assertEquals(originalSnapshot, persistedLicense?.entitlementSnapshotJson)

        // Renewal idempotency works end-to-end against real Room AuditRepositoryImpl
        val firstRenew = (renewSub(
            RenewSubscriptionRequest(
                operationId = "room-op-ren-1",
                subscriptionInternalId = sub.id,
                planIdRef = plan.id,
                source = SubscriptionSource.ADMIN_ADJUSTMENT,
                reason = "Perpanjang pertama",
            ),
        ) as DomainResult.Success).value
        val expectedValidUntil = sub.validUntil + 60 * SubscriptionLifecyclePolicy.MILLIS_PER_DAY
        assertEquals(expectedValidUntil, firstRenew.subscription.validUntil)

        val replayRenew = (renewSub(
            RenewSubscriptionRequest(
                operationId = "room-op-ren-1",
                subscriptionInternalId = sub.id,
                planIdRef = plan.id,
                source = SubscriptionSource.ADMIN_ADJUSTMENT,
                reason = "Retry duplikat",
            ),
        ) as DomainResult.Success).value
        assertTrue(replayRenew.idempotentReplay)
        assertEquals(expectedValidUntil, replayRenew.subscription.validUntil)
    }
}
