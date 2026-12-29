package com.sumberbarokah.adminapp

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.app.di.AppFoundationInfo
import com.sumberbarokah.adminapp.core.backup.BackupCrypto
import com.sumberbarokah.adminapp.core.backup.BackupDocumentMetadata
import com.sumberbarokah.adminapp.core.backup.BackupManager
import com.sumberbarokah.adminapp.core.backup.BackupStorageGateway
import com.sumberbarokah.adminapp.core.backup.ValidatedBackupRegistry
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.core.database.DatabaseLifecycleManager
import com.sumberbarokah.adminapp.core.database.RestoreFailureHook
import com.sumberbarokah.adminapp.core.database.migration.AppDatabaseMigrations
import com.sumberbarokah.adminapp.core.security.PendingContractRootAuthorizationVerifier
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.data.repository.AdminSecurityStateRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.BackupRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.data.repository.SigningKeyRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.TenantRepositoryImpl
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.backup.GetRecoveryReadinessUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.PrepareReplacementKeyPairUseCase
import com.sumberbarokah.adminapp.domain.usecase.backup.SubmitRecoveryAuthorizationRequest
import com.sumberbarokah.adminapp.domain.usecase.backup.SubmitRootRecoveryAuthorizationUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyRootAuthorizationUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Pengujian integrasi Room + SQLite WAL + SAF gateway + Rollback + Recovery T14 (TC-14, TC-14A, TC-14B).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupRestoreRoomTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var rollbackDir: File
    private lateinit var stagingDir: File
    private lateinit var safDir: File
    private lateinit var lifecycleManager: DatabaseLifecycleManager
    private lateinit var storageGateway: LocalDirSafGateway
    private lateinit var backupCrypto: BackupCrypto
    private lateinit var registry: ValidatedBackupRegistry
    private lateinit var signingService: TestKeystoreSigningService
    private lateinit var backupManager: BackupManager
    private lateinit var tenantRepository: TenantRepositoryImpl
    private lateinit var auditRepository: AuditRepositoryImpl
    private lateinit var backupRepository: BackupRepositoryImpl
    private lateinit var signingKeyRepository: SigningKeyRepositoryImpl
    private lateinit var securityStateRepository: AdminSecurityStateRepositoryImpl
    private lateinit var auditService: DefaultAuditService

    private var clockMs = 1_750_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val root = tempFolder.root
        dbFile = File(root, "db/platform_admin.db")
        rollbackDir = File(root, "rollback")
        stagingDir = File(root, "staging")
        safDir = File(root, "saf").apply { mkdirs() }

        lifecycleManager = DatabaseLifecycleManager(
            databaseFile = dbFile,
            rollbackBaseDir = rollbackDir,
            databaseFactory = {
                Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .addMigrations(*AppDatabaseMigrations.ALL_MIGRATIONS)
                    .addCallback(AppDatabaseCallback())
                    .build()
            },
        )
        storageGateway = LocalDirSafGateway(safDir)
        backupCrypto = BackupCrypto()
        registry = ValidatedBackupRegistry()
        signingService = TestKeystoreSigningService()

        val txRunner = RoomTransactionRunner(lifecycleManager)
        auditRepository = AuditRepositoryImpl(lifecycleManager.daoProxy { it.auditEventDao() })
        backupRepository = BackupRepositoryImpl(lifecycleManager.daoProxy { it.backupRecordDao() })
        tenantRepository = TenantRepositoryImpl(
            productDao = lifecycleManager.daoProxy { it.productDao() },
            tenantDao = lifecycleManager.daoProxy { it.tenantDao() },
        )
        signingKeyRepository = SigningKeyRepositoryImpl(lifecycleManager.daoProxy { it.signingKeyDao() })
        securityStateRepository = AdminSecurityStateRepositoryImpl(lifecycleManager.daoProxy { it.adminSecurityStateDao() })

        auditService = DefaultAuditService(
            auditRepository = auditRepository,
            transactionRunner = txRunner,
            clockEpochMs = { clockMs++ },
        )

        backupManager = BackupManager(
            stagingBaseDir = stagingDir,
            databaseLifecycleManager = lifecycleManager,
            storageGateway = storageGateway,
            backupCrypto = backupCrypto,
            validatedBackupRegistry = registry,
            backupRepository = backupRepository,
            adminSecurityStateRepository = securityStateRepository,
            signingKeyRepository = signingKeyRepository,
            signingService = signingService,
            auditService = auditService,
            appInfo = AppFoundationInfo(
                applicationId = "com.sumberbarokah.adminapp",
                versionName = "0.1.0",
                versionCode = 1,
            ),
            clockEpochMs = { clockMs++ },
        )
    }

    @After
    fun tearDown() {
        runCatching { lifecycleManager.currentDatabase().close() }
    }

    private fun validReauth(): ReauthenticationProof {
        val now = clockMs
        return ReauthenticationProof(verifiedAtEpochMs = now - 1000L, expiresAtEpochMs = now + 120_000L)
    }

    private suspend fun insertTenant(id: String, tenantId: String, name: String) {
        val res = tenantRepository.create(
            Tenant(
                id = id,
                tenantId = tenantId,
                productId = "POS_PARFUM",
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = name,
                ownerName = "Pemilik Uji",
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = clockMs,
                updatedAt = clockMs,
            ),
        )
        assertTrue(res.isSuccess)
    }

    @Test
    fun `backup captures WAL committed data validate leaves active DB untouched and restore swaps atomically`() = runBlocking {
        // Seed initial tenant (committed in WAL)
        insertTenant(id = "ten-uuid-1", tenantId = "pos-tenant-1", name = "Toko Parfum A")
        val safUri = "content://test.saf/backup_1.sbadm"

        val exportRes = backupManager.createAndExportBackup(
            destinationUri = safUri,
            password = "BackupPassword#2026".toCharArray(),
            passwordConfirmation = "BackupPassword#2026".toCharArray(),
            reauthProof = validReauth(),
            note = "Backup sebelum perubahan",
        )
        assertTrue("Export harus sukses: ${exportRes.errorOrNull()}", exportRes is DomainResult.Success)
        val exportedFile = storageGateway.fileFor(safUri)
        assertTrue(exportedFile.exists())
        // Pastikan staging temp plaintext dibersihkan setelah ekspor
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
        // Pastikan password tidak ada di file backup terenkripsi
        assertFalse(exportedFile.readBytes().decodeToString().contains("BackupPassword#2026"))

        // Mutasi database aktif SETELAH backup dibuat
        insertTenant(id = "ten-uuid-2", tenantId = "pos-tenant-2", name = "Toko Baru Sementara")
        assertNotNull((tenantRepository.getByTenantId("pos-tenant-2") as DomainResult.Success).value)
        val auditCountBeforeValidate = (auditRepository.count() as DomainResult.Success).value
        val backupCountBeforeValidate = (backupRepository.count() as DomainResult.Success).value

        // ValidateBackup tidak boleh menyentuh database aktif
        val validateRes = backupManager.validateBackup(
            sourceUri = safUri,
            password = "BackupPassword#2026".toCharArray(),
        )
        assertTrue("Validate harus sukses: ${validateRes.errorOrNull()}", validateRes is DomainResult.Success)
        val preview = (validateRes as DomainResult.Success).value
        assertTrue(preview.integrityCheckPassed)
        assertTrue(preview.foreignKeyCheckPassed)
        assertTrue(preview.compatibilityPassed)
        assertEquals(auditCountBeforeValidate, (auditRepository.count() as DomainResult.Success).value)
        assertEquals(backupCountBeforeValidate, (backupRepository.count() as DomainResult.Success).value)
        assertNotNull((tenantRepository.getByTenantId("pos-tenant-2") as DomainResult.Success).value)

        // Restore membutuhkan reauthentication proof valid
        val unauthedRestore = backupManager.restoreValidatedBackup(preview.token, reauthProof = null)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, unauthedRestore.errorOrNull()?.code)

        // Restore terautentikasi mengganti database aktif secara atomik dan membersihkan staging/rollback
        val restoreRes = backupManager.restoreValidatedBackup(preview.token, reauthProof = validReauth())
        assertTrue("Restore harus sukses: ${restoreRes.errorOrNull()}", restoreRes is DomainResult.Success)
        assertFalse(lifecycleManager.isMaintenanceMode.value)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
        assertEquals(0, rollbackDir.listFiles()?.size ?: 0)

        // Toko Parfum A kembali utuh; Toko Baru Sementara hilang karena state sebelum mutasi dipulihkan
        assertNotNull((tenantRepository.getByTenantId("pos-tenant-1") as DomainResult.Success).value)
        assertNull((tenantRepository.getByTenantId("pos-tenant-2") as DomainResult.Success).value)
    }

    @Test
    fun `validate rejects incompatible schema appVersion integrity failure and foreign key violation without touching active DB`() = runBlocking {
        insertTenant(id = "ten-uuid-base", tenantId = "pos-base", name = "Toko Base")
        val validUri = "content://test.saf/valid_base.sbadm"
        backupManager.createAndExportBackup(
            destinationUri = validUri,
            password = "BackupPassword#2026".toCharArray(),
            passwordConfirmation = "BackupPassword#2026".toCharArray(),
            reauthProof = validReauth(),
        ) as DomainResult.Success

        // Ambil snapshot terenkripsi tidak kompatibel (appVersion 2.0.0)
        val incompatSnap = File(tempFolder.root, "incompat.db").apply {
            writeBytes(dbFile.readBytes())
        }
        val incompatUri = "content://test.saf/incompat_app.sbadm"
        storageGateway.openOutputStream(incompatUri).getOrNull()!!.use { out ->
            backupCrypto.encryptFile(
                plaintextFile = incompatSnap,
                destinationStream = out,
                password = "BackupPassword#2026".toCharArray(),
                backupId = "bkp-incompat",
                createdAtEpochMs = clockMs,
                schemaVersion = 1,
                appVersion = "2.0.0",
            )
        }
        val incompatRes = backupManager.validateBackup(incompatUri, "BackupPassword#2026".toCharArray())
        assertEquals(DomainErrorCode.BACKUP_INCOMPATIBLE, incompatRes.errorOrNull()?.code)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)

        // Simulasikan file dengan pelanggaran PRAGMA foreign_key_check
        val fkBadDb = File(tempFolder.root, "fk_bad.db").apply {
            writeBytes(dbFile.readBytes())
        }
        SQLiteDatabase.openDatabase(fkBadDb.path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("PRAGMA foreign_keys = OFF")
            raw.execSQL(
                """
                INSERT INTO devices (id, device_id, product_id, tenant_id, device_label, status, created_at, updated_at)
                VALUES ('dev-orphan', 'DEV-X', 'POS_PARFUM', 'missing-tenant-ref', 'Kasir X', 'ACTIVE', 1000, 1000)
                """.trimIndent(),
            )
        }
        val fkBadUri = "content://test.saf/fk_bad.sbadm"
        storageGateway.openOutputStream(fkBadUri).getOrNull()!!.use { out ->
            backupCrypto.encryptFile(
                plaintextFile = fkBadDb,
                destinationStream = out,
                password = "BackupPassword#2026".toCharArray(),
                backupId = "bkp-fkbad",
                createdAtEpochMs = clockMs,
                schemaVersion = 2,
                appVersion = "0.1.0",
            )
        }
        val fkRes = backupManager.validateBackup(fkBadUri, "BackupPassword#2026".toCharArray())
        assertEquals(DomainErrorCode.BACKUP_INVALID, fkRes.errorOrNull()?.code)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)

        // Simulasikan file dengan kerusakan PRAGMA integrity_check
        val corruptSqliteDb = File(tempFolder.root, "corrupt_sqlite.db").apply {
            writeBytes(ByteArray(4096) { 0x55 })
        }
        val corruptUri = "content://test.saf/corrupt_sqlite.sbadm"
        storageGateway.openOutputStream(corruptUri).getOrNull()!!.use { out ->
            backupCrypto.encryptFile(
                plaintextFile = corruptSqliteDb,
                destinationStream = out,
                password = "BackupPassword#2026".toCharArray(),
                backupId = "bkp-corrupt",
                createdAtEpochMs = clockMs,
                schemaVersion = 2,
                appVersion = "0.1.0",
            )
        }
        val corruptRes = backupManager.validateBackup(corruptUri, "BackupPassword#2026".toCharArray())
        assertEquals(DomainErrorCode.BACKUP_INVALID, corruptRes.errorOrNull()?.code)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `restore rollback restores active database when failure occurs at close swap reopen or audit stages`() = runBlocking {
        insertTenant(id = "ten-uuid-orig", tenantId = "pos-orig", name = "Toko Awal")
        val uri = "content://test.saf/rollback_test.sbadm"
        backupManager.createAndExportBackup(
            destinationUri = uri,
            password = "BackupPassword#2026".toCharArray(),
            passwordConfirmation = "BackupPassword#2026".toCharArray(),
            reauthProof = validReauth(),
        ) as DomainResult.Success

        // Tambah data baru pada DB aktif yang harus tetap utuh bila restore gagal
        insertTenant(id = "ten-uuid-keep", tenantId = "pos-keep", name = "Toko Pertahankan")

        val hooks = listOf(
            object : RestoreFailureHook {
                override fun onBeforeClose() = throw IllegalStateException("Simulasi gagal close")
            },
            object : RestoreFailureHook {
                override fun onBeforeSwap() = throw IllegalStateException("Simulasi gagal swap")
            },
            object : RestoreFailureHook {
                override fun onBeforeReopen() = throw IllegalStateException("Simulasi gagal reopen")
            },
            object : RestoreFailureHook {
                override fun onBeforeAudit() = throw IllegalStateException("Simulasi gagal audit")
            },
        )

        for (hook in hooks) {
            val preview = (backupManager.validateBackup(uri, "BackupPassword#2026".toCharArray()) as DomainResult.Success).value
            val failedRestore = backupManager.restoreValidatedBackup(
                token = preview.token,
                reauthProof = validReauth(),
                failureHook = hook,
            )
            assertTrue("Restore harus gagal karena simulasi error", failedRestore.isFailure)
            assertFalse("Maintenance mode harus keluar jika rollback sukses", lifecycleManager.isMaintenanceMode.value)
            assertNotNull((tenantRepository.getByTenantId("pos-keep") as DomainResult.Success).value)
            assertEquals(0, stagingDir.listFiles()?.size ?: 0)
            assertEquals(0, rollbackDir.listFiles()?.size ?: 0)
        }
    }

    @Test
    fun `tampered source file between validate and restore is rejected before touching active DB`() = runBlocking {
        insertTenant(id = "ten-1", tenantId = "pos-1", name = "Toko 1")
        val uri = "content://test.saf/tamper_after_validate.sbadm"
        backupManager.createAndExportBackup(
            destinationUri = uri,
            password = "BackupPassword#2026".toCharArray(),
            passwordConfirmation = "BackupPassword#2026".toCharArray(),
            reauthProof = validReauth(),
        ) as DomainResult.Success

        val preview = (backupManager.validateBackup(uri, "BackupPassword#2026".toCharArray()) as DomainResult.Success).value
        // Modifikasi file SAF setelah validasi
        val file = storageGateway.fileFor(uri)
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0xFF).toByte()
        file.writeBytes(bytes)

        val restoreRes = backupManager.restoreValidatedBackup(preview.token, reauthProof = validReauth())
        assertEquals(DomainErrorCode.BACKUP_INVALID, restoreRes.errorOrNull()?.code)
        assertFalse(lifecycleManager.isMaintenanceMode.value)
    }

    @Test
    fun `cross-device recovery prepares PENDING keypair and remains fail-closed RECOVERY_NOT_AUTHORIZED without Root authority`() = runBlocking {
        // Backup dari perangkat lama menyisakan metadata activeSigningKeyId yang tidak ada di Keystore baru
        signingService.availableAliases.clear()
        val oldKey = SigningKey(
            id = "sk-old-1",
            keyId = "adm-old",
            keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = null,
            publicKeyPem = "PEM-OLD",
            publicKeyFingerprint = "fp-old",
            keystoreAlias = "admin_signing_adm-old",
            status = SigningKeyStatus.ACTIVE,
            validFrom = clockMs,
            validUntil = null,
            rootCertificate = null,
            createdAt = clockMs,
            updatedAt = clockMs,
        )
        signingKeyRepository.saveMetadata(oldKey)

        val readinessUseCase = GetRecoveryReadinessUseCase(
            adminSecurityStateRepository = securityStateRepository,
            signingKeyRepository = signingKeyRepository,
            signingService = signingService,
        )
        val prepareUseCase = PrepareReplacementKeyPairUseCase(
            signingKeyRepository = signingKeyRepository,
            signingService = signingService,
            auditService = auditService,
            clockEpochMs = { clockMs++ },
        )
        val submitAuthUseCase = SubmitRootRecoveryAuthorizationUseCase(
            signingKeyRepository = signingKeyRepository,
            signingService = signingService,
            verifyRootAuthorizationUseCase = VerifyRootAuthorizationUseCase(signingService, auditService),
            auditService = auditService,
            clockEpochMs = { clockMs++ },
        )

        val readinessBefore = (readinessUseCase() as DomainResult.Success).value
        assertFalse(readinessBefore.activeKeyPresentInLocalKeystore)
        assertFalse(readinessBefore.rootPublicKeyProvisioned)

        // Buat keypair pengganti di perangkat baru (hanya PENDING, tidak langsung ACTIVE)
        val newKeyRes = prepareUseCase(validReauth()) as DomainResult.Success
        assertEquals(SigningKeyStatus.PENDING, newKeyRes.value.status)

        // Tolak jika konfirmasi pemilik belum dicentang
        val missingConfirmRes = submitAuthUseCase(
            SubmitRecoveryAuthorizationRequest(
                targetKeyId = newKeyRes.value.keyId,
                rawRootEnvelope = "DUMMY_ROOT_AUTH",
                oldDeviceNoLongerUsedConfirmed = true,
                oldDeviceOperationallyDeactivatedConfirmed = false,
                reauthProof = validReauth(),
            ),
        )
        assertEquals(DomainErrorCode.VALIDATION_ERROR, missingConfirmRes.errorOrNull()?.code)

        // Tolak fail-closed (RECOVERY_NOT_AUTHORIZED) walaupun konfirmasi & PIN lokal valid
        val authRes = submitAuthUseCase(
            SubmitRecoveryAuthorizationRequest(
                targetKeyId = newKeyRes.value.keyId,
                rawRootEnvelope = "FORGED_OR_UNPROVISIONED_ROOT_AUTH",
                oldDeviceNoLongerUsedConfirmed = true,
                oldDeviceOperationallyDeactivatedConfirmed = true,
                reauthProof = validReauth(),
            ),
        )
        assertEquals(DomainErrorCode.RECOVERY_NOT_AUTHORIZED, authRes.errorOrNull()?.code)

        // Pastikan key pengganti tetap PENDING (PIN/password backup tidak pernah mengaktifkan otoritas baru)
        val reloaded = (signingKeyRepository.getByKeyId(newKeyRes.value.keyId) as DomainResult.Success).value!!
        assertEquals(SigningKeyStatus.PENDING, reloaded.status)
    }

    private class LocalDirSafGateway(
        private val rootDir: File,
    ) : BackupStorageGateway {

        fun fileFor(uriString: String): File {
            val sanitized = uriString.substringAfterLast('/').ifBlank { UUID.randomUUID().toString() }
            return File(rootDir, sanitized)
        }

        override fun queryMetadata(uriString: String): DomainResult<BackupDocumentMetadata> {
            val file = fileFor(uriString)
            return DomainResult.Success(
                BackupDocumentMetadata(
                    displayName = file.name,
                    sizeBytes = if (file.exists()) file.length() else null,
                ),
            )
        }

        override fun openInputStream(uriString: String): DomainResult<InputStream> {
            val file = fileFor(uriString)
            return if (file.exists()) {
                DomainResult.Success(FileInputStream(file))
            } else {
                DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "File SAF tidak ditemukan."))
            }
        }

        override fun openOutputStream(uriString: String): DomainResult<OutputStream> {
            val file = fileFor(uriString)
            file.parentFile?.mkdirs()
            return DomainResult.Success(FileOutputStream(file, false))
        }

        override fun deleteFailedExport(uriString: String) {
            fileFor(uriString).delete()
        }
    }

    private class TestKeystoreSigningService : SigningService {
        val availableAliases = mutableSetOf<String>()
        private val rootVerifier = PendingContractRootAuthorizationVerifier()

        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)

        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> {
            val alias = "admin_signing_$keyId"
            availableAliases.add(alias)
            return DomainResult.Success(
                KeyCreationResult(
                    keyId = keyId,
                    keystoreAlias = alias,
                    publicKeyPem = "-----BEGIN PUBLIC KEY-----\nTEST\n-----END PUBLIC KEY-----",
                    publicKeyFingerprint = "fp-$keyId",
                    algorithm = null,
                    validFrom = 1_750_000_000_000L,
                ),
            )
        }

        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Unavailable"))

        override fun isKeyAvailable(keystoreAlias: String): Boolean = keystoreAlias in availableAliases

        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Pending contract"))

        override fun signPosCanonicalResponse(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Not used"))

        override fun verifyRootAuthorization(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> =
            rootVerifier.verify(authorizationEnvelope)

        override fun activateNewAdministratorKey(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<PublicKeyExport> =
            DomainResult.Failure(DomainError(DomainErrorCode.RECOVERY_NOT_AUTHORIZED, "Protokol Root belum tersedia."))

        override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> {
            availableAliases.remove(keystoreAlias)
            return DomainResult.Success(Unit)
        }
    }
}
