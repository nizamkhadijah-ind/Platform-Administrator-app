package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Product
import kotlinx.coroutines.flow.Flow

interface ProductRepository {
    suspend fun create(product: Product): DomainResult<Unit>
    suspend fun insertIgnore(product: Product): DomainResult<Boolean>
    suspend fun getByProductId(productId: String): DomainResult<Product?>
    fun observeAll(): Flow<List<Product>>
    suspend fun count(): DomainResult<Int>
}
