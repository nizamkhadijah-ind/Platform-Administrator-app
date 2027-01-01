package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.core.qr.adapter.LaundryAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.PosParfumAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.ProductAdapterRegistry
import com.sumberbarokah.adminapp.core.security.CatalogKeyProvider
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.LicenseCore
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.license.GetLicenseHistoryUseCase
import com.sumberbarokah.adminapp.domain.usecase.license.ObserveLicensesUseCase
import com.sumberbarokah.adminapp.domain.usecase.license.SuspendOrRevokeLicenseUseCase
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
    fun providePosV2QrParser(clock: QrClock): PosV2QrParser = PosV2QrParser(clock)

    @Provides
    @Singleton
    fun providePosV3QrParser(posV2QrParser: PosV2QrParser): PosV3QrParser =
        PosV3QrParser(posV2QrParser)

    @Provides
    @Singleton
    fun provideMultiProductQrParser(
        laundryQrParser: LaundryQrParser,
        posLegacyQrParser: PosLegacyQrParser,
        posV2QrParser: PosV2QrParser,
        posV3QrParser: PosV3QrParser,
    ): MultiProductQrParser = MultiProductQrParser(
        laundryParser = laundryQrParser,
        posLegacyParser = posLegacyQrParser,
        posV2Parser = posV2QrParser,
        posV3Parser = posV3QrParser,
    )

    @Provides
    @Singleton
    fun providePosParfumAdapter(
        posTrustedKeyProvisioningGate: PosTrustedKeyProvisioningGate,
        catalogKeyProvider: CatalogKeyProvider,
    ): PosParfumAdapter = PosParfumAdapter(
        posTrustedKeyProvisioningGate = posTrustedKeyProvisioningGate,
        catalogKeyProvider = catalogKeyProvider,
    )

    @Provides
    @Singleton
    fun provideLaundryAdapter(): LaundryAdapter = LaundryAdapter()

    @Provides
    @Singleton
    fun provideProductAdapterRegistry(
        posParfumAdapter: PosParfumAdapter,
        laundryAdapter: LaundryAdapter,
    ): ProductAdapterRegistry = ProductAdapterRegistry(
        posParfumAdapter = posParfumAdapter,
        laundryAdapter = laundryAdapter,
    )

    @Provides
    @Singleton
    fun provideLicenseCore(
        multiProductQrParser: MultiProductQrParser,
        productAdapterRegistry: ProductAdapterRegistry,
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        deviceRepository: DeviceRepository,
        subscriptionRepository: SubscriptionRepository,
        planRepository: PlanRepository,
        licenseRepository: LicenseRepository,
        signingKeyRepository: SigningKeyRepository,
        adminSecurityStateRepository: AdminSecurityStateRepository,
        signingService: SigningService,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
        qrClock: QrClock,
        paymentRepository: PaymentRepository,
    ): LicenseCore = LicenseCore(
        multiProductQrParser = multiProductQrParser,
        productAdapterRegistry = productAdapterRegistry,
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        deviceRepository = deviceRepository,
        subscriptionRepository = subscriptionRepository,
        planRepository = planRepository,
        licenseRepository = licenseRepository,
        signingKeyRepository = signingKeyRepository,
        adminSecurityStateRepository = adminSecurityStateRepository,
        signingService = signingService,
        auditService = auditService,
        transactionRunner = transactionRunner,
        qrClock = qrClock,
        paymentRepository = paymentRepository,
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
        paymentRepository: PaymentRepository,
        catalogKeyProvider: CatalogKeyProvider,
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
        paymentRepository = paymentRepository,
        catalogKeyProvider = catalogKeyProvider,
    )

    @Provides
    fun provideSuspendOrRevokeLicenseUseCase(
        licenseRepository: LicenseRepository,
        auditService: AuditService,
        transactionRunner: TransactionRunner,
    ): SuspendOrRevokeLicenseUseCase = SuspendOrRevokeLicenseUseCase(
        licenseRepository = licenseRepository,
        auditService = auditService,
        transactionRunner = transactionRunner,
    )

    @Provides
    fun provideGetLicenseHistoryUseCase(
        licenseRepository: LicenseRepository,
    ): GetLicenseHistoryUseCase = GetLicenseHistoryUseCase(licenseRepository)

    @Provides
    fun provideObserveLicensesUseCase(
        licenseRepository: LicenseRepository,
    ): ObserveLicensesUseCase = ObserveLicensesUseCase(licenseRepository)
}
