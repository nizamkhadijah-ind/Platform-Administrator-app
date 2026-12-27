package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.usecase.common.ProductValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class ProductRepositoryImpl @Inject constructor(
    private val productDao: ProductDao,
) : ProductRepository {

    override suspend fun create(product: Product): DomainResult<Unit> {
        val validation = ProductValidator.validateForCreate(product)
        if (validation is DomainResult.Failure) return validation
        return runStorageOperation("menyimpan produk") {
            productDao.insert(product.toEntity())
        }
    }

    override suspend fun insertIgnore(product: Product): DomainResult<Boolean> {
        val validation = ProductValidator.validateForCreate(product)
        if (validation is DomainResult.Failure) return validation
        return runStorageOperation("menyimpan produk") {
            productDao.insertIgnore(product.toEntity()) != -1L
        }
    }

    override suspend fun update(product: Product): DomainResult<Unit> {
        val validation = ProductValidator.validateForCreate(product)
        if (validation is DomainResult.Failure) return validation
        return when (val result = runStorageOperation("memperbarui produk") {
            productDao.update(product.toEntity())
        }) {
            is DomainResult.Failure -> result
            is DomainResult.Success -> if (result.value > 0) {
                DomainResult.Success(Unit)
            } else {
                DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.NOT_FOUND,
                        message = "Produk tidak ditemukan untuk diperbarui.",
                    ),
                )
            }
        }
    }

    override suspend fun deleteById(id: String): DomainResult<Boolean> =
        runStorageOperation("menghapus produk") {
            productDao.deleteById(id) > 0
        }

    override suspend fun getById(id: String): DomainResult<Product?> =
        runStorageOperation("membaca produk") {
            productDao.getById(id)?.toDomain()
        }

    override suspend fun getByProductId(productId: String): DomainResult<Product?> =
        runStorageOperation("membaca produk") {
            productDao.getByProductId(productId)?.toDomain()
        }

    override fun observeByProductId(productId: String): Flow<Product?> =
        productDao.observeByProductId(productId).map { it?.toDomain() }

    override fun observeAll(): Flow<List<Product>> =
        productDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung produk") { productDao.count() }

    override suspend fun getRelatedCounts(productId: String): DomainResult<ProductRelatedCounts> =
        runStorageOperation("memeriksa relasi produk") {
            val counts = productDao.getRelatedCounts(productId)
            ProductRelatedCounts(
                tenantsCount = counts.tenantsCount,
                devicesCount = counts.devicesCount,
                plansCount = counts.plansCount,
                subscriptionsCount = counts.subscriptionsCount,
                paymentsCount = counts.paymentsCount,
                licenseRecordsCount = counts.licenseRecordsCount,
                issuanceRequestsCount = counts.issuanceRequestsCount,
                creditLotsCount = counts.creditLotsCount,
            )
        }
}
