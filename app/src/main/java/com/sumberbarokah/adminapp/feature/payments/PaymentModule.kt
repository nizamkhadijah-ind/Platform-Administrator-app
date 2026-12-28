package com.sumberbarokah.adminapp.feature.payments

import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.CreditRepository
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.payment.AllocatePaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.AttachPaymentProofUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.GetPaymentDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.ObservePaymentAllocationsUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.ObservePaymentsUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.RecordPaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.payment.VerifyOrRejectPaymentUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyReauthenticationUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object PaymentModule {

    @Provides
    fun provideObservePaymentsUseCase(
        paymentRepository: PaymentRepository,
    ): ObservePaymentsUseCase = ObservePaymentsUseCase(paymentRepository)

    @Provides
    fun provideObservePaymentAllocationsUseCase(
        paymentRepository: PaymentRepository,
    ): ObservePaymentAllocationsUseCase = ObservePaymentAllocationsUseCase(paymentRepository)

    @Provides
    fun provideGetPaymentDetailUseCase(
        paymentRepository: PaymentRepository,
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        auditRepository: AuditRepository,
    ): GetPaymentDetailUseCase = GetPaymentDetailUseCase(
        paymentRepository = paymentRepository,
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        auditRepository = auditRepository,
    )

    @Provides
    fun provideRecordPaymentUseCase(
        productRepository: ProductRepository,
        tenantRepository: TenantRepository,
        paymentRepository: PaymentRepository,
        auditService: AuditService,
    ): RecordPaymentUseCase = RecordPaymentUseCase(
        productRepository = productRepository,
        tenantRepository = tenantRepository,
        paymentRepository = paymentRepository,
        auditService = auditService,
    )

    @Provides
    fun provideAttachPaymentProofUseCase(
        paymentRepository: PaymentRepository,
        auditService: AuditService,
    ): AttachPaymentProofUseCase = AttachPaymentProofUseCase(
        paymentRepository = paymentRepository,
        auditService = auditService,
    )

    @Provides
    fun provideVerifyOrRejectPaymentUseCase(
        paymentRepository: PaymentRepository,
        verifyReauthenticationUseCase: VerifyReauthenticationUseCase,
        auditService: AuditService,
    ): VerifyOrRejectPaymentUseCase = VerifyOrRejectPaymentUseCase(
        paymentRepository = paymentRepository,
        verifyReauthenticationUseCase = verifyReauthenticationUseCase,
        auditService = auditService,
    )

    @Provides
    fun provideAllocatePaymentUseCase(
        paymentRepository: PaymentRepository,
        tenantRepository: TenantRepository,
        subscriptionRepository: SubscriptionRepository,
        creditRepository: CreditRepository,
        auditRepository: AuditRepository,
        auditService: AuditService,
    ): AllocatePaymentUseCase = AllocatePaymentUseCase(
        paymentRepository = paymentRepository,
        tenantRepository = tenantRepository,
        subscriptionRepository = subscriptionRepository,
        creditRepository = creditRepository,
        auditRepository = auditRepository,
        auditService = auditService,
    )
}
