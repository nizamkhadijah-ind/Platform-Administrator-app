package com.sumberbarokah.adminapp.domain.usecase.security

import com.sumberbarokah.adminapp.core.backup.BackupCrypto
import com.sumberbarokah.adminapp.core.security.AdminKeyIdentity
import com.sumberbarokah.adminapp.core.security.RecoverableSigningKeyStore
import com.sumberbarokah.adminapp.core.security.SigningKeyBackupCrypto
import com.sumberbarokah.adminapp.core.security.SigningKeyBackupPreview
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import kotlinx.coroutines.CancellationException
import java.util.UUID

/**
 * Mengekspor cadangan terenkripsi (`SBADM-KEY` v1) dari signing key recoverable.
 *
 * Ketentuan:
 * - Wajib memiliki `ReauthenticationProof` PIN yang masih berlaku.
 * - Menolak kunci legacy Android Keystore yang tidak dapat diekspor.
 * - Tidak pernah mengembalikan atau mencatat private key plaintext maupun password.
 * - Men-zeroize seluruh buffer sensitif (password & PKCS#8) di blok `finally`.
 */
class ExportSigningKeyBackupUseCase(
    private val signingKeyRepository: SigningKeyRepository,
    private val recoverableKeyStore: RecoverableSigningKeyStore,
    private val backupCrypto: BackupCrypto,
    private val keyBackupCrypto: SigningKeyBackupCrypto,
    private val auditService: AuditService,
    private val appVersion: String,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    data class ExportResult(
        val keyId: String,
        val fingerprintSha256: String,
        val backupBytesLength: Int,
        val exportedAtEpochMs: Long,
    )

    suspend operator fun invoke(
        keyId: String,
        password: CharArray,
        passwordConfirmation: CharArray,
        reauthProof: ReauthenticationProof?,
        writeBackupBytes: (ByteArray) -> DomainResult<Unit>,
    ): DomainResult<ExportResult> {
        val now = clockEpochMs()
        val cleanKeyId = keyId.trim()
        val pwCopy = password.copyOf()
        val confirmCopy = passwordConfirmation.copyOf()

        return try {
            if (reauthProof == null || !reauthProof.isValidAt(now)) {
                return failure(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Autentikasi ulang PIN diperlukan sebelum mencadangkan kunci penandatangan.",
                )
            }
            when (val pwCheck = backupCrypto.validateNewPassword(pwCopy, confirmCopy)) {
                is DomainResult.Failure -> return pwCheck
                is DomainResult.Success -> Unit
            }

            val metadata = when (val res = signingKeyRepository.getByKeyId(cleanKeyId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            } ?: return failure(DomainErrorCode.NOT_FOUND, "Data kunci identitas tidak ditemukan.")

            if (!AdminKeyIdentity.isRecoverableAlias(metadata.keystoreAlias) || !recoverableKeyStore.hasKey(cleanKeyId)) {
                recordFailure(cleanKeyId, DomainErrorCode.SIGNING_UNAVAILABLE, "Kunci lama tidak dapat dicadangkan ulang.")
                return failure(
                    DomainErrorCode.SIGNING_UNAVAILABLE,
                    "Kunci ini adalah kunci lama yang tersimpan non-exportable di perangkat sehingga tidak dapat dicadangkan. Buat kunci baru yang mendukung pemulihan bila diperlukan.",
                )
            }

            val encryptedResult = recoverableKeyStore.withDecryptedKeyMaterial(cleanKeyId) { verifiedKeyId, fp, spki, pkcs8 ->
                keyBackupCrypto.encryptKeyBackup(
                    keyId = verifiedKeyId,
                    fingerprintSha256 = fp,
                    spkiBytes = spki,
                    pkcs8Bytes = pkcs8,
                    password = pwCopy,
                    appVersion = appVersion,
                    createdAtEpochMs = now,
                ).let { res ->
                    when (res) {
                        is DomainResult.Success -> DomainResult.Success(Triple(verifiedKeyId, fp, res.value))
                        is DomainResult.Failure -> res
                    }
                }
            }

            val (verifiedKeyId, verifiedFingerprint, encryptedBytes) = when (encryptedResult) {
                is DomainResult.Success -> encryptedResult.value
                is DomainResult.Failure -> {
                    recordFailure(cleanKeyId, encryptedResult.error.code, encryptedResult.error.message)
                    return encryptedResult
                }
            }

            when (val writeRes = writeBackupBytes(encryptedBytes)) {
                is DomainResult.Failure -> {
                    recordFailure(verifiedKeyId, writeRes.error.code, writeRes.error.message)
                    return writeRes
                }
                is DomainResult.Success -> Unit
            }

            recoverableKeyStore.recordBackupCompleted(verifiedKeyId, now)

            auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                    action = SecurityAuditActions.SIGNING_KEY_BACKUP_EXPORTED,
                    entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                    entityId = verifiedKeyId,
                    outcome = AuditOutcome.SUCCESS,
                    reason = "Cadangan kunci terenkripsi (SBADM-KEY v1) berhasil diekspor oleh administrator.",
                    metadataJson = SecurityAuditActions.jsonObject(
                        "keyId" to verifiedKeyId,
                        "fingerprintSha256" to verifiedFingerprint,
                        "formatId" to SigningKeyBackupCrypto.FORMAT_ID,
                        "sizeBytes" to encryptedBytes.size,
                    ),
                ),
            )

            DomainResult.Success(
                ExportResult(
                    keyId = verifiedKeyId,
                    fingerprintSha256 = verifiedFingerprint,
                    backupBytesLength = encryptedBytes.size,
                    exportedAtEpochMs = now,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            BackupCrypto.zeroize(pwCopy)
            BackupCrypto.zeroize(confirmCopy)
        }
    }

    private suspend fun recordFailure(keyId: String, code: DomainErrorCode, reason: String) {
        auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.ADMIN,
                actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                action = SecurityAuditActions.SIGNING_KEY_BACKUP_FAILED,
                entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                entityId = keyId.ifEmpty { "-" },
                outcome = AuditOutcome.FAILURE,
                reason = reason,
                metadataJson = SecurityAuditActions.jsonObject(
                    "keyId" to keyId,
                    "errorCode" to code.name,
                ),
            ),
        )
    }

    private fun failure(code: DomainErrorCode, message: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(code = code, message = message))
}

