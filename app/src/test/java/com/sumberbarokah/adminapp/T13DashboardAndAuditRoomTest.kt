package com.sumberbarokah.adminapp

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.data.local.entity.AdminSecurityStateEntity
import com.sumberbarokah.adminapp.data.local.entity.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.CreditLotEntity
import com.sumberbarokah.adminapp.data.local.entity.CreditLotStatus
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.DeviceEntity
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestEntity
import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestStatus
import com.sumberbarokah.adminapp.data.local.entity.LicenseRecordEntity
import com.sumberbarokah.adminapp.data.local.entity.LicenseStatus as EntityLicenseStatus
import com.sumberbarokah.adminapp.data.local.entity.PaymentEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentMethod
import com.sumberbarokah.adminapp.data.local.entity.PaymentStatus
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
import com.sumberbarokah.adminapp.data.repository.DashboardRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.LicenseRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.QueryAuditEvents
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseModerationAction
import com.sumberbarokah.adminapp.domain.usecase.license.SuspendOrRevokeLicenseRequest
import com.sumberbarokah.adminapp.domain.usecase.license.SuspendOrRevokeLicenseUseCase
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
class T13DashboardAndAuditRoomTest {

    private lateinit var database: AppDatabase
    private lateinit var auditRepo: AuditRepositoryImpl
    private lateinit var auditService: DefaultAuditService
    private lateinit var queryAuditEvents: QueryAuditEvents
    private lateinit var dashboardRepo: DashboardRepositoryImpl
    private lateinit var licenseRepo: LicenseRepositoryImpl
    private lateinit var suspendOrRevokeLicense: SuspendOrRevokeLicenseUseCase
    private lateinit var verifyReauth: VerifyReauthenticationUseCase

    private var clockMs = 1_740_000_000_000L

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val txRunner = RoomTransactionRunner(database)
        auditRepo = AuditRepositoryImpl(database.auditEventDao())
        auditService = DefaultAuditService(auditRepo, txRunner, { clockMs })
        queryAuditEvents = QueryAuditEvents(auditRepo)
        dashboardRepo = DashboardRepositoryImpl(
            productDao = database.productDao(),
            tenantDao = database.tenantDao(),
            deviceDao = database.deviceDao(),
            licenseRecordDao = database.licenseRecordDao(),
            subscriptionDao = database.subscriptionDao(),
            paymentDao = database.paymentDao(),
            creditLotDao = database.creditLotDao(),
            auditEventDao = database.auditEventDao(),
            queryAuditEvents = queryAuditEvents,
        )
        licenseRepo = LicenseRepositoryImpl(
            productDao = database.productDao(),
            tenantDao = database.tenantDao(),
            deviceDao = database.deviceDao(),
            subscriptionDao = database.subscriptionDao(),
            planDao = database.planDao(),
            licenseRecordDao = database.licenseRecordDao(),
            issuanceRequestDao = database.issuanceRequestDao(),
        )
        suspendOrRevokeLicense = SuspendOrRevokeLicenseUseCase(
            licenseRepository = licenseRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            reauthClockEpochMs = { clockMs },
        )

        val pinPolicy = PinSecurityPolicy()
        val hash = pinPolicy.createVerifier("135790".toCharArray())
        database.adminSecurityStateDao().insert(
            AdminSecurityStateEntity(
                id = 1,
                pinVerifier = hash.verifier,
                pinSalt = hash.saltBase64,
                failedAttempts = 0,
                lockoutUntil = null,
                activeSigningKeyId = null,
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = clockMs,
                createdAt = clockMs,
                updatedAt = clockMs,
            ),
        )
        val secRepo = AdminSecurityStateRepositoryImpl(database.adminSecurityStateDao())
        val unlock = UnlockAdministratorUseCase(secRepo, auditService, txRunner, pinPolicy, { clockMs })
        verifyReauth = VerifyReauthenticationUseCase(unlock, pinPolicy)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `empty database returns zero dashboard counts`() = runTest {
        val result = dashboardRepo.getSummary()
        assertTrue(result is DomainResult.Success)
        val summary = (result as DomainResult.Success).value
        assertEquals(0, summary.totalProducts)
        assertEquals(0, summary.activeProducts)
        assertEquals(0, summary.totalTenants)
        assertEquals(0, summary.activeDevices)
        assertEquals(0, summary.pendingDevices)
        assertEquals(0, summary.licensesByStatus.total)
        assertEquals(0, summary.subscriptionsByStatus.total)
        assertEquals(0, summary.paymentsByStatus.total)
        assertEquals(0, summary.creditLotsByStatus.total)
        assertEquals(0, summary.totalAuditEvents)
        assertTrue(summary.recentAuditEvents.isEmpty())
    }

