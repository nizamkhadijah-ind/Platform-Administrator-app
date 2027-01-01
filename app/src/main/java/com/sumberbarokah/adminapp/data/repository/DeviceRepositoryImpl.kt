package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.DeviceBindingHistoryDao
import com.sumberbarokah.adminapp.data.local.dao.DeviceDao
import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus as DbDeviceStatus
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

    override suspend fun insertIgnore(device: Device): DomainResult<Boolean> =
        runStorageOperation("menyimpan perangkat secara idempotent") {
            val product = productDao.getByProductId(device.productId)?.toDomain()
            val tenant = tenantDao.getByTenantId(device.tenantId)?.toDomain()
            val validation = DeviceValidator.validateForCreate(device, product, tenant)
            if (validation is DomainResult.Failure) return validation
            deviceDao.insertIgnore(device.toEntity()) != -1L
        }

    override suspend fun update(device: Device): DomainResult<Unit> =
        runStorageOperation("memperbarui status perangkat") {
            val rows = deviceDao.update(device.toEntity())
            if (rows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Perangkat tidak ditemukan untuk diperbarui.", "id"),
                )
            }
        }

    override suspend fun getById(id: String): DomainResult<Device?> =
        runStorageOperation("membaca perangkat") {
            deviceDao.getById(id)?.toDomain()
        }

    override suspend fun getByBindingTuple(
        productId: String,
        tenantId: String,
        deviceId: String,
    ): DomainResult<Device?> = runStorageOperation("membaca binding perangkat") {
        deviceDao.getByBindingTuple(productId, tenantId, deviceId)?.toDomain()
    }

    override suspend fun getAllByDeviceId(deviceId: String): DomainResult<List<Device>> =
        runStorageOperation("mencari seluruh binding device_id") {
            deviceDao.getAllByDeviceId(deviceId).map { it.toDomain() }
        }

    override suspend fun getByTenant(productId: String, tenantId: String): DomainResult<List<Device>> =
        runStorageOperation("membaca perangkat tenant") {
            deviceDao.getByTenant(productId, tenantId).map { it.toDomain() }
        }

    override suspend fun countActiveByBinding(productId: String, tenantId: String): DomainResult<Int> =
        runStorageOperation("menghitung perangkat aktif tenant") {
            deviceDao.countByBindingAndStatus(productId, tenantId, DbDeviceStatus.ACTIVE)
        }

    override fun observeById(id: String): Flow<Device?> =
        deviceDao.observeById(id).map { it?.toDomain() }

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
            if (history.relatedDeviceIdRef != null && deviceDao.getById(history.relatedDeviceIdRef) == null) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Perangkat terkait tidak ditemukan.", "relatedDeviceIdRef"),
                )
            }
            deviceBindingHistoryDao.insert(history.toEntity())
        }

    override suspend fun getBindingHistoryById(id: String): DomainResult<DeviceBindingHistory?> =
        runStorageOperation("membaca histori binding perangkat") {
            deviceBindingHistoryDao.getById(id)?.toDomain()
        }

    override suspend fun getBindingHistoryForDevice(deviceIdRef: String): DomainResult<List<DeviceBindingHistory>> =
        runStorageOperation("membaca riwayat binding perangkat") {
            deviceBindingHistoryDao.getByDeviceRef(deviceIdRef).map { it.toDomain() }
        }

    override fun observeBindingHistoryForDevice(deviceIdRef: String): Flow<List<DeviceBindingHistory>> =
        deviceBindingHistoryDao.observeByDeviceRef(deviceIdRef).map { entities -> entities.map { it.toDomain() } }

    override fun observeAllBindingHistory(): Flow<List<DeviceBindingHistory>> =
        deviceBindingHistoryDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countBindingHistory(): DomainResult<Int> =
        runStorageOperation("menghitung histori binding perangkat") {
            deviceBindingHistoryDao.count()
        }

    override suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String): DomainResult<Int> =
        runStorageOperation("memeriksa referensi histori perangkat lain") {
            deviceBindingHistoryDao.countIncomingRelatedReferences(deviceIdRef)
        }

    override suspend fun deleteOwnBindingHistory(deviceIdRef: String): DomainResult<Int> =
        runStorageOperation("menghapus histori binding perangkat ditolak") {
            deviceBindingHistoryDao.deleteByDeviceIdRef(deviceIdRef)
        }

    override suspend fun deleteById(id: String): DomainResult<Unit> =
        runStorageOperation("menghapus perangkat ditolak") {
            val rows = deviceDao.deleteById(id)
            if (rows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Perangkat tidak ditemukan untuk dihapus.", "id"),
                )
            }
        }
}
