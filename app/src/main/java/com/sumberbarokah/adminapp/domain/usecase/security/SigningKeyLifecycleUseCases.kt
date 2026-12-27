package com.sumberbarokah.adminapp.domain.usecase.security

import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyLifecycleAction
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import kotlinx.coroutines.CancellationException
import java.util.UUID

/**
 * Membuat Administrator Signing Key baru (status awal PENDING) di Android Keystore
 * dan mencatat metadata publik + audit secara atomik.
 * Jika transaksi database gagal, alias key sementara di Keystore dibersihkan agar tidak yatim.
 */
class GenerateSigningKeyUseCase(
    private val signingKeyRepository: SigningKeyRepository,
    private val signingService: SigningService,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        reauthProof: ReauthenticationProof?,
        requestedKeyId: String? = null,
    ): DomainResult<SigningKey> {
        val now = clockEpochMs()
        if (reauthProof == null || !reauthProof.isValidAt(now)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Autentikasi ulang diperlukan sebelum membuat signing key baru.",
                ),
            )
        }

        val keyId = requestedKeyId?.trim()?.takeIf { it.isNotEmpty() }
            ?: "adm-${idGenerator().replace("-", "").take(12)}"
        var createdAlias: String? = null

        return try {
            val createdKey = when (val res = signingService.generateAdminSigningKey(keyId)) {
                is DomainResult.Success -> {
                    createdAlias = res.value.keystoreAlias
                    res.value
                }
                is DomainResult.Failure -> {
                    auditService.record(
                        AuditRecordRequest(
                            actorType = AuditActorType.ADMIN,
                            actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                            action = SecurityAuditActions.SIGNING_KEY_GENERATION_FAILED,
                            entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                            entityId = keyId,
                            outcome = AuditOutcome.FAILURE,
                            reason = "Gagal membuat signing key baru di Android Keystore.",
                            metadataJson = SecurityAuditActions.jsonObject(
                                "errorCode" to res.error.code.name,
                            ),
                        ),
                    )
                    return res
                }
            }

            val txResult = auditService.executeWithAudit(
                mutation = {
                    val txNow = clockEpochMs()
                    val signingKey = SigningKey(
                        id = idGenerator(),
                        keyId = createdKey.keyId,
                        keyRole = SigningKeyRole.ADMIN_SIGNING,
                        algorithm = createdKey.algorithm,
                        publicKeyPem = createdKey.publicKeyPem,
                        publicKeyFingerprint = createdKey.publicKeyFingerprint,
                        keystoreAlias = createdKey.keystoreAlias,
                        status = SigningKeyStatus.PENDING,
                        validFrom = createdKey.validFrom,
                        validUntil = null,
                        rootCertificate = null,
                        createdAt = txNow,
                        updatedAt = txNow,
                    )
                    when (val saveRes = signingKeyRepository.saveMetadata(signingKey)) {
                        is DomainResult.Success -> DomainResult.Success(signingKey)
                        is DomainResult.Failure -> saveRes
                    }
                },
                auditRequestBuilder = { savedKey ->
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                        action = SecurityAuditActions.SIGNING_KEY_GENERATED,
                        entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                        entityId = savedKey.keyId,
                        outcome = AuditOutcome.SUCCESS,
                        reason = "Metadata signing key baru (PENDING) disimpan tanpa private key.",
                        metadataJson = SecurityAuditActions.jsonObject(
                            "keyId" to savedKey.keyId,
                            "status" to savedKey.status.name,
                            "publicKeyFingerprint" to savedKey.publicKeyFingerprint,
                        ),
                    )
                },
            )

            when (txResult) {
                is DomainResult.Success -> {
                    createdAlias = null
                    DomainResult.Success(txResult.value.value)
                }
                is DomainResult.Failure -> {
                    createdAlias?.let { signingService.deleteUncommittedKey(it) }
                    createdAlias = null
                    txResult
                }
            }
        } catch (ce: CancellationException) {
            createdAlias?.let { signingService.deleteUncommittedKey(it) }
            throw ce
        }
    }
}

/**
 * Mengelola transisi status metadata signing key (`ACTIVATE`, `RETIRE`, `REVOKE`)
 * secara atomik bersama `admin_security_state` dan audit ledger.
 * Metadata historis tidak pernah dihapus.
 */
