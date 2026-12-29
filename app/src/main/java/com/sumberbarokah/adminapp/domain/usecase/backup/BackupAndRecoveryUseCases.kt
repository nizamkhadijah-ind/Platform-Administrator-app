package com.sumberbarokah.adminapp.domain.usecase.backup

import com.sumberbarokah.adminapp.core.backup.BackupAuditActions
import com.sumberbarokah.adminapp.core.backup.BackupManager
import com.sumberbarokah.adminapp.core.backup.CreateBackupResult
import com.sumberbarokah.adminapp.core.backup.RestoreBackupResult
import com.sumberbarokah.adminapp.core.backup.ValidatedBackupPreview
import com.sumberbarokah.adminapp.core.backup.ValidatedBackupToken
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.BackupRecord
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.BackupRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyRootAuthorizationUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class ObserveBackupHistoryUseCase(
    private val backupRepository: BackupRepository,
) {
    operator fun invoke(): Flow<List<BackupRecord>> = backupRepository.observeAll()
}

class CreateBackupUseCase(
    private val backupManager: BackupManager,
) {
    suspend operator fun invoke(
        destinationUri: String,
        password: CharArray,
        passwordConfirmation: CharArray,
        reauthProof: ReauthenticationProof?,
        note: String? = null,
    ): DomainResult<CreateBackupResult> = backupManager.createAndExportBackup(
        destinationUri = destinationUri,
        password = password,
        passwordConfirmation = passwordConfirmation,
        reauthProof = reauthProof,
        note = note,
    )
}

class ValidateBackupUseCase(
    private val backupManager: BackupManager,
) {
    suspend operator fun invoke(
        sourceUri: String,
        password: CharArray,
    ): DomainResult<ValidatedBackupPreview> = backupManager.validateBackup(
        sourceUri = sourceUri,
        password = password,
    )

    fun discardToken(tokenId: String?) {
        backupManager.discardValidatedBackup(tokenId)
    }
}

class RestoreBackupUseCase(
    private val backupManager: BackupManager,
) {
    suspend operator fun invoke(
        validatedToken: ValidatedBackupToken,
        reauthProof: ReauthenticationProof?,
    ): DomainResult<RestoreBackupResult> = backupManager.restoreValidatedBackup(
        token = validatedToken,
        reauthProof = reauthProof,
    )
}

data class RecoveryReadinessStatus(
    val deviceStatus: AdministratorDeviceStatus?,
    val activeSigningKeyId: String?,
    val activeSigningKeyFingerprint: String?,
    val activeKeyPresentInLocalKeystore: Boolean,
    val pendingRecoveryKeys: List<SigningKey>,
    val rootPublicKeyProvisioned: Boolean,
)

