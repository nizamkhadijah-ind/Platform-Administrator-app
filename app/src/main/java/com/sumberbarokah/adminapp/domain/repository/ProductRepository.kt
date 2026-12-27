package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import kotlinx.coroutines.flow.Flow

interface ProductRepository {
    suspend fun create(product: Product): DomainResult<Unit>
    suspend fun insertIgnore(product: Product): DomainResult<Boolean>
    suspend fun update(product: Product): DomainResult<Unit>
    suspend fun deleteById(id: String): DomainResult<Boolean>
    suspend fun getById(id: String): DomainResult<Product?>
    suspend fun getByProductId(productId: String): DomainResult<Product?>
    fun observeByProductId(productId: String): Flow<Product?>
    fun observeAll(): Flow<List<Product>>
    suspend fun count(): DomainResult<Int>
    suspend fun getRelatedCounts(productId: String): DomainResult<ProductRelatedCounts>
}