/**
 * Memvalidasi file cadangan kunci (`SBADM-KEY` v1) secara menyeluruh (tanpa mengubah kunci aktif!)
 * untuk menampilkan ringkasan identitas publik sebelum administrator mengonfirmasi pemulihan.
 */
class ValidateSigningKeyBackupUseCase(
    private val signingKeyRepository: SigningKeyRepository,
    private val keyBackupCrypto: SigningKeyBackupCrypto,
) {
    suspend operator fun invoke(
        backupBytes: ByteArray,
        password: CharArray,
    ): DomainResult<SigningKeyBackupPreview> {
        val pwCopy = password.copyOf()
        var validatedPayload: com.sumberbarokah.adminapp.core.security.ValidatedKeyBackupPayload? = null
        return try {
            val payload = when (val res = keyBackupCrypto.decryptAndValidateKeyBackup(backupBytes, pwCopy)) {
                is DomainResult.Success -> {
                    validatedPayload = res.value
                    res.value
                }
                is DomainResult.Failure -> return res
            }
            val existingById = when (val res = signingKeyRepository.getByKeyId(payload.header.keyId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            }
            if (existingById != null && !existingById.publicKeyFingerprint.isNullOrBlank() &&
                !AdminKeyIdentity.constantTimeHexEquals(
                    existingById.publicKeyFingerprint,
                    payload.header.fingerprintSha256,
                )
            ) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.CONFLICT,
                        message = "ID kunci ${payload.header.keyId} sudah tercatat di perangkat dengan kode pengenal kunci berbeda. Pemulihan diblokir demi keamanan.",
                    ),
                )
            }
            val activeKeys = when (val res = signingKeyRepository.getByStatus(SigningKeyStatus.ACTIVE)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            }
            val activeAdminKey = activeKeys.firstOrNull { it.keyRole == SigningKeyRole.ADMIN_SIGNING }
            DomainResult.Success(
                SigningKeyBackupPreview(
                    formatId = payload.header.formatId,
                    formatVersion = payload.header.formatVersion,
                    keyId = payload.header.keyId,
                    algorithm = payload.header.algorithm,
                    curve = payload.header.curve,
                    fingerprintSha256 = payload.header.fingerprintSha256,
                    createdAtEpochMs = payload.header.createdAtEpochMs,
                    appVersion = payload.header.appVersion,
                    alreadyExistsLocally = existingById != null,
                    activeKeyIdToReplace = activeAdminKey?.keyId,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            validatedPayload?.clearSensitive()
            BackupCrypto.zeroize(pwCopy)
        }
    }
}

/**
 * Memulihkan Administrator Signing Key dari cadangan terenkripsi `SBADM-KEY` v1.
 *
 * Menjalankan seluruh 13 langkah keamanan secara ketat:
 * validasi header/ukuran/versi, AES-GCM+AAD, PKCS#8+SPKI EC P-256, random challenge sign+verify,
 * recompute fingerprint & `key_id`, reauthentication PIN, konfirmasi eksplisit jika mengganti
 * kunci aktif berbeda, re-enkripsi lokal via Android Keystore wrapper, simpan metadata & audit
 * secara atomik tanpa menghapus kunci lama (kunci lama diubah menjadi `RETIRED` bila diganti).
 */