class GetRecoveryReadinessUseCase(
    private val adminSecurityStateRepository: AdminSecurityStateRepository,
    private val signingKeyRepository: SigningKeyRepository,
    private val signingService: SigningService,
) {
    suspend operator fun invoke(): DomainResult<RecoveryReadinessStatus> {
        val state = when (val res = adminSecurityStateRepository.getSingleton()) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val activeKeyId = state?.activeSigningKeyId
        val activeKeyMeta = if (!activeKeyId.isNullOrBlank()) {
            when (val res = signingKeyRepository.getByKeyId(activeKeyId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            }
        } else {
            null
        }
        val pendingAll = when (val res = signingKeyRepository.getByStatus(SigningKeyStatus.PENDING)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val localKeyPresent = activeKeyMeta?.keystoreAlias?.let { alias ->
            signingService.isKeyAvailable(alias)
        } ?: false
        val pendingKeys = pendingAll.filter { key ->
            key.keystoreAlias?.let { signingService.isKeyAvailable(it) } == true
        }

        // Root public key tepercaya dan protokol Root authorization resmi belum diprovision.
        val rootProvisioned = false

        return DomainResult.Success(
            RecoveryReadinessStatus(
                deviceStatus = state?.administratorDeviceStatus,
                activeSigningKeyId = activeKeyId,
                activeSigningKeyFingerprint = activeKeyMeta?.publicKeyFingerprint,
                activeKeyPresentInLocalKeystore = localKeyPresent,
                pendingRecoveryKeys = pendingKeys,
                rootPublicKeyProvisioned = rootProvisioned,
            ),
        )
    }
}

/**
 * Menyiapkan pasangan kunci baru (PENDING) di Android Keystore pada perangkat pengganti.
 * Kunci ini TIDAK pernah menjadi ACTIVE tanpa Root authorization resmi yang valid.
 */
class PrepareReplacementKeyPairUseCase(
    private val signingKeyRepository: SigningKeyRepository,
    private val signingService: SigningService,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        reauthProof: ReauthenticationProof?,
    ): DomainResult<SigningKey> {
        val now = clockEpochMs()
        if (reauthProof == null || !reauthProof.isValidAt(now)) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Autentikasi ulang PIN administrator diperlukan untuk membuat keypair perangkat baru.",
                ),
            )
        }

        val keyId = "rec-${idGenerator().replace("-", "").take(12)}"
        var createdAlias: String? = null
        return try {
            val created = when (val genRes = signingService.generateAdminSigningKey(keyId)) {
                is DomainResult.Success -> {
                    createdAlias = genRes.value.keystoreAlias
                    genRes.value
                }
                is DomainResult.Failure -> return genRes
            }

            val txRes = auditService.executeWithAudit(
                mutation = {
                    val txNow = clockEpochMs()
                    val entity = SigningKey(
                        id = idGenerator(),
                        keyId = created.keyId,
                        keyRole = SigningKeyRole.ADMIN_SIGNING,
                        algorithm = created.algorithm,
                        publicKeyPem = created.publicKeyPem,
                        publicKeyFingerprint = created.publicKeyFingerprint,
                        keystoreAlias = created.keystoreAlias,
                        status = SigningKeyStatus.PENDING,
                        validFrom = created.validFrom,
                        validUntil = null,
                        rootCertificate = null,
                        createdAt = txNow,
                        updatedAt = txNow,
                    )
                    when (val save = signingKeyRepository.saveMetadata(entity)) {
                        is DomainResult.Success -> DomainResult.Success(entity)
                        is DomainResult.Failure -> save
                    }
                },
                auditRequestBuilder = { savedKey ->
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = BackupAuditActions.ADMIN_ACTOR_ID,
                        action = BackupAuditActions.RECOVERY_KEYPAIR_GENERATED,
                        entityType = "signing_keys",
                        entityId = savedKey.keyId,
                        outcome = AuditOutcome.SUCCESS,
                        reason = "Keypair perangkat pengganti (PENDING) dibuat di Android Keystore; aktivasi tetap menunggu Root authorization.",
                        metadataJson = BackupAuditActions.jsonObject(
                            "keyId" to savedKey.keyId,
                            "publicKeyFingerprint" to savedKey.publicKeyFingerprint,
                            "status" to savedKey.status.name,
                        ),
                    )
                },
            )

            when (txRes) {
                is DomainResult.Success -> {
                    createdAlias = null
                    DomainResult.Success(txRes.value.value)
                }
                is DomainResult.Failure -> {
                    createdAlias?.let { signingService.deleteUncommittedKey(it) }
                    createdAlias = null
                    txRes
                }
            }
        } catch (ce: CancellationException) {
            createdAlias?.let { signingService.deleteUncommittedKey(it) }
            throw ce
        }
    }
}

data class SubmitRecoveryAuthorizationRequest(
    val targetKeyId: String,
    val rawRootEnvelope: String,
    val oldDeviceNoLongerUsedConfirmed: Boolean,
    val oldDeviceOperationallyDeactivatedConfirmed: Boolean,
    val reauthProof: ReauthenticationProof?,
)

