package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.DeviceDao
import com.sumberbarokah.adminapp.data.local.dao.IssuanceRequestDao
import com.sumberbarokah.adminapp.data.local.dao.LicenseRecordDao
import com.sumberbarokah.adminapp.data.local.dao.PlanDao
import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.SubscriptionDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.usecase.common.ProductValidator
import com.sumberbarokah.adminapp.domain.usecase.common.RelationValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class LicenseRepositoryImpl @Inject constructor(
    private val productDao: ProductDao,
    private val tenantDao: TenantDao,
    private val deviceDao: DeviceDao,
    private val subscriptionDao: SubscriptionDao,
    private val planDao: PlanDao,
    private val licenseRecordDao: LicenseRecordDao,
    private val issuanceRequestDao: IssuanceRequestDao,
) : LicenseRepository {

    override suspend fun recordLicense(license: LicenseRecord): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan mencatat lisensi") {
            val product = productDao.getByProductId(license.productId)?.toDomain()
            val tenant = tenantDao.getByTenantId(license.tenantId)?.toDomain()
            val device = deviceDao.getById(license.deviceIdRef)?.toDomain()
            val subscription = license.subscriptionIdRef?.let { ref ->
                subscriptionDao.getById(ref)?.toDomain()
            }
            val plan = license.planIdRef?.let { ref ->
                planDao.getById(ref)?.toDomain()
            }
            val validation = RelationValidator.validateLicenseBinding(
                license = license,
                product = product,
                tenant = tenant,
                device = device,
                subscription = subscription,
                plan = plan,
            )
            if (validation is DomainResult.Failure) return validation
            licenseRecordDao.insert(license.toEntity())
        }

    override suspend fun updateLicenseStatus(id: String, status: LicenseStatus): DomainResult<Unit> =
        runStorageOperation("memperbarui status lisensi") {
            val updatedRows = licenseRecordDao.updateStatus(id = id, status = status.toEntity())
            if (updatedRows == 0) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Record lisensi tidak ditemukan.", "licenseId"),
                )
            }
        }

    override suspend fun getLicenseById(id: String): DomainResult<LicenseRecord?> =
        runStorageOperation("membaca detail lisensi") {
            licenseRecordDao.getById(id)?.toDomain()
        }

    override suspend fun getByLicenseId(licenseId: String): DomainResult<LicenseRecord?> =
        runStorageOperation("membaca lisensi") {
            licenseRecordDao.getByLicenseId(licenseId)?.toDomain()
        }

    override suspend fun getLicenseHistory(
        tenantId: String,
        deviceIdRef: String?,
    ): DomainResult<List<LicenseRecord>> =
        runStorageOperation("membaca riwayat lisensi") {
            val entities = if (deviceIdRef.isNullOrBlank()) {
                licenseRecordDao.getByTenant(tenantId)
            } else {
                licenseRecordDao.getByTenantAndDevice(tenantId, deviceIdRef)
            }
            entities.map { it.toDomain() }
        }

    override fun observeLicensesByTenant(
        tenantId: String,
        deviceIdRef: String?,
    ): Flow<List<LicenseRecord>> =
        if (deviceIdRef.isNullOrBlank()) {
            licenseRecordDao.observeByTenant(tenantId)
        } else {
            licenseRecordDao.observeByTenantAndDevice(tenantId, deviceIdRef)
        }.map { entities -> entities.map { it.toDomain() } }

    override suspend fun getMaxSequenceForBinding(
        productId: String,
        tenantId: String,
        deviceIdRef: String,
    ): DomainResult<Long> =
        runStorageOperation("membaca sequence lisensi terakhir") {
            licenseRecordDao.getMaxSequenceForBinding(
                productId = productId,
                tenantId = tenantId,
                deviceIdRef = deviceIdRef,
            ) ?: 0L
        }

    override fun observeAllLicenses(): Flow<List<LicenseRecord>> =
        licenseRecordDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countLicenses(): DomainResult<Int> =
        runStorageOperation("menghitung lisensi") { licenseRecordDao.count() }

    override suspend fun countLicensesForDevice(deviceIdRef: String): DomainResult<Int> =
        runStorageOperation("menghitung lisensi terkait perangkat") {
            licenseRecordDao.countByDeviceIdRef(deviceIdRef)
        }

    override suspend fun recordIssuanceRequest(request: IssuanceRequest): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan mencatat issuance request") {
            val product = productDao.getByProductId(request.productId)?.toDomain()
                ?: return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.NOT_FOUND,
                        "Produk ${request.productId} tidak ditemukan.",
                        "productId",
                    ),
                )
            val usableCheck = ProductValidator.validateUsableForQrIssuance(product)
            if (usableCheck is DomainResult.Failure) return usableCheck

            val tenant = tenantDao.getByTenantId(request.tenantId)?.toDomain()
                ?: return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.NOT_FOUND,
                        "Tenant ${request.tenantId} tidak ditemukan.",
                        "tenantId",
                    ),
                )
            if (tenant.productId != product.productId) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.BINDING_MISMATCH,
                        "product_id issuance request tidak cocok dengan tenant.",
                        "productId",
                    ),
                )
            }
            issuanceRequestDao.insert(request.toEntity())
        }

    override suspend fun getIssuanceRequest(
        productId: String,
        requestId: String,
    ): DomainResult<IssuanceRequest?> =
        runStorageOperation("membaca issuance request") {
            issuanceRequestDao.getByProductAndRequestId(productId, requestId)?.toDomain()
        }

    override suspend fun getIssuanceRequestByChallengeDigest(
        productId: String,
        challengeDigest: String,
    ): DomainResult<IssuanceRequest?> =
        runStorageOperation("membaca challenge digest issuance request") {
            issuanceRequestDao.getByProductAndChallengeDigest(productId, challengeDigest)?.toDomain()
        }

    override fun observeAllIssuanceRequests(): Flow<List<IssuanceRequest>> =
        issuanceRequestDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countIssuanceRequests(): DomainResult<Int> =
        runStorageOperation("menghitung issuance request") { issuanceRequestDao.count() }
}
