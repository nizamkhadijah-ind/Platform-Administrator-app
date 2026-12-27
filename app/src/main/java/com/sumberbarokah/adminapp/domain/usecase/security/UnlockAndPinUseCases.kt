package com.sumberbarokah.adminapp.domain.usecase.security

import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.ChangePinResult
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner

/**
 * Membuka App Lock menggunakan PIN administrator dengan throttling/lockout progresif
 * dan pencatatan audit atomik pada setiap percobaan berhasil maupun gagal.
 */
class UnlockAdministratorUseCase(
    private val securityStateRepository: AdminSecurityStateRepository,
    private val auditService: AuditService,
    private val transactionRunner: TransactionRunner,
    private val pinSecurityPolicy: PinSecurityPolicy,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(pin: CharArray): DomainResult<PinVerificationResult> {
        val pinCopy = pin.copyOf()
        return try {
            val syntaxResult = pinSecurityPolicy.validatePinSyntaxForEntry(pinCopy)
            if (syntaxResult is DomainResult.Failure) {
                return syntaxResult
            }
            verifyAttemptInternal(
                pinCopy = pinCopy,
                successAction = SecurityAuditActions.ADMIN_UNLOCK_SUCCESS,
                failureAction = SecurityAuditActions.ADMIN_UNLOCK_FAILED,
                successReason = "App Lock dibuka menggunakan PIN administrator.",
                failureReason = "Verifikasi PIN App Lock gagal.",
            )
        } finally {
            PinSecurityPolicy.zeroize(pinCopy)
        }
    }

    internal suspend fun verifyAttemptInternal(
        pinCopy: CharArray,
        successAction: String,
        failureAction: String,
        successReason: String,
        failureReason: String,
    ): DomainResult<PinVerificationResult> = transactionRunner.runInTransaction {
        val state = when (val result = securityStateRepository.getSingleton()) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> return@runInTransaction result
        } ?: return@runInTransaction DomainResult.Success(PinVerificationResult.NotConfigured)

        if (state.administratorDeviceStatus == AdministratorDeviceStatus.RECOVERY_REQUIRED) {
            return@runInTransaction DomainResult.Success(PinVerificationResult.RecoveryRequired)
        }
        if (state.pinVerifier.isNullOrBlank() || state.pinSalt.isNullOrBlank()) {
            return@runInTransaction DomainResult.Success(PinVerificationResult.NotConfigured)
        }

        val now = clockEpochMs()
        val currentLockoutUntil = state.lockoutUntil
        if (currentLockoutUntil != null && now < currentLockoutUntil) {
            val remainingMs = currentLockoutUntil - now
            val auditRes = auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                    action = failureAction,
                    entityType = SecurityAuditActions.ENTITY_ADMIN_SECURITY,
                    entityId = "1",
                    outcome = AuditOutcome.FAILURE,
                    reason = "Percobaan ditolak karena periode lockout masih aktif.",
                    metadataJson = SecurityAuditActions.jsonObject(
                        "failedAttempts" to state.failedAttempts,
                        "lockoutActive" to true,
                        "remainingLockoutMs" to remainingMs,
                    ),
                ),
            )
            if (auditRes is DomainResult.Failure) return@runInTransaction auditRes
            return@runInTransaction DomainResult.Success(
                PinVerificationResult.LockedOut(
                    failedAttempts = state.failedAttempts,
                    lockoutUntilEpochMs = currentLockoutUntil,
                    remainingLockoutMs = remainingMs,
                ),
            )
        }

        val matches = pinSecurityPolicy.verifyPin(
            pin = pinCopy,
            storedVerifier = state.pinVerifier,
            storedSaltBase64 = state.pinSalt,
        )

        if (matches) {
            val updated = state.copy(
                failedAttempts = 0,
                lockoutUntil = null,
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = now,
                updatedAt = now,
            )
            val updateRes = securityStateRepository.update(updated)
            if (updateRes is DomainResult.Failure) return@runInTransaction updateRes

            val auditRes = auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                    action = successAction,
                    entityType = SecurityAuditActions.ENTITY_ADMIN_SECURITY,
                    entityId = "1",
                    outcome = AuditOutcome.SUCCESS,
                    reason = successReason,
                    metadataJson = SecurityAuditActions.jsonObject(
                        "previousFailedAttempts" to state.failedAttempts,
                        "deviceStatus" to AdministratorDeviceStatus.ACTIVE.name,
                    ),
                ),
            )
            if (auditRes is DomainResult.Failure) return@runInTransaction auditRes

            DomainResult.Success(
                PinVerificationResult.Unlocked(
                    verifiedAtEpochMs = now,
                    reauthenticationProof = ReauthenticationProof(
                        verifiedAtEpochMs = now,
                        expiresAtEpochMs = now + PinSecurityPolicy.REAUTH_TTL_MS,
                    ),
                ),
            )
        } else {
            val newAttempts = state.failedAttempts + 1
            val newLockoutUntil = pinSecurityPolicy.computeLockoutUntil(newAttempts, now)
            val newDeviceStatus = if (newLockoutUntil != null) {
                AdministratorDeviceStatus.LOCKED
            } else {
                AdministratorDeviceStatus.ACTIVE
            }
            val updated = state.copy(
                failedAttempts = newAttempts,
                lockoutUntil = newLockoutUntil,
                administratorDeviceStatus = newDeviceStatus,
                lastSecurityCheckAt = now,
                updatedAt = now,
            )
            val updateRes = securityStateRepository.update(updated)
            if (updateRes is DomainResult.Failure) return@runInTransaction updateRes

            val actionToLog = if (newLockoutUntil != null) {
                SecurityAuditActions.ADMIN_LOCKOUT_TRIGGERED
            } else {
                failureAction
            }
            val auditRes = auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                    action = actionToLog,
                    entityType = SecurityAuditActions.ENTITY_ADMIN_SECURITY,
                    entityId = "1",
                    outcome = AuditOutcome.FAILURE,
                    reason = failureReason,
                    metadataJson = SecurityAuditActions.jsonObject(
                        "failedAttempts" to newAttempts,
                        "lockoutTriggered" to (newLockoutUntil != null),
                        "lockoutUntil" to newLockoutUntil,
                    ),
                ),
            )
            if (auditRes is DomainResult.Failure) return@runInTransaction auditRes

            if (newLockoutUntil != null) {
                DomainResult.Success(
                    PinVerificationResult.LockedOut(
                        failedAttempts = newAttempts,
                        lockoutUntilEpochMs = newLockoutUntil,
                        remainingLockoutMs = newLockoutUntil - now,
                    ),
                )
            } else {
                DomainResult.Success(
                    PinVerificationResult.WrongPin(
                        failedAttempts = newAttempts,
                        attemptsBeforeLockout = pinSecurityPolicy.remainingAttemptsBeforeLockout(newAttempts),
                    ),
                )
            }
        }
    }
}

