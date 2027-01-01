package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.flow.Flow

interface DeviceRepository {
    suspend fun create(device: Device): DomainResult<Unit>
    suspend fun insertIgnore(device: Device): DomainResult<Boolean>
    suspend fun update(device: Device): DomainResult<Unit>
    suspend fun getById(id: String): DomainResult<Device?>
    suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String): DomainResult<Device?>
    suspend fun getAllByDeviceId(deviceId: String): DomainResult<List<Device>>
    suspend fun getByTenant(productId: String, tenantId: String): DomainResult<List<Device>>
    suspend fun countActiveByBinding(productId: String, tenantId: String): DomainResult<Int>
    fun observeById(id: String): Flow<Device?>
    fun observeAll(): Flow<List<Device>>
    suspend fun count(): DomainResult<Int>

    suspend fun recordBindingHistory(history: DeviceBindingHistory): DomainResult<Unit>
    suspend fun getBindingHistoryById(id: String): DomainResult<DeviceBindingHistory?>
    suspend fun getBindingHistoryForDevice(deviceIdRef: String): DomainResult<List<DeviceBindingHistory>>
    fun observeBindingHistoryForDevice(deviceIdRef: String): Flow<List<DeviceBindingHistory>>
    fun observeAllBindingHistory(): Flow<List<DeviceBindingHistory>>
    suspend fun countBindingHistory(): DomainResult<Int>

    suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String): DomainResult<Int>
    suspend fun deleteOwnBindingHistory(deviceIdRef: String): DomainResult<Int>
    suspend fun deleteById(id: String): DomainResult<Unit>
}
