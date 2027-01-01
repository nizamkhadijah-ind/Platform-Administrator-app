package com.sumberbarokah.adminapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingAction
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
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
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeleteRejectedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.GetDeviceDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.ObserveDevicesUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RecoverRevokedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RejectDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RevokeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.SuspendDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import com.sumberbarokah.adminapp.feature.devices.DevicesScreen
import com.sumberbarokah.adminapp.feature.devices.DevicesViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DevicesScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_736_000_100_000L

    @Test
    fun pendingDevice_canBeRejectedWithPin_thenDeletedSafelyWithConfirmation_updatingListAndSelection() {
        val harness = DevicesUiHarness()
        val pendingDevice = harness.seedDevice(
            internalId = "dev-int-pending-1",
            deviceId = "pos-ui-reject-01",
            label = "Kasir Baru Reject",
            status = DeviceStatus.PENDING,
        )
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                DevicesScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Chip filter Ditolak tersedia
        composeRule.onNodeWithTag("devices_filter_status_${DeviceStatus.REJECTED.name}").performScrollTo().assertIsDisplayed()

        // Pilih perangkat PENDING -> tampil Otorisasi & Tolak; tombol Pulihkan & Hapus tidak muncul
        composeRule.onNodeWithTag("device_card_${pendingDevice.id}").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("device_action_authorize_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("device_action_reject_button").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("device_action_recover_button").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("device_action_delete_button").fetchSemanticsNodes().isEmpty())

        // Buka dialog Tolak -> masukkan alasan & PIN salah -> pesan kesalahan bahasa Indonesia muncul
        composeRule.onNodeWithTag("device_action_reject_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("device_action_reason_input").performTextInput("Perangkat salah outlet")
        composeRule.onNodeWithTag("device_action_pin_input").performTextInput("999999")
        composeRule.onNodeWithTag("device_action_confirm_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("device_action_error_text").assertTextContains("PIN salah", substring = true)

        // Masukkan PIN benar -> status berubah menjadi REJECTED (Ditolak)
        composeRule.onNodeWithTag("device_action_pin_input").performTextInput("246810")
        composeRule.onNodeWithTag("device_action_confirm_button").performClick()
        composeRule.waitForIdle()

        assertEquals(DeviceStatus.REJECTED, harness.deviceRepo.devicesFlow.value[pendingDevice.id]?.status)
        composeRule.mainClock.advanceTimeBy(5_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("device_rejected_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("device_action_delete_button").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("device_action_authorize_button").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("device_action_recover_button").fetchSemanticsNodes().isEmpty())

        // Buka dialog Hapus Perangkat -> kartu peringatan ruang lingkup tampil -> konfirmasi hapus
        composeRule.onNodeWithTag("device_action_delete_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("device_delete_confirm_card").performScrollTo().assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("device_delete_confirm_card") and hasAnyDescendant(hasText("Toko Parfum Melati", substring = true)),
        ).assertExists()
        composeRule.onNode(
            hasTestTag("device_delete_confirm_card") and hasAnyDescendant(hasText("Hanya perangkat berstatus REJECTED", substring = true)),
        ).assertExists()
        composeRule.onNodeWithTag("device_action_reason_input").performScrollTo().performTextInput("Hapus agar bisa daftar ulang")
        composeRule.onNodeWithTag("device_action_pin_input").performScrollTo().performTextInput("246810")
        composeRule.onNodeWithTag("device_action_confirm_button").performClick()
        composeRule.waitForIdle()

        // Rekaman terhapus, seleksi dibersihkan, snackbar sukses tampil, daftar & detail tidak crash
        assertNull(harness.deviceRepo.devicesFlow.value[pendingDevice.id])
        assertNull(viewModel.uiState.value.selectedDeviceInternalId)
        composeRule.onNodeWithText("berhasil dihapus", substring = true).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(5_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("devices_empty_state").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("device_card_${pendingDevice.id}").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("device_detail_content").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("pos-ui-reject-01", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun revokedDevice_showsRecoverButtonAndIdentityCard_andRecoversToActivePreservingHistory() {
        val harness = DevicesUiHarness()
        val revokedDevice = harness.seedDevice(
            internalId = "dev-int-revoked-1",
            deviceId = "pos-ui-rev-01",
            label = "Kasir Dicabut",
            status = DeviceStatus.REVOKED,
            revokedAt = nowMs - 60_000L,
        )
        harness.seedHistory(
            DeviceBindingHistory(
                id = "hist-rev-1",
                deviceIdRef = revokedDevice.id,
                relatedDeviceIdRef = null,
                action = DeviceBindingAction.REVOKED,
                previousStatus = DeviceStatus.ACTIVE,
                newStatus = DeviceStatus.REVOKED,
                reason = "Pencabutan awal untuk audit",
                occurredAt = nowMs - 60_000L,
                auditId = null,
            ),
        )
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                DevicesScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("device_card_${revokedDevice.id}").performClick()
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithTag("device_revoked_immutable_banner").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("device_revoked_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("device_action_recover_button").assertIsDisplayed().assertIsEnabled()
        assertTrue(composeRule.onAllNodesWithTag("device_recovery_blocker_note").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("device_action_delete_button").fetchSemanticsNodes().isEmpty())

        // Buka dialog Pulihkan Perangkat -> tampil kartu identitas -> konfirmasi PIN
        composeRule.onNodeWithTag("device_action_recover_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("device_recover_identity_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("device_action_reason_input").performScrollTo().performTextInput("Audit selesai, pulihkan kasir")
        composeRule.onNodeWithTag("device_action_pin_input").performScrollTo().performTextInput("246810")
        composeRule.onNodeWithTag("device_action_confirm_button").performClick()
        composeRule.waitForIdle()

        val updated = harness.deviceRepo.devicesFlow.value[revokedDevice.id]!!
        assertEquals(DeviceStatus.ACTIVE, updated.status)
        assertEquals("pos-ui-rev-01", updated.deviceId)
        assertEquals(revokedDevice.revokedAt, updated.revokedAt)
        val histories = harness.deviceRepo.historiesFlow.value.filter { it.deviceIdRef == revokedDevice.id }
        assertEquals(2, histories.size)
        assertTrue(histories.any { it.action == DeviceBindingAction.REVOKED })
        assertTrue(histories.any { it.action == DeviceBindingAction.REACTIVATED })
    }

    @Test
    fun revokedDevice_whenQuotaFull_showsDisabledRecoverButtonAndDisplaysIndonesianBlockerMessage() {
        val harness = DevicesUiHarness(maxDevices = 1)
        harness.seedDevice(
            internalId = "dev-active-1",
            deviceId = "pos-active-slot-1",
            label = "Kasir Aktif",
            status = DeviceStatus.ACTIVE,
        )
        val revokedDevice = harness.seedDevice(
            internalId = "dev-rev-blocked",
            deviceId = "pos-rev-blocked-1",
            label = "Kasir Terblokir Kuota",
            status = DeviceStatus.REVOKED,
            revokedAt = nowMs - 30_000L,
        )
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                DevicesScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("device_card_${revokedDevice.id}").performClick()
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithTag("device_revoked_immutable_banner").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("device_revoked_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("device_action_recover_button").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("device_recovery_blocker_note").assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("device_recovery_blocker_note") and hasAnyDescendant(hasText("max_devices", substring = true)),
        ).assertExists()
    }

    @Test
    fun revokedDevice_onNarrowPhoneScreen_showsRecoverActionAndBlockerWithoutScrolling() {
        val harness = DevicesUiHarness(maxDevices = 1)
        harness.seedDevice(
            internalId = "dev-active-narrow",
            deviceId = "pos-active-narrow-1",
            label = "Kasir Aktif",
            status = DeviceStatus.ACTIVE,
        )
        val revokedDevice = harness.seedDevice(
            internalId = "dev-rev-narrow",
            deviceId = "pos-rev-narrow-1",
            label = "Kasir Sempit Dicabut",
            status = DeviceStatus.REVOKED,
            revokedAt = nowMs - 30_000L,
        )
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    DevicesScreen(
                        viewModel = viewModel,
                        onNavigateBack = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("device_card_${revokedDevice.id}").performClick()
        composeRule.waitForIdle()

        // Pada layar HP sempit (360x640), banner, tombol Pulihkan Perangkat, dan alasan penghalang terlihat langsung tanpa scroll jauh
        composeRule.onNodeWithTag("device_revoked_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("device_action_recover_button").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("device_recovery_blocker_note").assertIsDisplayed()
    }

    @Test
    fun rejectedDevice_whenBlockedByLicense_showsDisabledDeleteButtonAndBlockerMessage() {
        val harness = DevicesUiHarness(licenseCountPerDevice = 2)
        val rejectedDevice = harness.seedDevice(
            internalId = "dev-rej-blocked",
            deviceId = "pos-rej-blocked-1",
            label = "Kasir Ditolak Berlisensi",
            status = DeviceStatus.REJECTED,
        )
        val viewModel = harness.createViewModel()

        composeRule.setContent {
            AdminAppTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    DevicesScreen(
                        viewModel = viewModel,
                        onNavigateBack = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("device_card_${rejectedDevice.id}").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("device_rejected_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("device_action_delete_button").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("device_delete_blocker_note").assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("device_delete_blocker_note") and hasAnyDescendant(hasText("rekaman lisensi", substring = true)),
        ).assertExists()
    }

    private inner class DevicesUiHarness(
        maxDevices: Int = 2,
        private val licenseCountPerDevice: Int = 0,
    ) {
        private val pinPolicy = PinSecurityPolicy()
        private val product = Product(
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
        )
        private val tenant = Tenant(
            id = "cbid-ui-1",
            tenantId = "tenant-ui-1",
            productId = PlatformProductIds.POS_PARFUM,
            customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
            displayName = "Toko Parfum Melati",
            ownerName = "Ibu Melati",
            contactPhone = null,
            email = null,
            businessReference = null,
            status = TenantStatus.ACTIVE,
            notes = null,
            createdAt = nowMs,
            updatedAt = nowMs,
        )
        private val plan = Plan(
            id = "plan-ui-1",
            planId = "POS_PRO_UI",
            productId = PlatformProductIds.POS_PARFUM,
            name = "POS Pro",
            priceAmount = 150_000L,
            currency = "IDR",
            durationDays = 30,
            planType = PlanType.SUBSCRIPTION,
            status = PlanStatus.ACTIVE,
            graceDays = 7,
            maxDevices = maxDevices,
            createdAt = nowMs,
            updatedAt = nowMs,
        )
        private val sub = Subscription(
            id = "sub-ui-1",
            subscriptionId = "SUB-UI-1",
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = tenant.tenantId,
            planIdRef = plan.id,
            status = SubscriptionStatus.ACTIVE,
            startedAt = nowMs - 86_400_000L,
            validUntil = nowMs + 86_400_000L * 30L,
            graceUntil = nowMs + 86_400_000L * 37L,
            autoRenew = false,
            source = SubscriptionSource.MANUAL_PAYMENT,
            createdAt = nowMs,
            updatedAt = nowMs,
        )

        val productRepo = object : ProductRepository {
            private val flow = MutableStateFlow(listOf(product))
            override suspend fun create(product: Product) = DomainResult.Success(Unit)
            override suspend fun insertIgnore(product: Product) = DomainResult.Success(true)
            override suspend fun update(product: Product) = DomainResult.Success(Unit)
            override suspend fun deleteById(id: String) = DomainResult.Success(false)
            override suspend fun getById(id: String) = DomainResult.Success(product.takeIf { it.id == id })
            override suspend fun getByProductId(productId: String) = DomainResult.Success(product.takeIf { it.productId == productId })
            override fun observeByProductId(productId: String) = flow.map { it.firstOrNull() }
            override fun observeAll(): Flow<List<Product>> = flow
            override suspend fun count() = DomainResult.Success(1)
            override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts(0, 0, 0, 0))
        }

        val tenantRepo = object : TenantRepository {
            private val flow = MutableStateFlow(listOf(tenant))
            override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit)
            override suspend fun insertIgnore(tenant: Tenant) = DomainResult.Success(true)
            override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit)
            override suspend fun getById(id: String) = DomainResult.Success(tenant.takeIf { it.id == id })
            override suspend fun getByTenantId(tenantId: String) = DomainResult.Success(tenant.takeIf { it.tenantId == tenantId })
            override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
                DomainResult.Success(tenant.takeIf { it.productId == productId && it.tenantId == tenantId })
            override fun observeById(id: String) = flow.map { it.firstOrNull { t -> t.id == id } }
            override fun observeAll() = flow
            override suspend fun count() = DomainResult.Success(1)
            override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts(0, 0, 0, 0, 0))
        }

        val deviceRepo = FakeUiDeviceRepo()
        val planRepo = object : PlanRepository {
            override suspend fun createPlan(plan: Plan) = DomainResult.Success(Unit)
            override suspend fun getById(id: String) = DomainResult.Success(plan.takeIf { it.id == id })
            override suspend fun getByPlanId(planId: String) = DomainResult.Success(plan.takeIf { it.planId == planId })
            override fun observeAllPlans() = MutableStateFlow(listOf(plan))
            override suspend fun countPlans() = DomainResult.Success(1)
            override suspend fun addEntitlement(entitlement: PlanEntitlement) = DomainResult.Success(Unit)
            override suspend fun getEntitlementById(id: String) = DomainResult.Success(null)
            override suspend fun getEntitlementsByPlan(planIdRef: String) = DomainResult.Success(emptyList<PlanEntitlement>())
            override fun observeEntitlementsByPlan(planIdRef: String) = MutableStateFlow(emptyList<PlanEntitlement>())
            override suspend fun countEntitlements() = DomainResult.Success(0)
        }
        val subRepo = object : SubscriptionRepository {
            override suspend fun create(subscription: Subscription) = DomainResult.Success(Unit)
            override suspend fun getBySubscriptionId(subscriptionId: String) = DomainResult.Success(sub.takeIf { it.subscriptionId == subscriptionId })
            override suspend fun getByProductAndTenant(productId: String, tenantId: String) =
                DomainResult.Success(listOfNotNull(sub.takeIf { it.productId == productId && it.tenantId == tenantId }))
            override fun observeAll() = MutableStateFlow(listOf(sub))
            override suspend fun count() = DomainResult.Success(1)
        }
        val licenseRepo = object : LicenseRepository {
            override suspend fun recordLicense(license: LicenseRecord) = DomainResult.Success(Unit)
            override suspend fun getLicenseById(id: String) = DomainResult.Success(null)
            override suspend fun getByLicenseId(licenseId: String) = DomainResult.Success(null)
            override suspend fun getMaxSequenceForBinding(productId: String, tenantId: String, deviceIdRef: String) = DomainResult.Success(0L)
            override fun observeAllLicenses() = MutableStateFlow(emptyList<LicenseRecord>())
            override suspend fun countLicenses() = DomainResult.Success(0)
            override suspend fun countLicensesForDevice(deviceIdRef: String) = DomainResult.Success(licenseCountPerDevice)
            override suspend fun recordIssuanceRequest(request: IssuanceRequest) = DomainResult.Success(Unit)
            override suspend fun getIssuanceRequest(productId: String, requestId: String) = DomainResult.Success(null)
            override fun observeAllIssuanceRequests() = MutableStateFlow(emptyList<IssuanceRequest>())
            override suspend fun countIssuanceRequests() = DomainResult.Success(0)
        }

        private val auditRepo = object : AuditRepository {
            private val events = MutableStateFlow(emptyList<AuditEvent>())
            override suspend fun append(event: AuditEvent) = DomainResult.Success(Unit).also {
                events.value = events.value + event
            }
            override suspend fun getByEventId(eventId: String) = DomainResult.Success(events.value.firstOrNull { it.eventId == eventId })
            override suspend fun getLatestEvent() = DomainResult.Success(events.value.lastOrNull())
            override suspend fun query(filter: AuditQueryFilter) = DomainResult.Success(AuditQueryPage(events.value, events.value.size, filter.page, filter.pageSize))
            override fun observeAll() = events
            override suspend fun count() = DomainResult.Success(events.value.size)
        }

        private val txRunner = object : TransactionRunner {
            override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> = block()
        }
        private val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs })
        private val secRepo = object : AdminSecurityStateRepository {
            private val hash = pinPolicy.createVerifier("246810".toCharArray())
            private var state = AdminSecurityState(
                pinVerifier = hash.verifier,
                pinSalt = hash.saltBase64,
                failedAttempts = 0,
                lockoutUntil = null,
                activeSigningKeyId = "adm-ui",
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = nowMs,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
            override suspend fun initialize(state: AdminSecurityState) = DomainResult.Success(Unit)
            override suspend fun update(state: AdminSecurityState) = DomainResult.Success(Unit).also { this.state = state }
            override suspend fun getSingleton() = DomainResult.Success(state)
            override fun observeSingleton() = MutableStateFlow(state)
            override suspend fun count() = DomainResult.Success(1)
        }

        fun seedDevice(
            internalId: String,
            deviceId: String,
            label: String,
            status: DeviceStatus,
            revokedAt: Long? = null,
        ): Device {
            val device = Device(
                id = internalId,
                deviceId = deviceId,
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenant.tenantId,
                deviceLabel = label,
                appVersion = "2.0.0",
                contractVersion = "v2",
                status = status,
                firstSeenAt = nowMs - 100_000L,
                authorizedAt = if (status == DeviceStatus.ACTIVE) nowMs - 50_000L else null,
                revokedAt = revokedAt,
                createdAt = nowMs - 100_000L,
                updatedAt = nowMs - 50_000L,
            )
            deviceRepo.devicesFlow.value = deviceRepo.devicesFlow.value + (device.id to device)
            return device
        }

        fun seedHistory(history: DeviceBindingHistory) {
            deviceRepo.historiesFlow.value = deviceRepo.historiesFlow.value + history
        }

        fun createViewModel(): DevicesViewModel {
            val unlockUc = UnlockAdministratorUseCase(secRepo, auditService, txRunner, pinPolicy, clockEpochMs = { nowMs })
            val verifyReauthUc = VerifyReauthenticationUseCase(unlockUc, pinPolicy)
            return DevicesViewModel(
                observeDevicesUseCase = ObserveDevicesUseCase(deviceRepo),
                observeProductsUseCase = ObserveProductsUseCase(productRepo),
                getDeviceDetailUseCase = GetDeviceDetailUseCase(
                    deviceRepo,
                    productRepo,
                    tenantRepo,
                    subRepo,
                    planRepo,
                    licenseRepo,
                    clockEpochMs = { nowMs },
                ),
                authorizeDeviceUseCase = AuthorizeDeviceUseCase(productRepo, tenantRepo, deviceRepo, subRepo, planRepo, auditService, txRunner, clockEpochMs = { nowMs }),
                suspendDeviceUseCase = SuspendDeviceUseCase(productRepo, tenantRepo, deviceRepo, auditService, txRunner, clockEpochMs = { nowMs }),
                rejectDeviceUseCase = RejectDeviceUseCase(productRepo, tenantRepo, deviceRepo, auditService, txRunner, clockEpochMs = { nowMs }),
                revokeDeviceUseCase = RevokeDeviceUseCase(productRepo, tenantRepo, deviceRepo, auditService, txRunner, clockEpochMs = { nowMs }),
                recoverRevokedDeviceUseCase = RecoverRevokedDeviceUseCase(productRepo, tenantRepo, deviceRepo, subRepo, planRepo, auditService, txRunner, clockEpochMs = { nowMs }),
                deleteRejectedDeviceUseCase = DeleteRejectedDeviceUseCase(deviceRepo, licenseRepo, auditService, txRunner, clockEpochMs = { nowMs }),
                transferDeviceUseCase = TransferDeviceUseCase(productRepo, tenantRepo, deviceRepo, subRepo, planRepo, auditService, txRunner, clockEpochMs = { nowMs }),
                verifyReauthenticationUseCase = verifyReauthUc,
                authManager = AdministratorAuthManager(),
            )
        }
    }

    private class FakeUiDeviceRepo : DeviceRepository {
        val devicesFlow = MutableStateFlow<Map<String, Device>>(emptyMap())
        val historiesFlow = MutableStateFlow<List<DeviceBindingHistory>>(emptyList())

        override suspend fun create(device: Device) = DomainResult.Success(Unit).also {
            devicesFlow.value = devicesFlow.value + (device.id to device)
        }
        override suspend fun insertIgnore(device: Device) = DomainResult.Success(true).also {
            devicesFlow.value = devicesFlow.value + (device.id to device)
        }
        override suspend fun update(device: Device) = DomainResult.Success(Unit).also {
            devicesFlow.value = devicesFlow.value + (device.id to device)
        }
        override suspend fun getById(id: String) = DomainResult.Success(devicesFlow.value[id])
        override suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String) =
            DomainResult.Success(devicesFlow.value.values.firstOrNull { it.productId == productId && it.tenantId == tenantId && it.deviceId == deviceId })
        override suspend fun getAllByDeviceId(deviceId: String) =
            DomainResult.Success(devicesFlow.value.values.filter { it.deviceId == deviceId })
        override suspend fun getByTenant(productId: String, tenantId: String) =
            DomainResult.Success(devicesFlow.value.values.filter { it.productId == productId && it.tenantId == tenantId })
        override suspend fun countActiveByBinding(productId: String, tenantId: String) =
            DomainResult.Success(devicesFlow.value.values.count { it.productId == productId && it.tenantId == tenantId && it.status == DeviceStatus.ACTIVE })
        override fun observeById(id: String) = devicesFlow.map { it[id] }
        override fun observeAll() = devicesFlow.map { it.values.toList() }
        override suspend fun count() = DomainResult.Success(devicesFlow.value.size)
        override suspend fun recordBindingHistory(history: DeviceBindingHistory) = DomainResult.Success(Unit).also {
            historiesFlow.value = historiesFlow.value + history
        }
        override suspend fun getBindingHistoryById(id: String) = DomainResult.Success(historiesFlow.value.firstOrNull { it.id == id })
        override suspend fun getBindingHistoryForDevice(deviceIdRef: String) =
            DomainResult.Success(historiesFlow.value.filter { it.deviceIdRef == deviceIdRef })
        override fun observeBindingHistoryForDevice(deviceIdRef: String) =
            historiesFlow.map { list -> list.filter { it.deviceIdRef == deviceIdRef } }
        override fun observeAllBindingHistory() = historiesFlow
        override suspend fun countBindingHistory() = DomainResult.Success(historiesFlow.value.size)
        override suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String) =
            DomainResult.Success(historiesFlow.value.count { it.relatedDeviceIdRef == deviceIdRef && it.deviceIdRef != deviceIdRef })
        override suspend fun deleteOwnBindingHistory(deviceIdRef: String): DomainResult<Int> {
            val count = historiesFlow.value.count { it.deviceIdRef == deviceIdRef }
            historiesFlow.value = historiesFlow.value.filterNot { it.deviceIdRef == deviceIdRef }
            return DomainResult.Success(count)
        }
        override suspend fun deleteById(id: String): DomainResult<Unit> {
            if (!devicesFlow.value.containsKey(id)) {
                return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "missing"))
            }
            devicesFlow.value = devicesFlow.value - id
            return DomainResult.Success(Unit)
        }
    }
}