/**
 * Autentikasi ulang berbasis PIN untuk tindakan keamanan sensitif (rotasi/revoke key, dll.).
 */
class VerifyReauthenticationUseCase(
    private val unlockAdministratorUseCase: UnlockAdministratorUseCase,
    private val pinSecurityPolicy: PinSecurityPolicy,
) {
    suspend operator fun invoke(currentPin: CharArray): DomainResult<PinVerificationResult> {
        val pinCopy = currentPin.copyOf()
        return try {
            val syntaxResult = pinSecurityPolicy.validatePinSyntaxForEntry(pinCopy)
            if (syntaxResult is DomainResult.Failure) {
                return syntaxResult
            }
            unlockAdministratorUseCase.verifyAttemptInternal(
                pinCopy = pinCopy,
                successAction = SecurityAuditActions.ADMIN_REAUTH_SUCCESS,
                failureAction = SecurityAuditActions.ADMIN_REAUTH_FAILED,
                successReason = "Autentikasi ulang administrator berhasil.",
                failureReason = "Autentikasi ulang administrator gagal.",
            )
        } finally {
            PinSecurityPolicy.zeroize(pinCopy)
        }
    }
}

/**
 * Ubah PIN administrator sesuai docs/05-API-CONTRACT.md §3.0.
 * Wajib autentikasi ulang dengan PIN lama; PIN baru baru berlaku setelah penyimpanan + audit commit.
 */
