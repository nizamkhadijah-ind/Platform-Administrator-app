package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.AdminSecurityStateDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class AdminSecurityStateRepositoryImpl @Inject constructor(
    private val adminSecurityStateDao: AdminSecurityStateDao,
) : AdminSecurityStateRepository {

    override suspend fun initialize(state: AdminSecurityState): DomainResult<Unit> =
        runStorageOperation("menginisialisasi status keamanan administrator") {
            if (state.id != AdminSecurityState.SINGLETON_ID) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "admin_security_state hanya mengizinkan singleton row id = 1.",
                        "id",
                    ),
                )
            }
            if (state.failedAttempts < 0) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "failed_attempts tidak boleh negatif.",
                        "failedAttempts",
                    ),
                )
            }
            adminSecurityStateDao.insert(state.toEntity())
        }

    override suspend fun update(state: AdminSecurityState): DomainResult<Unit> =
        runStorageOperation("memperbarui status keamanan administrator") {
            if (state.id != AdminSecurityState.SINGLETON_ID) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "admin_security_state hanya mengizinkan singleton row id = 1.",
                        "id",
                    ),
                )
            }
            if (state.failedAttempts < 0) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "failed_attempts tidak boleh negatif.",
                        "failedAttempts",
                    ),
                )
            }
            val updatedRows = adminSecurityStateDao.update(state.toEntity())
            if (updatedRows == 0) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.NOT_FOUND,
                        "Status keamanan administrator belum diinisialisasi.",
                    ),
                )
            }
        }

    override suspend fun getSingleton(): DomainResult<AdminSecurityState?> =
        runStorageOperation("membaca status keamanan administrator") {
            adminSecurityStateDao.getById(AdminSecurityState.SINGLETON_ID)?.toDomain()
        }

    override fun observeSingleton(): Flow<AdminSecurityState?> =
        adminSecurityStateDao.observeSingleton().map { entity -> entity?.toDomain() }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung status keamanan administrator") {
            adminSecurityStateDao.count()
        }
}
