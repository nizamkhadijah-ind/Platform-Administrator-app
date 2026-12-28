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
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.usecase.common.ProductValidator
import com.sumberbarokah.adminapp.domain.usecase.common.RelationValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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
                subscriptionDao.observeAll().first().firstOrNull { it.id == ref }?.toDomain()
            }
            val plan = license.planIdRef?.let { ref ->
                planDao.observeAll().first().firstOrNull { it.id == ref }?.toDomain()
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

    override suspend fun getLicenseById(id: String): DomainResult<LicenseRecord?> =
        runStorageOperation("membaca detail lisensi") {
            licenseRecordDao.getById(id)?.toDomain()
        }

    override suspend fun getByLicenseId(licenseId: String): DomainResult<LicenseRecord?> =
        runStorageOperation("membaca lisensi") {
            licenseRecordDao.getByLicenseId(licenseId)?.toDomain()
        }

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

    override suspend fun recordIssuanceRequest(request: IssuanceRequest): DomainResult<Unit> =
        runStorageOperation("memvalidasi dan mencatat issuance request") {
            val product = productDao.getByProductId(request.productId)?.toDomain()
                ?: return DomainResult.Failure(
                    com.sumberbarokah.adminapp.domain.model.DomainError(
                        com.sumberbarokah.adminapp.domain.model.DomainErrorCode.NOT_FOUND,
                        "Produk ${request.productId} tidak ditemukan.",
                        "productId",
                    ),
                )
            val usableCheck = ProductValidator.validateUsableForQrIssuance(product)
            if (usableCheck is DomainResult.Failure) return usableCheck

            val tenant = tenantDao.getByTenantId(request.tenantId)?.toDomain()
                ?: return DomainResult.Failure(
                    com.sumberbarokah.adminapp.domain.model.DomainError(
                        com.sumberbarokah.adminapp.domain.model.DomainErrorCode.NOT_FOUND,
                        "Tenant ${request.tenantId} tidak ditemukan.",
                        "tenantId",
                    ),
                )
            if (tenant.productId != product.productId) {
                return DomainResult.Failure(
                    com.sumberbarokah.adminapp.domain.model.DomainError(
                        com.sumberbarokah.adminapp.domain.model.DomainErrorCode.BINDING_MISMATCH,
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

    override fun observeAllIssuanceRequests(): Flow<List<IssuanceRequest>> =
        issuanceRequestDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun countIssuanceRequests(): DomainResult<Int> =
        runStorageOperation("menghitung issuance request") { issuanceRequestDao.count() }
}