class ChangeAdministratorPinUseCase(
    private val securityStateRepository: AdminSecurityStateRepository,
    private val unlockAdministratorUseCase: UnlockAdministratorUseCase,
    private val auditService: AuditService,
    private val pinSecurityPolicy: PinSecurityPolicy,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        currentPin: CharArray,
        newPin: CharArray,
        newPinConfirmation: CharArray,
    ): DomainResult<ChangePinResult> {
        val currentCopy = currentPin.copyOf()
        val newCopy = newPin.copyOf()
        val confirmCopy = newPinConfirmation.copyOf()

        return try {
            val syntaxCheck = pinSecurityPolicy.validatePinSyntaxForEntry(currentCopy)
            if (syntaxCheck is DomainResult.Failure) {
                return syntaxCheck
            }
            val newPinCheck = pinSecurityPolicy.validateNewPin(newCopy, confirmCopy)
            if (newPinCheck is DomainResult.Failure) {
                return newPinCheck
            }

            // 1. Verifikasi PIN lama dalam transaksi tersendiri agar increment failed_attempts
            //    dan audit kegagalan tetap ter-commit saat PIN lama salah.
            val verifyOutcome = when (
                val verifyRes = unlockAdministratorUseCase.verifyAttemptInternal(
                    pinCopy = currentCopy,
                    successAction = SecurityAuditActions.ADMIN_REAUTH_SUCCESS,
                    failureAction = SecurityAuditActions.ADMIN_PIN_CHANGE_FAILED,
                    successReason = "Autentikasi ulang untuk perubahan PIN berhasil.",
                    failureReason = "Perubahan PIN ditolak karena PIN lama tidak cocok.",
                )
            ) {
                is DomainResult.Failure -> return verifyRes
                is DomainResult.Success -> verifyRes.value
            }

            when (verifyOutcome) {
                is PinVerificationResult.Unlocked -> Unit
                is PinVerificationResult.WrongPin -> {
                    return DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.VALIDATION_ERROR,
                            message = "PIN saat ini salah. Sisa percobaan sebelum penguncian: ${verifyOutcome.attemptsBeforeLockout}.",
                            field = "currentPin",
                        ),
                    )
                }
                is PinVerificationResult.LockedOut -> {
                    val remainingSeconds = ((verifyOutcome.remainingLockoutMs + 999L) / 1000L).coerceAtLeast(1L)
                    return DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.VALIDATION_ERROR,
                            message = "Akses dikunci sementara. Coba lagi dalam $remainingSeconds detik.",
                            field = "currentPin",
                        ),
                    )
                }
                PinVerificationResult.RecoveryRequired -> {
                    return DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.RECOVERY_NOT_AUTHORIZED,
                            message = "Perangkat memerlukan recovery resmi dengan otorisasi Root Key.",
                        ),
                    )
                }
                PinVerificationResult.NotConfigured -> {
                    return DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.NOT_FOUND,
                            message = "Administrator belum diinisialisasi.",
                        ),
                    )
                }
            }

            // 2. Derivasi salted verifier baru dan commit bersama audit dalam satu transaksi atomik.
            val newVerifier = pinSecurityPolicy.createVerifier(newCopy)
            val txResult = auditService.executeWithAudit(
                mutation = {
                    val currentState = when (val res = securityStateRepository.getSingleton()) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    } ?: return@executeWithAudit DomainResult.Failure(
                        DomainError(DomainErrorCode.NOT_FOUND, "Status keamanan administrator tidak ditemukan."),
                    )

                    val now = clockEpochMs()
                    val updated = currentState.copy(
                        pinVerifier = newVerifier.verifier,
                        pinSalt = newVerifier.saltBase64,
                        failedAttempts = 0,
                        lockoutUntil = null,
                        administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                        lastSecurityCheckAt = now,
                        updatedAt = now,
                    )
                    when (val updateRes = securityStateRepository.update(updated)) {
                        is DomainResult.Success -> DomainResult.Success(updated)
                        is DomainResult.Failure -> updateRes
                    }
                },
                auditRequestBuilder = {
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                        action = SecurityAuditActions.ADMIN_PIN_CHANGED,
                        entityType = SecurityAuditActions.ENTITY_ADMIN_SECURITY,
                        entityId = "1",
                        outcome = AuditOutcome.SUCCESS,
                        reason = "PIN administrator diperbarui setelah autentikasi ulang.",
                        metadataJson = SecurityAuditActions.jsonObject(
                            "reauthenticated" to true,
                            "deviceStatus" to AdministratorDeviceStatus.ACTIVE.name,
                        ),
                    )
                },
            )

            when (txResult) {
                is DomainResult.Success -> DomainResult.Success(
                    ChangePinResult(
                        changed = true,
                        auditEventId = txResult.value.auditEvent.eventId,
                    ),
                )
                is DomainResult.Failure -> txResult
            }
        } finally {
            PinSecurityPolicy.zeroize(currentCopy)
            PinSecurityPolicy.zeroize(newCopy)
            PinSecurityPolicy.zeroize(confirmCopy)
        }
    }
}
