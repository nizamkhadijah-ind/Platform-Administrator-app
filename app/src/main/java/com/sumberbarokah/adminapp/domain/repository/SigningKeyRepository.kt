package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.SigningKey
import kotlinx.coroutines.flow.Flow

interface SigningKeyRepository {
    suspend fun saveMetadata(signingKey: SigningKey): DomainResult<Unit>
    suspend fun getByKeyId(keyId: String): DomainResult<SigningKey?>
    fun observeAll(): Flow<List<SigningKey>>
    suspend fun count(): DomainResult<Int>
}
