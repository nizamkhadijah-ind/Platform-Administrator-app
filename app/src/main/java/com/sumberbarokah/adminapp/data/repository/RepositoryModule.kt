package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.BackupRepository
import com.sumberbarokah.adminapp.domain.repository.CreditRepository
import com.sumberbarokah.adminapp.domain.repository.DashboardRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindProductRepository(impl: ProductRepositoryImpl): ProductRepository

    @Binds
    @Singleton
    abstract fun bindTenantRepository(impl: TenantRepositoryImpl): TenantRepository

    @Binds
    @Singleton
    abstract fun bindDeviceRepository(impl: DeviceRepositoryImpl): DeviceRepository

    @Binds
    @Singleton
    abstract fun bindPlanRepository(impl: PlanRepositoryImpl): PlanRepository

    @Binds
    @Singleton
    abstract fun bindSubscriptionRepository(impl: SubscriptionRepositoryImpl): SubscriptionRepository

    @Binds
    @Singleton
    abstract fun bindPaymentRepository(impl: PaymentRepositoryImpl): PaymentRepository

    @Binds
    @Singleton
    abstract fun bindLicenseRepository(impl: LicenseRepositoryImpl): LicenseRepository

    @Binds
    @Singleton
    abstract fun bindSigningKeyRepository(impl: SigningKeyRepositoryImpl): SigningKeyRepository

    @Binds
    @Singleton
    abstract fun bindCreditRepository(impl: CreditRepositoryImpl): CreditRepository

    @Binds
    @Singleton
    abstract fun bindAuditRepository(impl: AuditRepositoryImpl): AuditRepository

    @Binds
    @Singleton
    abstract fun bindDashboardRepository(impl: DashboardRepositoryImpl): DashboardRepository

    @Binds
    @Singleton
    abstract fun bindBackupRepository(impl: BackupRepositoryImpl): BackupRepository

    @Binds
    @Singleton
    abstract fun bindAdminSecurityStateRepository(
        impl: AdminSecurityStateRepositoryImpl,
    ): AdminSecurityStateRepository

    @Binds
    @Singleton
    abstract fun bindTransactionRunner(impl: RoomTransactionRunner): TransactionRunner

    companion object {
        @Provides
        @Singleton
        fun provideAuditService(
            auditRepository: AuditRepository,
            transactionRunner: TransactionRunner,
        ): AuditService = DefaultAuditService(
            auditRepository = auditRepository,
            transactionRunner = transactionRunner,
        )
    }
}
