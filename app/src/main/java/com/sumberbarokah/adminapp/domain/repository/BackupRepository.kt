package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.BackupRecord
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.flow.Flow

interface BackupRepository {
    suspend fun record(backup: BackupRecord): DomainResult<Unit>
    suspend fun getByBackupId(backupId: String): DomainResult<BackupRecord?>
    fun observeAll(): Flow<List<BackupRecord>>
    suspend fun count(): DomainResult<Int>
}
