package com.sumberbarokah.adminapp.feature.plans

import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.plan.CreatePlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.DeleteUnusedPlanUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.GetPlanDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.ManagePlanEntitlementsUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.ObservePlansUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.SetPlanStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.plan.UpdatePlanUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object PlanModule {

    @Provides
    fun provideObservePlansUseCase(
        planRepository: PlanRepository,
    ): ObservePlansUseCase = ObservePlansUseCase(planRepository)

    @Provides
    fun provideGetPlanDetailUseCase(
        planRepository: PlanRepository,
        productRepository: ProductRepository,
    ): GetPlanDetailUseCase = GetPlanDetailUseCase(
        planRepository = planRepository,
        productRepository = productRepository,
    )

    @Provides
    fun provideCreatePlanUseCase(
        productRepository: ProductRepository,
        planRepository: PlanRepository,
        auditService: AuditService,
    ): CreatePlanUseCase = CreatePlanUseCase(
        productRepository = productRepository,
        planRepository = planRepository,
        auditService = auditService,
    )

    @Provides
    fun provideUpdatePlanUseCase(
        planRepository: PlanRepository,
        auditService: AuditService,
    ): UpdatePlanUseCase = UpdatePlanUseCase(
        planRepository = planRepository,
        auditService = auditService,
    )

    @Provides
    fun provideSetPlanStatusUseCase(
        planRepository: PlanRepository,
        auditService: AuditService,
    ): SetPlanStatusUseCase = SetPlanStatusUseCase(
        planRepository = planRepository,
        auditService = auditService,
    )

    @Provides
    fun provideDeleteUnusedPlanUseCase(
        planRepository: PlanRepository,
        auditService: AuditService,
    ): DeleteUnusedPlanUseCase = DeleteUnusedPlanUseCase(
        planRepository = planRepository,
        auditService = auditService,
    )

    @Provides
    fun provideManagePlanEntitlementsUseCase(
        planRepository: PlanRepository,
        auditService: AuditService,
    ): ManagePlanEntitlementsUseCase = ManagePlanEntitlementsUseCase(
        planRepository = planRepository,
        auditService = auditService,
    )
}
