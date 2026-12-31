package com.sumberbarokah.adminapp.domain.usecase.product

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.common.ProductValidator
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class ProductDetail(
    val product: Product,
    val relatedCounts: ProductRelatedCounts,
    val canEditProductId: Boolean,
    val canDeleteProduct: Boolean,
    val qrIssuanceError: DomainError?,
    val posPrerequisites: PosActivationPrerequisites? = null,
)

data class CreateProductRequest(
    val productId: String,
    val name: String,
    val applicationId: String? = null,
    val androidNamespace: String? = null,
    val currentContractVersion: String,
    val adapterKey: String,
    val integrationStatus: IntegrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
    val status: ProductStatus = ProductStatus.ACTIVE,
    val metadataJson: String = "{}",
)

data class UpdateProductRequest(
    val internalId: String,
    val productId: String,
    val name: String,
    val applicationId: String? = null,
    val androidNamespace: String? = null,
    val currentContractVersion: String,
    val adapterKey: String,
    val integrationStatus: IntegrationStatus,
    val metadataJson: String = "{}",
    val reason: String,
)

class ObserveProductsUseCase(
    private val productRepository: ProductRepository,
) {
    operator fun invoke(): Flow<List<Product>> = productRepository.observeAll()
}

class GetProductDetailUseCase(
    private val productRepository: ProductRepository,
    private val validateProductForQrUseCase: ValidateProductForQrUseCase = ValidateProductForQrUseCase(),
    private val posPrerequisiteEvaluator: PosActivationPrerequisiteEvaluator? = null,
) {
    suspend operator fun invoke(productId: String): DomainResult<ProductDetail> {
        val product = when (val res = productRepository.getByProductId(productId.trim())) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return DomainResult.Failure(
            DomainError(DomainErrorCode.NOT_FOUND, "Produk tidak ditemukan."),
        )

        val counts = when (val res = productRepository.getRelatedCounts(product.productId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val qrCheck = validateProductForQrUseCase(product)
        val qrError = (qrCheck as? DomainResult.Failure)?.error
        val posPrerequisites = if (product.productId == PlatformProductIds.POS_PARFUM) {
            posPrerequisiteEvaluator?.evaluate(product)
        } else {
            null
        }

        return DomainResult.Success(
            ProductDetail(
                product = product,
                relatedCounts = counts,
                canEditProductId = !counts.hasRelatedHistory &&
                    product.productId !in ProductRegistryPolicy.CORE_SEEDED_PRODUCT_IDS,
                canDeleteProduct = !counts.hasRelatedHistory &&
                    product.productId !in ProductRegistryPolicy.CORE_SEEDED_PRODUCT_IDS,
                qrIssuanceError = qrError,
                posPrerequisites = posPrerequisites,
            ),
        )
    }
}

class CreateProductUseCase(
    private val productRepository: ProductRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(request: CreateProductRequest): DomainResult<Product> {
        val now = clockEpochMs()
        val candidate = Product(
            id = idGenerator(),
            productId = request.productId,
            name = request.name,
            applicationId = request.applicationId,
            androidNamespace = request.androidNamespace,
            currentContractVersion = request.currentContractVersion,
            adapterKey = request.adapterKey,
            integrationStatus = request.integrationStatus,
            status = request.status,
            metadataJson = request.metadataJson,
            createdAt = now,
            updatedAt = now,
        )

        val validated = when (val res = ProductRegistryPolicy.validateProductDraft(candidate)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }

        val txResult = auditService.executeWithAudit(
            mutation = {
                when (val existing = productRepository.getByProductId(validated.productId)) {
                    is DomainResult.Failure -> return@executeWithAudit existing
                    is DomainResult.Success -> if (existing.value != null) {
                        return@executeWithAudit DomainResult.Failure(
                            DomainError(
                                code = DomainErrorCode.CONFLICT,
                                message = "product_id '${validated.productId}' sudah terdaftar.",
                                field = "productId",
                            ),
                        )
                    }
                }

                when (val insertRes = productRepository.create(validated)) {
                    is DomainResult.Success -> DomainResult.Success(validated)
                    is DomainResult.Failure -> insertRes
                }
            },
            auditRequestBuilder = { created ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = ProductAuditActions.ADMIN_ACTOR_ID,
                    action = ProductAuditActions.PRODUCT_CREATED,
                    entityType = ProductAuditActions.ENTITY_PRODUCTS,
                    entityId = created.productId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = "Produk baru didaftarkan ke Product Registry.",
                    metadataJson = ProductAuditActions.createMetadataJson(created),
                )
            },
        )

        return when (txResult) {
            is DomainResult.Success -> DomainResult.Success(txResult.value.value)
            is DomainResult.Failure -> txResult
        }
    }
}

class UpdateProductUseCase(
    private val productRepository: ProductRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val posPrerequisiteEvaluator: PosActivationPrerequisiteEvaluator? = null,
) {
    suspend operator fun invoke(request: UpdateProductRequest): DomainResult<Product> {
        val reason = request.reason.trim()
        if (reason.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alasan perubahan produk wajib diisi.",
                    field = "reason",
                ),
            )
        }

        val txResult = auditService.executeWithAudit(
            mutation = {
                val current = when (val res = productRepository.getById(request.internalId.trim())) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                } ?: return@executeWithAudit DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Produk tidak ditemukan."),
                )

                val requestedProductId = request.productId.trim().uppercase()
                val relatedCounts = when (val res = productRepository.getRelatedCounts(current.productId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                val productIdChangeCheck = ProductValidator.validateProductIdChange(
                    currentProductId = current.productId,
                    requestedProductId = requestedProductId,
                    hasRelatedHistory = relatedCounts.hasRelatedHistory,
                )
                if (productIdChangeCheck is DomainResult.Failure) {
                    return@executeWithAudit productIdChangeCheck
                }

                if (requestedProductId != current.productId &&
                    current.productId in ProductRegistryPolicy.CORE_SEEDED_PRODUCT_IDS
                ) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.CONFLICT,
                            message = "product_id inti platform (${current.productId}) bersifat permanen dan tidak boleh diubah.",
                            field = "productId",
                        ),
                    )
                }

                if (requestedProductId != current.productId) {
                    when (val collision = productRepository.getByProductId(requestedProductId)) {
                        is DomainResult.Failure -> return@executeWithAudit collision
                        is DomainResult.Success -> if (collision.value != null) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    code = DomainErrorCode.CONFLICT,
                                    message = "product_id '$requestedProductId' sudah digunakan produk lain.",
                                    field = "productId",
                                ),
                            )
                        }
                    }
                }

                val candidate = current.copy(
                    productId = requestedProductId,
                    name = request.name,
                    applicationId = request.applicationId,
                    androidNamespace = request.androidNamespace,
                    currentContractVersion = request.currentContractVersion,
                    adapterKey = request.adapterKey,
                    integrationStatus = request.integrationStatus,
                    metadataJson = request.metadataJson,
                    updatedAt = clockEpochMs(),
                )

                val posPrerequisites = if (candidate.productId == PlatformProductIds.POS_PARFUM &&
                    candidate.integrationStatus == IntegrationStatus.ENABLED
                ) {
                    posPrerequisiteEvaluator?.evaluate(candidate)
                } else {
                    null
                }

                val validated = when (
                    val res = ProductRegistryPolicy.validateProductDraft(
                        product = candidate,
                        posPrerequisites = posPrerequisites,
                    )
                ) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }

                when (val updateRes = productRepository.update(validated)) {
                    is DomainResult.Success -> DomainResult.Success(current to validated)
                    is DomainResult.Failure -> updateRes
                }
            },
            auditRequestBuilder = { (before, after) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = ProductAuditActions.ADMIN_ACTOR_ID,
                    action = ProductAuditActions.PRODUCT_UPDATED,
                    entityType = ProductAuditActions.ENTITY_PRODUCTS,
                    entityId = after.productId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = reason,
                    metadataJson = ProductAuditActions.updateMetadataJson(
                        before = before,
                        after = after,
                        productIdChanged = before.productId != after.productId,
                    ),
                )
            },
        )

        return when (txResult) {
            is DomainResult.Success -> DomainResult.Success(txResult.value.value.second)
            is DomainResult.Failure -> txResult
        }
    }
}

