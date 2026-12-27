package com.sumberbarokah.adminapp.feature.products

import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.product.CreateProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.DeleteProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.GetProductDetailUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.ObserveProductsUseCase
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
    fun provideObserveProductsUseCase(
        productRepository: ProductRepository,
    ): ObserveProductsUseCase = ObserveProductsUseCase(productRepository)

    @Provides
    fun provideGetProductDetailUseCase(
        productRepository: ProductRepository,
        validateProductForQrUseCase: ValidateProductForQrUseCase,
    ): GetProductDetailUseCase = GetProductDetailUseCase(
        productRepository = productRepository,
        validateProductForQrUseCase = validateProductForQrUseCase,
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
    fun provideUpdateProductUseCase(
        productRepository: ProductRepository,
        auditService: AuditService,
    ): UpdateProductUseCase = UpdateProductUseCase(
        productRepository = productRepository,
        auditService = auditService,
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
