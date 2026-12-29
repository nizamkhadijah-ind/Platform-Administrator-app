package com.sumberbarokah.adminapp.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.sumberbarokah.adminapp.app.di.AppFoundationInfo
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.DatabaseLifecycleManager
import com.sumberbarokah.adminapp.core.database.RestoreFailureHook
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.BackupRecord
import com.sumberbarokah.adminapp.domain.model.BackupStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.BackupRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class CreateBackupResult(
    val backupRecord: BackupRecord,
    val totalEncryptedBytes: Long,
    val integrityDigestSha256Hex: String,
    val auditEventId: String,
)

data class ValidatedBackupPreview(
    val token: ValidatedBackupToken,
    val displayName: String?,
    val backupId: String,
    val createdAtEpochMs: Long,
    val schemaVersion: Int,
    val appVersion: String,
    val totalFileBytes: Long,
    val cipherSuite: String,
    val kdfId: String,
    val integrityCheckPassed: Boolean,
    val foreignKeyCheckPassed: Boolean,
    val compatibilityPassed: Boolean,
)

data class RestoreBackupResult(
    val backupId: String,
    val restoredAtEpochMs: Long,
    val schemaVersion: Int,
    val appVersion: String,
    val integrityDigestSha256Hex: String,
    val localSigningKeyAvailable: Boolean,
    val auditEventId: String,
)

/**
 * Orkestrator utama Backup, Validasi, dan Atomic Restore T14.
 *
 * Menjaga:
 * - Tidak ada secret (password, derived key, PIN, private key) yang pernah disimpan atau dicatat di log.
 * - Snapshot backup hanya diambil di bawah barrier dengan WAL checkpoint konsisten.
 * - Validasi dilakukan terhadap file sementara privat tanpa menyentuh database aktif.
 * - Restore berjalan dalam maintenance mode dengan rollback copy dan verifikasi reopen.
 */