class SetProductStatusUseCase(
    private val productRepository: ProductRepository,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        productId: String,
        targetStatus: ProductStatus,
        reason: String,
    ): DomainResult<Product> {
        val trimmedReason = reason.trim()
        if (trimmedReason.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alasan perubahan status produk wajib diisi.",
                    field = "reason",
                ),
            )
        }

        val txResult = auditService.executeWithAudit(
            mutation = {
                val current = when (val res = productRepository.getByProductId(productId.trim())) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                } ?: return@executeWithAudit DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Produk tidak ditemukan."),
                )

                if (current.status == targetStatus) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.CONFLICT,
                            message = "Produk sudah berstatus ${targetStatus.name}.",
                        ),
                    )
                }

                // Pisahkan status produk dari integration_status: jangan mengubah integration_status di sini.
                val updated = current.copy(
                    status = targetStatus,
                    updatedAt = clockEpochMs(),
                )
                when (val updateRes = productRepository.update(updated)) {
                    is DomainResult.Success -> DomainResult.Success(current to updated)
                    is DomainResult.Failure -> updateRes
                }
            },
            auditRequestBuilder = { (before, after) ->
                val action = if (after.status == ProductStatus.ACTIVE) {
                    ProductAuditActions.PRODUCT_ACTIVATED
                } else {
                    ProductAuditActions.PRODUCT_DEACTIVATED
                }
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = ProductAuditActions.ADMIN_ACTOR_ID,
                    action = action,
                    entityType = ProductAuditActions.ENTITY_PRODUCTS,
                    entityId = after.productId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = trimmedReason,
                    metadataJson = ProductAuditActions.statusChangeMetadataJson(before, after),
                )
            },
        )

        return when (txResult) {
            is DomainResult.Success -> DomainResult.Success(txResult.value.value.second)
            is DomainResult.Failure -> txResult
        }
    }
}