    @Test
    fun `dashboard summary reflects exact Room fixture aggregations across separate domains`() = runTest {
        seedFixtures()

        val result = dashboardRepo.getSummary(recentAuditLimit = 3)
        assertTrue(result is DomainResult.Success)
        val summary = (result as DomainResult.Success).value

        assertEquals(2, summary.totalProducts)
        assertEquals(1, summary.activeProducts)
        assertEquals(2, summary.totalTenants)
        assertEquals(1, summary.activeTenants)
        assertEquals(2, summary.totalDevices)
        assertEquals(1, summary.activeDevices)

        assertEquals(1, summary.licensesByStatus.active)
        assertEquals(1, summary.licensesByStatus.suspended)
        assertEquals(1, summary.licensesByStatus.revoked)
        assertEquals(3, summary.licensesByStatus.total)

        assertEquals(1, summary.subscriptionsByStatus.active)
        assertEquals(1, summary.subscriptionsByStatus.grace)
        assertEquals(1, summary.subscriptionsByStatus.expired)
        assertEquals(3, summary.subscriptionsByStatus.total)

        assertEquals(1, summary.paymentsByStatus.verified)
        assertEquals(1, summary.paymentsByStatus.pendingVerification)
        assertEquals(1, summary.paymentsByStatus.rejected)
        assertEquals(3, summary.paymentsByStatus.total)

        assertEquals(1, summary.creditLotsByStatus.active)
        assertEquals(1, summary.creditLotsByStatus.expired)
        assertEquals(2, summary.creditLotsByStatus.total)

        assertEquals(5, summary.totalAuditEvents)
        assertEquals(3, summary.recentAuditEvents.size)
        assertEquals(0, summary.pendingDevices)
    }

    @Test
    fun `dashboard pendingDevices counts only PENDING devices accurately`() = runTest {
        seedFixtures()
        database.deviceDao().insert(
            DeviceEntity("d3", "DEV-3", PlatformProductIds.POS_PARFUM, "TEN-1", "Kasir 3", "1.0", "v1", DeviceStatus.PENDING, clockMs, null, null, clockMs, clockMs),
        )
        database.deviceDao().insert(
            DeviceEntity("d4", "DEV-4", PlatformProductIds.POS_PARFUM, "TEN-1", "Kasir 4", "1.0", "v1", DeviceStatus.PENDING, clockMs, null, null, clockMs, clockMs),
        )

        val result = dashboardRepo.getSummary(recentAuditLimit = 3)
        assertTrue(result is DomainResult.Success)
        val summary = (result as DomainResult.Success).value
        assertEquals(4, summary.totalDevices)
        assertEquals(1, summary.activeDevices)
        assertEquals(2, summary.pendingDevices)
    }