/**
 * Mengajukan aktivasi otoritas baru dengan Root authorization.
 * Fail-closed (`RECOVERY_NOT_AUTHORIZED`) bila konfirmasi operasional pemilik tidak lengkap
 * atau Root public key / protokol authorization resmi belum tersedia.
 * Tidak pernah mengaktifkan otoritas hanya bermodal password backup atau PIN lokal.
 */
class SubmitRootRecoveryAuthorizationUseCase(
    private val signingKeyRepository: SigningKeyRepository,
    private val signingService: SigningService,
    private val verifyRootAuthorizationUseCase: VerifyRootAuthorizationUseCase,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        request: SubmitRecoveryAuthorizationRequest,
    ): DomainResult<Unit> {
        val now = clockEpochMs()
        if (request.reauthProof == null || !request.reauthProof.isValidAt(now)) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Autentikasi ulang PIN diperlukan untuk mengajukan otorisasi recovery.",
                ),
            )
        }
        if (!request.oldDeviceNoLongerUsedConfirmed || !request.oldDeviceOperationallyDeactivatedConfirmed) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Pemilik wajib mengonfirmasi bahwa perangkat lama tidak digunakan lagi dan telah dinonaktifkan secara operasional.",
                    "oldDeviceDeactivated",
                ),
            )
        }
        val cleanKeyId = request.targetKeyId.trim()
        if (cleanKeyId.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Pilih keypair perangkat baru berstatus PENDING terlebih dahulu.",
                    "targetKeyId",
                ),
            )
        }
        val targetKey = when (val res = signingKeyRepository.getByKeyId(cleanKeyId)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        } ?: return DomainResult.Failure(
            DomainError(
                DomainErrorCode.NOT_FOUND,
                "Metadata keypair pengganti tidak ditemukan.",
            ),
        )
        if (targetKey.status != SigningKeyStatus.PENDING) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CONFLICT,
                    "Keypair recovery harus berstatus PENDING sebelum diotorisasi.",
                ),
            )
        }
        val alias = targetKey.keystoreAlias
        if (alias.isNullOrBlank() || !signingService.isKeyAvailable(alias)) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.SIGNING_UNAVAILABLE,
                    "Private key pengganti tidak ditemukan di Android Keystore perangkat ini.",
                ),
            )
        }

        val envelope = RootAuthorizationEnvelope(
            rawEnvelope = request.rawRootEnvelope.trim(),
            targetKeyId = cleanKeyId,
            protocolVersion = null,
        )

        return when (val verifyRes = verifyRootAuthorizationUseCase(envelope)) {
            is DomainResult.Failure -> verifyRes
            is DomainResult.Success -> {
                // Tetap fail-closed hingga protokol aktivasi Root resmi diimplementasikan & diaudit.
                when (val activation = signingService.activateNewAdministratorKey(envelope)) {
                    is DomainResult.Failure -> {
                        auditService.record(
                            AuditRecordRequest(
                                actorType = AuditActorType.ADMIN,
                                actorId = BackupAuditActions.ADMIN_ACTOR_ID,
                                action = BackupAuditActions.RECOVERY_AUTHORIZATION_REJECTED,
                                entityType = BackupAuditActions.ENTITY_RECOVERY,
                                entityId = "1",
                                outcome = AuditOutcome.FAILURE,
                                reason = "Aktivasi Root authorization tetap terkunci sampai kontrak protokol resmi tersedia.",
                                metadataJson = BackupAuditActions.jsonObject(
                                    "targetKeyId" to cleanKeyId,
                                    "errorCode" to activation.error.code.name,
                                ),
                            ),
                        )
                        activation
                    }
                    is DomainResult.Success -> DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.RECOVERY_NOT_AUTHORIZED,
                            "Protokol aktivasi Root authorization belum disetujui untuk produksi.",
                        ),
                    )
                }
            }
        }
    }
}
