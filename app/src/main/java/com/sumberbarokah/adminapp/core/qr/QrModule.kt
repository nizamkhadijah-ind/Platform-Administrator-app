package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceFromQrUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequestUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object QrModule {

    @Provides
    @Singleton
    fun provideQrClock(): QrClock = QrClock { System.currentTimeMillis() }

    @Provides
    @Singleton
    fun provideLaundryQrParser(clock: QrClock): LaundryQrParser = LaundryQrParser(clock)

    @Provides
    @Singleton
    fun providePosLegacyQrParser(clock: QrClock): PosLegacyQrParser = PosLegacyQrParser(clock)

    @Provides
    @Singleton
    fun provideMultiProductQrParser(
        laundryQrParser: LaundryQrParser,
        posLegacyQrParser: PosLegacyQrParser,
    ): MultiProductQrParser = MultiProductQrParser(
        laundryParser = laundryQrParser,
        posLegacyParser = posLegacyQrParser,
    )

    @Provides
    fun provideParseQrRequestUseCase(
        multiProductQrParser: MultiProductQrParser,
    ): ParseQrRequestUseCase = ParseQrRequestUseCase(multiProductQrParser)

    @Provides
    fun provideBindPosTenantAndDeviceFromQrUseCase(
        multiProductQrParser: MultiProductQrParser,
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        subscriptionRepository: SubscriptionRepository,
        planRepository: PlanRepository,
        licenseRepository: LicenseRepository,
        createOrResolveTenantUseCase: CreateOrResolveTenantFromProductRequestUseCase,
        registerOrResolveDeviceUseCase: RegisterOrResolveDeviceUseCase,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
        qrClock: QrClock,
    ): BindPosTenantAndDeviceFromQrUseCase = BindPosTenantAndDeviceFromQrUseCase(
        multiProductQrParser = multiProductQrParser,
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        subscriptionRepository = subscriptionRepository,
        planRepository = planRepository,
        licenseRepository = licenseRepository,
        createOrResolveTenantUseCase = createOrResolveTenantUseCase,
        registerOrResolveDeviceUseCase = registerOrResolveDeviceUseCase,
        auditService = auditService,
        transactionRunner = transactionRunner,
        qrClock = qrClock,
    )

    @Provides
    fun provideIssuePosQrResponseUseCase(
        multiProductQrParser: MultiProductQrParser,
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        subscriptionRepository: SubscriptionRepository,
        planRepository: PlanRepository,
        licenseRepository: LicenseRepository,
        signingKeyRepository: SigningKeyRepository,
        adminSecurityStateRepository: AdminSecurityStateRepository,
        signingService: SigningService,
        posTrustedKeyProvisioningGate: PosTrustedKeyProvisioningGate,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
        qrClock: QrClock,
    ): IssuePosQrResponseUseCase = IssuePosQrResponseUseCase(
        multiProductQrParser = multiProductQrParser,
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        subscriptionRepository = subscriptionRepository,
        planRepository = planRepository,
        licenseRepository = licenseRepository,
        signingKeyRepository = signingKeyRepository,
        adminSecurityStateRepository = adminSecurityStateRepository,
        signingService = signingService,
        posTrustedKeyProvisioningGate = posTrustedKeyProvisioningGate,
        auditService = auditService,
        transactionRunner = transactionRunner,
        qrClock = qrClock,
    )
}