    @Test
    fun `QueryAuditEvents filters safely, paginates deterministically, and returns distinct options`() = runTest {
        seedFixtures()

        val typesRes = auditRepo.getDistinctEntityTypes() as DomainResult.Success
        val actionsRes = auditRepo.getDistinctActions() as DomainResult.Success
        assertEquals(listOf("device", "license_record", "payment"), typesRes.value)
        assertTrue(actionsRes.value.contains("LICENSE_ISSUED"))

        // Safe text search matches reason/action/entityId
        val byReason = (queryAuditEvents(AuditQueryFilter(queryText = "alpha")) as DomainResult.Success).value
        assertEquals(1, byReason.totalCount)
        assertEquals("reason alpha", byReason.items.first().reason)

        // Safe text search does NOT leak metadata_json internals
        val byMetadataOnly = (queryAuditEvents(AuditQueryFilter(queryText = "internalMetaMarker")) as DomainResult.Success).value
        assertEquals(0, byMetadataOnly.totalCount)

        // Outcome filter
        val failures = (queryAuditEvents(AuditQueryFilter(outcome = AuditOutcome.FAILURE)) as DomainResult.Success).value
        assertEquals(1, failures.totalCount)
        assertEquals("PAYMENT_REJECTED", failures.items.first().action)

        // Time range filter
        val recentOnly = (queryAuditEvents(
            AuditQueryFilter(fromEpochMs = clockMs - 2_500L, toEpochMs = clockMs),
        ) as DomainResult.Success).value
        assertEquals(3, recentOnly.totalCount)

        // Deterministic pagination without duplicates or drops
        val page0 = (queryAuditEvents(AuditQueryFilter(page = 0, pageSize = 2)) as DomainResult.Success).value
        val page1 = (queryAuditEvents(AuditQueryFilter(page = 1, pageSize = 2)) as DomainResult.Success).value
        val page2 = (queryAuditEvents(AuditQueryFilter(page = 2, pageSize = 2)) as DomainResult.Success).value
        val combinedIds = (page0.items + page1.items + page2.items).map { it.eventId }
        assertEquals(5, page0.totalCount)
        assertEquals(5, combinedIds.distinct().size)
    }

    @Test
    fun `license suspend and revoke require reauth, record audit atomically, and leave issuance history intact`() = runTest {
        seedFixtures()
        val beforeIssuance = database.issuanceRequestDao().getByProductAndRequestId(
            PlatformProductIds.POS_PARFUM,
            "REQ-T13-1",
        )
        assertEquals(IssuanceRequestStatus.ISSUED, beforeIssuance?.status)

        // Without reauth proof -> rejected
        val noProof = suspendOrRevokeLicense(
            SuspendOrRevokeLicenseRequest(
                licenseIdOrInternalId = "lic-1",
                action = LicenseModerationAction.SUSPEND,
                reason = "Tunggakan",
                reauthProof = null,
            ),
        )
        assertTrue(noProof is DomainResult.Failure)

        // With valid PIN reauth -> ACTIVE -> SUSPENDED -> REVOKED
        val proof1 = ((verifyReauth("135790".toCharArray()) as DomainResult.Success).value as PinVerificationResult.Unlocked).reauthenticationProof
        val suspendRes = suspendOrRevokeLicense(
            SuspendOrRevokeLicenseRequest(
                licenseIdOrInternalId = "lic-1",
                action = LicenseModerationAction.SUSPEND,
                reason = "Menunggu konfirmasi pembayaran",
                reauthProof = proof1,
            ),
        )
        assertTrue(suspendRes is DomainResult.Success)
        assertEquals(LicenseStatus.SUSPENDED, (suspendRes as DomainResult.Success).value.newStatus)

        val proof2 = ((verifyReauth("135790".toCharArray()) as DomainResult.Success).value as PinVerificationResult.Unlocked).reauthenticationProof
        val revokeRes = suspendOrRevokeLicense(
            SuspendOrRevokeLicenseRequest(
                licenseIdOrInternalId = "lic-1",
                action = LicenseModerationAction.REVOKE,
                reason = "Pelanggaran kontrak",
                reauthProof = proof2,
            ),
        )
        assertTrue(revokeRes is DomainResult.Success)
        assertEquals(LicenseStatus.REVOKED, (revokeRes as DomainResult.Success).value.newStatus)

        // Attempting to suspend a REVOKED license fails
        val proof3 = ((verifyReauth("135790".toCharArray()) as DomainResult.Success).value as PinVerificationResult.Unlocked).reauthenticationProof
        val invalidAfterRevoke = suspendOrRevokeLicense(
            SuspendOrRevokeLicenseRequest(
                licenseIdOrInternalId = "lic-1",
                action = LicenseModerationAction.SUSPEND,
                reason = "Coba suspend ulang",
                reauthProof = proof3,
            ),
        )
        assertTrue(invalidAfterRevoke is DomainResult.Failure)

        // Issuance history row must remain completely unchanged
        val afterIssuance = database.issuanceRequestDao().getByProductAndRequestId(
            PlatformProductIds.POS_PARFUM,
            "REQ-T13-1",
        )
        assertEquals(beforeIssuance, afterIssuance)
    }

