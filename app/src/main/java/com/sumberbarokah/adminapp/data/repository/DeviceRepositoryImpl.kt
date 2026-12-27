package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.DeviceBindingHistoryDao
import com.sumberbarokah.adminapp.data.local.dao.DeviceDao
import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.usecase.common.DeviceValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class DeviceRepositoryImpl @Inject constructor(
    private val productDao: ProductDao,
    private val tenantDao: TenantDao,
    private val deviceDao: DeviceDao,
    private val deviceBindingHistoryDao: DeviceBindingHistoryDao,
) : DeviceRepository {

    override suspend fun create(device: Device): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan menyimpan perangkat") {
            val product = productDao.getByProductId(device.productId)?.toDomain()
            val tenant = tenantDao.getByTenantId(device.tenantId)?.toDomain()
            val validation = DeviceValidator.validateForCreate(device, product, tenant)
            if (validation is DomainResult.Failure) return validation
            deviceDao.insert(device.toEntity())
        }

    override suspend fun getById(id: String): DomainResult<Device?> =
        runStorageOperation("membaca perangkat") {
            deviceDao.getById(id)?.toDomain()
        }

    override fun observeAll(): Flow<List<Device>> =
        deviceDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun count(): DomainResult<Int> =
        runStorageOperation("menghitung perangkat") { deviceDao.count() }

    override suspend fun recordBindingHistory(history: DeviceBindingHistory): DomainResult<Unit> =
        runStorageOperation("mencatat histori binding perangkat") {
            if (history.id.isBlank() || history.deviceIdRef.isBlank() || history.reason.isBlank()) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "id, device_id_ref, dan alasan wajib diisi untuk histori binding.",
                    ),
                )
            }
            if (deviceDao.getById(history.deviceIdRef) == null) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Perangkat asal tidak ditemukan.", "deviceIdRef"),
                )
            }
            deviceBindingHistoryDao.insert(history.toEntity())
        }

    override suspend fun getBindingHistoryById(id: String): DomainResult<DeviceBindingHistory?> =
        runStorageOperation("membaca histori binding perangkat") {
            deviceBindingHistoryDao.getById(id)?.toDomain()
        }

    override fun observeAllBindingHistory(): Flow<List<DeviceBindingHistory>> =
        deviceBindingHistoryDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countBindingHistory(): DomainResult<Int> =
        runStorageOperation("menghitung histori binding perangkat") {
            deviceBindingHistoryDao.count()
        }
}
