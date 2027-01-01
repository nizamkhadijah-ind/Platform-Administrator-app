package com.sumberbarokah.adminapp.feature.devices

import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.DeleteRejectedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.GetDeviceDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.ObserveDevicesUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RecoverRevokedDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RejectDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RevokeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.SuspendDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.TransferDeviceUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Binding Hilt untuk Device Registry (T07 / T07-A).
 *
 * Catatan: `RegisterOrResolveDeviceUseCase` tersedia untuk alur QR Request tervalidasi (T12)
 * dan sengaja TIDAK disuntikkan ke `DevicesViewModel` agar tidak ada form input bebas `device_id`.
 */
@Module
@InstallIn(SingletonComponent::class)
object DeviceModule {

    @Provides
    fun provideObserveDevicesUseCase(
        deviceRepository: DeviceRepository,
    ): ObserveDevicesUseCase = ObserveDevicesUseCase(deviceRepository)

    @Provides
    fun provideGetDeviceDetailUseCase(
        deviceRepository: DeviceRepository,
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        subscriptionRepository: SubscriptionRepository,
        planRepository: PlanRepository,
        licenseRepository: LicenseRepository,
    ): GetDeviceDetailUseCase = GetDeviceDetailUseCase(
        deviceRepository = deviceRepository,
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        subscriptionRepository = subscriptionRepository,
        planRepository = planRepository,
        licenseRepository = licenseRepository,
    )

    @Provides
    fun provideRegisterOrResolveDeviceUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): RegisterOrResolveDeviceUseCase = RegisterOrResolveDeviceUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        auditService = auditService,
        transactionRunner = transactionRunner,
    )

    @Provides
    fun provideAuthorizeDeviceUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        subscriptionRepository: SubscriptionRepository,
        planRepository: PlanRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): AuthorizeDeviceUseCase = AuthorizeDeviceUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        subscriptionRepository = subscriptionRepository,
        planRepository = planRepository,
        auditService = auditService,
        transactionRunner = transactionRunner,
    )

    @Provides
    fun provideSuspendDeviceUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): SuspendDeviceUseCase = SuspendDeviceUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        auditService = auditService,
        transactionRunner = transactionRunner,
    )

    @Provides
    fun provideRevokeDeviceUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): RevokeDeviceUseCase = RevokeDeviceUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        auditService = auditService,
        transactionRunner = transactionRunner,
    )

    @Provides
    fun provideRecoverRevokedDeviceUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        subscriptionRepository: SubscriptionRepository,
        planRepository: PlanRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): RecoverRevokedDeviceUseCase = RecoverRevokedDeviceUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        subscriptionRepository = subscriptionRepository,
        planRepository = planRepository,
        auditService = auditService,
        transactionRunner = transactionRunner,
    )

    @Provides
    fun provideRejectDeviceUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): RejectDeviceUseCase = RejectDeviceUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        auditService = auditService,
        transactionRunner = transactionRunner,
    )

    @Provides
    fun provideDeleteRejectedDeviceUseCase(
        deviceRepository: DeviceRepository,
        licenseRepository: LicenseRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): DeleteRejectedDeviceUseCase = DeleteRejectedDeviceUseCase(
        deviceRepository = deviceRepository,
        licenseRepository = licenseRepository,
        auditService = auditService,
        transactionRunner = transactionRunner,
    )

    @Provides
    fun provideTransferDeviceUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        subscriptionRepository: SubscriptionRepository,
        planRepository: PlanRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): TransferDeviceUseCase = TransferDeviceUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        subscriptionRepository = subscriptionRepository,
        planRepository = planRepository,
        auditService = auditService,
        transactionRunner = transactionRunner,
    )
}