class ManageSigningKeyLifecycleUseCase(
    private val signingKeyRepository: SigningKeyRepository,
    private val securityStateRepository: AdminSecurityStateRepository,
    private val signingService: SigningService,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        keyId: String,
        action: SigningKeyLifecycleAction,
        reason: String,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<SigningKey> {
        val now = clockEpochMs()
        if (reauthProof == null || !reauthProof.isValidAt(now)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Autentikasi ulang diperlukan untuk mengubah status signing key.",
                ),
            )
        }
        val trimmedReason = reason.trim()
        if (trimmedReason.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alasan perubahan status signing key wajib diisi.",
                    field = "reason",
                ),
            )
        }

        val auditAction = when (action) {
            SigningKeyLifecycleAction.ACTIVATE -> SecurityAuditActions.SIGNING_KEY_ACTIVATED
            SigningKeyLifecycleAction.RETIRE -> SecurityAuditActions.SIGNING_KEY_RETIRED
            SigningKeyLifecycleAction.REVOKE -> SecurityAuditActions.SIGNING_KEY_REVOKED
        }

        val txResult = auditService.executeWithAudit(
            mutation = {
                val targetKey = when (val res = signingKeyRepository.getByKeyId(keyId.trim())) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                } ?: return@executeWithAudit DomainResult.Failure(
                    DomainError(DomainErrorCode.NOT_FOUND, "Signing key tidak ditemukan."),
                )

                val txNow = clockEpochMs()
                val newStatus = when (action) {
                    SigningKeyLifecycleAction.ACTIVATE -> {
                        if (targetKey.status != SigningKeyStatus.PENDING) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.CONFLICT,
                                    "Hanya signing key berstatus PENDING yang dapat diaktifkan.",
                                ),
                            )
                        }
                        val alias = targetKey.keystoreAlias
                        if (alias.isNullOrBlank() || !signingService.isKeyAvailable(alias)) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.SIGNING_UNAVAILABLE,
                                    "Private key untuk key_id ini tidak tersedia di Android Keystore.",
                                ),
                            )
                        }
                        SigningKeyStatus.ACTIVE
                    }
                    SigningKeyLifecycleAction.RETIRE -> {
                        if (targetKey.status != SigningKeyStatus.ACTIVE && targetKey.status != SigningKeyStatus.PENDING) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.CONFLICT,
                                    "Signing key sudah tidak aktif (${targetKey.status.name}).",
                                ),
                            )
                        }
                        SigningKeyStatus.RETIRED
                    }
                    SigningKeyLifecycleAction.REVOKE -> {
                        if (targetKey.status == SigningKeyStatus.REVOKED) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.CONFLICT,
                                    "Signing key sudah berstatus REVOKED.",
                                ),
                            )
                        }
                        SigningKeyStatus.REVOKED
                    }
                }

                val previousStatus = targetKey.status
                val updatedKey = targetKey.copy(
                    status = newStatus,
                    validUntil = if (newStatus == SigningKeyStatus.RETIRED || newStatus == SigningKeyStatus.REVOKED) {
                        txNow
                    } else {
                        targetKey.validUntil
                    },
                    updatedAt = txNow,
                )

                // Jika mengaktifkan key baru, pensiunkan key ACTIVE lama dan arahkan singleton state ke key baru.
                if (action == SigningKeyLifecycleAction.ACTIVATE) {
                    val activeKeys = when (val res = signingKeyRepository.getByStatus(SigningKeyStatus.ACTIVE)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    for (oldKey in activeKeys) {
                        if (oldKey.keyId != updatedKey.keyId) {
                            val retireOld = signingKeyRepository.updateMetadata(
                                oldKey.copy(
                                    status = SigningKeyStatus.RETIRED,
                                    validUntil = txNow,
                                    updatedAt = txNow,
                                ),
                            )
                            if (retireOld is DomainResult.Failure) return@executeWithAudit retireOld
                        }
                    }
                }

                val saveTarget = signingKeyRepository.updateMetadata(updatedKey)
                if (saveTarget is DomainResult.Failure) return@executeWithAudit saveTarget

                val currentState = when (val res = securityStateRepository.getSingleton()) {
                    is DomainResult.Success -> res.value
                    is DomainResult.Failure -> return@executeWithAudit res
                }
                if (currentState != null) {
                    val nextActiveKeyId = when {
                        action == SigningKeyLifecycleAction.ACTIVATE -> updatedKey.keyId
                        currentState.activeSigningKeyId == updatedKey.keyId &&
                            (newStatus == SigningKeyStatus.RETIRED || newStatus == SigningKeyStatus.REVOKED) -> null
                        else -> currentState.activeSigningKeyId
                    }
                    val updateState = securityStateRepository.update(
                        currentState.copy(
                            activeSigningKeyId = nextActiveKeyId,
                            updatedAt = txNow,
                        ),
                    )
                    if (updateState is DomainResult.Failure) return@executeWithAudit updateState
                }

                DomainResult.Success(Triple(updatedKey, previousStatus, newStatus))
            },
            auditRequestBuilder = { (updatedKey, previousStatus, newStatus) ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                    action = auditAction,
                    entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                    entityId = updatedKey.keyId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = trimmedReason,
                    metadataJson = SecurityAuditActions.jsonObject(
                        "keyId" to updatedKey.keyId,
                        "previousStatus" to previousStatus.name,
                        "newStatus" to newStatus.name,
                    ),
                )
            },
        )

        return when (txResult) {
            is DomainResult.Success -> DomainResult.Success(txResult.value.value.first)
            is DomainResult.Failure -> txResult
        }
    }
}