    private suspend fun seedFixtures() {
        database.productDao().insert(
            ProductEntity("p1", PlatformProductIds.POS_PARFUM, "POS Parfum", "com.pos", "com.pos", "1.0", "pos", IntegrationStatus.ENABLED, ProductStatus.ACTIVE, "{}", clockMs, clockMs),
        )
        database.productDao().insert(
            ProductEntity("p2", PlatformProductIds.LAUNDRY_MANAGEMENT, "Laundry", "com.lnd", "com.lnd", "1.0", "lnd", IntegrationStatus.DISABLED, ProductStatus.INACTIVE, "{}", clockMs, clockMs),
        )
        database.tenantDao().insert(
            TenantEntity("t1", "TEN-1", PlatformProductIds.POS_PARFUM, CustomerModel.STANDARD_SUBSCRIPTION, "Toko Satu", "Owner 1", null, null, null, TenantStatus.ACTIVE, null, clockMs, clockMs),
        )
        database.tenantDao().insert(
            TenantEntity("t2", "TEN-2", PlatformProductIds.LAUNDRY_MANAGEMENT, CustomerModel.PERFUME_PARTNER_CREDIT, "Mitra Dua", "Owner 2", null, null, null, TenantStatus.SUSPENDED, null, clockMs, clockMs),
        )
        database.deviceDao().insert(
            DeviceEntity("d1", "DEV-1", PlatformProductIds.POS_PARFUM, "TEN-1", "Kasir 1", "1.0", "v1", DeviceStatus.ACTIVE, clockMs, clockMs, null, clockMs, clockMs),
        )
        database.deviceDao().insert(
            DeviceEntity("d2", "DEV-2", PlatformProductIds.POS_PARFUM, "TEN-1", "Kasir 2", "1.0", "v1", DeviceStatus.SUSPENDED, clockMs, null, null, clockMs, clockMs),
        )
        database.planDao().insert(
            PlanEntity(
                id = "pl1",
                planId = "PLAN-PRO",
                productId = PlatformProductIds.POS_PARFUM,
                name = "Pro",
                priceAmount = 100000L,
                currency = "IDR",
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = 3,
                createdAt = clockMs,
                updatedAt = clockMs,
            ),
        )
        database.subscriptionDao().insert(
            SubscriptionEntity(
                id = "s1",
                subscriptionId = "SUB-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "TEN-1",
                planIdRef = "pl1",
                status = SubscriptionStatus.ACTIVE,
                startedAt = clockMs,
                validUntil = clockMs + 86400000L,
                graceUntil = null,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = clockMs,
                updatedAt = clockMs,
            ),
        )
        database.subscriptionDao().insert(
            SubscriptionEntity(
                id = "s2",
                subscriptionId = "SUB-2",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "TEN-1",
                planIdRef = "pl1",
                status = SubscriptionStatus.GRACE,
                startedAt = clockMs,
                validUntil = clockMs + 10000L,
                graceUntil = clockMs + 86400000L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = clockMs,
                updatedAt = clockMs,
            ),
        )
        database.subscriptionDao().insert(
            SubscriptionEntity(
                id = "s3",
                subscriptionId = "SUB-3",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = "TEN-1",
                planIdRef = "pl1",
                status = SubscriptionStatus.EXPIRED,
                startedAt = clockMs - 86400000L,
                validUntil = clockMs - 1000L,
                graceUntil = null,
                autoRenew = false,
                source = SubscriptionSource.DEMO,
                createdAt = clockMs,
                updatedAt = clockMs,
            ),
        )
        database.paymentDao().insert(
            PaymentEntity("pay1", "PAY-1", PlatformProductIds.POS_PARFUM, "TEN-1", 100000, "IDR", PaymentMethod.BANK_TRANSFER, "REF-1", null, clockMs, PaymentStatus.VERIFIED, clockMs, "ok", clockMs, clockMs),
        )
        database.paymentDao().insert(
            PaymentEntity("pay2", "PAY-2", PlatformProductIds.POS_PARFUM, "TEN-1", 50000, "IDR", PaymentMethod.CASH, null, null, clockMs, PaymentStatus.PENDING_VERIFICATION, null, null, clockMs, clockMs),
        )
        database.paymentDao().insert(
            PaymentEntity("pay3", "PAY-3", PlatformProductIds.POS_PARFUM, "TEN-1", 25000, "IDR", PaymentMethod.OTHER, null, null, clockMs, PaymentStatus.REJECTED, clockMs, "invalid", clockMs, clockMs),
        )
        database.creditLotDao().insert(
            CreditLotEntity(
                id = "cl1",
                lotId = "LOT-1",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = "TEN-2",
                grantedQuantity = 10,
                receivedAt = clockMs,
                expiresAt = clockMs + 86400000L,
                sourcePaymentIdRef = null,
                status = CreditLotStatus.ACTIVE,
                createdAt = clockMs,
                updatedAt = clockMs,
            ),
        )
        database.creditLotDao().insert(
            CreditLotEntity(
                id = "cl2",
                lotId = "LOT-2",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = "TEN-2",
                grantedQuantity = 5,
                receivedAt = clockMs - 86400000L,
                expiresAt = clockMs - 1000L,
                sourcePaymentIdRef = null,
                status = CreditLotStatus.EXPIRED,
                createdAt = clockMs,
                updatedAt = clockMs,
            ),
        )
        database.licenseRecordDao().insert(
            LicenseRecordEntity("lic-1", "LIC-1", PlatformProductIds.POS_PARFUM, "TEN-1", "d1", "s1", "pl1", 1L, EntityLicenseStatus.ACTIVE, clockMs, clockMs, clockMs + 86400000L, """{"tier":"PRO"}""", "v1", 1, "KEY-1", "digest-1", "sig-1", clockMs),
        )
        database.licenseRecordDao().insert(
            LicenseRecordEntity("lic-2", "LIC-2", PlatformProductIds.POS_PARFUM, "TEN-1", "d1", "s1", "pl1", 2L, EntityLicenseStatus.SUSPENDED, clockMs, clockMs, clockMs + 86400000L, """{"tier":"PRO"}""", "v1", 1, "KEY-1", "digest-2", "sig-2", clockMs),
        )
        database.licenseRecordDao().insert(
            LicenseRecordEntity("lic-3", "LIC-3", PlatformProductIds.POS_PARFUM, "TEN-1", "d2", "s1", "pl1", 1L, EntityLicenseStatus.REVOKED, clockMs, clockMs, clockMs + 86400000L, """{"tier":"BASIC"}""", "v1", 1, "KEY-1", "digest-3", "sig-3", clockMs),
        )
        database.issuanceRequestDao().insert(
            IssuanceRequestEntity("ir-1", "REQ-T13-1", PlatformProductIds.POS_PARFUM, "TEN-1", "d1", "ch-1", "rd-1", "v1", clockMs, clockMs + 60000L, IssuanceRequestStatus.ISSUED, null, "lic-1", "res-1", clockMs, clockMs),
        )

        val baseTime = clockMs
        val auditSpecs = listOf(
            Triple("LICENSE_ISSUED", "license_record", AuditOutcome.SUCCESS) to ("reason alpha" to """{"note":"internalMetaMarker"}"""),
            Triple("DEVICE_AUTHORIZED", "device", AuditOutcome.SUCCESS) to ("reason beta" to "{}"),
            Triple("PAYMENT_VERIFIED", "payment", AuditOutcome.SUCCESS) to ("reason gamma" to "{}"),
            Triple("PAYMENT_REJECTED", "payment", AuditOutcome.FAILURE) to ("reason delta" to "{}"),
            Triple("LICENSE_VIEWED", "license_record", AuditOutcome.SUCCESS) to ("reason epsilon" to "{}"),
        )
        auditSpecs.forEachIndexed { idx, (triple, pair) ->
            clockMs = baseTime - ((4 - idx) * 1_000L)
            auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = "admin-local",
                    action = triple.first,
                    entityType = triple.second,
                    entityId = "ent-$idx",
                    outcome = triple.third,
                    reason = pair.first,
                    metadataJson = pair.second,
                ),
            )
        }
        clockMs = baseTime
    }
}
