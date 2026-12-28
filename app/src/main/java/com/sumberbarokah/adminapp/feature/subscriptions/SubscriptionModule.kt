package com.sumberbarokah.adminapp.feature.subscriptions

import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.subscription.ActivateSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ChangeSubscriptionPlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.EvaluateSubscriptionStatusesUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.GetSubscriptionDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.ObserveSubscriptionsUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewSubscriptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.subscription.TransitionSubscriptionStatusUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object SubscriptionModule {

    @Provides
    fun provideObserveSubscriptionsUseCase(
        subscriptionRepository: SubscriptionRepository,
    ): ObserveSubscriptionsUseCase = ObserveSubscriptionsUseCase(subscriptionRepository)

    @Provides
    fun provideGetSubscriptionDetailUseCase(
        subscriptionRepository: SubscriptionRepository,
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        planRepository: PlanRepository,
    ): GetSubscriptionDetailUseCase = GetSubscriptionDetailUseCase(
        subscriptionRepository = subscriptionRepository,
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        planRepository = planRepository,
    )

    @Provides
    fun provideActivateSubscriptionUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        planRepository: PlanRepository,
        subscriptionRepository: SubscriptionRepository,
        paymentRepository: PaymentRepository,
        auditRepository: AuditRepository,
        auditService: AuditService,
    ): ActivateSubscriptionUseCase = ActivateSubscriptionUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        planRepository = planRepository,
        subscriptionRepository = subscriptionRepository,
        paymentRepository = paymentRepository,
        auditRepository = auditRepository,
        auditService = auditService,
    )

    @Provides
    fun provideRenewSubscriptionUseCase(
        tenantRepository: TenantRepository,
        planRepository: PlanRepository,
        subscriptionRepository: SubscriptionRepository,
        paymentRepository: PaymentRepository,
        auditRepository: AuditRepository,
        auditService: AuditService,
    ): RenewSubscriptionUseCase = RenewSubscriptionUseCase(
        tenantRepository = tenantRepository,
        planRepository = planRepository,
        subscriptionRepository = subscriptionRepository,
        paymentRepository = paymentRepository,
        auditRepository = auditRepository,
        auditService = auditService,
    )

    @Provides
    fun provideChangeSubscriptionPlanUseCase(
        tenantRepository: TenantRepository,
        planRepository: PlanRepository,
        subscriptionRepository: SubscriptionRepository,
        auditService: AuditService,
    ): ChangeSubscriptionPlanUseCase = ChangeSubscriptionPlanUseCase(
        tenantRepository = tenantRepository,
        planRepository = planRepository,
        subscriptionRepository = subscriptionRepository,
        auditService = auditService,
    )

    @Provides
    fun provideTransitionSubscriptionStatusUseCase(
        tenantRepository: TenantRepository,
        subscriptionRepository: SubscriptionRepository,
        auditService: AuditService,
    ): TransitionSubscriptionStatusUseCase = TransitionSubscriptionStatusUseCase(
        tenantRepository = tenantRepository,
        subscriptionRepository = subscriptionRepository,
        auditService = auditService,
    )

    @Provides
    fun provideEvaluateSubscriptionStatusesUseCase(
        subscriptionRepository: SubscriptionRepository,
        auditService: AuditService,
    ): EvaluateSubscriptionStatusesUseCase = EvaluateSubscriptionStatusesUseCase(
        subscriptionRepository = subscriptionRepository,
        auditService = auditService,
    )
}
