package com.sumberbarokah.adminapp.domain.repository

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import kotlinx.coroutines.flow.Flow

interface LicenseRepository {
    suspend fun recordLicense(license: LicenseRecord): DomainResult<Unit>
    suspend fun getByLicenseId(licenseId: String): DomainResult<LicenseRecord?>
    fun observeAllLicenses(): Flow<List<LicenseRecord>>
    suspend fun countLicenses(): DomainResult<Int>

    suspend fun recordIssuanceRequest(request: IssuanceRequest): DomainResult<Unit>
    suspend fun getIssuanceRequest(productId: String, requestId: String): DomainResult<IssuanceRequest?>
    fun observeAllIssuanceRequests(): Flow<List<IssuanceRequest>>
    suspend fun countIssuanceRequests(): DomainResult<Int>
}
