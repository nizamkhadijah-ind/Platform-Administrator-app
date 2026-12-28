package com.sumberbarokah.adminapp.domain.usecase.license

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import kotlinx.coroutines.flow.Flow

enum class LicenseModerationAction {
    SUSPEND,
    REVOKE,
}

data class SuspendOrRevokeLicenseRequest(
    val licenseIdOrInternalId: String,
    val action: LicenseModerationAction,
    val reason: String,
    val reauthProof: ReauthenticationProof?,
)

data class SuspendOrRevokeLicenseResult(
    val licenseRecord: LicenseRecord,
    val previousStatus: LicenseStatus,
    val newStatus: LicenseStatus,
    val auditEvent: AuditEvent?,
    val isIdempotentRetry: Boolean,
)

data class GetLicenseHistoryRequest(
    val tenantId: String,
    val deviceIdRef: String? = null,
    val page: Int = 0,
    val pageSize: Int = 50,
)

data class LicenseHistoryPage(
    val items: List<LicenseRecord>,
    val totalCount: Int,
    val page: Int,
    val pageSize: Int,
)

/**
 * Mengelola suspend atau revoke lisensi secara atomik tanpa menghapus atau memodifikasi
 * snapshot entitlement, sequence, maupun histori issuance.
 */
class SuspendOrRevokeLicenseUseCase(
    private val licenseRepository: LicenseRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val reauthClockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        request: SuspendOrRevokeLicenseRequest,
    ): DomainResult<SuspendOrRevokeLicenseResult> {
        val normalizedId = request.licenseIdOrInternalId.trim()
        if (normalizedId.isEmpty()) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "ID lisensi wajib diisi.",
                field = "licenseId",
            )
        }

        val normalizedReason = request.reason.trim()
        if (normalizedReason.isEmpty()) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Alasan ${request.action.name.lowercase()} lisensi wajib diisi untuk histori dan audit.",
                field = "reason",
            )
        }

        val reauthNow = reauthClockEpochMs()
        if (request.reauthProof == null || !request.reauthProof.isValidAt(reauthNow)) {
            return failure(
                DomainErrorCode.VALIDATION_ERROR,
                "Autentikasi ulang PIN administrator diperlukan sebelum mengubah status lisensi.",
                field = "reauthentication",
            )
        }

        return transactionRunner.runInTransaction {
            val current = findLicense(normalizedId)
                ?: return@runInTransaction failure(
                    DomainErrorCode.NOT_FOUND,
                    "Record lisensi '$normalizedId' tidak ditemukan.",
                    field = "licenseId",
                )

            val targetStatus = when (request.action) {
                LicenseModerationAction.SUSPEND -> LicenseStatus.SUSPENDED
                LicenseModerationAction.REVOKE -> LicenseStatus.REVOKED
            }

            if (current.status == targetStatus) {
                return@runInTransaction DomainResult.Success(
                    SuspendOrRevokeLicenseResult(
                        licenseRecord = current,
                        previousStatus = current.status,
                        newStatus = targetStatus,
                        auditEvent = null,
                        isIdempotentRetry = true,
                    ),
                )
            }

            val transitionCheck = validateStatusTransition(current.status, targetStatus)
            if (transitionCheck is DomainResult.Failure) {
                return@runInTransaction transitionCheck
            }

            val updateRes = licenseRepository.updateLicenseStatus(current.id, targetStatus)
            if (updateRes is DomainResult.Failure) {
                return@runInTransaction updateRes
            }

            val updated = current.copy(status = targetStatus)
            val actionName = when (targetStatus) {
                LicenseStatus.SUSPENDED -> LicenseAuditActions.LICENSE_SUSPENDED
                LicenseStatus.REVOKED -> LicenseAuditActions.LICENSE_REVOKED
                else -> LicenseAuditActions.LICENSE_REVOKED
            }

            val auditResult = auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = LicenseAuditActions.ADMIN_ACTOR_ID,
                    action = actionName,
                    entityType = LicenseAuditActions.ENTITY_LICENSE_RECORD,
                    entityId = updated.id,
                    outcome = AuditOutcome.SUCCESS,
                    reason = normalizedReason,
                    metadataJson = LicenseAuditActions.statusChangedMetadataJson(
                        before = current,
                        after = updated,
                        previousStatus = current.status,
                        newStatus = targetStatus,
                        reauthenticated = true,
                    ),
                ),
            )
            val auditEvent = when (auditResult) {
                is DomainResult.Success -> auditResult.value
                is DomainResult.Failure -> return@runInTransaction auditResult
            }

            DomainResult.Success(
                SuspendOrRevokeLicenseResult(
                    licenseRecord = updated,
                    previousStatus = current.status,
                    newStatus = targetStatus,
                    auditEvent = auditEvent,
                    isIdempotentRetry = false,
                ),
            )
        }
    }

    private suspend fun findLicense(idOrLicenseId: String): LicenseRecord? {
        val byInternal = when (val res = licenseRepository.getLicenseById(idOrLicenseId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> null
        }
        if (byInternal != null) return byInternal
        return when (val res = licenseRepository.getByLicenseId(idOrLicenseId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> null
        }
    }

    private fun validateStatusTransition(
        currentStatus: LicenseStatus,
        targetStatus: LicenseStatus,
    ): DomainResult<Unit> = when (currentStatus) {
        LicenseStatus.REVOKED -> failure(
            DomainErrorCode.CONFLICT,
            "Lisensi berstatus REVOKED bersifat final dan tidak dapat diubah ke ${targetStatus.name}.",
            field = "status",
        )
        LicenseStatus.SUPERSEDED -> failure(
            DomainErrorCode.CONFLICT,
            "Lisensi berstatus SUPERSEDED tidak dapat diubah ke ${targetStatus.name}.",
            field = "status",
        )
        LicenseStatus.ISSUED, LicenseStatus.ACTIVE -> DomainResult.Success(Unit)
        LicenseStatus.SUSPENDED -> if (targetStatus == LicenseStatus.REVOKED) {
            DomainResult.Success(Unit)
        } else {
            failure(
                DomainErrorCode.CONFLICT,
                "Transisi status lisensi dari ${currentStatus.name} ke ${targetStatus.name} tidak valid.",
                field = "status",
            )
        }
    }

    private fun failure(
        code: DomainErrorCode,
        message: String,
        field: String? = null,
    ): DomainResult.Failure = DomainResult.Failure(DomainError(code = code, message = message, field = field))
}

/**
 * Mengambil histori lisensi per tenant (dan opsional per device) secara read-only dengan
 * urutan terbaru terlebih dahulu (`issuedAt DESC, licenseSequence DESC`) dan pagination deterministik.
 */
class GetLicenseHistoryUseCase(
    private val licenseRepository: LicenseRepository,
) {
    suspend operator fun invoke(request: GetLicenseHistoryRequest): DomainResult<LicenseHistoryPage> {
        val tenantId = request.tenantId.trim()
        if (tenantId.isEmpty()) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "tenantId wajib diisi untuk melihat histori lisensi.", "tenantId"),
            )
        }
        if (request.page < 0 || request.pageSize <= 0) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Parameter halaman histori lisensi tidak valid.", "page"),
            )
        }
        val normalizedDevice = request.deviceIdRef?.trim()?.takeIf { it.isNotEmpty() }
        val records = when (val res = licenseRepository.getLicenseHistory(tenantId, normalizedDevice)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val sorted = records.sortedWith(
            compareByDescending<LicenseRecord> { it.issuedAt }
                .thenByDescending { it.licenseSequence },
        )
        val fromIndex = (request.page * request.pageSize).coerceAtMost(sorted.size)
        val toIndex = (fromIndex + request.pageSize).coerceAtMost(sorted.size)
        return DomainResult.Success(
            LicenseHistoryPage(
                items = sorted.subList(fromIndex, toIndex),
                totalCount = sorted.size,
                page = request.page,
                pageSize = request.pageSize,
            ),
        )
    }
}

class ObserveLicensesUseCase(
    private val licenseRepository: LicenseRepository,
) {
    fun observeAll(): Flow<List<LicenseRecord>> = licenseRepository.observeAllLicenses()

    fun observeByTenant(tenantId: String, deviceIdRef: String? = null): Flow<List<LicenseRecord>> =
        licenseRepository.observeLicensesByTenant(tenantId, deviceIdRef)
}
