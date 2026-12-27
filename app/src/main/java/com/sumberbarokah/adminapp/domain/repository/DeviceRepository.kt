package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.flow.Flow

interface DeviceRepository {
    suspend fun create(device: Device): DomainResult<Unit>
    suspend fun getById(id: String): DomainResult<Device?>
    fun observeAll(): Flow<List<Device>>
    suspend fun count(): DomainResult<Int>

    suspend fun recordBindingHistory(history: DeviceBindingHistory): DomainResult<Unit>
    suspend fun getBindingHistoryById(id: String): DomainResult<DeviceBindingHistory?>
    fun observeAllBindingHistory(): Flow<List<DeviceBindingHistory>>
    suspend fun countBindingHistory(): DomainResult<Int>
}
