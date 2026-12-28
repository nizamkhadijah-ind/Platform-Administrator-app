package com.sumberbarokah.adminapp.feature.credits

import com.sumberbarokah.adminapp.domain.repository.CreditRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.credit.AdjustCreditLotUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ConsumeCreditsFefoUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ExpireCreditLotsUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.GetCreditLotDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.GrantCreditLotUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ObserveAllCreditLedgerUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ObserveCreditLotsUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ReconcileLaundryCreditConsumptionUseCase
import com.sumberbarokah.adminapp.domain.usecase.credit.ReverseCreditEntryUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object CreditModule {

    @Provides
    fun provideObserveCreditLotsUseCase(
        creditRepository: CreditRepository,
    ): ObserveCreditLotsUseCase = ObserveCreditLotsUseCase(creditRepository)

    @Provides
    fun provideObserveAllCreditLedgerUseCase(
        creditRepository: CreditRepository,
    ): ObserveAllCreditLedgerUseCase = ObserveAllCreditLedgerUseCase(creditRepository)

    @Provides
    fun provideGetCreditLotDetailUseCase(
        creditRepository: CreditRepository,
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
    ): GetCreditLotDetailUseCase = GetCreditLotDetailUseCase(
        creditRepository = creditRepository,
        productRepository = productRepository,
        tenantRepository = tenantRepository,
    )

    @Provides
    fun provideGrantCreditLotUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        paymentRepository: PaymentRepository,
        creditRepository: CreditRepository,
        auditService: AuditService,
    ): GrantCreditLotUseCase = GrantCreditLotUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        paymentRepository = paymentRepository,
        creditRepository = creditRepository,
        auditService = auditService,
    )

    @Provides
    fun provideConsumeCreditsFefoUseCase(
        tenantRepository: TenantRepository,
        creditRepository: CreditRepository,
        auditService: AuditService,
    ): ConsumeCreditsFefoUseCase = ConsumeCreditsFefoUseCase(
        tenantRepository = tenantRepository,
        creditRepository = creditRepository,
        auditService = auditService,
    )

    @Provides
    fun provideAdjustCreditLotUseCase(
        tenantRepository: TenantRepository,
        creditRepository: CreditRepository,
        auditService: AuditService,
    ): AdjustCreditLotUseCase = AdjustCreditLotUseCase(
        tenantRepository = tenantRepository,
        creditRepository = creditRepository,
        auditService = auditService,
    )

    @Provides
    fun provideReverseCreditEntryUseCase(
        tenantRepository: TenantRepository,
        creditRepository: CreditRepository,
        auditService: AuditService,
    ): ReverseCreditEntryUseCase = ReverseCreditEntryUseCase(
        tenantRepository = tenantRepository,
        creditRepository = creditRepository,
        auditService = auditService,
    )

    @Provides
    fun provideExpireCreditLotsUseCase(
        creditRepository: CreditRepository,
        auditService: AuditService,
    ): ExpireCreditLotsUseCase = ExpireCreditLotsUseCase(
        creditRepository = creditRepository,
        auditService = auditService,
    )

    @Provides
    fun provideReconcileLaundryCreditConsumptionUseCase(): ReconcileLaundryCreditConsumptionUseCase =
        ReconcileLaundryCreditConsumptionUseCase()
}
