package com.sumberbarokah.adminapp

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.DeviceBindingAction
import com.sumberbarokah.adminapp.data.local.entity.DeviceEntity
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.LicenseRecordEntity
import com.sumberbarokah.adminapp.data.local.entity.LicenseStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanEntitlementEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanType
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionSource
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.DeviceRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.LicenseRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.PlanRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.ProductRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.data.repository.SubscriptionRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.TenantRepositoryImpl
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeleteRejectedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceAuditActions
import com.sumberbarokah.adminapp.domain.usecase.device.RecoverRevokedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RejectDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RevokeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceUseCase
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.sumberbarokah.adminapp.domain.model.DeviceBindingAction as DomainBindingAction
import com.sumberbarokah.adminapp.domain.model.DeviceStatus as DomainDeviceStatus

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeviceRegistryT07ARoomTest {

    private lateinit var database: AppDatabase
    private lateinit var txRunner: RoomTransactionRunner
    private lateinit var productRepo: ProductRepositoryImpl
    private lateinit var tenantRepo: TenantRepositoryImpl
    private lateinit var deviceRepo: DeviceRepositoryImpl
    private lateinit var planRepo: PlanRepositoryImpl
    private lateinit var subscriptionRepo: SubscriptionRepositoryImpl
    private lateinit var licenseRepo: LicenseRepositoryImpl
    private lateinit var auditRepo: AuditRepositoryImpl
    private lateinit var auditService: DefaultAuditService

    private var nowMs = 1_736_000_000_000L
    private val tenantId = "tenant-pos-room-t07a"
    private val planId = "plan-pos-room-t07a"
    private val subId = "sub-pos-room-t07a"
    private val sampleSpki = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEBxHlODepqOcHjFPyGeLvpYVnq97k5lyQoqi+O/fZ0MdvC1HXgdLQb+jLtvzs26MHFToufbcFqgyJqEBxLiMZjQ=="

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabaseCallback())
            .allowMainThreadQueries()
            .build()

        txRunner = RoomTransactionRunner(database)
        productRepo = ProductRepositoryImpl(database.productDao())
        tenantRepo = TenantRepositoryImpl(database.productDao(), database.tenantDao())
        deviceRepo = DeviceRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.deviceDao(),
            database.deviceBindingHistoryDao(),
        )
        planRepo = PlanRepositoryImpl(database.productDao(), database.planDao(), database.planEntitlementDao())
        subscriptionRepo = SubscriptionRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.planDao(),
            database.subscriptionDao(),
        )
        licenseRepo = LicenseRepositoryImpl(
            database.productDao(),
            database.tenantDao(),
            database.deviceDao(),
            database.subscriptionDao(),
            database.planDao(),
            database.licenseRecordDao(),
            database.issuanceRequestDao(),
        )
        auditRepo = AuditRepositoryImpl(database.auditEventDao())
        auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs })

        seedBaseData(maxDevices = 2)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun roomTransaction_recoverRevokedDevice_preservesIdentityAndPriorRevokeHistory_andRollsBackWhenQuotaExceeded() =
        runTest {
            val registerUc = RegisterOrResolveDeviceUseCase(
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                clockEpochMs = { nowMs },
            )
            val authorizeUc = AuthorizeDeviceUseCase(
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                subscriptionRepository = subscriptionRepo,
                planRepository = planRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                clockEpochMs = { nowMs },
            )
            val revokeUc = RevokeDeviceUseCase(
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                clockEpochMs = { nowMs },
            )
            val recoverUc = RecoverRevokedDeviceUseCase(
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                subscriptionRepository = subscriptionRepo,
                planRepository = planRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                clockEpochMs = { nowMs },
            )

            // 1. Register + Authorize + Revoke device A
            val registered = (registerUc(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenantId,
                    deviceId = "pos-dev-recover-01",
                    deviceLabel = "Kasir 1",
                    signingPublicKeySpkiB64 = sampleSpki,
                    validatedRequestId = "req-rec-1",
                ),
            ) as DomainResult.Success).value.device

            nowMs += 1_000L
            (authorizeUc(registered.id, "Aktivasi awal", proof()) as DomainResult.Success)
            nowMs += 1_000L
            val revoked = (revokeUc(registered.id, "Dugaan salah cabut", proof()) as DomainResult.Success).value
            val revokedAtBefore = revoked.revokedAt
            assertNotNull(revokedAtBefore)

            // 2. Pulihkan device REVOKED -> berhasil tanpa QR Request/Response baru
            nowMs += 2_000L
            val recoveredRes = recoverUc(revoked.id, "Verifikasi fisik kasir selesai", proof())
            assertTrue(recoveredRes is DomainResult.Success)
            val recovered = (recoveredRes as DomainResult.Success).value

            assertEquals(DomainDeviceStatus.ACTIVE, recovered.status)
            assertEquals(revoked.id, recovered.id)
            assertEquals(revoked.deviceId, recovered.deviceId)
            assertEquals(revoked.productId, recovered.productId)
            assertEquals(revoked.tenantId, recovered.tenantId)
            assertEquals(sampleSpki, recovered.signingPublicKeySpkiB64)
            assertEquals(revokedAtBefore, recovered.revokedAt)

            val dbHistories = database.deviceBindingHistoryDao().getByDeviceRef(revoked.id)
            assertEquals(4, dbHistories.size) // REGISTERED, AUTHORIZED, REVOKED, REACTIVATED
            assertTrue(dbHistories.any { it.action == DeviceBindingAction.REVOKED })
            val reactivated = dbHistories.first { it.action == DeviceBindingAction.REACTIVATED }
            assertEquals(DeviceBindingAction.REACTIVATED, reactivated.action)
            assertEquals(DeviceStatus.REVOKED, reactivated.previousStatus)
            assertEquals(DeviceStatus.ACTIVE, reactivated.newStatus)

            val auditAll = database.auditEventDao().getLatestEvent()
            assertEquals(DeviceAuditActions.DEVICE_RECOVERED, auditAll?.action)

            // 3. Revoke lagi, aktifkan 2 device lain agar kuota (maxDevices = 2) penuh -> recovery harus fail-closed dan rollback!
            nowMs += 1_000L
            revokeUc(recovered.id, "Cabut ulang", proof())
            for (i in 2..3) {
                val extra = (registerUc(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = tenantId,
                        deviceId = "pos-dev-fill-$i",
                        validatedRequestId = "req-fill-$i",
                    ),
                ) as DomainResult.Success).value.device
                authorizeUc(extra.id, "Isi kuota #$i", proof())
            }

            val historyCountBefore = database.deviceBindingHistoryDao().count()
            val auditCountBefore = database.auditEventDao().count()
            nowMs += 1_000L
            val quotaBlocked = recoverUc(recovered.id, "Coba pulihkan saat kuota penuh", proof())
            assertEquals(DomainErrorCode.CONFLICT, quotaBlocked.errorOrNull()?.code)
            assertTrue(quotaBlocked.errorOrNull()?.message?.contains("max_devices") == true)
            assertEquals(DeviceStatus.REVOKED, database.deviceDao().getById(recovered.id)?.status)
            assertEquals(historyCountBefore, database.deviceBindingHistoryDao().count())
            assertEquals(auditCountBefore, database.auditEventDao().count())
        }

    @Test
    fun roomTransaction_rejectAndDeleteRejectedDevice_respectsForeignKeysPreservesAuditsAndAllowsReregistration() =
        runTest {
            val registerUc = RegisterOrResolveDeviceUseCase(
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                clockEpochMs = { nowMs },
            )
            val authorizeUc = AuthorizeDeviceUseCase(
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                subscriptionRepository = subscriptionRepo,
                planRepository = planRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                clockEpochMs = { nowMs },
            )
            val rejectUc = RejectDeviceUseCase(
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                clockEpochMs = { nowMs },
            )
            val transferUc = TransferDeviceUseCase(
                productRepository = productRepo,
                tenantRepository = tenantRepo,
                deviceRepository = deviceRepo,
                subscriptionRepository = subscriptionRepo,
                planRepository = planRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                clockEpochMs = { nowMs },
            )
            val deleteUc = DeleteRejectedDeviceUseCase(
                deviceRepository = deviceRepo,
                licenseRepository = licenseRepo,
                auditService = auditService,
                transactionRunner = txRunner,
                clockEpochMs = { nowMs },
            )

            // 1. Buat perangkat lain (ACTIVE) yang tidak boleh terdampak penghapusan perangkat REJECTED.
            val otherActive = (registerUc(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenantId,
                    deviceId = "pos-dev-other-keep",
                    validatedRequestId = "req-keep-1",
                ),
            ) as DomainResult.Success).value.device
            authorizeUc(otherActive.id, "Kasir utama tetap", proof())

            // 2. Register perangkat target lalu tolak -> REJECTED.
            nowMs += 1_000L
            val targetPending = (registerUc(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenantId,
                    deviceId = "pos-dev-reject-01",
                    deviceLabel = "Kasir Salah Bind",
                    validatedRequestId = "req-rej-1",
                ),
            ) as DomainResult.Success).value.device

            // Pending device cannot be deleted directly
            val deletePendingErr = deleteUc(targetPending.id, "Belum ditolak", proof())
            assertEquals(DomainErrorCode.CONFLICT, deletePendingErr.errorOrNull()?.code)

            nowMs += 1_000L
            val rejected = (rejectUc(targetPending.id, "Outlet belum sesuai", proof()) as DomainResult.Success).value
            assertEquals(DomainDeviceStatus.REJECTED, rejected.status)

            // Rejected device cannot be transferred to
            val transferToRejected = transferUc(
                TransferDeviceRequest(
                    sourceDeviceInternalId = otherActive.id,
                    targetDeviceId = rejected.deviceId,
                    reason = "Coba transfer ke REJECTED",
                ),
                proof(),
            )
            assertEquals(DomainErrorCode.DEVICE_NOT_AUTHORIZED, transferToRejected.errorOrNull()?.code)

            // 3. Jika perangkat punya license_record, penghapusan wajib ditolak fail-closed sebelum FK error SQLite.
            val licDevice = DeviceEntity(
                id = "dev-lic-rejected",
                deviceId = "pos-dev-with-lic",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenantId,
                deviceLabel = "Kasir Berlisensi",
                appVersion = "1.0.0",
                contractVersion = "v2",
                status = DeviceStatus.REJECTED,
                firstSeenAt = nowMs,
                authorizedAt = null,
                revokedAt = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
            database.deviceDao().insert(licDevice)
            database.licenseRecordDao().insert(
                LicenseRecordEntity(
                    id = "lic-rec-block",
                    licenseId = "LIC-BLOCK-1",
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenantId,
                    deviceIdRef = licDevice.id,
                    subscriptionIdRef = subId,
                    planIdRef = planId,
                    licenseSequence = 1L,
                    status = LicenseStatus.REVOKED,
                    issuedAt = nowMs,
                    validFrom = nowMs,
                    validUntil = nowMs + 86_400_000L,
                    entitlementSnapshotJson = "{}",
                    contractVersion = "v2",
                    schemaVersion = 2,
                    keyId = "k-1",
                    payloadDigest = "dig",
                    signature = "sig",
                    createdAt = nowMs,
                ),
            )
            val blockedByLic = deleteUc(licDevice.id, "Punya lisensi", proof())
            assertEquals(DomainErrorCode.CONFLICT, blockedByLic.errorOrNull()?.code)
            assertNotNull(database.deviceDao().getById(licDevice.id))

            // 4. Hapus perangkat REJECTED yang bersih -> sukses + histori miliknya terhapus + audit/perangkat lain utuh.
            nowMs += 1_000L
            val deleted = (deleteUc(rejected.id, "Bersihkan untuk daftar ulang", proof()) as DomainResult.Success).value
            assertEquals(rejected.id, deleted.id)
            assertNull(database.deviceDao().getById(rejected.id))
            assertTrue(database.deviceBindingHistoryDao().getByDeviceRef(rejected.id).isEmpty())

            // Audit events termasuk DEVICE_REJECTED & DEVICE_DELETED tetap tersimpan
            val allAuditCount = database.auditEventDao().count()
            assertTrue(allAuditCount >= 4)
            assertEquals(DeviceAuditActions.DEVICE_DELETED, database.auditEventDao().getLatestEvent()?.action)

            // Perangkat lain & histori miliknya & tenant & subscription tidak ikut terhapus
            assertNotNull(database.deviceDao().getById(otherActive.id))
            assertEquals(2, database.deviceBindingHistoryDao().getByDeviceRef(otherActive.id).size)
            assertNotNull(database.tenantDao().getByTenantId(tenantId))
            assertNotNull(database.subscriptionDao().getById(subId))

            // 5. Pendaftaran ulang dengan device_id yang sama -> diizinkan sebagai PENDING baru!
            nowMs += 1_000L
            val reRegistered = (registerUc(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = tenantId,
                    deviceId = "pos-dev-reject-01",
                    deviceLabel = "Kasir Pendaftaran Ulang",
                    validatedRequestId = "req-rereg-1",
                ),
            ) as DomainResult.Success).value
            assertEquals(DomainDeviceStatus.PENDING, reRegistered.device.status)
            assertEquals("pos-dev-reject-01", reRegistered.device.deviceId)
            assertNotEquals(rejected.id, reRegistered.device.id)
            val reRegHistories = database.deviceBindingHistoryDao().getByDeviceRef(reRegistered.device.id)
            assertEquals(1, reRegHistories.size)
            assertEquals(DeviceBindingAction.REGISTERED, reRegHistories.single().action)
        }

    private suspend fun seedBaseData(maxDevices: Int) {
        val posProduct = database.productDao().getByProductId(PlatformProductIds.POS_PARFUM)
            ?: ProductEntity(
                id = "prod-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum Refill",
                applicationId = "com.sumberbarokah.posparfumrefill",
                androidNamespace = "com.sumberbarokah.posparfumrefill",
                currentContractVersion = "v2",
                status = ProductStatus.ACTIVE,
                adapterKey = "pos_parfum",
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = "{}",
                createdAt = nowMs,
                updatedAt = nowMs,
            ).also { database.productDao().insert(it) }
        database.productDao().update(
            posProduct.copy(
                status = ProductStatus.ACTIVE,
                integrationStatus = IntegrationStatus.ENABLED,
            ),
        )

        database.tenantDao().insert(
            TenantEntity(
                id = "cbid-room-t07a",
                tenantId = tenantId,
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Toko Parfum Melati",
                ownerName = "Ibu Melati",
                contactPhone = "08123456789",
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.planDao().insert(
            PlanEntity(
                id = planId,
                planId = "POS_PRO_T07A",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Pro T07-A",
                priceAmount = 200_000L,
                currency = "IDR",
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = maxDevices,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        database.planEntitlementDao().insert(
            PlanEntitlementEntity(
                id = "pe-t07a-1",
                planIdRef = planId,
                entitlementKey = "pos.sales",
                entitlementValue = "true",
                createdAt = nowMs,
            ),
        )
        database.subscriptionDao().insert(
            SubscriptionEntity(
                id = subId,
                subscriptionId = "SUB-T07A-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenantId,
                planIdRef = planId,
                status = SubscriptionStatus.ACTIVE,
                startedAt = nowMs - 86_400_000L,
                validUntil = nowMs + 86_400_000L * 30L,
                graceUntil = nowMs + 86_400_000L * 37L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
    }

    private fun proof(): ReauthenticationProof = ReauthenticationProof(
        verifiedAtEpochMs = nowMs - 500L,
        expiresAtEpochMs = nowMs + 120_000L,
    )
}
