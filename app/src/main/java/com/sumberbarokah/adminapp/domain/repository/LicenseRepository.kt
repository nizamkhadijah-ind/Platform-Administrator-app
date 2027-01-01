package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface LicenseRepository {
    suspend fun recordLicense(license: LicenseRecord): DomainResult<Unit>
    suspend fun updateLicenseStatus(id: String, status: LicenseStatus): DomainResult<Unit> =
        DomainResult.Failure(
            DomainError(DomainErrorCode.STORAGE_FAILURE, "updateLicenseStatus belum diimplementasikan."),
        )
    suspend fun getLicenseById(id: String): DomainResult<LicenseRecord?>
    suspend fun getByLicenseId(licenseId: String): DomainResult<LicenseRecord?>
    suspend fun getLicenseHistory(
        tenantId: String,
        deviceIdRef: String? = null,
    ): DomainResult<List<LicenseRecord>> = DomainResult.Success(emptyList())
    fun observeLicensesByTenant(
        tenantId: String,
        deviceIdRef: String? = null,
    ): Flow<List<LicenseRecord>> = observeAllLicenses().map { list ->
        list.filter { item ->
            item.tenantId == tenantId && (deviceIdRef == null || item.deviceIdRef == deviceIdRef)
        }.sortedWith(compareByDescending<LicenseRecord> { it.issuedAt }.thenByDescending { it.licenseSequence })
    }
    suspend fun getMaxSequenceForBinding(
        productId: String,
        tenantId: String,
        deviceIdRef: String,
    ): DomainResult<Long>
    fun observeAllLicenses(): Flow<List<LicenseRecord>>
    suspend fun countLicenses(): DomainResult<Int>
    suspend fun countLicensesForDevice(deviceIdRef: String): DomainResult<Int>

    suspend fun recordIssuanceRequest(request: IssuanceRequest): DomainResult<Unit>
    suspend fun getIssuanceRequest(productId: String, requestId: String): DomainResult<IssuanceRequest?>
    suspend fun getIssuanceRequestByChallengeDigest(
        productId: String,
        challengeDigest: String,
    ): DomainResult<IssuanceRequest?> = DomainResult.Success(null)
    fun observeAllIssuanceRequests(): Flow<List<IssuanceRequest>>
    suspend fun countIssuanceRequests(): DomainResult<Int>
}
