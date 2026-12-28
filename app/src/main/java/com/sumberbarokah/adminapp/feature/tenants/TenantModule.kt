package com.sumberbarokah.adminapp.feature.tenants

import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.tenant.ChangeTenantCustomerModelUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.ChangeTenantStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequestUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.GetTenantDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.ObserveTenantsUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.UpdateTenantMetadataUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object TenantModule {

    @Provides
    fun provideObserveTenantsUseCase(
        tenantRepository: TenantRepository,
    ): ObserveTenantsUseCase = ObserveTenantsUseCase(tenantRepository)

    @Provides
    fun provideGetTenantDetailUseCase(
        tenantRepository: TenantRepository,
        productRepository: ProductRepository,
    ): GetTenantDetailUseCase = GetTenantDetailUseCase(
        tenantRepository = tenantRepository,
        productRepository = productRepository,
    )

    /**
     * Kontrak internal untuk alur QR Request tervalidasi (T12).
     * Sengaja tidak disuntikkan ke ViewModel maupun diekspos pada form UI T06.
     */
    @Provides
    fun provideCreateOrResolveTenantFromProductRequestUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): CreateOrResolveTenantFromProductRequestUseCase =
        CreateOrResolveTenantFromProductRequestUseCase(
            productRepository = productRepository,
            tenantRepository = tenantRepository,
            auditService = auditService,
            transactionRunner = transactionRunner,
        )

    @Provides
    fun provideChangeTenantStatusUseCase(
        tenantRepository: TenantRepository,
        auditService: AuditService,
    ): ChangeTenantStatusUseCase = ChangeTenantStatusUseCase(
        tenantRepository = tenantRepository,
        auditService = auditService,
    )

    @Provides
    fun provideUpdateTenantMetadataUseCase(
        tenantRepository: TenantRepository,
        auditService: AuditService,
    ): UpdateTenantMetadataUseCase = UpdateTenantMetadataUseCase(
        tenantRepository = tenantRepository,
        auditService = auditService,
    )

    @Provides
    fun provideChangeTenantCustomerModelUseCase(
        tenantRepository: TenantRepository,
        auditService: AuditService,
    ): ChangeTenantCustomerModelUseCase = ChangeTenantCustomerModelUseCase(
        tenantRepository = tenantRepository,
        auditService = auditService,
    )
}
