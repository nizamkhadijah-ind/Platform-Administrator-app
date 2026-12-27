package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import kotlinx.coroutines.flow.Flow

interface SigningKeyRepository {
    suspend fun saveMetadata(signingKey: SigningKey): DomainResult<Unit>
    suspend fun updateMetadata(signingKey: SigningKey): DomainResult<Unit>
    suspend fun getByKeyId(keyId: String): DomainResult<SigningKey?>
    suspend fun getByStatus(status: SigningKeyStatus): DomainResult<List<SigningKey>>
    fun observeAll(): Flow<List<SigningKey>>
    suspend fun count(): DomainResult<Int>
}