class RestoreSigningKeyUseCase(
    private val signingKeyRepository: SigningKeyRepository,
    private val securityStateRepository: AdminSecurityStateRepository,
    private val recoverableKeyStore: RecoverableSigningKeyStore,
    private val keyBackupCrypto: SigningKeyBackupCrypto,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        backupBytes: ByteArray,
        password: CharArray,
        reauthProof: ReauthenticationProof?,
        confirmReplaceActiveKey: Boolean,
        activateRestoredKey: Boolean = true,
    ): DomainResult<SigningKey> {
        val now = clockEpochMs()
        val pwCopy = password.copyOf()
        var validatedPayload: com.sumberbarokah.adminapp.core.security.ValidatedKeyBackupPayload? = null
        var newlyWrittenAlias: String? = null

        return try {
            if (reauthProof == null || !reauthProof.isValidAt(now)) {
                return failure(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Autentikasi ulang PIN diperlukan untuk memulihkan kunci identitas.",
                )
            }

            // Langkah 3–8: validasi penuh file cadangan sebelum menyentuh penyimpanan lokal maupun DB.
            val payload = when (val res = keyBackupCrypto.decryptAndValidateKeyBackup(backupBytes, pwCopy)) {
                is DomainResult.Success -> {
                    validatedPayload = res.value
                    res.value
                }
                is DomainResult.Failure -> {
                    recordFailure("-", res.error.code, res.error.message)
                    return res
                }
            }

            val keyId = payload.header.keyId
            val fingerprint = payload.header.fingerprintSha256
            val spkiBytes = payload.header.spkiBytes

            // Cek konflik metadata yang sudah ada.
            val existingById = when (val res = signingKeyRepository.getByKeyId(keyId)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            }
            if (existingById != null && !existingById.publicKeyFingerprint.isNullOrBlank() &&
                !AdminKeyIdentity.constantTimeHexEquals(existingById.publicKeyFingerprint, fingerprint)
            ) {
                val msg = "Kunci dengan ID $keyId sudah tercatat dengan kode pengenal berbeda. Pemulihan diblokir demi keamanan."
                recordFailure(keyId, DomainErrorCode.CONFLICT, msg)
                return failure(DomainErrorCode.CONFLICT, msg)
            }

            val activeKeys = when (val res = signingKeyRepository.getByStatus(SigningKeyStatus.ACTIVE)) {
                is DomainResult.Success -> res.value
                is DomainResult.Failure -> return res
            }
            val replacingOtherActive = activeKeys.any {
                it.keyRole == SigningKeyRole.ADMIN_SIGNING && it.keyId != keyId
            }
            if (activateRestoredKey && replacingOtherActive && !confirmReplaceActiveKey) {
                val msg = "Konfirmasi eksplisit diperlukan sebelum mengganti kunci aktif saat ini."
                recordFailure(keyId, DomainErrorCode.VALIDATION_ERROR, msg)
                return failure(DomainErrorCode.VALIDATION_ERROR, msg)
            }

            // Langkah 11: re-enkripsi private key ke penyimpanan lokal terenkripsi.
            val existedInStoreBefore = recoverableKeyStore.hasKey(keyId)
            val stored = when (
                val res = recoverableKeyStore.storeRecoveredKey(
                    keyId = keyId,
                    spkiBytes = spkiBytes,
                    fingerprintSha256 = fingerprint,
                    pkcs8Bytes = payload.pkcs8Bytes,
                    createdAtEpochMs = payload.header.createdAtEpochMs,
                )
            ) {
                is DomainResult.Success -> {
                    if (!existedInStoreBefore) {
                        newlyWrittenAlias = res.value.keystoreAlias
                    }
                    res.value
                }
                is DomainResult.Failure -> {
                    recordFailure(keyId, res.error.code, res.error.message)
                    return res
                }
            }

            // Langkah 12–13: commit metadata publik, pensiunkan kunci lama (tanpa menghapus!), dan catat audit secara atomik.
            val txResult = auditService.executeWithAudit(
                mutation = {
                    val txNow = clockEpochMs()
                    val currentActive = when (val res = signingKeyRepository.getByStatus(SigningKeyStatus.ACTIVE)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    val targetStatus = if (activateRestoredKey) SigningKeyStatus.ACTIVE else SigningKeyStatus.PENDING
                    val replacedIds = mutableListOf<String>()

                    if (activateRestoredKey) {
                        for (oldKey in currentActive) {
                            if (oldKey.keyRole == SigningKeyRole.ADMIN_SIGNING && oldKey.keyId != keyId) {
                                val retireRes = signingKeyRepository.updateMetadata(
                                    oldKey.copy(
                                        status = SigningKeyStatus.RETIRED,
                                        validUntil = txNow,
                                        updatedAt = txNow,
                                    ),
                                )
                                if (retireRes is DomainResult.Failure) return@executeWithAudit retireRes
                                replacedIds.add(oldKey.keyId)
                            }
                        }
                    }

                    val existingTx = when (val res = signingKeyRepository.getByKeyId(keyId)) {
                        is DomainResult.Success -> res.value
                        is DomainResult.Failure -> return@executeWithAudit res
                    }
                    val savedKey = if (existingTx != null) {
                        val updated = existingTx.copy(
                            algorithm = AdminKeyIdentity.ALGORITHM,
                            publicKeyPem = stored.publicKeyPem,
                            publicKeyFingerprint = stored.publicKeyFingerprint,
                            keystoreAlias = stored.keystoreAlias,
                            status = targetStatus,
                            validUntil = if (targetStatus == SigningKeyStatus.ACTIVE) null else existingTx.validUntil,
                            updatedAt = txNow,
                        )
                        val updRes = signingKeyRepository.updateMetadata(updated)
                        if (updRes is DomainResult.Failure) return@executeWithAudit updRes
                        updated
                    } else {
                        val inserted = SigningKey(
                            id = idGenerator(),
                            keyId = stored.keyId,
                            keyRole = SigningKeyRole.ADMIN_SIGNING,
                            algorithm = AdminKeyIdentity.ALGORITHM,
                            publicKeyPem = stored.publicKeyPem,
                            publicKeyFingerprint = stored.publicKeyFingerprint,
                            keystoreAlias = stored.keystoreAlias,
                            status = targetStatus,
                            validFrom = stored.validFrom,
                            validUntil = null,
                            rootCertificate = null,
                            createdAt = txNow,
                            updatedAt = txNow,
                        )
                        val insRes = signingKeyRepository.saveMetadata(inserted)
                        if (insRes is DomainResult.Failure) return@executeWithAudit insRes
                        inserted
                    }

                    if (activateRestoredKey) {
                        val state = when (val res = securityStateRepository.getSingleton()) {
                            is DomainResult.Success -> res.value
                            is DomainResult.Failure -> return@executeWithAudit res
                        }
                        if (state != null) {
                            val updState = securityStateRepository.update(
                                state.copy(
                                    activeSigningKeyId = savedKey.keyId,
                                    updatedAt = txNow,
                                ),
                            )
                            if (updState is DomainResult.Failure) return@executeWithAudit updState
                        }
                    }

                    DomainResult.Success(savedKey to replacedIds.toList())
                },
                auditRequestBuilder = { (savedKey, replacedIds) ->
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                        action = SecurityAuditActions.SIGNING_KEY_RESTORED,
                        entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                        entityId = savedKey.keyId,
                        outcome = AuditOutcome.SUCCESS,
                        reason = "Kunci identitas Administrator dipulihkan dari cadangan terenkripsi tanpa menghapus kunci lama.",
                        metadataJson = SecurityAuditActions.jsonObject(
                            "keyId" to savedKey.keyId,
                            "fingerprintSha256" to savedKey.publicKeyFingerprint,
                            "status" to savedKey.status.name,
                            "replacedKeyIds" to replacedIds.joinToString(","),
                        ),
                    )
                },
            )

            return when (txResult) {
                is DomainResult.Success -> {
                    newlyWrittenAlias = null
                    recoverableKeyStore.recordBackupCompleted(keyId, payload.header.createdAtEpochMs)
                    DomainResult.Success(txResult.value.value.first)
                }
                is DomainResult.Failure -> {
                    newlyWrittenAlias?.let { recoverableKeyStore.deleteUncommittedAlias(it) }
                    newlyWrittenAlias = null
                    txResult
                }
            }
        } catch (ce: CancellationException) {
            newlyWrittenAlias?.let { recoverableKeyStore.deleteUncommittedAlias(it) }
            throw ce
        } finally {
            validatedPayload?.clearSensitive()
            BackupCrypto.zeroize(pwCopy)
        }
    }

    private suspend fun recordFailure(keyId: String, code: DomainErrorCode, reason: String) {
        auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.ADMIN,
                actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                action = SecurityAuditActions.SIGNING_KEY_RESTORE_FAILED,
                entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                entityId = keyId.ifEmpty { "-" },
                outcome = AuditOutcome.FAILURE,
                reason = reason,
                metadataJson = SecurityAuditActions.jsonObject(
                    "keyId" to keyId,
                    "errorCode" to code.name,
                ),
            ),
        )
    }

    private fun failure(code: DomainErrorCode, message: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(code = code, message = message))
}