class DeleteProductUseCase(
    private val productRepository: ProductRepository,
    private val auditService: AuditService,
) {
    suspend operator fun invoke(
        productId: String,
        reason: String,
    ): DomainResult<Unit> {
        val trimmedReason = reason.trim()
        if (trimmedReason.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alasan penghapusan produk wajib diisi.",
                    field = "reason",
                ),
            )
        }

        val txResult = auditService.executeWithAudit(
            mutation = {
                val current = when (val res = productRepository.getByProductId(productId.trim())) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                } ?: return@executeWithAudit DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Produk tidak ditemukan."),
                )

                if (current.productId in ProductRegistryPolicy.CORE_SEEDED_PRODUCT_IDS) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.CONFLICT,
                            message = "Produk inti platform (${current.productId}) tidak boleh dihapus. Gunakan status nonaktif.",
                        ),
                    )
                }

                val relatedCounts = when (val res = productRepository.getRelatedCounts(current.productId)) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (relatedCounts.hasRelatedHistory) {
                    return@executeWithAudit DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.CONFLICT,
                            message = "Produk memiliki ${relatedCounts.totalCount} data relasi/histori sehingga tidak boleh dihapus. Gunakan status nonaktif.",
                        ),
                    )
                }

                when (val deleteRes = productRepository.deleteById(current.id)) {
                    is DomainResult.Failure -> deleteRes
                    is DomainResult.Success -> if (deleteRes.value) {
                        DomainResult.Success(current)
                    } else {
                        DomainResult.Failure(
                            DomainError(DomainErrorCode.NOT_FOUND, "Produk tidak ditemukan untuk dihapus."),
                        )
                    }
                }
            },
            auditRequestBuilder = { deleted ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = ProductAuditActions.ADMIN_ACTOR_ID,
                    action = ProductAuditActions.PRODUCT_DELETED,
                    entityType = ProductAuditActions.ENTITY_PRODUCTS,
                    entityId = deleted.productId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = trimmedReason,
                    metadataJson = ProductAuditActions.deleteMetadataJson(deleted),
                )
            },
        )

        return when (txResult) {
            is DomainResult.Success -> DomainResult.Success(Unit)
            is DomainResult.Failure -> txResult
        }
    }
}

class ValidateProductForQrUseCase {
    operator fun invoke(product: Product): DomainResult<Unit> {
        if (product.productId == PlatformProductIds.LAUNDRY_MANAGEMENT) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.ADAPTER_UNAVAILABLE,
                    message = "Integrasi QR Laundry belum tersedia (DISABLED_PENDING_CONTRACT).",
                    field = "integrationStatus",
                ),
            )
        }
        return ProductValidator.validateUsableForQrIssuance(product)
    }
}