/**
 * Mengekspor hanya public key PEM & fingerprint SHA-256 sesuai kontrak.
 * Tidak pernah membaca atau mengembalikan private key bytes.
 */
class ExportSigningPublicKeyUseCase(
    private val signingKeyRepository: SigningKeyRepository,
    private val signingService: SigningService,
    private val auditService: AuditService,
) {
    suspend operator fun invoke(keyId: String): DomainResult<PublicKeyExport> {
        val metadata = when (val res = signingKeyRepository.getByKeyId(keyId.trim())) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return DomainResult.Failure(
            DomainError(DomainErrorCode.NOT_FOUND, "Metadata signing key tidak ditemukan."),
        )

        val pem = metadata.publicKeyPem
        val fingerprint = metadata.publicKeyFingerprint
        val export = if (!pem.isNullOrBlank() && !fingerprint.isNullOrBlank()) {
            PublicKeyExport(
                keyId = metadata.keyId,
                publicKeyPem = pem,
                publicKeyFingerprint = fingerprint,
                algorithm = metadata.algorithm,
                status = metadata.status,
                rootCertificate = metadata.rootCertificate,
            )
        } else {
            val alias = metadata.keystoreAlias
                ?: return DomainResult.Failure(
                    DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Alias keystore tidak tersedia."),
                )
            when (val res = signingService.exportPublicKey(metadata.keyId, alias)) {
                is DomainResult.Success -> res.value.copy(
                    status = metadata.status,
                    rootCertificate = metadata.rootCertificate,
                )
                is DomainResult.Failure -> return res
            }
        }

        auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.ADMIN,
                actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                action = SecurityAuditActions.SIGNING_KEY_PUBLIC_EXPORTED,
                entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                entityId = export.keyId,
                outcome = AuditOutcome.SUCCESS,
                reason = "Public key dan fingerprint diekspor tanpa private key.",
                metadataJson = SecurityAuditActions.jsonObject(
                    "keyId" to export.keyId,
                    "publicKeyFingerprint" to export.publicKeyFingerprint,
                ),
            ),
        )
        return DomainResult.Success(export)
    }
}

/**
 * Validasi Root authorization (interface-only, fail-closed sampai protokol resmi disetujui).
 * Setiap percobaan otorisasi tidak valid / belum disetujui dicatat sebagai FAILURE di audit ledger.
 */
class VerifyRootAuthorizationUseCase(
    private val signingService: SigningService,
    private val auditService: AuditService,
) {
    suspend operator fun invoke(
        envelope: RootAuthorizationEnvelope,
    ): DomainResult<RootAuthorizationVerification> {
        val result = signingService.verifyRootAuthorization(envelope)
        if (result is DomainResult.Failure) {
            auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                    action = SecurityAuditActions.RECOVERY_AUTHORIZATION_REJECTED,
                    entityType = SecurityAuditActions.ENTITY_ADMIN_SECURITY,
                    entityId = "1",
                    outcome = AuditOutcome.FAILURE,
                    reason = "Root authorization ditolak (invalid atau protokol belum aktif).",
                    metadataJson = SecurityAuditActions.jsonObject(
                        "targetKeyId" to envelope.targetKeyId,
                        "errorCode" to result.error.code.name,
                    ),
                ),
            )
        }
        return result
    }
}
