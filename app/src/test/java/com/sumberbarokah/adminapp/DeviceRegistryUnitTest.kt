package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingAction
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.usecase.common.DeviceValidator
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeleteRejectedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceAuditActions
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceRegistryPolicy
import com.sumberbarokah.adminapp.domain.usecase.device.GetDeviceDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RecoverRevokedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RejectDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RevokeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.SuspendDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceUseCase
import com.sumberbarokah.adminapp.feature.devices.DevicesViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

class DeviceRegistryUnitTest {

    @Test
    fun registerDevice_matchingBindingStartsPending_andRetryIsIdempotent() = runBlocking {
        val env = TestDeviceEnv()

        val first = requireSuccess(
            "register first",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "install-uuid-pos-a-1",
                    deviceLabel = "Kasir Depan",
                    appVersion = "1.2.0",
                    contractVersion = "v1",
                    validatedRequestId = "qr-req-001",
                ),
            ),
        )
        assertFalse(first.resolvedExisting)
        assertEquals(DeviceStatus.PENDING, first.device.status)
        assertEquals(PlatformProductIds.POS_PARFUM, first.device.productId)
        assertEquals(env.posTenantA.tenantId, first.device.tenantId)
        assertNull(first.device.authorizedAt)
        assertEquals(1, env.deviceRepo.devices.size)
        assertEquals(1, env.deviceRepo.histories.size)
        assertEquals(DeviceBindingAction.REGISTERED, env.deviceRepo.histories.single().action)
        assertEquals(
            DeviceAuditActions.DEVICE_REGISTERED_FROM_PRODUCT_REQUEST,
            env.auditRepo.events.last().action,
        )

        val retry = requireSuccess(
            "idempotent retry",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "install-uuid-pos-a-1",
                    deviceLabel = "Nama Baru Diabaikan",
                    validatedRequestId = "qr-req-002",
                ),
            ),
        )
        assertTrue(retry.resolvedExisting)
        assertEquals(first.device.id, retry.device.id)
        assertEquals(1, env.deviceRepo.devices.size)
        assertEquals(1, env.deviceRepo.histories.size)
        assertEquals(1, env.auditRepo.events.size)
    }

    @Test
    fun registerDevice_productMismatch_andTenantMismatch_rejectedAndAudited() = runBlocking {
        val env = TestDeviceEnv()

        requireSuccess(
            "seed initial device",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "shared-install-id",
                    validatedRequestId = "qr-req-10",
                ),
            ),
        )

        // Konflik tenant pada produk yang sama
        val tenantMismatch = env.registerOrResolve(
            RegisterOrResolveDeviceRequest(
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = env.posTenantB.tenantId,
                deviceId = "shared-install-id",
                validatedRequestId = "qr-req-11",
            ),
        )
        assertFailureCode("tenant mismatch", tenantMismatch, DomainErrorCode.BINDING_MISMATCH)
        val tenantConflictAudit = env.auditRepo.events.last()
        assertEquals(DeviceAuditActions.DEVICE_BINDING_CONFLICT, tenantConflictAudit.action)
        assertEquals(AuditOutcome.FAILURE, tenantConflictAudit.outcome)
        assertTrue(tenantConflictAudit.metadataJson.contains("TENANT_MISMATCH"))

        // Konflik produk berbeda
        val productMismatch = env.registerOrResolve(
            RegisterOrResolveDeviceRequest(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                tenantId = env.laundrySubTenant.tenantId,
                deviceId = "shared-install-id",
                validatedRequestId = "qr-req-12",
            ),
        )
        assertFailureCode("product mismatch", productMismatch, DomainErrorCode.BINDING_MISMATCH)
        val productConflictAudit = env.auditRepo.events.last()
        assertEquals(DeviceAuditActions.DEVICE_BINDING_CONFLICT, productConflictAudit.action)
        assertEquals(AuditOutcome.FAILURE, productConflictAudit.outcome)
        assertTrue(productConflictAudit.metadataJson.contains("PRODUCT_MISMATCH"))
        assertEquals(1, env.deviceRepo.devices.size)
    }

    @Test
    fun deviceIdPolicy_rejectsHardwareIdentifiersAndControlChars() = runBlocking {
        val env = TestDeviceEnv()
        for (badId in listOf("imei:123456789012345", "SERIAL:ABC-999", "meid:deadbeef", "bad id", "")) {
            val res = env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = badId,
                    validatedRequestId = "qr-bad-id",
                ),
            )
            assertFailureCode("bad deviceId '$badId'", res, DomainErrorCode.VALIDATION_ERROR)
        }
    }

    @Test
    fun authorizeSuspendRevoke_requireReauthAndReason_recordHistoryAndAudit_andRevokedNeverAutoReactivates() =
        runBlocking {
            val env = TestDeviceEnv()
            val reg = requireSuccess(
                "register device",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantA.tenantId,
                        deviceId = "pos-dev-01",
                        validatedRequestId = "qr-100",
                    ),
                ),
            ).device

            val validProof = env.validProof()
            val expiredProof = ReauthenticationProof(
                verifiedAtEpochMs = env.nowMs - 60_000L,
                expiresAtEpochMs = env.nowMs - 1L,
            )

            // Authorize tanpa reauth / reason ditolak
            assertFailureCode(
                "authorize null proof",
                env.authorize(reg.id, "Otorisasi awal", null),
                DomainErrorCode.VALIDATION_ERROR,
            )
            assertFailureCode(
                "authorize expired proof",
                env.authorize(reg.id, "Otorisasi awal", expiredProof),
                DomainErrorCode.VALIDATION_ERROR,
            )
            assertFailureCode(
                "authorize blank reason",
                env.authorize(reg.id, "   ", validProof),
                DomainErrorCode.VALIDATION_ERROR,
            )

            // Authorize valid -> ACTIVE + audit + history terhubung
            val active = requireSuccess(
                "authorize valid",
                env.authorize(reg.id, "Aktivasi perangkat kasir utama", validProof),
            )
            assertEquals(DeviceStatus.ACTIVE, active.status)
            assertNotNull(active.authorizedAt)
            assertEquals(DeviceAuditActions.DEVICE_AUTHORIZED, env.auditRepo.events.last().action)
            val authHistory = env.deviceRepo.histories.last()
            assertEquals(DeviceBindingAction.AUTHORIZED, authHistory.action)
            assertEquals(DeviceStatus.PENDING, authHistory.previousStatus)
            assertEquals(DeviceStatus.ACTIVE, authHistory.newStatus)
            assertEquals(env.auditRepo.events.last().id, authHistory.auditId)

            // Suspend membutuhkan reauth & reason, tidak menghapus histori lama
            assertFailureCode(
                "suspend without proof",
                env.suspend(reg.id, "Maintenance", null),
                DomainErrorCode.VALIDATION_ERROR,
            )
            assertFailureCode(
                "suspend blank reason",
                env.suspend(reg.id, "", validProof),
                DomainErrorCode.VALIDATION_ERROR,
            )
            val suspended = requireSuccess(
                "suspend valid",
                env.suspend(reg.id, "Audit perangkat sementara", validProof),
            )
            assertEquals(DeviceStatus.SUSPENDED, suspended.status)
            assertEquals(3, env.deviceRepo.histories.size)
            assertEquals(DeviceBindingAction.SUSPENDED, env.deviceRepo.histories.last().action)
            assertEquals(DeviceAuditActions.DEVICE_SUSPENDED, env.auditRepo.events.last().action)

            // Perangkat SUSPENDED tidak auto-reaktif via resolve maupun authorize otomatis
            val resolveSuspended = requireSuccess(
                "resolve suspended",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantA.tenantId,
                        deviceId = "pos-dev-01",
                        validatedRequestId = "qr-101",
                    ),
                ),
            )
            assertEquals(DeviceStatus.SUSPENDED, resolveSuspended.device.status)
            assertFailureCode(
                "authorize suspended blocked",
                env.authorize(reg.id, "Auto reactivate", validProof),
                DomainErrorCode.DEVICE_NOT_AUTHORIZED,
            )

            // Revoke membutuhkan reauth & reason
            assertFailureCode(
                "revoke without proof",
                env.revoke(reg.id, "Hilang", null),
                DomainErrorCode.VALIDATION_ERROR,
            )
            assertFailureCode(
                "revoke blank reason",
                env.revoke(reg.id, "  ", validProof),
                DomainErrorCode.VALIDATION_ERROR,
            )
            val revoked = requireSuccess(
                "revoke valid",
                env.revoke(reg.id, "Perangkat hilang dan diganti", validProof),
            )
            assertEquals(DeviceStatus.REVOKED, revoked.status)
            assertNotNull(revoked.revokedAt)
            assertEquals(4, env.deviceRepo.histories.size)
            assertEquals(DeviceBindingAction.REVOKED, env.deviceRepo.histories.last().action)
            assertEquals(DeviceAuditActions.DEVICE_REVOKED, env.auditRepo.events.last().action)

            // REVOKED tidak pernah auto-reaktif dari QR retry maupun Authorize/Suspend
            val retryRevoked = requireSuccess(
                "resolve revoked",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantA.tenantId,
                        deviceId = "pos-dev-01",
                        validatedRequestId = "qr-102",
                    ),
                ),
            )
            assertEquals(DeviceStatus.REVOKED, retryRevoked.device.status)
            assertFailureCode(
                "authorize revoked",
                env.authorize(reg.id, "Retry", validProof),
                DomainErrorCode.DEVICE_NOT_AUTHORIZED,
            )
            assertFailureCode(
                "suspend revoked",
                env.suspend(reg.id, "Suspend revoked", validProof),
                DomainErrorCode.CONFLICT,
            )
        }

    @Test
    fun quotaFailClosed_handlesMaxDevicesExceeded_entitlementFallback_missingQuota_andPerfumePartnerCredit() =
        runBlocking {
            val env = TestDeviceEnv()
            val validProof = env.validProof()

            // Tenant A memiliki plan maxDevices = 1
            val dev1 = requireSuccess(
                "reg dev1",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantA.tenantId,
                        deviceId = "pos-quota-1",
                        validatedRequestId = "qr-q1",
                    ),
                ),
            ).device
            val dev2 = requireSuccess(
                "reg dev2",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantA.tenantId,
                        deviceId = "pos-quota-2",
                        validatedRequestId = "qr-q2",
                    ),
                ),
            ).device
            requireSuccess("authorize dev1", env.authorize(dev1.id, "Slot 1", validProof))

            // Otorisasi dev2 melebihi max_devices=1 -> CONFLICT
            assertFailureCode(
                "authorize dev2 over max_devices",
                env.authorize(dev2.id, "Melebihi kuota", validProof),
                DomainErrorCode.CONFLICT,
            )

            // Fallback max_devices dari plan_entitlements["max_devices"] pada tenant B
            val devB = requireSuccess(
                "reg devB",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantB.tenantId,
                        deviceId = "pos-ent-1",
                        validatedRequestId = "qr-ent-1",
                    ),
                ),
            ).device
            val activeB = requireSuccess(
                "authorize devB via entitlement",
                env.authorize(devB.id, "Kuota dari plan_entitlements", validProof),
            )
            assertEquals(DeviceStatus.ACTIVE, activeB.status)

            // Plan tanpa maxDevices dan tanpa entitlement max_devices -> fail-closed VALIDATION_ERROR
            val devMissing = requireSuccess(
                "reg devMissing",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantMissingQuota.tenantId,
                        deviceId = "pos-missing-quota-1",
                        validatedRequestId = "qr-mq-1",
                    ),
                ),
            ).device
            assertFailureCode(
                "authorize missing max_devices fail-closed",
                env.authorize(devMissing.id, "Tanpa max_devices", validProof),
                DomainErrorCode.VALIDATION_ERROR,
            )

            // Tenant PERFUME_PARTNER_CREDIT tidak mengarang max_devices -> fail-closed ADAPTER_UNAVAILABLE
            val devCredit = requireSuccess(
                "reg devCredit",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                        tenantId = env.laundryCreditTenant.tenantId,
                        deviceId = "laundry-credit-dev-1",
                        validatedRequestId = "qr-lc-1",
                    ),
                ),
            ).device
            assertFailureCode(
                "authorize PERFUME_PARTNER_CREDIT fail-closed",
                env.authorize(devCredit.id, "Uji fail-closed", validProof),
                DomainErrorCode.ADAPTER_UNAVAILABLE,
            )
        }

    @Test
    fun transferDevice_validSwap_crossLinksHistories_rejectsOldSource_andBlocksCrossTenantOrQuotaExceeded() =
        runBlocking {
            val env = TestDeviceEnv()
            val validProof = env.validProof()

            // Setup Tenant A (max_devices = 1): source ACTIVE, target PENDING
            val source = requireSuccess(
                "reg source",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantA.tenantId,
                        deviceId = "pos-old-phone",
                        deviceLabel = "HP Lama",
                        validatedRequestId = "qr-tr-1",
                    ),
                ),
            ).device
            requireSuccess("auth source", env.authorize(source.id, "Aktivasi HP lama", validProof))

            val pendingTarget = requireSuccess(
                "reg target",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantA.tenantId,
                        deviceId = "pos-new-phone",
                        deviceLabel = "HP Baru",
                        validatedRequestId = "qr-tr-2",
                    ),
                ),
            ).device

            // Setup Tenant B device untuk uji lintas tenant ditolak
            val foreignDevice = requireSuccess(
                "reg foreign",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantB.tenantId,
                        deviceId = "pos-foreign-phone",
                        validatedRequestId = "qr-tr-3",
                    ),
                ),
            ).device

            val crossTenant = env.transfer(
                TransferDeviceRequest(
                    sourceDeviceInternalId = source.id,
                    targetDeviceId = foreignDevice.deviceId,
                    reason = "Coba pindah ke tenant lain",
                ),
                validProof,
            )
            assertFailureCode("transfer cross tenant", crossTenant, DomainErrorCode.BINDING_MISMATCH)

            // Transfer valid dari ACTIVE ke PENDING di tenant sama tetap lolos walau max_devices = 1 (net count 1 -> 1)
            val transfer = requireSuccess(
                "valid transfer",
                env.transfer(
                    TransferDeviceRequest(
                        sourceDeviceInternalId = source.id,
                        targetDeviceId = pendingTarget.deviceId,
                        targetDeviceLabel = pendingTarget.deviceLabel,
                        reason = "Ganti perangkat kasir rusak",
                    ),
                    validProof,
                ),
            )

            assertEquals(DeviceStatus.REVOKED, transfer.sourceDevice.status)
            assertNotNull(transfer.sourceDevice.revokedAt)
            assertEquals(DeviceStatus.ACTIVE, transfer.targetDevice.status)
            assertNotNull(transfer.targetDevice.authorizedAt)

            // Histori source & target saling terhubung via related_device_id_ref & audit_id yang sama
            assertEquals(DeviceBindingAction.TRANSFERRED, transfer.sourceHistory.action)
            assertEquals(transfer.sourceDevice.id, transfer.sourceHistory.deviceIdRef)
            assertEquals(transfer.targetDevice.id, transfer.sourceHistory.relatedDeviceIdRef)
            assertEquals(DeviceBindingAction.TRANSFERRED, transfer.targetHistory.action)
            assertEquals(transfer.targetDevice.id, transfer.targetHistory.deviceIdRef)
            assertEquals(transfer.sourceDevice.id, transfer.targetHistory.relatedDeviceIdRef)
            assertEquals(transfer.sourceHistory.auditId, transfer.targetHistory.auditId)

            val lastAudit = env.auditRepo.events.last()
            assertEquals(DeviceAuditActions.DEVICE_TRANSFERRED, lastAudit.action)
            assertEquals(lastAudit.id, transfer.sourceHistory.auditId)

            // Detail perangkat target menampilkan histori transfer dari target maupun related ref
            val targetDetail = requireSuccess("detail target", env.getDetail(transfer.targetDevice.id))
            assertTrue(targetDetail.bindingHistory.any { it.action == DeviceBindingAction.TRANSFERRED })

            // Source lama setelah transfer (REVOKED) ditolak pada aksi lanjutan
            assertFailureCode(
                "authorize old source after transfer",
                env.authorize(transfer.sourceDevice.id, "Pakai HP lama lagi", validProof),
                DomainErrorCode.DEVICE_NOT_AUTHORIZED,
            )
            assertFailureCode(
                "transfer old source again",
                env.transfer(
                    TransferDeviceRequest(
                        sourceDeviceInternalId = transfer.sourceDevice.id,
                        targetDeviceId = "pos-another-phone",
                        reason = "Transfer ulang source revoked",
                    ),
                    validProof,
                ),
                DomainErrorCode.DEVICE_NOT_AUTHORIZED,
            )

            // Transfer dari source PENDING saat kuota penuh (projected = active + 1 > maxDevices) ditolak
            val pendingExtra = requireSuccess(
                "reg extra pending",
                env.registerOrResolve(
                    RegisterOrResolveDeviceRequest(
                        productId = PlatformProductIds.POS_PARFUM,
                        tenantId = env.posTenantA.tenantId,
                        deviceId = "pos-extra-pending",
                        validatedRequestId = "qr-tr-4",
                    ),
                ),
            ).device
            val overQuotaTransfer = env.transfer(
                TransferDeviceRequest(
                    sourceDeviceInternalId = pendingExtra.id,
                    targetDeviceId = "pos-brand-new-3",
                    reason = "Source pending tidak membebaskan slot aktif",
                ),
                validProof,
            )
            assertFailureCode("transfer exceeding max_devices", overQuotaTransfer, DomainErrorCode.CONFLICT)
        }

    @Test
    fun transferDevice_failureMidTransaction_rollsBackAllChanges() = runBlocking {
        val env = TestDeviceEnv()
        val validProof = env.validProof()

        val source = requireSuccess(
            "reg source",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "rb-source",
                    validatedRequestId = "qr-rb-1",
                ),
            ),
        ).device
        requireSuccess("auth source", env.authorize(source.id, "Aktivasi awal", validProof))
        val target = requireSuccess(
            "reg target",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "rb-target",
                    validatedRequestId = "qr-rb-2",
                ),
            ),
        ).device

        val initialAuditCount = env.auditRepo.events.size
        val initialHistoryCount = env.deviceRepo.histories.size

        // Simulasikan kegagalan pada langkah ke-9 (recordBindingHistory kedua milik target)
        env.deviceRepo.failOnHistoryOrdinal = 2
        val failedTransfer = env.transfer(
            TransferDeviceRequest(
                sourceDeviceInternalId = source.id,
                targetDeviceId = target.deviceId,
                reason = "Harus rollback total",
            ),
            validProof,
        )
        assertFailureCode("mid-transfer failure", failedTransfer, DomainErrorCode.STORAGE_FAILURE)

        // Source tetap ACTIVE, target tetap PENDING, tidak ada histori/audit transfer tersisa
        assertEquals(DeviceStatus.ACTIVE, env.deviceRepo.devices[source.id]?.status)
        assertEquals(DeviceStatus.PENDING, env.deviceRepo.devices[target.id]?.status)
        assertEquals(initialAuditCount, env.auditRepo.events.size)
        assertEquals(initialHistoryCount, env.deviceRepo.histories.size)
    }

    @Test
    fun devicesViewModel_doesNotAcceptRegisterOrResolveUseCase_andPropagatesCancellation() = runBlocking {
        val ctorParams = DevicesViewModel::class.java.constructors.flatMap { it.parameterTypes.toList() }
        assertFalse(ctorParams.contains(RegisterOrResolveDeviceUseCase::class.java))

        val env = TestDeviceEnv()
        env.deviceRepo.throwCancellationOnNextInsert = true
        var caught = false
        try {
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "cancel-device",
                    validatedRequestId = "qr-cancel",
                ),
            )
        } catch (_: CancellationException) {
            caught = true
        }
        assertTrue("CancellationException wajib dipropagasi", caught)
    }

    @Test
    fun recoverRevokedDevice_succeedsWithoutNewQr_preservesIdentityAndPriorRevokeHistory() = runBlocking {
        val env = TestDeviceEnv()
        val proof = env.validProof()
        val reg = requireSuccess(
            "register",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "recover-dev-01",
                    deviceLabel = "Kasir Utama",
                    appVersion = "2.1.0",
                    contractVersion = "v2",
                    validatedRequestId = "qr-rec-1",
                    signingPublicKeySpkiB64 = "SPKI-DEV-RECOVER-01",
                ),
            ),
        ).device

        val authorized = requireSuccess("authorize", env.authorize(reg.id, "Aktivasi awal", proof))
        assertEquals(DeviceStatus.ACTIVE, authorized.status)

        env.nowMs += 1_000L
        val revoked = requireSuccess("revoke", env.revoke(reg.id, "Perlu audit fisik sementara", proof))
        assertEquals(DeviceStatus.REVOKED, revoked.status)
        val originalRevokedAt = revoked.revokedAt
        assertNotNull(originalRevokedAt)

        env.nowMs += 2_000L
        val recovered = requireSuccess(
            "recover",
            env.recoverRevoked(reg.id, "Perangkat diverifikasi ulang dan layak aktif", proof),
        )
        assertEquals(DeviceStatus.ACTIVE, recovered.status)
        assertEquals(reg.id, recovered.id)
        assertEquals(reg.deviceId, recovered.deviceId)
        assertEquals(reg.productId, recovered.productId)
        assertEquals(reg.tenantId, recovered.tenantId)
        assertEquals("SPKI-DEV-RECOVER-01", recovered.signingPublicKeySpkiB64)
        assertEquals(originalRevokedAt, recovered.revokedAt)
        assertEquals(env.nowMs, recovered.authorizedAt)

        val detail = requireSuccess("detail", env.getDetail(reg.id))
        assertTrue(detail.bindingHistory.any { it.action == DeviceBindingAction.REVOKED })
        val reactivated = detail.bindingHistory.firstOrNull { it.action == DeviceBindingAction.REACTIVATED }
        assertNotNull(reactivated)
        assertEquals(DeviceStatus.REVOKED, reactivated?.previousStatus)
        assertEquals(DeviceStatus.ACTIVE, reactivated?.newStatus)
        assertEquals(DeviceAuditActions.DEVICE_RECOVERED, env.auditRepo.events.last().action)
    }

    @Test
    fun recoverRevokedDevice_failClosedValidation_rejectsIneligibleStatesAndRollsBack() = runBlocking {
        val env = TestDeviceEnv()
        val proof = env.validProof()

        // 1. Non-REVOKED (PENDING) ditolak
        val pending = requireSuccess(
            "reg pending",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "rec-pending-01",
                    validatedRequestId = "qr-rec-p1",
                ),
            ),
        ).device
        assertFailureCode("recover pending", env.recoverRevoked(pending.id, "Tidak valid", proof), DomainErrorCode.CONFLICT)

        // Revoke lalu test berbagai kegagalan kelayakan
        requireSuccess("auth", env.authorize(pending.id, "Auth awal", proof))
        requireSuccess("revoke", env.revoke(pending.id, "Revoke awal", proof))

        // 2. Reason kosong / Proof expired
        assertFailureCode("blank reason", env.recoverRevoked(pending.id, "   ", proof), DomainErrorCode.VALIDATION_ERROR)
        assertFailureCode("missing proof", env.recoverRevoked(pending.id, "Alasan valid", null), DomainErrorCode.VALIDATION_ERROR)

        // 3. Kuota max_devices (1) penuh oleh perangkat lain yang aktif
        val competitor = requireSuccess(
            "reg competitor",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "rec-competitor-02",
                    validatedRequestId = "qr-rec-c2",
                ),
            ),
        ).device
        requireSuccess("auth competitor", env.authorize(competitor.id, "Isi slot 1", proof))
        assertFailureCode("quota full", env.recoverRevoked(pending.id, "Pulihkan saat penuh", proof), DomainErrorCode.CONFLICT)
        assertEquals(DeviceStatus.REVOKED, env.deviceRepo.devices[pending.id]?.status)

        // 4. Tenant suspended
        requireSuccess("revoke competitor", env.revoke(competitor.id, "Kosongkan slot", proof))
        env.tenantRepo.tenants[env.posTenantA.id] = env.posTenantA.copy(status = TenantStatus.SUSPENDED)
        assertFailureCode("tenant suspended", env.recoverRevoked(pending.id, "Tenant suspend", proof), DomainErrorCode.CONFLICT)
        env.tenantRepo.tenants[env.posTenantA.id] = env.posTenantA

        // 5. Subscription expired
        val origSub = env.subRepo.subs.first { it.tenantId == env.posTenantA.tenantId }
        val idx = env.subRepo.subs.indexOf(origSub)
        env.subRepo.subs[idx] = origSub.copy(status = SubscriptionStatus.EXPIRED, validUntil = env.nowMs - 1_000L)
        assertFailureCode("sub expired", env.recoverRevoked(pending.id, "Sub habis", proof), DomainErrorCode.SUBSCRIPTION_INACTIVE)
        env.subRepo.subs[idx] = origSub

        // 6. Product inactive
        val origProd = env.productRepo.products[PlatformProductIds.POS_PARFUM]!!
        env.productRepo.products[PlatformProductIds.POS_PARFUM] = origProd.copy(status = ProductStatus.INACTIVE)
        assertFailureCode("prod inactive", env.recoverRevoked(pending.id, "Produk off", proof), DomainErrorCode.PRODUCT_DISABLED)
        env.productRepo.products[PlatformProductIds.POS_PARFUM] = origProd

        // 7. Konflik binding (ada perangkat ACTIVE lain dengan deviceId yang sama di tenant/produk lain)
        val duplicateDevice = competitor.copy(
            id = "dup-active-id",
            deviceId = pending.deviceId,
            tenantId = env.posTenantB.tenantId,
            status = DeviceStatus.ACTIVE,
        )
        env.deviceRepo.devices[duplicateDevice.id] = duplicateDevice
        assertFailureCode("binding conflict", env.recoverRevoked(pending.id, "Konflik binding", proof), DomainErrorCode.BINDING_MISMATCH)
        env.deviceRepo.devices.remove(duplicateDevice.id)

        // 8. Rollback jika histori gagal ditulis
        val auditBefore = env.auditRepo.events.size
        val histBefore = env.deviceRepo.histories.size
        env.deviceRepo.failOnHistoryOrdinal = 1
        assertFailureCode("rollback", env.recoverRevoked(pending.id, "Uji rollback", proof), DomainErrorCode.STORAGE_FAILURE)
        assertEquals(DeviceStatus.REVOKED, env.deviceRepo.devices[pending.id]?.status)
        assertEquals(auditBefore, env.auditRepo.events.size)
        assertEquals(histBefore, env.deviceRepo.histories.size)
    }

    @Test
    fun rejectAndDeleteRejectedDevice_enforcesGuardsAndAllowsFreshReregistration() = runBlocking {
        val env = TestDeviceEnv()
        val proof = env.validProof()

        val pending = requireSuccess(
            "reg pending",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "reject-delete-install-01",
                    deviceLabel = "Kasir Uji",
                    validatedRequestId = "qr-rej-1",
                ),
            ),
        ).device

        val detailPending = requireSuccess("detail pending", env.getDetail(pending.id))
        assertTrue(detailPending.canReject)
        assertFalse(detailPending.canDelete)

        // Tolak PENDING -> REJECTED
        val rejected = requireSuccess("reject", env.reject(pending.id, "Perangkat tidak dikenal oleh owner", proof))
        assertEquals(DeviceStatus.REJECTED, rejected.status)
        assertEquals(DeviceAuditActions.DEVICE_REJECTED, env.auditRepo.events.last().action)
        assertEquals(DeviceBindingAction.REJECTED, env.deviceRepo.histories.last().action)
        assertFailureCode("cannot authorize REJECTED", DeviceValidator.validateEligibleForAuthorization(rejected), DomainErrorCode.DEVICE_NOT_AUTHORIZED)

        // Detail REJECTED menampilkan canDelete dan menyembunyikan canRecover/canRevoke/canAuthorize
        val detailRejected = requireSuccess("detail rejected", env.getDetail(pending.id))
        assertTrue(detailRejected.canDelete)
        assertFalse(detailRejected.canRecover)
        assertFalse(detailRejected.canAuthorize)
        assertFalse(detailRejected.canRevoke)
        assertFalse(detailRejected.canReject)

        // Tidak boleh menghapus perangkat non-REJECTED
        val activeDev = requireSuccess(
            "reg active",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "active-keep-02",
                    validatedRequestId = "qr-rej-2",
                ),
            ),
        ).device
        requireSuccess("auth active", env.authorize(activeDev.id, "Tetap aktif", proof))
        assertFailureCode("cannot delete ACTIVE", env.deleteRejected(activeDev.id, "Salah hapus", proof), DomainErrorCode.CONFLICT)

        // Ditolak jika masih ada license_records atau related_device_id_ref
        env.licenseRepo.licenses["lic-ref"] = LicenseRecord(
            id = "lic-ref",
            licenseId = "LIC-REF-1",
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = env.posTenantA.tenantId,
            deviceIdRef = rejected.id,
            subscriptionIdRef = "sub-a",
            planIdRef = "plan-pos-1",
            licenseSequence = 1L,
            status = LicenseStatus.ACTIVE,
            issuedAt = env.nowMs,
            validFrom = env.nowMs,
            validUntil = env.nowMs + 10_000L,
            entitlementSnapshotJson = "{}",
            contractVersion = "v2",
            schemaVersion = 2,
            keyId = "k1",
            payloadDigest = "d1",
            signature = "s1",
            createdAt = env.nowMs,
        )
        assertFailureCode("blocked by license", env.deleteRejected(rejected.id, "Hapus", proof), DomainErrorCode.CONFLICT)
        env.licenseRepo.licenses.clear()

        // Rollback jika deleteById gagal
        val histCountBeforeFail = env.deviceRepo.histories.size
        val auditCountBeforeFail = env.auditRepo.events.size
        env.deviceRepo.failOnNextDeleteById = true
        assertFailureCode("delete rollback", env.deleteRejected(rejected.id, "Simulasi gagal hapus", proof), DomainErrorCode.STORAGE_FAILURE)
        assertNotNull(env.deviceRepo.devices[rejected.id])
        assertEquals(histCountBeforeFail, env.deviceRepo.histories.size)
        assertEquals(auditCountBeforeFail, env.auditRepo.events.size)

        // Hapus REJECTED berhasil: histori miliknya & row devices terhapus, audit_events & activeDev tetap utuh
        val deleted = requireSuccess("delete rejected", env.deleteRejected(rejected.id, "Bersihkan entri ditolak", proof))
        assertEquals(rejected.id, deleted.id)
        assertNull(env.deviceRepo.devices[rejected.id])
        assertTrue(env.deviceRepo.histories.none { it.deviceIdRef == rejected.id })
        assertNotNull(env.deviceRepo.devices[activeDev.id])
        assertTrue(env.deviceRepo.histories.any { it.deviceIdRef == activeDev.id })
        assertNotNull(env.tenantRepo.tenants[env.posTenantA.id])
        assertEquals(1, env.subRepo.subs.count { it.tenantId == env.posTenantA.tenantId })
        val deleteAudit = env.auditRepo.events.last()
        assertEquals(DeviceAuditActions.DEVICE_DELETED, deleteAudit.action)
        assertEquals(AuditOutcome.SUCCESS, deleteAudit.outcome)
        assertTrue(deleteAudit.metadataJson.contains("reject-delete-install-01"))
        assertTrue(deleteAudit.metadataJson.contains("REJECTED"))

        // Pendaftaran ulang dengan device_id sama menghasilkan entri PENDING baru
        val reregistered = requireSuccess(
            "re-register after delete",
            env.registerOrResolve(
                RegisterOrResolveDeviceRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    tenantId = env.posTenantA.tenantId,
                    deviceId = "reject-delete-install-01",
                    deviceLabel = "Kasir Didaftar Ulang",
                    validatedRequestId = "qr-rej-reregister",
                ),
            ),
        )
        assertFalse(reregistered.resolvedExisting)
        assertEquals(DeviceStatus.PENDING, reregistered.device.status)
        assertEquals("reject-delete-install-01", reregistered.device.deviceId)
        assertTrue(reregistered.device.id != rejected.id)
    }

    private fun <T> requireSuccess(label: String, result: DomainResult<T>): T {
        return when (result) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> throw AssertionError(
                "$label expected Success, got Failure(code=${result.error.code}, field=${result.error.field}, message=${result.error.message})",
            )
        }
    }

    private fun assertFailureCode(label: String, result: DomainResult<*>, expected: DomainErrorCode) {
        assertTrue("$label expected Failure($expected), got $result", result is DomainResult.Failure)
        val err = (result as DomainResult.Failure).error
        assertEquals("$label error code (${err.message})", expected, err.code)
    }

    private class TestDeviceEnv {
        var nowMs: Long = 1_750_000_000_000L
        private var seq = 0
        private fun nextId(): String {
            seq++
            return "80000000-0000-4000-8000-${seq.toString().padStart(12, '0')}"
        }

        val productRepo = InMemoryProductRepo()
        val tenantRepo = InMemoryTenantRepo()
        val deviceRepo = InMemoryDeviceRepo(productRepo, tenantRepo)
        val planRepo = InMemoryPlanRepo()
        val subRepo = InMemorySubscriptionRepo()
        val licenseRepo = InMemoryLicenseRepo()
        val auditRepo = InMemoryAuditRepo()
        val txRunner = ReentrantRollbackTxRunner(deviceRepo, auditRepo)
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs }, idGenerator = ::nextId)

        val posTenantA = Tenant(
            id = "tenant-row-a",
            tenantId = "11111111-1111-4111-8111-111111111111",
            productId = PlatformProductIds.POS_PARFUM,
            customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
            displayName = "Toko A",
            ownerName = "Owner A",
            contactPhone = null,
            email = null,
            businessReference = null,
            status = TenantStatus.ACTIVE,
            notes = null,
            createdAt = 1_000L,
            updatedAt = 1_000L,
        )
        val posTenantB = posTenantA.copy(
            id = "tenant-row-b",
            tenantId = "22222222-2222-4222-8222-222222222222",
            displayName = "Toko B",
        )
        val posTenantMissingQuota = posTenantA.copy(
            id = "tenant-row-missing",
            tenantId = "33333333-3333-4333-8333-333333333333",
            displayName = "Toko Tanpa Batas",
        )
        val laundrySubTenant = posTenantA.copy(
            id = "tenant-row-laundry-sub",
            tenantId = "44444444-4444-4444-8444-444444444444",
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
            displayName = "Laundry SaaS",
        )
        val laundryCreditTenant = posTenantA.copy(
            id = "tenant-row-laundry-credit",
            tenantId = "55555555-5555-4555-8555-555555555555",
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
            displayName = "Mitra Parfum Kredit",
        )

        init {
            listOf(posTenantA, posTenantB, posTenantMissingQuota, laundrySubTenant, laundryCreditTenant).forEach {
                tenantRepo.tenants[it.id] = it
            }

            // Plan 1: maxDevices = 1 di kolom Plan
            val planOneDevice = Plan(
                id = "plan-pos-1",
                planId = "POS_SINGLE",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Single",
                priceAmount = 100_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = 1,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            )
            // Plan 2: maxDevices null, namun terisi di plan_entitlements["max_devices"] = "2"
            val planEntitlementOnly = planOneDevice.copy(
                id = "plan-pos-ent",
                planId = "POS_ENT_2",
                maxDevices = null,
            )
            // Plan 3: tanpa maxDevices sama sekali -> fail-closed
            val planMissingMax = planOneDevice.copy(
                id = "plan-pos-none",
                planId = "POS_NO_MAX",
                maxDevices = null,
            )
            planRepo.plans[planOneDevice.id] = planOneDevice
            planRepo.plans[planEntitlementOnly.id] = planEntitlementOnly
            planRepo.plans[planMissingMax.id] = planMissingMax
            planRepo.entitlements += PlanEntitlement(
                id = "ent-pos-2",
                planIdRef = planEntitlementOnly.id,
                entitlementKey = DeviceRegistryPolicy.ENTITLEMENT_KEY_MAX_DEVICES,
                entitlementValue = "2",
                createdAt = 1_000L,
            )

            subRepo.subs += Subscription(
                id = "sub-a",
                subscriptionId = "SUB-A",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantA.tenantId,
                planIdRef = planOneDevice.id,
                status = SubscriptionStatus.ACTIVE,
                startedAt = nowMs - 10_000L,
                validUntil = nowMs + 86_400_000L,
                graceUntil = null,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            )
            subRepo.subs += Subscription(
                id = "sub-b",
                subscriptionId = "SUB-B",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantB.tenantId,
                planIdRef = planEntitlementOnly.id,
                status = SubscriptionStatus.ACTIVE,
                startedAt = nowMs - 10_000L,
                validUntil = nowMs + 86_400_000L,
                graceUntil = null,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            )
            subRepo.subs += Subscription(
                id = "sub-missing",
                subscriptionId = "SUB-MISSING",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantMissingQuota.tenantId,
                planIdRef = planMissingMax.id,
                status = SubscriptionStatus.ACTIVE,
                startedAt = nowMs - 10_000L,
                validUntil = nowMs + 86_400_000L,
                graceUntil = null,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            )
        }

        fun validProof(): ReauthenticationProof = ReauthenticationProof(
            verifiedAtEpochMs = nowMs - 500L,
            expiresAtEpochMs = nowMs + 60_000L,
        )

        val getDetail = GetDeviceDetailUseCase(
            deviceRepository = deviceRepo,
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            clockEpochMs = { nowMs },
        )
        val registerOrResolve = RegisterOrResolveDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
        val authorize = AuthorizeDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
        val suspend = SuspendDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
        val reject = RejectDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
        val revoke = RevokeDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
        val recoverRevoked = RecoverRevokedDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
        val deleteRejected = DeleteRejectedDeviceUseCase(
            deviceRepository = deviceRepo,
            licenseRepository = licenseRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { nowMs },
        )
        val transfer = TransferDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { nowMs },
            idGenerator = ::nextId,
        )
    }

    private class ReentrantRollbackTxRunner(
        private val deviceRepo: InMemoryDeviceRepo,
        private val auditRepo: InMemoryAuditRepo,
    ) : TransactionRunner {
        private val mutex = Mutex()

        private class TxElement(val runner: ReentrantRollbackTxRunner) :
            AbstractCoroutineContextElement(Key) {
            companion object Key : CoroutineContext.Key<TxElement>
        }

        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            val active = coroutineContext[TxElement]
            if (active != null && active.runner === this) {
                return block()
            }
            return mutex.withLock {
                val devSnap = deviceRepo.devices.toMap()
                val histSnap = deviceRepo.histories.toList()
                val auditSnap = auditRepo.events.toList()
                try {
                    val result = withContext(TxElement(this)) { block() }
                    if (result is DomainResult.Failure) {
                        deviceRepo.restore(devSnap, histSnap)
                        auditRepo.restore(auditSnap)
                    }
                    result
                } catch (t: Throwable) {
                    deviceRepo.restore(devSnap, histSnap)
                    auditRepo.restore(auditSnap)
                    throw t
                }
            }
        }
    }

    private class InMemoryProductRepo : ProductRepository {
        val products = linkedMapOf(
            PlatformProductIds.POS_PARFUM to Product(
                id = "prod-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum",
                applicationId = "com.sumberbarokah.parfummatrix",
                androidNamespace = "com.sumberbarokah.posparfumrefill",
                currentContractVersion = "v1-test",
                adapterKey = "pos_parfum",
                integrationStatus = IntegrationStatus.ENABLED,
                status = ProductStatus.ACTIVE,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
            PlatformProductIds.LAUNDRY_MANAGEMENT to Product(
                id = "prod-laundry",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                name = "Laundry Management",
                applicationId = "com.sumberbarokah.zamira",
                androidNamespace = "com.nizamkhadijah.laundrymanagement",
                currentContractVersion = "PENDING_CONTRACT",
                adapterKey = "laundry_management",
                integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
                status = ProductStatus.ACTIVE,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )

        override suspend fun create(product: Product) = DomainResult.Success(Unit)
        override suspend fun insertIgnore(product: Product) = DomainResult.Success(false)
        override suspend fun update(product: Product) = DomainResult.Success(Unit)
        override suspend fun deleteById(id: String) = DomainResult.Success(false)
        override suspend fun getById(id: String) = DomainResult.Success(products.values.firstOrNull { it.id == id })
        override suspend fun getByProductId(productId: String) = DomainResult.Success(products[productId])
        override fun observeByProductId(productId: String): Flow<Product?> = MutableStateFlow(products[productId])
        override fun observeAll(): Flow<List<Product>> = MutableStateFlow(products.values.toList())
        override suspend fun count() = DomainResult.Success(products.size)
        override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts())
    }

    private class InMemoryTenantRepo : TenantRepository {
        val tenants = linkedMapOf<String, Tenant>()
        override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit)
        override suspend fun insertIgnore(tenant: Tenant) = DomainResult.Success(false)
        override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(tenants[id])
        override suspend fun getByTenantId(tenantId: String) =
            DomainResult.Success(tenants.values.firstOrNull { it.tenantId == tenantId })
        override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
            DomainResult.Success(tenants.values.firstOrNull { it.productId == productId && it.tenantId == tenantId })
        override fun observeById(id: String): Flow<Tenant?> = MutableStateFlow(tenants[id])
        override fun observeAll(): Flow<List<Tenant>> = MutableStateFlow(tenants.values.toList())
        override suspend fun count() = DomainResult.Success(tenants.size)
        override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts())
    }

    private class InMemoryDeviceRepo(
        private val productRepo: InMemoryProductRepo,
        private val tenantRepo: InMemoryTenantRepo,
    ) : DeviceRepository {
        val devices = linkedMapOf<String, Device>()
        val histories = mutableListOf<DeviceBindingHistory>()
        var failOnHistoryOrdinal: Int? = null
        var failOnNextDeleteById: Boolean = false
        var throwCancellationOnNextInsert = false
        private val devicesFlow = MutableStateFlow<List<Device>>(emptyList())

        fun restore(devSnap: Map<String, Device>, histSnap: List<DeviceBindingHistory>) {
            devices.clear()
            devices.putAll(devSnap)
            histories.clear()
            histories.addAll(histSnap)
            devicesFlow.value = devices.values.toList()
        }

        override suspend fun create(device: Device): DomainResult<Unit> {
            val validation = DeviceValidator.validateForCreate(
                device,
                productRepo.products[device.productId],
                tenantRepo.tenants.values.firstOrNull { it.tenantId == device.tenantId },
            )
            if (validation is DomainResult.Failure) return validation
            if (devices.values.any { it.productId == device.productId && it.tenantId == device.tenantId && it.deviceId == device.deviceId }) {
                return DomainResult.Failure(DomainError(DomainErrorCode.CONFLICT, "Duplicate tuple"))
            }
            devices[device.id] = device
            devicesFlow.value = devices.values.toList()
            return DomainResult.Success(Unit)
        }

        override suspend fun insertIgnore(device: Device): DomainResult<Boolean> {
            if (throwCancellationOnNextInsert) {
                throwCancellationOnNextInsert = false
                throw CancellationException("simulated cancel")
            }
            val exists = devices.containsKey(device.id) || devices.values.any {
                it.productId == device.productId && it.tenantId == device.tenantId && it.deviceId == device.deviceId
            }
            if (exists) return DomainResult.Success(false)
            devices[device.id] = device
            devicesFlow.value = devices.values.toList()
            return DomainResult.Success(true)
        }

        override suspend fun update(device: Device): DomainResult<Unit> {
            if (!devices.containsKey(device.id)) {
                return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "Device not found"))
            }
            devices[device.id] = device
            devicesFlow.value = devices.values.toList()
            return DomainResult.Success(Unit)
        }

        override suspend fun getById(id: String) = DomainResult.Success(devices[id])

        override suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String) =
            DomainResult.Success(
                devices.values.firstOrNull { it.productId == productId && it.tenantId == tenantId && it.deviceId == deviceId },
            )

        override suspend fun getAllByDeviceId(deviceId: String) =
            DomainResult.Success(devices.values.filter { it.deviceId == deviceId })

        override suspend fun getByTenant(productId: String, tenantId: String) =
            DomainResult.Success(devices.values.filter { it.productId == productId && it.tenantId == tenantId })

        override suspend fun countActiveByBinding(productId: String, tenantId: String) =
            DomainResult.Success(
                devices.values.count {
                    it.productId == productId && it.tenantId == tenantId && it.status == DeviceStatus.ACTIVE
                },
            )

        override fun observeById(id: String): Flow<Device?> = MutableStateFlow(devices[id])
        override fun observeAll(): Flow<List<Device>> = devicesFlow
        override suspend fun count() = DomainResult.Success(devices.size)

        override suspend fun recordBindingHistory(history: DeviceBindingHistory): DomainResult<Unit> {
            val targetFail = failOnHistoryOrdinal
            if (targetFail != null) {
                if (targetFail <= 1) {
                    failOnHistoryOrdinal = null
                    return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated history failure"))
                }
                failOnHistoryOrdinal = targetFail - 1
            }
            histories += history
            return DomainResult.Success(Unit)
        }

        override suspend fun getBindingHistoryById(id: String) =
            DomainResult.Success(histories.firstOrNull { it.id == id })

        override suspend fun getBindingHistoryForDevice(deviceIdRef: String) =
            DomainResult.Success(
                histories.filter { it.deviceIdRef == deviceIdRef || it.relatedDeviceIdRef == deviceIdRef }
                    .sortedByDescending { it.occurredAt },
            )

        override fun observeBindingHistoryForDevice(deviceIdRef: String): Flow<List<DeviceBindingHistory>> =
            MutableStateFlow(histories.filter { it.deviceIdRef == deviceIdRef || it.relatedDeviceIdRef == deviceIdRef })

        override fun observeAllBindingHistory(): Flow<List<DeviceBindingHistory>> = MutableStateFlow(histories.toList())
        override suspend fun countBindingHistory() = DomainResult.Success(histories.size)

        override suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String) =
            DomainResult.Success(histories.count { it.relatedDeviceIdRef == deviceIdRef && it.deviceIdRef != deviceIdRef })

        override suspend fun deleteOwnBindingHistory(deviceIdRef: String): DomainResult<Int> {
            val count = histories.count { it.deviceIdRef == deviceIdRef }
            histories.removeAll { it.deviceIdRef == deviceIdRef }
            return DomainResult.Success(count)
        }

        override suspend fun deleteById(id: String): DomainResult<Unit> {
            if (failOnNextDeleteById) {
                failOnNextDeleteById = false
                return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated delete failure"))
            }
            if (devices.remove(id) == null) {
                return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "Device not found"))
            }
            devicesFlow.value = devices.values.toList()
            return DomainResult.Success(Unit)
        }
    }

    private class InMemoryLicenseRepo : LicenseRepository {
        val licenses = linkedMapOf<String, LicenseRecord>()
        val requests = linkedMapOf<String, IssuanceRequest>()
        override suspend fun recordLicense(license: LicenseRecord) = DomainResult.Success(Unit).also { licenses[license.id] = license }
        override suspend fun getLicenseById(id: String) = DomainResult.Success(licenses[id])
        override suspend fun getByLicenseId(licenseId: String) = DomainResult.Success(licenses.values.firstOrNull { it.licenseId == licenseId })
        override suspend fun getMaxSequenceForBinding(productId: String, tenantId: String, deviceIdRef: String) =
            DomainResult.Success(licenses.values.filter { it.productId == productId && it.tenantId == tenantId && it.deviceIdRef == deviceIdRef }.maxOfOrNull { it.licenseSequence } ?: 0L)
        override fun observeAllLicenses() = flowOf(licenses.values.toList())
        override suspend fun countLicenses() = DomainResult.Success(licenses.size)
        override suspend fun countLicensesForDevice(deviceIdRef: String) =
            DomainResult.Success(licenses.values.count { it.deviceIdRef == deviceIdRef })
        override suspend fun recordIssuanceRequest(request: IssuanceRequest) = DomainResult.Success(Unit).also { requests["${request.productId}|${request.requestId}"] = request }
        override suspend fun getIssuanceRequest(productId: String, requestId: String) = DomainResult.Success(requests["$productId|$requestId"])
        override fun observeAllIssuanceRequests() = flowOf(requests.values.toList())
        override suspend fun countIssuanceRequests() = DomainResult.Success(requests.size)
    }

    private class InMemoryPlanRepo : PlanRepository {
        val plans = linkedMapOf<String, Plan>()
        val entitlements = mutableListOf<PlanEntitlement>()
        override suspend fun createPlan(plan: Plan) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(plans[id])
        override suspend fun getByPlanId(planId: String) = DomainResult.Success(plans.values.firstOrNull { it.planId == planId })
        override fun observeAllPlans(): Flow<List<Plan>> = MutableStateFlow(plans.values.toList())
        override suspend fun countPlans() = DomainResult.Success(plans.size)
        override suspend fun addEntitlement(entitlement: PlanEntitlement) = DomainResult.Success(Unit)
        override suspend fun getEntitlementById(id: String) = DomainResult.Success(entitlements.firstOrNull { it.id == id })
        override suspend fun getEntitlementsByPlan(planIdRef: String) =
            DomainResult.Success(entitlements.filter { it.planIdRef == planIdRef })
        override fun observeEntitlementsByPlan(planIdRef: String): Flow<List<PlanEntitlement>> =
            MutableStateFlow(entitlements.filter { it.planIdRef == planIdRef })
        override suspend fun countEntitlements() = DomainResult.Success(entitlements.size)
    }

    private class InMemorySubscriptionRepo : SubscriptionRepository {
        val subs = mutableListOf<Subscription>()
        override suspend fun create(subscription: Subscription) = DomainResult.Success(Unit)
        override suspend fun getBySubscriptionId(subscriptionId: String) =
            DomainResult.Success(subs.firstOrNull { it.subscriptionId == subscriptionId })
        override suspend fun getByProductAndTenant(productId: String, tenantId: String) =
            DomainResult.Success(subs.filter { it.productId == productId && it.tenantId == tenantId })
        override fun observeAll(): Flow<List<Subscription>> = MutableStateFlow(subs.toList())
        override suspend fun count() = DomainResult.Success(subs.size)
    }

    private class InMemoryAuditRepo : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        private val flow = MutableStateFlow<List<AuditEvent>>(emptyList())

        fun restore(snapshot: List<AuditEvent>) {
            events.clear()
            events.addAll(snapshot)
            flow.value = events.toList()
        }

        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            events += event
            flow.value = events.toList()
            return DomainResult.Success(Unit)
        }

        override suspend fun getByEventId(eventId: String) = DomainResult.Success(events.firstOrNull { it.eventId == eventId })
        override suspend fun getLatestEvent() = DomainResult.Success(events.lastOrNull())
        override suspend fun query(filter: AuditQueryFilter) =
            DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))
        override fun observeAll(): Flow<List<AuditEvent>> = flow
        override suspend fun count() = DomainResult.Success(events.size)
    }
}