@Singleton
class BackupManager internal constructor(
    private val stagingBaseDir: File,
    private val databaseLifecycleManager: DatabaseLifecycleManager,
    private val storageGateway: BackupStorageGateway,
    private val backupCrypto: BackupCrypto,
    private val validatedBackupRegistry: ValidatedBackupRegistry,
    private val backupRepository: BackupRepository,
    private val adminSecurityStateRepository: AdminSecurityStateRepository,
    private val signingKeyRepository: SigningKeyRepository,
    private val signingService: SigningService,
    private val auditService: AuditService,
    private val appInfo: AppFoundationInfo,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        databaseLifecycleManager: DatabaseLifecycleManager,
        storageGateway: BackupStorageGateway,
        backupCrypto: BackupCrypto,
        validatedBackupRegistry: ValidatedBackupRegistry,
        backupRepository: BackupRepository,
        adminSecurityStateRepository: AdminSecurityStateRepository,
        signingKeyRepository: SigningKeyRepository,
        signingService: SigningService,
        auditService: AuditService,
        appInfo: AppFoundationInfo,
    ) : this(
        stagingBaseDir = File(context.filesDir, "backup_staging"),
        databaseLifecycleManager = databaseLifecycleManager,
        storageGateway = storageGateway,
        backupCrypto = backupCrypto,
        validatedBackupRegistry = validatedBackupRegistry,
        backupRepository = backupRepository,
        adminSecurityStateRepository = adminSecurityStateRepository,
        signingKeyRepository = signingKeyRepository,
        signingService = signingService,
        auditService = auditService,
        appInfo = appInfo,
    )

    val isMaintenanceMode: StateFlow<Boolean>
        get() = databaseLifecycleManager.isMaintenanceMode

    suspend fun createAndExportBackup(
        destinationUri: String,
        password: CharArray,
        passwordConfirmation: CharArray,
        reauthProof: ReauthenticationProof?,
        note: String? = null,
    ): DomainResult<CreateBackupResult> {
        val passwordCopy = password.copyOf()
        val confirmCopy = passwordConfirmation.copyOf()
        val snapshotFile = File(stagingBaseDir, "snapshot_${UUID.randomUUID()}.db")

        return try {
            val now = clockEpochMs()
            if (reauthProof == null || !reauthProof.isValidAt(now)) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "Autentikasi ulang PIN administrator diperlukan untuk membuat backup.",
                    ),
                )
            }
            if (destinationUri.isBlank()) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "Lokasi tujuan file backup SAF wajib dipilih.",
                        "destinationUri",
                    ),
                )
            }
            val passwordCheck = backupCrypto.validateNewPassword(passwordCopy, confirmCopy)
            if (passwordCheck is DomainResult.Failure) {
                return passwordCheck
            }

            withContext(Dispatchers.IO) {
                cleanupStaleStagingFiles(excludeFile = snapshotFile)

                val schemaVersion = when (val snapRes = databaseLifecycleManager.captureConsistentSnapshot(snapshotFile)) {
                    is DomainResult.Success -> snapRes.value
                    is DomainResult.Failure -> {
                        recordBackupExportFailureBestEffort(snapRes.error)
                        return@withContext snapRes
                    }
                }

                val backupId = "bkp-${idGenerator().replace("-", "").take(16)}"
                val createdAt = clockEpochMs()

                val encrypted = when (val outRes = storageGateway.openOutputStream(destinationUri)) {
                    is DomainResult.Failure -> {
                        recordBackupExportFailureBestEffort(outRes.error)
                        return@withContext outRes
                    }
                    is DomainResult.Success -> {
                        try {
                            outRes.value.use { stream ->
                                backupCrypto.encryptFile(
                                    plaintextFile = snapshotFile,
                                    destinationStream = stream,
                                    password = passwordCopy,
                                    backupId = backupId,
                                    createdAtEpochMs = createdAt,
                                    schemaVersion = schemaVersion,
                                    appVersion = appInfo.versionName,
                                )
                            }
                        } catch (ce: CancellationException) {
                            storageGateway.deleteFailedExport(destinationUri)
                            throw ce
                        } catch (_: Throwable) {
                            storageGateway.deleteFailedExport(destinationUri)
                            DomainResult.Failure(
                                DomainError(
                                    DomainErrorCode.STORAGE_FAILURE,
                                    "Gagal menulis file backup terenkripsi ke SAF.",
                                ),
                            )
                        }
                    }
                }

                // Hapus plaintext snapshot secepat mungkin setelah enkripsi selesai.
                BackupCrypto.secureDeleteTempFile(snapshotFile)

                val encryptedSummary = when (encrypted) {
                    is DomainResult.Success -> encrypted.value
                    is DomainResult.Failure -> {
                        storageGateway.deleteFailedExport(destinationUri)
                        recordBackupExportFailureBestEffort(encrypted.error)
                        return@withContext encrypted
                    }
                }

                // Verifikasi ukuran hasil tulis SAF bila metadata tersedia.
                val verifyMeta = storageGateway.queryMetadata(destinationUri)
                if (verifyMeta is DomainResult.Success) {
                    val reportedSize = verifyMeta.value.sizeBytes
                    if (reportedSize != null && reportedSize != encryptedSummary.totalEncryptedBytes) {
                        storageGateway.deleteFailedExport(destinationUri)
                        val mismatchErr = DomainError(
                            DomainErrorCode.STORAGE_FAILURE,
                            "Verifikasi ukuran file ekspor SAF gagal.",
                        )
                        recordBackupExportFailureBestEffort(mismatchErr)
                        return@withContext DomainResult.Failure(mismatchErr)
                    }
                }

                val sanitizedNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(240)
                val record = BackupRecord(
                    id = idGenerator(),
                    backupId = backupId,
                    fileUri = destinationUri.trim(),
                    schemaVersion = encryptedSummary.header.schemaVersion,
                    appVersion = encryptedSummary.header.appVersion,
                    createdAt = createdAt,
                    fileSize = encryptedSummary.totalEncryptedBytes,
                    cipherSuite = BackupEnvelope.CIPHER_SUITE_NAME,
                    kdfId = BackupEnvelope.KDF_NAME,
                    saltBase64 = encryptedSummary.saltBase64,
                    integrityDigest = encryptedSummary.integrityDigestSha256Hex,
                    status = BackupStatus.EXPORTED,
                    note = sanitizedNote,
                )

                val commitRes = auditService.executeWithAudit(
                    mutation = { backupRepository.record(record) },
                    auditRequestBuilder = {
                        AuditRecordRequest(
                            actorType = AuditActorType.ADMIN,
                            actorId = BackupAuditActions.ADMIN_ACTOR_ID,
                            action = BackupAuditActions.BACKUP_EXPORTED,
                            entityType = BackupAuditActions.ENTITY_BACKUP,
                            entityId = record.backupId,
                            outcome = AuditOutcome.SUCCESS,
                            reason = "Backup terenkripsi diekspor melalui SAF tanpa menyertakan private key atau password.",
                            metadataJson = BackupAuditActions.jsonObject(
                                "backupId" to record.backupId,
                                "schemaVersion" to record.schemaVersion,
                                "appVersion" to record.appVersion,
                                "fileSize" to record.fileSize,
                                "cipherSuite" to record.cipherSuite,
                                "kdfId" to record.kdfId,
                                "integrityDigest" to record.integrityDigest,
                            ),
                        )
                    },
                )

                when (commitRes) {
                    is DomainResult.Success -> DomainResult.Success(
                        CreateBackupResult(
                            backupRecord = record,
                            totalEncryptedBytes = encryptedSummary.totalEncryptedBytes,
                            integrityDigestSha256Hex = encryptedSummary.integrityDigestSha256Hex,
                            auditEventId = commitRes.value.auditEvent.eventId,
                        ),
                    )
                    is DomainResult.Failure -> commitRes
                }
            }
        } finally {
            BackupCrypto.zeroize(passwordCopy)
            BackupCrypto.zeroize(confirmCopy)
            BackupCrypto.secureDeleteTempFile(snapshotFile)
        }
    }

    suspend fun validateBackup(
        sourceUri: String,
        password: CharArray,
    ): DomainResult<ValidatedBackupPreview> {
        val passwordCopy = password.copyOf()
        val stagedFile = File(stagingBaseDir, "validate_${UUID.randomUUID()}.db")
        var keepStagedForToken = false

        return try {
            if (sourceUri.isBlank()) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "Pilih file backup terenkripsi terlebih dahulu.",
                        "sourceUri",
                    ),
                )
            }
            if (passwordCopy.isEmpty()) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "Password backup wajib diisi untuk validasi dan dekripsi.",
                        "password",
                    ),
                )
            }

            withContext(Dispatchers.IO) {
                validatedBackupRegistry.discard(null)
                cleanupStaleStagingFiles(excludeFile = stagedFile)

                val metadata = when (val metaRes = storageGateway.queryMetadata(sourceUri)) {
                    is DomainResult.Success -> metaRes.value
                    is DomainResult.Failure -> return@withContext metaRes
                }
                val knownSize = metadata.sizeBytes
                if (knownSize != null && knownSize > BackupEnvelope.MAX_FILE_BYTES) {
                    return@withContext DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BACKUP_INVALID,
                            "Ukuran file backup melebihi batas maksimum 512 MiB.",
                        ),
                    )
                }

                val decrypted = when (val inRes = storageGateway.openInputStream(sourceUri)) {
                    is DomainResult.Failure -> return@withContext inRes
                    is DomainResult.Success -> inRes.value.use { stream ->
                        backupCrypto.decryptAndVerifyStream(
                            sourceStream = stream,
                            knownFileSize = knownSize,
                            password = passwordCopy,
                            destinationPlaintextFile = stagedFile,
                        )
                    }
                }

                val decryptedSummary = when (decrypted) {
                    is DomainResult.Success -> decrypted.value
                    is DomainResult.Failure -> return@withContext decrypted
                }

                val header = decryptedSummary.header
                val compatibilityResult = verifyCompatibility(
                    backupSchemaVersion = header.schemaVersion,
                    backupAppVersion = header.appVersion,
                )
                if (compatibilityResult is DomainResult.Failure) {
                    return@withContext compatibilityResult
                }

                val sqliteCheck = verifyDecryptedSqlite(
                    dbFile = stagedFile,
                    expectedSchemaVersion = header.schemaVersion,
                )
                if (sqliteCheck is DomainResult.Failure) {
                    return@withContext sqliteCheck
                }

                val stagedPlaintextDigest = BackupCrypto.sha256FileHex(stagedFile)
                    ?: return@withContext DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.STORAGE_FAILURE,
                            "Gagal menghitung digest file hasil validasi.",
                        ),
                    )

                val token = validatedBackupRegistry.register(
                    sourceUri = sourceUri.trim(),
                    fileDigestHex = decryptedSummary.fileIntegrityDigestSha256Hex,
                    header = header,
                    totalFileBytes = decryptedSummary.totalFileBytes,
                    stagedFile = stagedFile,
                    stagedPlaintextSha256Hex = stagedPlaintextDigest,
                    nowEpochMs = clockEpochMs(),
                )
                keepStagedForToken = true

                DomainResult.Success(
                    ValidatedBackupPreview(
                        token = token,
                        displayName = metadata.displayName,
                        backupId = header.backupId,
                        createdAtEpochMs = header.createdAtEpochMs,
                        schemaVersion = header.schemaVersion,
                        appVersion = header.appVersion,
                        totalFileBytes = decryptedSummary.totalFileBytes,
                        cipherSuite = BackupEnvelope.CIPHER_SUITE_NAME,
                        kdfId = BackupEnvelope.KDF_NAME,
                        integrityCheckPassed = true,
                        foreignKeyCheckPassed = true,
                        compatibilityPassed = true,
                    ),
                )
            }
        } finally {
            BackupCrypto.zeroize(passwordCopy)
            if (!keepStagedForToken) {
                BackupCrypto.secureDeleteTempFile(stagedFile)
            }
        }
    }

    suspend fun restoreValidatedBackup(
        token: ValidatedBackupToken,
        reauthProof: ReauthenticationProof?,
        failureHook: RestoreFailureHook = RestoreFailureHook.NONE,
    ): DomainResult<RestoreBackupResult> {
        val now = clockEpochMs()
        if (reauthProof == null || !reauthProof.isValidAt(now)) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.VALIDATION_ERROR,
                    "Autentikasi ulang PIN administrator diperlukan sebelum restore database.",
                ),
            )
        }

        return withContext(Dispatchers.IO) {
            // Ikat ulang token dengan file SAF sumber sebelum memasuki maintenance mode.
            val currentDigestAndSize = when (val inRes = storageGateway.openInputStream(token.sourceUri)) {
                is DomainResult.Failure -> return@withContext inRes
                is DomainResult.Success -> inRes.value.use { BackupCrypto.sha256StreamHex(it) }
            } ?: return@withContext DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BACKUP_INVALID,
                    "Gagal membaca ulang file backup sumber untuk verifikasi identitas sebelum restore.",
                ),
            )

            if (currentDigestAndSize.first != token.fileIntegrityDigestSha256Hex ||
                currentDigestAndSize.second != token.totalFileBytes
            ) {
                validatedBackupRegistry.discard(token.tokenId)
                return@withContext DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.BACKUP_INVALID,
                        "File backup telah berubah sejak validasi atau melebihi batas ukuran.",
                    ),
                )
            }

            val claimed = validatedBackupRegistry.claimForRestore(token, clockEpochMs())
                ?: return@withContext DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.VALIDATION_ERROR,
                        "Token validasi backup sudah kedaluwarsa, tidak cocok sesi ini, atau sudah dipakai. Silakan validasi ulang file.",
                    ),
                )

            try {
                val stagedSha256 = BackupCrypto.sha256FileHex(claimed.stagedPlaintextFile)
                if (stagedSha256 != claimed.stagedPlaintextSha256Hex) {
                    return@withContext DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BACKUP_INVALID,
                            "File staging hasil validasi telah berubah atau rusak.",
                        ),
                    )
                }

                val restoreOutcome = databaseLifecycleManager.runMaintenanceRestore(
                    stagedDbFile = claimed.stagedPlaintextFile,
                    expectedSchemaVersion = token.schemaVersion,
                    failureHook = failureHook,
                ) {
                    val restoredAt = clockEpochMs()
                    val existingByBackupId = when (val getRes = backupRepository.getByBackupId(token.backupId)) {
                        is DomainResult.Success -> getRes.value
                        is DomainResult.Failure -> return@runMaintenanceRestore getRes
                    }
                    val recordBackupId = if (existingByBackupId == null) {
                        token.backupId
                    } else {
                        "${token.backupId}#restored-${idGenerator().replace("-", "").take(8)}"
                    }
                    val restoredRecord = BackupRecord(
                        id = idGenerator(),
                        backupId = recordBackupId,
                        fileUri = token.sourceUri,
                        schemaVersion = token.schemaVersion,
                        appVersion = token.appVersion,
                        createdAt = restoredAt,
                        fileSize = token.totalFileBytes,
                        cipherSuite = BackupEnvelope.CIPHER_SUITE_NAME,
                        kdfId = BackupEnvelope.KDF_NAME,
                        saltBase64 = "restored-from-envelope",
                        integrityDigest = token.fileIntegrityDigestSha256Hex,
                        status = BackupStatus.RESTORED,
                        note = "Restore tervalidasi dari backupId ${token.backupId}",
                    )

                    val auditRes = auditService.executeWithAudit(
                        mutation = { backupRepository.record(restoredRecord) },
                        auditRequestBuilder = {
                            AuditRecordRequest(
                                actorType = AuditActorType.ADMIN,
                                actorId = BackupAuditActions.ADMIN_ACTOR_ID,
                                action = BackupAuditActions.BACKUP_RESTORED,
                                entityType = BackupAuditActions.ENTITY_BACKUP,
                                entityId = token.backupId,
                                outcome = AuditOutcome.SUCCESS,
                                reason = "Database berhasil di-restore dalam maintenance mode dan lulus verifikasi integrity & foreign_key_check.",
                                metadataJson = BackupAuditActions.jsonObject(
                                    "backupId" to token.backupId,
                                    "schemaVersion" to token.schemaVersion,
                                    "appVersion" to token.appVersion,
                                    "integrityDigest" to token.fileIntegrityDigestSha256Hex,
                                ),
                            )
                        },
                    )

                    when (auditRes) {
                        is DomainResult.Failure -> auditRes
                        is DomainResult.Success -> {
                            val localKeyReady = checkLocalSigningKeyAvailable()
                            DomainResult.Success(
                                RestoreBackupResult(
                                    backupId = token.backupId,
                                    restoredAtEpochMs = restoredAt,
                                    schemaVersion = token.schemaVersion,
                                    appVersion = token.appVersion,
                                    integrityDigestSha256Hex = token.fileIntegrityDigestSha256Hex,
                                    localSigningKeyAvailable = localKeyReady,
                                    auditEventId = auditRes.value.auditEvent.eventId,
                                ),
                            )
                        }
                    }
                }

                if (restoreOutcome is DomainResult.Failure && !databaseLifecycleManager.isMaintenanceMode.value) {
                    recordBackupRestoreFailureBestEffort(token.backupId, restoreOutcome.error)
                }

                restoreOutcome
            } finally {
                BackupCrypto.secureDeleteTempFile(claimed.stagedPlaintextFile)
            }
        }
    }

    fun discardValidatedBackup(tokenId: String?) {
        validatedBackupRegistry.discard(tokenId)
    }

    private suspend fun checkLocalSigningKeyAvailable(): Boolean {
        val state = (adminSecurityStateRepository.getSingleton() as? DomainResult.Success)?.value
            ?: return false
        val activeKeyId = state.activeSigningKeyId ?: return false
        val keyMeta = (signingKeyRepository.getByKeyId(activeKeyId) as? DomainResult.Success)?.value
            ?: return false
        val alias = keyMeta.keystoreAlias ?: return false
        return signingService.isKeyAvailable(alias)
    }

    private fun verifyCompatibility(
        backupSchemaVersion: Int,
        backupAppVersion: String,
    ): DomainResult<Unit> {
        if (backupSchemaVersion != AppDatabase.DATABASE_VERSION) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BACKUP_INCOMPATIBLE,
                    "Versi skema database backup ($backupSchemaVersion) tidak kompatibel dengan aplikasi ini (${AppDatabase.DATABASE_VERSION}).",
                ),
            )
        }

        val parsedBackup = parseSemVer(backupAppVersion)
            ?: return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BACKUP_INCOMPATIBLE,
                    "Format versi aplikasi backup ($backupAppVersion) tidak dikenali.",
                ),
            )
        val parsedCurrent = parseSemVer(appInfo.versionName)
            ?: SemVer(0, 1, 0)

        if (parsedBackup.major > parsedCurrent.major ||
            (parsedBackup.major == 0 && parsedCurrent.major == 0 && parsedBackup.minor > parsedCurrent.minor)
        ) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BACKUP_INCOMPATIBLE,
                    "Backup dibuat oleh versi aplikasi lebih baru ($backupAppVersion) yang tidak didukung oleh build ini (${appInfo.versionName}).",
                ),
            )
        }

        return DomainResult.Success(Unit)
    }

    private fun verifyDecryptedSqlite(
        dbFile: File,
        expectedSchemaVersion: Int,
    ): DomainResult<Unit> {
        var db: SQLiteDatabase? = null
        return try {
            db = SQLiteDatabase.openDatabase(
                dbFile.path,
                null,
                SQLiteDatabase.OPEN_READONLY,
            )

            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (!cursor.moveToFirst() || !cursor.getString(0).equals("ok", ignoreCase = true)) {
                    return DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BACKUP_INVALID,
                            "Pemeriksaan integritas SQLite (PRAGMA integrity_check) gagal pada file backup.",
                        ),
                    )
                }
            }

            db.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
                if (cursor.moveToFirst()) {
                    return DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BACKUP_INVALID,
                            "Pelanggaran relasi foreign key (PRAGMA foreign_key_check) ditemukan di dalam file backup.",
                        ),
                    )
                }
            }

            db.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getInt(0) != expectedSchemaVersion) {
                    return DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BACKUP_INCOMPATIBLE,
                            "Versi skema SQLite internal tidak cocok dengan header backup.",
                        ),
                    )
                }
            }

            val foundTables = mutableSetOf<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table'",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    foundTables.add(cursor.getString(0))
                }
            }
            val missingTables = REQUIRED_TABLES.filter { it !in foundTables }
            if (missingTables.isNotEmpty()) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.BACKUP_INVALID,
                        "Struktur tabel database backup tidak lengkap (${missingTables.size} tabel hilang).",
                    ),
                )
            }

            DomainResult.Success(Unit)
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BACKUP_INVALID,
                    "File hasil dekripsi bukan database SQLite Admin App yang valid.",
                ),
            )
        } finally {
            runCatching { db?.close() }
        }
    }

    private fun cleanupStaleStagingFiles(excludeFile: File?) {
        if (!stagingBaseDir.exists()) return
        stagingBaseDir.listFiles()?.forEach { file ->
            if (file != excludeFile && file.isFile) {
                BackupCrypto.secureDeleteTempFile(file)
            }
        }
    }

    private suspend fun recordBackupExportFailureBestEffort(error: DomainError) {
        runCatching {
            auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = BackupAuditActions.ADMIN_ACTOR_ID,
                    action = BackupAuditActions.BACKUP_EXPORT_FAILED,
                    entityType = BackupAuditActions.ENTITY_BACKUP,
                    entityId = null,
                    outcome = AuditOutcome.FAILURE,
                    reason = "Pembuatan atau ekspor backup gagal.",
                    metadataJson = BackupAuditActions.jsonObject(
                        "errorCode" to error.code.name,
                    ),
                ),
            )
        }
    }

    private suspend fun recordBackupRestoreFailureBestEffort(backupId: String, error: DomainError) {
        runCatching {
            auditService.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    actorId = BackupAuditActions.ADMIN_ACTOR_ID,
                    action = BackupAuditActions.BACKUP_RESTORE_FAILED,
                    entityType = BackupAuditActions.ENTITY_BACKUP,
                    entityId = backupId,
                    outcome = AuditOutcome.FAILURE,
                    reason = "Restore gagal dan database aktif dipertahankan/dipulihkan via rollback copy.",
                    metadataJson = BackupAuditActions.jsonObject(
                        "backupId" to backupId,
                        "errorCode" to error.code.name,
                    ),
                ),
            )
        }
    }

    private data class SemVer(val major: Int, val minor: Int, val patch: Int)

    private fun parseSemVer(raw: String): SemVer? {
        val clean = raw.trim().substringBefore('-').substringBefore('+')
        if (clean.isEmpty()) return null
        val parts = clean.split('.')
        if (parts.size < 2 || parts.size > 3) return null
        val major = parts[0].toIntOrNull() ?: return null
        val minor = parts[1].toIntOrNull() ?: return null
        val patch = if (parts.size == 3) parts[2].toIntOrNull() ?: return null else 0
        if (major < 0 || minor < 0 || patch < 0) return null
        return SemVer(major, minor, patch)
    }

    companion object {
        private val REQUIRED_TABLES = listOf(
            "products",
            "tenants",
            "devices",
            "device_binding_history",
            "plans",
            "plan_entitlements",
            "subscriptions",
            "payments",
            "payment_allocations",
            "license_records",
            "issuance_requests",
            "signing_keys",
            "credit_lots",
            "credit_ledger",
            "audit_events",
            "backup_records",
            "admin_security_state",
        )
    }
}
