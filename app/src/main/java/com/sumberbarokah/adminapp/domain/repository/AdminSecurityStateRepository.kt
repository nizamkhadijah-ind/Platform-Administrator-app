package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.flow.Flow

interface AdminSecurityStateRepository {
    suspend fun initialize(state: AdminSecurityState): DomainResult<Unit>
    suspend fun update(state: AdminSecurityState): DomainResult<Unit>
    suspend fun getSingleton(): DomainResult<AdminSecurityState?>
    fun observeSingleton(): Flow<AdminSecurityState?>
    suspend fun count(): DomainResult<Int>
}
