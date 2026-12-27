package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.BackupRecordDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.BackupRecord
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.BackupRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class BackupRepositoryImpl @Inject constructor(
    private val backupRecordDao: BackupRecordDao,
) : BackupRepository {

    override suspend fun record(backup: BackupRecord): DomainResult<Unit> =
        runStorageOperation("mencatat metadata backup") {
            if (backup.id.isBlank() ||
                backup.backupId.isBlank() ||
                backup.cipherSuite.isBlank() ||
                backup.kdfId.isBlank() ||
                backup.saltBase64.isBlank() ||
                backup.integrityDigest.isBlank()
            ) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.VALIDATION_ERROR, "Metadata integritas backup wajib lengkap."),
                )
            }
            backupRecordDao.insert(backup.toEntity())
        }

    override suspend fun getByBackupId(backupId: String): DomainResult<BackupRecord?> =
        runStorageOperation("membaca metadata backup") {
            backupRecordDao.getByBackupId(backupId)?.toDomain()
        }

    override fun observeAll(): Flow<List<BackupRecord>> =
        backupRecordDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung metadata backup") { backupRecordDao.count() }
}
