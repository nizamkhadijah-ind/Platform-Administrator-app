package com.sumberbarokah.adminapp.feature.products

import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.adapter.PosParfumAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.PosV2ReleaseContractVerifier
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.product.CreateProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.DeleteProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.GetProductDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.PosActivationPrerequisiteEvaluator
import com.sumberbarokah.adminapp.domain.usecase.product.PosActivationPrerequisites
import com.sumberbarokah.adminapp.domain.usecase.product.PosReleaseContractVerifier
import com.sumberbarokah.adminapp.domain.usecase.product.SetProductStatusUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.UpdateProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ValidateProductForQrUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ProductModule {

    @Provides
    @Singleton
    fun provideValidateProductForQrUseCase(): ValidateProductForQrUseCase =
        ValidateProductForQrUseCase()

    @Provides
    @Singleton
    fun providePosReleaseContractVerifier(
        posParfumAdapter: PosParfumAdapter,
    ): PosReleaseContractVerifier =
        PosV2ReleaseContractVerifier(posParfumAdapter = posParfumAdapter)

    @Provides
    fun provideObserveProductsUseCase(
        productRepository: ProductRepository,
    ): ObserveProductsUseCase = ObserveProductsUseCase(productRepository)

    @Provides
    fun provideGetProductDetailUseCase(
        productRepository: ProductRepository,
        validateProductForQrUseCase: ValidateProductForQrUseCase,
        posActivationPrerequisiteEvaluator: PosActivationPrerequisiteEvaluator,
    ): GetProductDetailUseCase = GetProductDetailUseCase(
        productRepository = productRepository,
        validateProductForQrUseCase = validateProductForQrUseCase,
        posPrerequisiteEvaluator = posActivationPrerequisiteEvaluator,
    )

    @Provides
    fun provideCreateProductUseCase(
        productRepository: ProductRepository,
        auditService: AuditService,
    ): CreateProductUseCase = CreateProductUseCase(
        productRepository = productRepository,
        auditService = auditService,
    )

    @Provides
    fun providePosActivationPrerequisiteEvaluator(
        posParfumAdapter: PosParfumAdapter,
        signingKeyRepository: SigningKeyRepository,
        signingService: SigningService,
        posTrustedKeyProvisioningGate: PosTrustedKeyProvisioningGate,
        posReleaseContractVerifier: PosReleaseContractVerifier,
    ): PosActivationPrerequisiteEvaluator = PosActivationPrerequisiteEvaluator { product ->
        val adapterMatches = product.adapterKey == PosParfumAdapter.ADAPTER_KEY &&
            posParfumAdapter.integrationStatus == IntegrationStatus.ENABLED &&
            QrProtocol.POS_V2 in posParfumAdapter.supportedProtocols &&
            QrProtocol.POS_V3 in posParfumAdapter.supportedProtocols
        val activeKey = when (
            val res = signingKeyRepository.getByStatus(com.sumberbarokah.adminapp.domain.model.SigningKeyStatus.ACTIVE)
        ) {
            is DomainResult.Success -> res.value.firstOrNull {
                it.keyRole == com.sumberbarokah.adminapp.domain.model.SigningKeyRole.ADMIN_SIGNING
            }
            is DomainResult.Failure -> null
        }
        val activeKeyAlias = activeKey?.keystoreAlias?.takeIf { it.isNotBlank() }
        val activeKeyAvailable = activeKey != null && activeKeyAlias != null && signingService.isKeyAvailable(activeKeyAlias)
        val trustedGateResult = if (activeKeyAvailable) {
            posTrustedKeyProvisioningGate.verifyTrustedForPos(activeKey)
        } else {
            null
        }
        val trustedKeyOk = trustedGateResult is DomainResult.Success
        val contractStatus = posReleaseContractVerifier.verify(product = product, activeSigningKey = activeKey)
        val blockers = buildList {
            if (!adapterMatches) {
                add("adapter_key (${product.adapterKey}) atau status adapter ${PosParfumAdapter.ADAPTER_KEY} belum aktif mendukung POS_V2/POS_V3.")
            }
            if (!activeKeyAvailable) {
                add("Signing key aktif Administrator belum tersedia di Android Keystore.")
            }
            if (trustedGateResult is DomainResult.Failure) {
                add(trustedGateResult.error.message)
            }
            if (!contractStatus.verified) {
                add(contractStatus.blockerReason ?: "Kontrak QR RELEASE POS v2 gagal diverifikasi.")
            }
        }
        val blocker = blockers.takeIf { it.isNotEmpty() }?.joinToString(separator = "\n• ", prefix = "• ")
        PosActivationPrerequisites(
            contractVerified = contractStatus.verified,
            adapterRegisteredAndEnabled = adapterMatches,
            activeSigningKeyAvailable = activeKeyAvailable,
            trustedKeyVerifiedForPos = trustedKeyOk,
            blockerDetail = blocker,
        )
    }

    @Provides
    fun provideUpdateProductUseCase(
        productRepository: ProductRepository,
        auditService: AuditService,
        posActivationPrerequisiteEvaluator: PosActivationPrerequisiteEvaluator,
    ): UpdateProductUseCase = UpdateProductUseCase(
        productRepository = productRepository,
        auditService = auditService,
        posPrerequisiteEvaluator = posActivationPrerequisiteEvaluator,
    )

    @Provides
    fun provideSetProductStatusUseCase(
        productRepository: ProductRepository,
        auditService: AuditService,
    ): SetProductStatusUseCase = SetProductStatusUseCase(
        productRepository = productRepository,
        auditService = auditService,
    )

    @Provides
    fun provideDeleteProductUseCase(
        productRepository: ProductRepository,
        auditService: AuditService,
    ): DeleteProductUseCase = DeleteProductUseCase(
        productRepository = productRepository,
        auditService = auditService,
    )
}
