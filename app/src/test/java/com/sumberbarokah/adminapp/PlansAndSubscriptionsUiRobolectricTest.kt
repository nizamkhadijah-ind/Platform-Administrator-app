package com.sumberbarokah.adminapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.sumberbarokah.adminapp.core.ui.theme.AdminAppTheme
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanRelatedCounts
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.plan.CreatePlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.DeleteUnusedPlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.GetPlanDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.ManagePlanEntitlementsUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.ObservePlansUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.SetPlanStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ActivateSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ChangeSubscriptionPlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.EvaluateSubscriptionStatusesUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.GetSubscriptionDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ObserveSubscriptionsUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.TransitionSubscriptionStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.ObserveTenantsUseCase
import com.sumberbarokah.adminapp.feature.plans.PlansScreen
import com.sumberbarokah.adminapp.feature.plans.PlansViewModel
import com.sumberbarokah.adminapp.feature.subscriptions.SubscriptionsScreen
import com.sumberbarokah.adminapp.feature.subscriptions.SubscriptionsViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlansAndSubscriptionsUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_735_000_000_000L

    private class UiFakeStore(private val nowMs: Long) {
        private val seq = AtomicInteger(1)
        fun nextId(): String = "ui-id-${seq.getAndIncrement()}"

        val productsFlow = MutableStateFlow(
            listOf(
                Product(
                    id = "prod-1",
                    productId = PlatformProductIds.POS_PARFUM,
                    name = "POS Parfum",
                    applicationId = "com.sumberbarokah.pos",
                    androidNamespace = "com.sumberbarokah.pos",
                    currentContractVersion = "1.0",
                    adapterKey = "pos_v1",
                    integrationStatus = IntegrationStatus.ENABLED,
                    status = ProductStatus.ACTIVE,
                    createdAt = nowMs,
                    updatedAt = nowMs,
                ),
            ),
        )
        val tenantsFlow = MutableStateFlow(
            listOf(
                Tenant(
                    id = "t-1",
                    tenantId = "tenant-pos-ui",
                    productId = PlatformProductIds.POS_PARFUM,
                    customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                    displayName = "Toko UI POS",
                    ownerName = "Budi",
                    contactPhone = null,
                    email = null,
                    businessReference = null,
                    status = TenantStatus.ACTIVE,
                    notes = null,
                    createdAt = nowMs,
                    updatedAt = nowMs,
                ),
            ),
        )
        val plans = mutableMapOf<String, Plan>()
        val entitlements = mutableMapOf<String, PlanEntitlement>()
        val subscriptions = mutableMapOf<String, Subscription>()
        val audits = mutableListOf<AuditEvent>()
        val plansFlow = MutableStateFlow<List<Plan>>(emptyList())
        val subsFlow = MutableStateFlow<List<Subscription>>(emptyList())

        val productRepo = object : ProductRepository {
            override suspend fun create(product: Product): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun insertIgnore(product: Product): DomainResult<Boolean> = DomainResult.Success(false)
            override suspend fun update(product: Product): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun deleteById(id: String): DomainResult<Boolean> = DomainResult.Success(false)
            override suspend fun getByProductId(productId: String): DomainResult<Product?> =
                DomainResult.Success(productsFlow.value.firstOrNull { it.productId == productId })
            override suspend fun getById(id: String): DomainResult<Product?> =
                DomainResult.Success(productsFlow.value.firstOrNull { it.id == id })
            override fun observeByProductId(productId: String): Flow<Product?> =
                productsFlow.map { it.firstOrNull { p -> p.productId == productId } }
            override fun observeAll(): Flow<List<Product>> = productsFlow
            override suspend fun count(): DomainResult<Int> = DomainResult.Success(productsFlow.value.size)
            override suspend fun getRelatedCounts(productId: String): DomainResult<ProductRelatedCounts> =
                DomainResult.Success(ProductRelatedCounts())
        }
        val tenantRepo = object : TenantRepository {
            override suspend fun create(tenant: Tenant): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun insertIgnore(tenant: Tenant): DomainResult<Boolean> = DomainResult.Success(false)
            override suspend fun update(tenant: Tenant): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun getByTenantId(tenantId: String): DomainResult<Tenant?> =
                DomainResult.Success(tenantsFlow.value.firstOrNull { it.tenantId == tenantId })
            override suspend fun getByProductAndTenantId(productId: String, tenantId: String): DomainResult<Tenant?> =
                DomainResult.Success(tenantsFlow.value.firstOrNull { it.productId == productId && it.tenantId == tenantId })
            override suspend fun getById(id: String): DomainResult<Tenant?> =
                DomainResult.Success(tenantsFlow.value.firstOrNull { it.id == id })
            override fun observeById(id: String): Flow<Tenant?> =
                tenantsFlow.map { it.firstOrNull { t -> t.id == id } }
            override fun observeAll(): Flow<List<Tenant>> = tenantsFlow
            override suspend fun count(): DomainResult<Int> = DomainResult.Success(tenantsFlow.value.size)
            override suspend fun getRelatedCounts(tenantId: String): DomainResult<TenantRelatedCounts> =
                DomainResult.Success(TenantRelatedCounts())
        }
        val planRepo = object : PlanRepository {
            override suspend fun createPlan(plan: Plan): DomainResult<Unit> {
                if (plans.values.any { it.planId == plan.planId }) {
                    return DomainResult.Failure(DomainError(DomainErrorCode.CONFLICT, "Duplikat", "planId"))
                }
                plans[plan.id] = plan
                plansFlow.value = plans.values.toList()
                return DomainResult.Success(Unit)
            }
            override suspend fun updatePlan(plan: Plan): DomainResult<Unit> {
                plans[plan.id] = plan
                plansFlow.value = plans.values.toList()
                return DomainResult.Success(Unit)
            }
            override suspend fun deletePlan(id: String): DomainResult<Unit> {
                plans.remove(id)
                plansFlow.value = plans.values.toList()
                return DomainResult.Success(Unit)
            }
            override suspend fun getById(id: String): DomainResult<Plan?> = DomainResult.Success(plans[id])
            override suspend fun getByPlanId(planId: String): DomainResult<Plan?> =
                DomainResult.Success(plans.values.firstOrNull { it.planId == planId })
            override suspend fun getByProduct(productId: String): DomainResult<List<Plan>> =
                DomainResult.Success(plans.values.filter { it.productId == productId })
            override fun observeAllPlans(): Flow<List<Plan>> = plansFlow
            override fun observePlanById(id: String): Flow<Plan?> = plansFlow.map { it.firstOrNull { p -> p.id == id } }
            override suspend fun countPlans(): DomainResult<Int> = DomainResult.Success(plans.size)
            override suspend fun getRelatedCounts(planIdRef: String): DomainResult<PlanRelatedCounts> = DomainResult.Success(
                PlanRelatedCounts(
                    subscriptionsCount = subscriptions.values.count { it.planIdRef == planIdRef },
                    entitlementsCount = entitlements.values.count { it.planIdRef == planIdRef },
                ),
            )
            override suspend fun addEntitlement(entitlement: PlanEntitlement): DomainResult<Unit> {
                entitlements[entitlement.id] = entitlement
                return DomainResult.Success(Unit)
            }
            override suspend fun updateEntitlement(entitlement: PlanEntitlement): DomainResult<Unit> {
                entitlements[entitlement.id] = entitlement
                return DomainResult.Success(Unit)
            }
            override suspend fun deleteEntitlement(id: String): DomainResult<Unit> {
                entitlements.remove(id)
                return DomainResult.Success(Unit)
            }
            override suspend fun deleteEntitlementsByPlan(planIdRef: String): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun getEntitlementById(id: String): DomainResult<PlanEntitlement?> =
                DomainResult.Success(entitlements[id])
            override suspend fun getEntitlementsByPlan(planIdRef: String): DomainResult<List<PlanEntitlement>> =
                DomainResult.Success(entitlements.values.filter { it.planIdRef == planIdRef })
            override fun observeEntitlementsByPlan(planIdRef: String): Flow<List<PlanEntitlement>> =
                MutableStateFlow(entitlements.values.filter { it.planIdRef == planIdRef })
            override suspend fun countEntitlements(): DomainResult<Int> = DomainResult.Success(entitlements.size)
            override suspend fun getEntitlementByPlanAndKey(planIdRef: String, entitlementKey: String): DomainResult<PlanEntitlement?> =
                DomainResult.Success(entitlements.values.firstOrNull { it.planIdRef == planIdRef && it.entitlementKey == entitlementKey })
        }
        val subscriptionRepo = object : SubscriptionRepository {
            override suspend fun create(subscription: Subscription): DomainResult<Unit> {
                subscriptions[subscription.id] = subscription
                subsFlow.value = subscriptions.values.toList()
                return DomainResult.Success(Unit)
            }
            override suspend fun update(subscription: Subscription): DomainResult<Unit> {
                subscriptions[subscription.id] = subscription
                subsFlow.value = subscriptions.values.toList()
                return DomainResult.Success(Unit)
            }
            override suspend fun getById(id: String): DomainResult<Subscription?> = DomainResult.Success(subscriptions[id])
            override suspend fun getBySubscriptionId(subscriptionId: String): DomainResult<Subscription?> =
                DomainResult.Success(subscriptions.values.firstOrNull { it.subscriptionId == subscriptionId })
            override suspend fun getByProductAndTenant(productId: String, tenantId: String): DomainResult<List<Subscription>> =
                DomainResult.Success(subscriptions.values.filter { it.productId == productId && it.tenantId == tenantId })
            override suspend fun getAll(): DomainResult<List<Subscription>> =
                DomainResult.Success(subscriptions.values.toList())
            override fun observeAll(): Flow<List<Subscription>> = subsFlow
            override fun observeById(id: String): Flow<Subscription?> = subsFlow.map { it.firstOrNull { s -> s.id == id } }
            override suspend fun count(): DomainResult<Int> = DomainResult.Success(subscriptions.size)
        }
        val paymentRepo = object : PaymentRepository {
            override suspend fun recordPayment(payment: Payment): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun getByPaymentId(paymentId: String): DomainResult<Payment?> = DomainResult.Success(null)
            override fun observeAllPayments(): Flow<List<Payment>> = MutableStateFlow(emptyList())
            override suspend fun countPayments(): DomainResult<Int> = DomainResult.Success(0)
            override suspend fun createAllocation(allocation: PaymentAllocation): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun getAllocationById(id: String): DomainResult<PaymentAllocation?> = DomainResult.Success(null)
            override fun observeAllocationsByPayment(paymentIdRef: String): Flow<List<PaymentAllocation>> =
                MutableStateFlow(emptyList())
            override suspend fun countAllocations(): DomainResult<Int> = DomainResult.Success(0)
        }
        val auditRepo = object : AuditRepository {
            override suspend fun append(event: AuditEvent): DomainResult<Unit> {
                audits.add(event)
                return DomainResult.Success(Unit)
            }
            override suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?> = DomainResult.Success(null)
            override suspend fun getLatestEvent(): DomainResult<AuditEvent?> = DomainResult.Success(audits.lastOrNull())
            override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> {
                val filtered = audits.filter {
                    (filter.action == null || it.action == filter.action) &&
                        (filter.entityType == null || it.entityType == filter.entityType)
                }
                return DomainResult.Success(
                    AuditQueryPage(
                        items = filtered.drop(filter.page * filter.pageSize).take(filter.pageSize),
                        totalCount = filtered.size,
                        page = filter.page,
                        pageSize = filter.pageSize,
                    ),
                )
            }
            override fun observeAll(): Flow<List<AuditEvent>> = MutableStateFlow(audits.toList())
            override suspend fun count(): DomainResult<Int> = DomainResult.Success(audits.size)
        }
        val txRunner = object : TransactionRunner {
            override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> = block()
        }
        val auditService = DefaultAuditService(auditRepo, txRunner, { nowMs }, ::nextId)

        fun plansViewModel() = PlansViewModel(
            ObservePlansUseCase(planRepo),
            ObserveProductsUseCase(productRepo),
            GetPlanDetailUseCase(planRepo, productRepo),
            CreatePlanUseCase(productRepo, planRepo, auditService, { nowMs }, ::nextId),
            UpdatePlanUseCase(planRepo, auditService, { nowMs }),
            SetPlanStatusUseCase(planRepo, auditService, { nowMs }),
            DeleteUnusedPlanUseCase(planRepo, auditService),
            ManagePlanEntitlementsUseCase(planRepo, auditService, { nowMs }, ::nextId),
        )

        fun subscriptionsViewModel() = SubscriptionsViewModel(
            ObserveSubscriptionsUseCase(subscriptionRepo),
            ObserveProductsUseCase(productRepo),
            ObserveTenantsUseCase(tenantRepo),
            ObservePlansUseCase(planRepo),
            GetSubscriptionDetailUseCase(subscriptionRepo, productRepo, tenantRepo, planRepo),
            ActivateSubscriptionUseCase(productRepo, tenantRepo, planRepo, subscriptionRepo, paymentRepo, auditRepo, auditService, { nowMs }, ::nextId),
            RenewSubscriptionUseCase(tenantRepo, planRepo, subscriptionRepo, paymentRepo, auditRepo, auditService, { nowMs }),
            ChangeSubscriptionPlanUseCase(tenantRepo, planRepo, subscriptionRepo, auditService, { nowMs }),
            TransitionSubscriptionStatusUseCase(tenantRepo, subscriptionRepo, auditService, { nowMs }),
            EvaluateSubscriptionStatusesUseCase(subscriptionRepo, auditService, { nowMs }),
        )
    }

    @Test
    fun `plans screen shows empty state, creates plan, opens detail, and adds entitlement`() {
        val store = UiFakeStore(nowMs)
        val vm = store.plansViewModel()

        composeRule.setContent {
            AdminAppTheme {
                PlansScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("plans_empty_state").assertIsDisplayed()

        composeRule.onNodeWithTag("plans_add_fab").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("plan_form_plan_id_input").performTextInput("POS_UI_30D")
        composeRule.onNodeWithTag("plan_form_name_input").performTextInput("POS Bulanan UI")
        composeRule.onNodeWithTag("plan_form_submit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("plan_form_error_text").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("plan_form_price_input").performScrollTo().performTextInput("150000")
        composeRule.onNodeWithTag("plan_form_duration_input").performScrollTo().performTextInput("30")
        composeRule.onNodeWithTag("plan_form_max_devices_input").performScrollTo().performTextInput("3")
        composeRule.onNodeWithTag("plan_form_submit_button").performClick()
        composeRule.waitForIdle()

        assertTrue(store.plans.values.any { it.planId == "POS_UI_30D" && it.priceAmount == 150_000L })
        composeRule.onNodeWithTag("plan_detail_content").assertIsDisplayed()

        vm.clearFeedback()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("plan_add_entitlement_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("entitlement_key_input").performTextInput("max_devices")
        composeRule.onNodeWithTag("entitlement_value_input").performTextInput("3")
        composeRule.onNodeWithTag("entitlement_reason_input").performTextInput("Kuota awal UI")
        composeRule.onNodeWithTag("entitlement_submit_button").performClick()
        composeRule.waitForIdle()

        assertTrue(store.entitlements.values.any { it.entitlementKey == "max_devices" && it.entitlementValue == "3" })
    }

    @Test
    fun `subscriptions screen activates subscription with preview, renews, and transitions status`() {
        val store = UiFakeStore(nowMs)
        val plan = Plan(
            id = "plan-ui-1",
            planId = "POS_UI_PLAN",
            productId = PlatformProductIds.POS_PARFUM,
            name = "POS UI Plan",
            priceAmount = 150_000L,
            durationDays = 30,
            planType = com.sumberbarokah.adminapp.domain.model.PlanType.SUBSCRIPTION,
            status = com.sumberbarokah.adminapp.domain.model.PlanStatus.ACTIVE,
            graceDays = 10,
            maxDevices = 2,
            createdAt = nowMs,
            updatedAt = nowMs,
        )
        store.plans[plan.id] = plan
        store.plansFlow.value = listOf(plan)

        val vm = store.subscriptionsViewModel()

        composeRule.setContent {
            AdminAppTheme {
                SubscriptionsScreen(viewModel = vm, onNavigateBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("subscriptions_empty_state").assertIsDisplayed()

        composeRule.onNodeWithTag("subscriptions_add_fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activate_reason_input").performScrollTo().performTextInput("Aktivasi awal UI")
        composeRule.onNodeWithTag("activate_period_preview").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("activate_submit_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, store.subscriptions.size)
        val sub = store.subscriptions.values.first()
        assertEquals(SubscriptionStatus.ACTIVE, sub.status)

        vm.clearFeedback()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subscription_detail_content").assertIsDisplayed()
        composeRule.onNodeWithTag("subscription_renew_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("renew_period_preview").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("renew_reason_input").performScrollTo().performTextInput("Perpanjangan UI")
        composeRule.onNodeWithTag("renew_submit_button").performClick()
        composeRule.waitForIdle()

        assertEquals(SubscriptionStatus.ACTIVE, store.subscriptions[sub.id]?.status)

        vm.clearFeedback()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subscription_detail_content").performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subscription_transition_SUSPENDED").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transition_reason_input").performTextInput("Penangguhan uji UI")
        composeRule.onNodeWithTag("transition_confirm_button").performClick()
        composeRule.waitForIdle()

        assertEquals(SubscriptionStatus.SUSPENDED, store.subscriptions[sub.id]?.status)
    }
}
