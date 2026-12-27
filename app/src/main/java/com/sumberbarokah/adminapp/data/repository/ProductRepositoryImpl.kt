package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Product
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

    override suspend fun getByProductId(productId: String): DomainResult<Product?> =
        runStorageOperation("membaca produk") {
            productDao.getByProductId(productId)?.toDomain()
        }

    override fun observeAll(): Flow<List<Product>> =
        productDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung produk") { productDao.count() }
}
