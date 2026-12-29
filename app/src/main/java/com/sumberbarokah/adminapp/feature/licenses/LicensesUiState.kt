package com.sumberbarokah.adminapp.feature.licenses

import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseModerationAction

data class LicenseActionDialogState(
    val license: LicenseRecord,
    val action: LicenseModerationAction,
    val reason: String = "",
    val errorMessage: String? = null,
)

data class LicensesUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val allLicenses: List<LicenseRecord> = emptyList(),
    val allIssuanceRequests: List<IssuanceRequest> = emptyList(),
    val searchQuery: String = "",
    val statusFilter: LicenseStatus? = null,
    val productFilter: String? = null,
    val selectedLicenseInternalId: String? = null,
    val actionDialogState: LicenseActionDialogState? = null,
    val isSubmitting: Boolean = false,
    val feedbackMessage: String? = null,
) {
    val availableProductIds: List<String>
        get() = allLicenses.map { it.productId }.distinct().sorted()

    val filteredLicenses: List<LicenseRecord>
        get() {
            val q = searchQuery.trim().lowercase()
            return allLicenses.filter { license ->
                val matchesStatus = statusFilter == null || license.status == statusFilter
                val matchesProduct = productFilter == null || license.productId == productFilter
                val matchesQuery = q.isEmpty() ||
                    license.licenseId.lowercase().contains(q) ||
                    license.productId.lowercase().contains(q) ||
                    license.tenantId.lowercase().contains(q) ||
                    license.deviceIdRef.lowercase().contains(q) ||
                    license.keyId.lowercase().contains(q)
                matchesStatus && matchesProduct && matchesQuery
            }.sortedWith(
                compareByDescending<LicenseRecord> { it.issuedAt }
                    .thenByDescending { it.licenseSequence },
            )
        }

    val selectedLicense: LicenseRecord?
        get() = selectedLicenseInternalId?.let { id -> allLicenses.firstOrNull { it.id == id } }

    val hasActiveFilters: Boolean
        get() = searchQuery.isNotBlank() || statusFilter != null || productFilter != null

    fun relatedIssuanceRequestsFor(license: LicenseRecord): List<IssuanceRequest> =
        allIssuanceRequests
            .filter { req ->
                req.licenseRecordId == license.id ||
                    (req.productId == license.productId &&
                        req.tenantId == license.tenantId &&
                        req.deviceId == license.deviceIdRef)
            }
            .sortedByDescending { it.receivedAt }
}

fun LicenseRecord.canSuspend(): Boolean =
    status == LicenseStatus.ISSUED || status == LicenseStatus.ACTIVE

fun LicenseRecord.canRevoke(): Boolean =
    status == LicenseStatus.ISSUED ||
        status == LicenseStatus.ACTIVE ||
        status == LicenseStatus.SUSPENDED
