package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.SigningKeyDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class SigningKeyRepositoryImpl @Inject constructor(
    private val signingKeyDao: SigningKeyDao,
) : SigningKeyRepository {

    override suspend fun saveMetadata(signingKey: SigningKey): DomainResult<Unit> =
        runStorageOperation("menyimpan metadata signing key") {
            if (signingKey.id.isBlank() || signingKey.keyId.isBlank()) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.VALIDATION_ERROR, "id dan key_id signing key wajib diisi."),
                )
            }
            signingKeyDao.insert(signingKey.toEntity())
        }

    override suspend fun updateMetadata(signingKey: SigningKey): DomainResult<Unit> =
        runStorageOperation("memperbarui metadata signing key") {
            if (signingKey.id.isBlank() || signingKey.keyId.isBlank()) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.VALIDATION_ERROR, "id dan key_id signing key wajib diisi."),
                )
            }
            val updatedRows = signingKeyDao.update(signingKey.toEntity())
            if (updatedRows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Metadata signing key tidak ditemukan."),
                )
            }
        }

    override suspend fun getByKeyId(keyId: String): DomainResult<SigningKey?> =
        runStorageOperation("membaca metadata signing key") {
            signingKeyDao.getByKeyId(keyId)?.toDomain()
        }

    override suspend fun getByStatus(status: SigningKeyStatus): DomainResult<List<SigningKey>> =
        runStorageOperation("membaca daftar metadata signing key berdasarkan status") {
            signingKeyDao.getByStatus(status.toEntity()).map { it.toDomain() }
        }

    override fun observeAll(): Flow<List<SigningKey>> =
        signingKeyDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung metadata signing key") { signingKeyDao.count() }
}
