package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanRelatedCounts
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
import com.sumberbarokah.adminapp.domain.usecase.plan.AddPlanEntitlementRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.CreatePlanRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.CreatePlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.DeleteUnusedPlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.ManagePlanEntitlementsUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.PlanAuditActions
import com.sumberbarokah.adminapp.domain.usecase.plan.RemovePlanEntitlementRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.SetPlanStatusRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.SetPlanStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanEntitlementRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanRequest
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ActivateSubscriptionRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.ActivateSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ChangeSubscriptionPlanRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.ChangeSubscriptionPlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.EvaluateSubscriptionStatusesUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewSubscriptionRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewalMode
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionActivationType
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionAuditActions
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionLifecyclePolicy
import com.sumberbarokah.adminapp.domain.usecase.subscription.TransitionSubscriptionStatusRequest
import com.sumberbarokah.adminapp.domain.usecase.subscription.TransitionSubscriptionStatusUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PlansAndSubscriptionsUnitTest {

    private class Harness(initialClockMs: Long = 1_735_000_000_000L) {
        var nowMs: Long = initialClockMs
        var failNextAuditAppend: Boolean = false
        var cancelNextAuditAppend: Boolean = false
        private val seq = AtomicInteger(1)
        fun nextId(): String = "id-${seq.getAndIncrement()}"

        val products = mutableMapOf<String, Product>()
        val tenants = mutableMapOf<String, Tenant>()
        val plans = mutableMapOf<String, Plan>()
        val entitlements = mutableMapOf<String, PlanEntitlement>()
        val subscriptions = mutableMapOf<String, Subscription>()
        val payments = mutableMapOf<String, Payment>()
        val audits = mutableListOf<AuditEvent>()
        var simulatedLicenseCountByPlanId: MutableMap<String, Int> = mutableMapOf()

        val plansFlow = MutableStateFlow<List<Plan>>(emptyList())
        val subsFlow = MutableStateFlow<List<Subscription>>(emptyList())

        val txRunner = object : TransactionRunner {
            override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
                val plansSnap = plans.toMap()
                val entsSnap = entitlements.toMap()
                val subsSnap = subscriptions.toMap()
                val auditsSnap = audits.toList()
                return try {
                    val result = block()
                    if (result is DomainResult.Failure) {
                        plans.clear(); plans.putAll(plansSnap)
                        entitlements.clear(); entitlements.putAll(entsSnap)
                        subscriptions.clear(); subscriptions.putAll(subsSnap)
                        audits.clear(); audits.addAll(auditsSnap)
                        plansFlow.value = plans.values.toList()
                        subsFlow.value = subscriptions.values.toList()
                    }
                    result
                } catch (e: Throwable) {
                    plans.clear(); plans.putAll(plansSnap)
                    entitlements.clear(); entitlements.putAll(entsSnap)
                    subscriptions.clear(); subscriptions.putAll(subsSnap)
                    audits.clear(); audits.addAll(auditsSnap)
                    plansFlow.value = plans.values.toList()
                    subsFlow.value = subscriptions.values.toList()
                    throw e
                }
            }
        }

        val productRepo = object : ProductRepository {
            override suspend fun create(product: Product): DomainResult<Unit> {
                products[product.productId] = product
                return DomainResult.Success(Unit)
            }
            override suspend fun insertIgnore(product: Product): DomainResult<Boolean> {
                if (products.containsKey(product.productId)) return DomainResult.Success(false)
                products[product.productId] = product
                return DomainResult.Success(true)
            }
            override suspend fun update(product: Product): DomainResult<Unit> {
                products[product.productId] = product
                return DomainResult.Success(Unit)
            }
            override suspend fun deleteById(id: String): DomainResult<Boolean> {
                val key = products.entries.firstOrNull { it.value.id == id }?.key ?: return DomainResult.Success(false)
                products.remove(key)
                return DomainResult.Success(true)
            }
            override suspend fun getByProductId(productId: String): DomainResult<Product?> =
                DomainResult.Success(products[productId])
            override suspend fun getById(id: String): DomainResult<Product?> =
                DomainResult.Success(products.values.firstOrNull { it.id == id })
            override fun observeByProductId(productId: String): Flow<Product?> =
                MutableStateFlow(products[productId])
            override fun observeAll(): Flow<List<Product>> = MutableStateFlow(products.values.toList())
            override suspend fun count(): DomainResult<Int> = DomainResult.Success(products.size)
            override suspend fun getRelatedCounts(productId: String): DomainResult<ProductRelatedCounts> =
                DomainResult.Success(ProductRelatedCounts())
        }

        val tenantRepo = object : TenantRepository {
            override suspend fun create(tenant: Tenant): DomainResult<Unit> {
                tenants[tenant.tenantId] = tenant
                return DomainResult.Success(Unit)
            }
            override suspend fun insertIgnore(tenant: Tenant): DomainResult<Boolean> {
                if (tenants.containsKey(tenant.tenantId)) return DomainResult.Success(false)
                tenants[tenant.tenantId] = tenant
                return DomainResult.Success(true)
            }
            override suspend fun update(tenant: Tenant): DomainResult<Unit> {
                tenants[tenant.tenantId] = tenant
                return DomainResult.Success(Unit)
            }
            override suspend fun getByTenantId(tenantId: String): DomainResult<Tenant?> =
                DomainResult.Success(tenants[tenantId])
            override suspend fun getByProductAndTenantId(productId: String, tenantId: String): DomainResult<Tenant?> =
                DomainResult.Success(tenants.values.firstOrNull { it.productId == productId && it.tenantId == tenantId })
            override suspend fun getById(id: String): DomainResult<Tenant?> =
                DomainResult.Success(tenants.values.firstOrNull { it.id == id })
            override fun observeById(id: String): Flow<Tenant?> =
                MutableStateFlow(tenants.values.firstOrNull { it.id == id })
            override fun observeAll(): Flow<List<Tenant>> = MutableStateFlow(tenants.values.toList())
            override suspend fun count(): DomainResult<Int> = DomainResult.Success(tenants.size)
            override suspend fun getRelatedCounts(tenantId: String): DomainResult<TenantRelatedCounts> =
                DomainResult.Success(TenantRelatedCounts())
        }

        val planRepo = object : PlanRepository {
            override suspend fun createPlan(plan: Plan): DomainResult<Unit> {
                if (plans.values.any { it.planId == plan.planId }) {
                    return DomainResult.Failure(DomainError(DomainErrorCode.CONFLICT, "Duplikat plan_id", "planId"))
                }
                plans[plan.id] = plan
                plansFlow.value = plans.values.toList()
                return DomainResult.Success(Unit)
            }
            override suspend fun updatePlan(plan: Plan): DomainResult<Unit> {
                if (!plans.containsKey(plan.id)) {
                    return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "Tidak ditemukan", "id"))
                }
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
            override fun observePlanById(id: String): Flow<Plan?> = plansFlow.map { list -> list.firstOrNull { it.id == id } }
            override suspend fun countPlans(): DomainResult<Int> = DomainResult.Success(plans.size)
            override suspend fun getRelatedCounts(planIdRef: String): DomainResult<PlanRelatedCounts> = DomainResult.Success(
                PlanRelatedCounts(
                    subscriptionsCount = subscriptions.values.count { it.planIdRef == planIdRef },
                    licenseRecordsCount = simulatedLicenseCountByPlanId[planIdRef] ?: 0,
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
            override suspend fun deleteEntitlementsByPlan(planIdRef: String): DomainResult<Unit> {
                entitlements.entries.removeAll { it.value.planIdRef == planIdRef }
                return DomainResult.Success(Unit)
            }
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
            override suspend fun getById(id: String): DomainResult<Subscription?> =
                DomainResult.Success(subscriptions[id])
            override suspend fun getBySubscriptionId(subscriptionId: String): DomainResult<Subscription?> =
                DomainResult.Success(subscriptions.values.firstOrNull { it.subscriptionId == subscriptionId })
            override suspend fun getByProductAndTenant(productId: String, tenantId: String): DomainResult<List<Subscription>> =
                DomainResult.Success(subscriptions.values.filter { it.productId == productId && it.tenantId == tenantId })
            override suspend fun getAll(): DomainResult<List<Subscription>> =
                DomainResult.Success(subscriptions.values.toList())
            override fun observeAll(): Flow<List<Subscription>> = subsFlow
            override fun observeById(id: String): Flow<Subscription?> = subsFlow.map { list -> list.firstOrNull { it.id == id } }
            override suspend fun count(): DomainResult<Int> = DomainResult.Success(subscriptions.size)
        }

        val paymentRepo = object : PaymentRepository {
            override suspend fun recordPayment(payment: Payment): DomainResult<Unit> {
                payments[payment.paymentId] = payment
                return DomainResult.Success(Unit)
            }
            override suspend fun getByPaymentId(paymentId: String): DomainResult<Payment?> =
                DomainResult.Success(payments[paymentId])
            override fun observeAllPayments(): Flow<List<Payment>> = MutableStateFlow(payments.values.toList())
            override suspend fun countPayments(): DomainResult<Int> = DomainResult.Success(payments.size)
            override suspend fun createAllocation(allocation: PaymentAllocation): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun getAllocationById(id: String): DomainResult<PaymentAllocation?> = DomainResult.Success(null)
            override fun observeAllocationsByPayment(paymentIdRef: String): Flow<List<PaymentAllocation>> =
                MutableStateFlow(emptyList())
            override suspend fun countAllocations(): DomainResult<Int> = DomainResult.Success(0)
        }

        val auditRepo = object : AuditRepository {
            override suspend fun append(event: AuditEvent): DomainResult<Unit> {
                if (cancelNextAuditAppend) {
                    cancelNextAuditAppend = false
                    throw CancellationException("simulated cancellation")
                }
                if (failNextAuditAppend) {
                    failNextAuditAppend = false
                    return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Audit storage error"))
                }
                audits.add(event)
                return DomainResult.Success(Unit)
            }
            override suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?> =
                DomainResult.Success(audits.firstOrNull { it.eventId == eventId })
            override suspend fun getLatestEvent(): DomainResult<AuditEvent?> =
                DomainResult.Success(audits.lastOrNull())
            override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> {
                val filtered = audits.filter { ev ->
                    (filter.action == null || ev.action == filter.action) &&
                        (filter.entityType == null || ev.entityType == filter.entityType) &&
                        (filter.entityId == null || ev.entityId == filter.entityId) &&
                        (filter.outcome == null || ev.outcome == filter.outcome)
                }
                val slice = filtered.drop(filter.page * filter.pageSize).take(filter.pageSize)
                return DomainResult.Success(
                    AuditQueryPage(
                        items = slice,
                        totalCount = filtered.size,
                        page = filter.page,
                        pageSize = filter.pageSize,
                    ),
                )
            }
            override fun observeAll(): Flow<List<AuditEvent>> = MutableStateFlow(audits.toList())
            override suspend fun count(): DomainResult<Int> = DomainResult.Success(audits.size)
        }

        val auditService = DefaultAuditService(auditRepo, txRunner, { nowMs }, ::nextId)

        val createPlan = CreatePlanUseCase(productRepo, planRepo, auditService, { nowMs }, ::nextId)
        val updatePlan = UpdatePlanUseCase(planRepo, auditService, { nowMs })
        val setPlanStatus = SetPlanStatusUseCase(planRepo, auditService, { nowMs })
        val deleteUnusedPlan = DeleteUnusedPlanUseCase(planRepo, auditService)
        val manageEntitlements = ManagePlanEntitlementsUseCase(planRepo, auditService, { nowMs }, ::nextId)

        val activateSub = ActivateSubscriptionUseCase(productRepo, tenantRepo, planRepo, subscriptionRepo, paymentRepo, auditRepo, auditService, { nowMs }, ::nextId)
        val renewSub = RenewSubscriptionUseCase(tenantRepo, planRepo, subscriptionRepo, paymentRepo, auditRepo, auditService, { nowMs })
        val changePlan = ChangeSubscriptionPlanUseCase(tenantRepo, planRepo, subscriptionRepo, auditService, { nowMs })
        val transitionStatus = TransitionSubscriptionStatusUseCase(tenantRepo, subscriptionRepo, auditService, { nowMs })
        val evaluateStatuses = EvaluateSubscriptionStatusesUseCase(subscriptionRepo, auditService, { nowMs })

        init {
            products[PlatformProductIds.POS_PARFUM] = Product(
                id = "prod-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum",
                applicationId = "com.sumberbarokah.pos",
                androidNamespace = "com.sumberbarokah.pos",
                currentContractVersion = "1.0",
                adapterKey = "pos_parfum_v1",
                integrationStatus = IntegrationStatus.ENABLED,
                status = ProductStatus.ACTIVE,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
            products[PlatformProductIds.LAUNDRY_MANAGEMENT] = Product(
                id = "prod-laundry",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                name = "Laundry Management",
                applicationId = "com.sumberbarokah.laundry",
                androidNamespace = "com.sumberbarokah.laundry",
                currentContractVersion = "1.0",
                adapterKey = "laundry_v1",
                integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
                status = ProductStatus.ACTIVE,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
            tenants["t-pos"] = Tenant(
                id = "t-pos-int",
                tenantId = "t-pos",
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Toko Parfum Maju",
                ownerName = "Budi",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
            tenants["t-laundry-saas"] = Tenant(
                id = "t-laundry-saas-int",
                tenantId = "t-laundry-saas",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Laundry Bersih SaaS",
                ownerName = "Siti",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
            tenants["t-laundry-credit"] = Tenant(
                id = "t-laundry-credit-int",
                tenantId = "t-laundry-credit",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                customerModel = CustomerModel.PERFUME_PARTNER_CREDIT,
                displayName = "Mitra Parfum Kredit",
                ownerName = "Andi",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
            tenants["t-na"] = Tenant(
                id = "t-na-int",
                tenantId = "t-na",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                customerModel = CustomerModel.NOT_APPLICABLE,
                displayName = "Tenant Belum Berlaku",
                ownerName = null,
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
        }
    }

    @Test
    fun `plan CRUD validation enforces unique code, demo price zero, positive duration and devices`() = runTest {
        val h = Harness()

        // Invalid DEMO with non-zero price
        val badDemo = h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_DEMO_BAD",
                name = "Demo Berbayar",
                priceAmount = 50_000L,
                durationDays = 14,
                planType = PlanType.DEMO,
                graceDays = 0,
                maxDevices = 1,
            ),
        )
        assertTrue(badDemo is DomainResult.Failure)

        // Invalid currency
        val badCurrency = h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_BAD_CUR",
                name = "Bad Cur",
                priceAmount = 100_000L,
                currency = "RUPIAH",
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 7,
                maxDevices = 2,
            ),
        )
        assertTrue(badCurrency is DomainResult.Failure)

        // Negative grace & zero maxDevices
        val badGrace = h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_BAD_GRACE",
                name = "Bad Grace",
                priceAmount = 100_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = -1,
                maxDevices = 2,
            ),
        )
        assertTrue(badGrace is DomainResult.Failure)

        val badDevices = h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_BAD_DEV",
                name = "Bad Dev",
                priceAmount = 100_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 5,
                maxDevices = 0,
            ),
        )
        assertTrue(badDevices is DomainResult.Failure)

        // Valid plan creation
        val created = h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_PRO_MONTHLY",
                name = "POS Pro Bulanan",
                priceAmount = 150_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 30,
                maxDevices = 3,
                initialEntitlements = listOf("offline_mode" to "true"),
            ),
        ) as DomainResult.Success
        val plan = created.value

        // Duplicate plan_id rejected
        val dup = h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_PRO_MONTHLY",
                name = "Duplikat",
                priceAmount = 150_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 30,
                maxDevices = 3,
            ),
        )
        assertTrue(dup is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, (dup as DomainResult.Failure).error.code)

        // Update records before/after audit
        val updated = h.updatePlan(
            UpdatePlanRequest(
                id = plan.id,
                name = "POS Pro Bulanan Plus",
                priceAmount = 175_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 14,
                maxDevices = 5,
                reason = "Penyesuaian harga tahunan",
            ),
        )
        assertTrue(updated is DomainResult.Success)
        val updateAudit = h.audits.last { it.action == PlanAuditActions.PLAN_UPDATED }
        assertTrue(updateAudit.metadataJson.contains("150000"))
        assertTrue(updateAudit.metadataJson.contains("175000"))

        // Entitlement case-insensitive uniqueness and max_devices validation
        val dupEnt = h.manageEntitlements.add(
            AddPlanEntitlementRequest(plan.id, "OFFLINE_MODE", "false", "Duplikat key"),
        )
        assertTrue(dupEnt is DomainResult.Failure)

        val badMaxDevEnt = h.manageEntitlements.add(
            AddPlanEntitlementRequest(plan.id, "max_devices", "abc", "Salah tipe"),
        )
        assertTrue(badMaxDevEnt is DomainResult.Failure)

        val addedMaxDev = h.manageEntitlements.add(
            AddPlanEntitlementRequest(plan.id, "max_devices", "5", "Batas perangkat"),
        ) as DomainResult.Success
        val editedEnt = h.manageEntitlements.update(
            UpdatePlanEntitlementRequest(addedMaxDev.value.id, "8", "Naik kuota"),
        )
        assertTrue(editedEnt is DomainResult.Success)
        val removedEnt = h.manageEntitlements.remove(
            RemovePlanEntitlementRequest(addedMaxDev.value.id, "Hapus batas tambahan"),
        )
        assertTrue(removedEnt is DomainResult.Success)

        // Delete unused plan succeeds and records audit
        val deleted = h.deleteUnusedPlan(plan.id, "Pembersihan paket uji")
        assertTrue(deleted is DomainResult.Success)
        assertNull(h.plans[plan.id])
        assertTrue(h.audits.any { it.action == PlanAuditActions.PLAN_DELETED })
    }

    @Test
    fun `in-use plan cannot be deleted, can be deactivated, and inactive plan is blocked for activation and renewal`() = runTest {
        val h = Harness()
        val plan = (h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_STD",
                name = "POS Standard",
                priceAmount = 100_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 30,
                maxDevices = 2,
            ),
        ) as DomainResult.Success).value

        val sub = (h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-act-1",
                tenantId = "t-pos",
                planIdRef = plan.id,
                activationType = SubscriptionActivationType.ADMIN_ADJUSTMENT,
                reason = "Aktivasi awal",
            ),
        ) as DomainResult.Success).value.subscription

        // Deletion blocked when referenced by subscription
        val deleteAttempt = h.deleteUnusedPlan(plan.id, "Coba hapus paket terpakai")
        assertTrue(deleteAttempt is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, (deleteAttempt as DomainResult.Failure).error.code)
        assertNotNull(h.plans[plan.id])

        // Deactivation succeeds
        val deactivate = h.setPlanStatus(SetPlanStatusRequest(plan.id, PlanStatus.INACTIVE, "Arsip paket"))
        assertTrue(deactivate is DomainResult.Success)

        // New activation and renewal with inactive plan are rejected
        val newAct = h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-act-2",
                tenantId = "t-pos",
                planIdRef = plan.id,
                activationType = SubscriptionActivationType.ADMIN_ADJUSTMENT,
                reason = "Coba aktifkan paket nonaktif",
            ),
        )
        assertTrue(newAct is DomainResult.Failure)

        val renewInactive = h.renewSub(
            RenewSubscriptionRequest(
                operationId = "op-ren-inactive",
                subscriptionInternalId = sub.id,
                planIdRef = plan.id,
                source = SubscriptionSource.ADMIN_ADJUSTMENT,
                reason = "Coba perpanjang dengan paket nonaktif",
            ),
        )
        assertTrue(renewInactive is DomainResult.Failure)
    }

    @Test
    fun `customer model separation blocks PERFUME_PARTNER_CREDIT and NOT_APPLICABLE across all subscription operations`() = runTest {
        val h = Harness()
        val laundryPlan = (h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                planId = "LAUNDRY_STD_30D",
                name = "Laundry Standard",
                priceAmount = 200_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 5,
                maxDevices = 2,
            ),
        ) as DomainResult.Success).value

        // STANDARD_SUBSCRIPTION Laundry tenant succeeds
        val allowed = h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-laundry-saas",
                tenantId = "t-laundry-saas",
                planIdRef = laundryPlan.id,
                activationType = SubscriptionActivationType.ADMIN_ADJUSTMENT,
                reason = "Laundry SaaS valid",
            ),
        )
        assertTrue(allowed is DomainResult.Success)

        // PERFUME_PARTNER_CREDIT blocked on activate
        val creditBlocked = h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-laundry-credit",
                tenantId = "t-laundry-credit",
                planIdRef = laundryPlan.id,
                activationType = SubscriptionActivationType.ADMIN_ADJUSTMENT,
                reason = "Seharusnya ditolak",
            ),
        )
        assertTrue(creditBlocked is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (creditBlocked as DomainResult.Failure).error.code)

        // NOT_APPLICABLE blocked on activate
        val naBlocked = h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-laundry-na",
                tenantId = "t-na",
                planIdRef = laundryPlan.id,
                activationType = SubscriptionActivationType.ADMIN_ADJUSTMENT,
                reason = "Seharusnya ditolak",
            ),
        )
        assertTrue(naBlocked is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (naBlocked as DomainResult.Failure).error.code)

        // Seed corrupted credit-tenant subscription directly and verify renew, change plan, transition all reject
        val corruptSub = Subscription(
            id = "sub-corrupt",
            subscriptionId = "SUB-CORRUPT",
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            tenantId = "t-laundry-credit",
            planIdRef = laundryPlan.id,
            status = SubscriptionStatus.ACTIVE,
            startedAt = h.nowMs,
            validUntil = h.nowMs + 30 * SubscriptionLifecyclePolicy.MILLIS_PER_DAY,
            graceUntil = null,
            source = SubscriptionSource.ADMIN_ADJUSTMENT,
            createdAt = h.nowMs,
            updatedAt = h.nowMs,
        )
        h.subscriptions[corruptSub.id] = corruptSub

        assertTrue(
            h.renewSub(
                RenewSubscriptionRequest(
                    operationId = "op-corrupt-ren",
                    subscriptionInternalId = corruptSub.id,
                    planIdRef = laundryPlan.id,
                    source = SubscriptionSource.ADMIN_ADJUSTMENT,
                    reason = "Tolak kredit",
                ),
            ) is DomainResult.Failure,
        )
        assertTrue(
            h.changePlan(
                ChangeSubscriptionPlanRequest(
                    subscriptionInternalId = corruptSub.id,
                    newPlanIdRef = laundryPlan.id,
                    reason = "Tolak kredit",
                ),
            ) is DomainResult.Failure,
        )
        assertTrue(
            h.transitionStatus(
                TransitionSubscriptionStatusRequest(
                    subscriptionInternalId = corruptSub.id,
                    targetStatus = SubscriptionStatus.SUSPENDED,
                    reason = "Tolak kredit",
                ),
            ) is DomainResult.Failure,
        )
    }

    @Test
    fun `demo and grace durations strictly follow per-product plan configuration`() = runTest {
        val h = Harness(initialClockMs = 1_700_000_000_000L)
        val posDemo = (h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_DEMO_14D",
                name = "POS Demo",
                priceAmount = 0L,
                durationDays = 14,
                planType = PlanType.DEMO,
                graceDays = 30,
                maxDevices = 1,
            ),
        ) as DomainResult.Success).value
        val laundryDemo = (h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                planId = "LAUNDRY_DEMO_7D",
                name = "Laundry Demo",
                priceAmount = 0L,
                durationDays = 7,
                planType = PlanType.DEMO,
                graceDays = 5,
                maxDevices = 1,
            ),
        ) as DomainResult.Success).value

        val posSub = (h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-pos-demo",
                tenantId = "t-pos",
                planIdRef = posDemo.id,
                activationType = SubscriptionActivationType.TRIAL,
            ),
        ) as DomainResult.Success).value.subscription

        val laundrySub = (h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-laundry-demo",
                tenantId = "t-laundry-saas",
                planIdRef = laundryDemo.id,
                activationType = SubscriptionActivationType.TRIAL,
            ),
        ) as DomainResult.Success).value.subscription

        val day = SubscriptionLifecyclePolicy.MILLIS_PER_DAY
        assertEquals(h.nowMs + 14 * day, posSub.validUntil)
        assertEquals(posSub.validUntil + 30 * day, posSub.graceUntil)
        assertEquals(h.nowMs + 7 * day, laundrySub.validUntil)
        assertEquals(laundrySub.validUntil + 5 * day, laundrySub.graceUntil)
    }

    @Test
    fun `renewal boundary handles before, exact validUntil, and after expiry plus idempotent replay`() = runTest {
        val day = SubscriptionLifecyclePolicy.MILLIS_PER_DAY
        val h = Harness(initialClockMs = 1_700_000_000_000L)
        val plan = (h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_30D",
                name = "POS 30 Hari",
                priceAmount = 100_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 10,
                maxDevices = 2,
            ),
        ) as DomainResult.Success).value

        val initial = (h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-init-1",
                tenantId = "t-pos",
                planIdRef = plan.id,
                activationType = SubscriptionActivationType.ADMIN_ADJUSTMENT,
                reason = "Aktivasi awal",
            ),
        ) as DomainResult.Success).value.subscription

        // Idempotent activation replay returns identical subscription and no extra audit
        val auditCountBeforeReplay = h.audits.size
        val actReplay = (h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-init-1",
                tenantId = "t-pos",
                planIdRef = plan.id,
                activationType = SubscriptionActivationType.ADMIN_ADJUSTMENT,
                reason = "Aktivasi ulang retry",
            ),
        ) as DomainResult.Success).value
        assertTrue(actReplay.idempotentReplay)
        assertEquals(initial.id, actReplay.subscription.id)
        assertEquals(auditCountBeforeReplay, h.audits.size)

        // 1) Renew strictly before valid_until -> extend from valid_until
        h.nowMs = initial.validUntil - 5 * day
        val r1 = (h.renewSub(
            RenewSubscriptionRequest(
                operationId = "op-ren-before",
                subscriptionInternalId = initial.id,
                planIdRef = plan.id,
                source = SubscriptionSource.ADMIN_ADJUSTMENT,
                reason = "Perpanjang lebih awal",
            ),
        ) as DomainResult.Success).value
        assertEquals(RenewalMode.EXTENDED_FROM_VALID_UNTIL, r1.renewalMode)
        assertEquals(initial.validUntil, r1.baseEpochMs)
        assertEquals(initial.validUntil + 30 * day, r1.subscription.validUntil)

        // Idempotent renewal replay returns exact same baseEpochMs and does not double-extend
        val auditAfterR1 = h.audits.size
        val r1Replay = (h.renewSub(
            RenewSubscriptionRequest(
                operationId = "op-ren-before",
                subscriptionInternalId = initial.id,
                planIdRef = plan.id,
                source = SubscriptionSource.ADMIN_ADJUSTMENT,
                reason = "Retry perpanjangan",
            ),
        ) as DomainResult.Success).value
        assertTrue(r1Replay.idempotentReplay)
        assertEquals(initial.validUntil, r1Replay.baseEpochMs)
        assertEquals(r1.subscription.validUntil, r1Replay.subscription.validUntil)
        assertEquals(auditAfterR1, h.audits.size)

        // 2) Renew exactly at valid_until -> still extends from valid_until
        h.nowMs = r1.subscription.validUntil
        val r2 = (h.renewSub(
            RenewSubscriptionRequest(
                operationId = "op-ren-exact",
                subscriptionInternalId = initial.id,
                planIdRef = plan.id,
                source = SubscriptionSource.ADMIN_ADJUSTMENT,
                reason = "Perpanjang tepat batas",
            ),
        ) as DomainResult.Success).value
        assertEquals(RenewalMode.EXTENDED_FROM_VALID_UNTIL, r2.renewalMode)
        assertEquals(r1.subscription.validUntil + 30 * day, r2.subscription.validUntil)

        // 3) Renew after valid_until (in GRACE or EXPIRED) -> restarts from nowMs
        val lateNow = r2.subscription.validUntil + 20 * day
        h.nowMs = lateNow
        val r3 = (h.renewSub(
            RenewSubscriptionRequest(
                operationId = "op-ren-late",
                subscriptionInternalId = initial.id,
                planIdRef = plan.id,
                source = SubscriptionSource.ADMIN_ADJUSTMENT,
                reason = "Perpanjang setelah kedaluwarsa",
            ),
        ) as DomainResult.Success).value
        assertEquals(RenewalMode.RESTARTED_FROM_NOW, r3.renewalMode)
        assertEquals(lateNow, r3.baseEpochMs)
        assertEquals(lateNow + 30 * day, r3.subscription.validUntil)
        assertEquals(SubscriptionStatus.ACTIVE, r3.subscription.status)
    }

    @Test
    fun `paid activation and renewal require VERIFIED matching payment and reject DEMO with payment`() = runTest {
        val h = Harness()
        val paidPlan = (h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_PAID",
                name = "POS Paid",
                priceAmount = 150_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 7,
                maxDevices = 2,
            ),
        ) as DomainResult.Success).value
        val demoPlan = (h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_DEMO",
                name = "POS Demo",
                priceAmount = 0L,
                durationDays = 14,
                planType = PlanType.DEMO,
                graceDays = 0,
                maxDevices = 1,
            ),
        ) as DomainResult.Success).value

        // DEMO cannot be activated as PAID
        assertTrue(
            h.activateSub(
                ActivateSubscriptionRequest(
                    operationId = "op-demo-paid",
                    tenantId = "t-pos",
                    planIdRef = demoPlan.id,
                    activationType = SubscriptionActivationType.PAID,
                    verifiedPaymentId = "PAY-1",
                ),
            ) is DomainResult.Failure,
        )

        // Missing payment rejected
        assertTrue(
            h.activateSub(
                ActivateSubscriptionRequest(
                    operationId = "op-no-pay",
                    tenantId = "t-pos",
                    planIdRef = paidPlan.id,
                    activationType = SubscriptionActivationType.PAID,
                    verifiedPaymentId = null,
                ),
            ) is DomainResult.Failure,
        )

        // Unverified payment rejected
        h.payments["PAY-PENDING"] = Payment(
            id = "p-1",
            paymentId = "PAY-PENDING",
            productId = PlatformProductIds.POS_PARFUM,
            tenantId = "t-pos",
            amount = 150_000L,
            method = PaymentMethod.BANK_TRANSFER,
            referenceNumber = "REF-1",
            proofUri = null,
            paidAt = h.nowMs,
            status = PaymentStatus.PENDING_VERIFICATION,
            verifiedAt = null,
            verificationNote = null,
            createdAt = h.nowMs,
            updatedAt = h.nowMs,
        )
        assertTrue(
            h.activateSub(
                ActivateSubscriptionRequest(
                    operationId = "op-pending-pay",
                    tenantId = "t-pos",
                    planIdRef = paidPlan.id,
                    activationType = SubscriptionActivationType.PAID,
                    verifiedPaymentId = "PAY-PENDING",
                ),
            ) is DomainResult.Failure,
        )

        // VERIFIED payment from wrong tenant rejected
        h.payments["PAY-OTHER"] = h.payments["PAY-PENDING"]!!.copy(
            id = "p-2",
            paymentId = "PAY-OTHER",
            tenantId = "t-laundry-saas",
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            status = PaymentStatus.VERIFIED,
            verifiedAt = h.nowMs,
        )
        assertTrue(
            h.activateSub(
                ActivateSubscriptionRequest(
                    operationId = "op-wrong-tenant",
                    tenantId = "t-pos",
                    planIdRef = paidPlan.id,
                    activationType = SubscriptionActivationType.PAID,
                    verifiedPaymentId = "PAY-OTHER",
                ),
            ) is DomainResult.Failure,
        )

        // Matching VERIFIED payment succeeds
        h.payments["PAY-OK"] = h.payments["PAY-PENDING"]!!.copy(
            id = "p-3",
            paymentId = "PAY-OK",
            status = PaymentStatus.VERIFIED,
            verifiedAt = h.nowMs,
        )
        val ok = h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-pay-ok",
                tenantId = "t-pos",
                planIdRef = paidPlan.id,
                activationType = SubscriptionActivationType.PAID,
                verifiedPaymentId = "PAY-OK",
            ),
        )
        assertTrue(ok is DomainResult.Success)
    }

    @Test
    fun `all 7 subscription lifecycle transitions and idempotent time-based evaluation`() = runTest {
        // CANCELLED is terminal
        for (target in SubscriptionStatus.entries) {
            assertFalse(SubscriptionLifecyclePolicy.isTransitionAllowed(SubscriptionStatus.CANCELLED, target))
        }
        assertTrue(SubscriptionLifecyclePolicy.isTransitionAllowed(SubscriptionStatus.PENDING, SubscriptionStatus.TRIAL))
        assertTrue(SubscriptionLifecyclePolicy.isTransitionAllowed(SubscriptionStatus.PENDING, SubscriptionStatus.ACTIVE))
        assertFalse(SubscriptionLifecyclePolicy.isTransitionAllowed(SubscriptionStatus.PENDING, SubscriptionStatus.GRACE))
        assertTrue(SubscriptionLifecyclePolicy.isTransitionAllowed(SubscriptionStatus.TRIAL, SubscriptionStatus.ACTIVE))
        assertTrue(SubscriptionLifecyclePolicy.isTransitionAllowed(SubscriptionStatus.ACTIVE, SubscriptionStatus.GRACE))
        assertTrue(SubscriptionLifecyclePolicy.isTransitionAllowed(SubscriptionStatus.GRACE, SubscriptionStatus.EXPIRED))
        assertTrue(SubscriptionLifecyclePolicy.isTransitionAllowed(SubscriptionStatus.EXPIRED, SubscriptionStatus.ACTIVE))
        assertTrue(SubscriptionLifecyclePolicy.isTransitionAllowed(SubscriptionStatus.SUSPENDED, SubscriptionStatus.ACTIVE))

        val day = SubscriptionLifecyclePolicy.MILLIS_PER_DAY
        val h = Harness(initialClockMs = 1_700_000_000_000L)
        val plan = (h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_EVAL",
                name = "POS Eval",
                priceAmount = 100_000L,
                durationDays = 10,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 5,
                maxDevices = 1,
            ),
        ) as DomainResult.Success).value

        val sub = (h.activateSub(
            ActivateSubscriptionRequest(
                operationId = "op-eval-init",
                tenantId = "t-pos",
                planIdRef = plan.id,
                activationType = SubscriptionActivationType.ADMIN_ADJUSTMENT,
                reason = "Aktivasi uji evaluasi",
            ),
        ) as DomainResult.Success).value.subscription

        // Move past validUntil into grace period
        h.nowMs = sub.validUntil + 1 * day
        val eval1 = (h.evaluateStatuses() as DomainResult.Success).value
        assertEquals(1, eval1.transitionedToGraceCount)
        assertEquals(SubscriptionStatus.GRACE, h.subscriptions[sub.id]?.status)

        // Repeated evaluation produces 0 transitions and 0 duplicate audits
        val auditsAfterGrace = h.audits.size
        val eval2 = (h.evaluateStatuses() as DomainResult.Success).value
        assertEquals(0, eval2.transitionedToGraceCount)
        assertEquals(0, eval2.transitionedToExpiredCount)
        assertEquals(1, eval2.unchangedCount)
        assertEquals(auditsAfterGrace, h.audits.size)

        // Move past graceUntil -> EXPIRED
        h.nowMs = sub.graceUntil!! + 1 * day
        val eval3 = (h.evaluateStatuses() as DomainResult.Success).value
        assertEquals(1, eval3.transitionedToExpiredCount)
        assertEquals(SubscriptionStatus.EXPIRED, h.subscriptions[sub.id]?.status)
        assertTrue(h.audits.any { it.action == SubscriptionAuditActions.SUBSCRIPTION_EXPIRED })
    }

    @Test
    fun `atomic rollback occurs when audit fails and CancellationException is never swallowed`() = runTest {
        val h = Harness()
        h.failNextAuditAppend = true

        val failedPlan = h.createPlan(
            CreatePlanRequest(
                productId = PlatformProductIds.POS_PARFUM,
                planId = "POS_ROLLBACK",
                name = "Harus Rollback",
                priceAmount = 100_000L,
                durationDays = 30,
                planType = PlanType.SUBSCRIPTION,
                graceDays = 5,
                maxDevices = 1,
            ),
        )
        assertTrue(failedPlan is DomainResult.Failure)
        assertTrue(h.plans.isEmpty())

        h.cancelNextAuditAppend = true
        try {
            h.createPlan(
                CreatePlanRequest(
                    productId = PlatformProductIds.POS_PARFUM,
                    planId = "POS_CANCEL",
                    name = "Harus Cancel",
                    priceAmount = 100_000L,
                    durationDays = 30,
                    planType = PlanType.SUBSCRIPTION,
                    graceDays = 5,
                    maxDevices = 1,
                ),
            )
            fail("Seharusnya melempar CancellationException")
        } catch (_: CancellationException) {
            // Expected propagation
        }
        assertTrue(h.plans.isEmpty())
    }
}
