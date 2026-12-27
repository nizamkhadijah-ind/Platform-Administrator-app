package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.security.AdminSessionState
import com.sumberbarokah.adminapp.core.security.AdministratorAuthManager
import com.sumberbarokah.adminapp.core.security.AndroidKeystoreSigningService
import com.sumberbarokah.adminapp.core.security.PendingContractRootAuthorizationVerifier
import com.sumberbarokah.adminapp.core.security.SecurityModule
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyLifecycleAction
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.security.BootstrapAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ChangeAdministratorPinUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ExportSigningPublicKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.GenerateSigningKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.GetAdministratorSetupStateUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ManageSigningKeyLifecycleUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.SecurityAuditActions
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.VerifyRootAuthorizationUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.PrivateKey

class AdminSecurityUnitTest {

    @Test
    fun firstRunBootstrap_runsOnce_andRejectsSecondBootstrapAndMismatch() = runBlocking {
        val env = TestSecurityEnv()
        val initialState = env.getSetupState().getOrNull()!!
        assertTrue(initialState.setupRequired)
        assertFalse(initialState.pinConfigured)

        // Konfirmasi tidak cocok ditolak dan tidak membuat key maupun state setengah aktif.
        val mismatch = env.bootstrap("246810".toCharArray(), "246811".toCharArray())
        assertTrue(mismatch is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, mismatch.errorOrNull()?.code)
        assertEquals("pinConfirmation", mismatch.errorOrNull()?.field)
        assertTrue(env.signingService.generatedAliases.isEmpty())
        assertNull(env.securityRepo.state)
        assertTrue(env.keyRepo.keys.isEmpty())

        // PIN semua digit sama ditolak.
        val weakPin = env.bootstrap("111111".toCharArray(), "111111".toCharArray())
        assertTrue(weakPin is DomainResult.Failure)

        // Bootstrap pertama berhasil.
        val first = env.bootstrap("246810".toCharArray(), "246810".toCharArray())
        assertTrue(first is DomainResult.Success)
        val storedState = env.securityRepo.state!!
        assertNotNull(storedState.pinVerifier)
        assertNotNull(storedState.pinSalt)
        // PIN plaintext tidak pernah disimpan.
        assertFalse(storedState.pinVerifier!!.contains("246810"))
        assertFalse(storedState.pinSalt!!.contains("246810"))
        assertTrue(storedState.pinVerifier!!.startsWith("pbkdf2-sha256$"))
        // Audit tidak memuat PIN, verifier, atau salt.
        val bootstrapAudit = env.auditRepo.events.last()
        assertEquals(SecurityAuditActions.ADMIN_BOOTSTRAP_COMPLETED, bootstrapAudit.action)
        assertFalse(bootstrapAudit.metadataJson.contains("246810"))
        assertFalse(bootstrapAudit.metadataJson.contains(storedState.pinVerifier!!))
        assertFalse(bootstrapAudit.metadataJson.contains(storedState.pinSalt!!))
        // Algorithm kontrak tetap null (pending).
        assertNull(env.keyRepo.keys.values.single().algorithm)

        // Bootstrap kedua wajib ditolak dengan CONFLICT.
        val second = env.bootstrap("357911".toCharArray(), "357911".toCharArray())
        assertTrue(second is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, second.errorOrNull()?.code)
        assertEquals(1, env.keyRepo.keys.size)
    }

    @Test
    fun wrongPin_incrementsFailedAttempts_triggersLockout_andValidPinUnlocksAfterExpiry() = runBlocking {
        val env = TestSecurityEnv()
        assertTrue(env.bootstrap("482690".toCharArray(), "482690".toCharArray()).isSuccess)

        repeat(PinSecurityPolicy.LOCKOUT_THRESHOLD - 1) { index ->
            val res = env.unlock("999999".toCharArray()).getOrNull()
            assertTrue(res is PinVerificationResult.WrongPin)
            assertEquals(index + 1, (res as PinVerificationResult.WrongPin).failedAttempts)
        }

        // Percobaan salah ke-5 memicu lockout.
        val lockoutRes = env.unlock("999999".toCharArray()).getOrNull()
        assertTrue(lockoutRes is PinVerificationResult.LockedOut)
        assertEquals(AdministratorDeviceStatus.LOCKED, env.securityRepo.state?.administratorDeviceStatus)
        assertEquals(SecurityAuditActions.ADMIN_LOCKOUT_TRIGGERED, env.auditRepo.events.last().action)

        // Selama lockout aktif, PIN benar sekalipun harus tetap ditolak.
        env.nowMs += 5_000L
        val blockedEvenWithValidPin = env.unlock("482690".toCharArray()).getOrNull()
        assertTrue(blockedEvenWithValidPin is PinVerificationResult.LockedOut)

        // Setelah lockout berakhir, PIN benar membuka App Lock dan mereset failedAttempts.
        env.nowMs += 30_000L
        val unlocked = env.unlock("482690".toCharArray()).getOrNull()
        assertTrue(unlocked is PinVerificationResult.Unlocked)
        assertEquals(0, env.securityRepo.state?.failedAttempts)
        assertNull(env.securityRepo.state?.lockoutUntil)
        assertEquals(AdministratorDeviceStatus.ACTIVE, env.securityRepo.state?.administratorDeviceStatus)
    }

    @Test
    fun changePin_requiresReauthentication_andAppliesNewPinOnlyAfterCommit() = runBlocking {
        val env = TestSecurityEnv()
        assertTrue(env.bootstrap("135790".toCharArray(), "135790".toCharArray()).isSuccess)
        val originalVerifier = env.securityRepo.state!!.pinVerifier

        // PIN lama salah -> ditolak, verifier tidak berubah, failed_attempts bertambah & tercatat audit.
        val wrongCurrent = env.changePin(
            currentPin = "999999".toCharArray(),
            newPin = "246802".toCharArray(),
            newPinConfirmation = "246802".toCharArray(),
        )
        assertTrue(wrongCurrent is DomainResult.Failure)
        assertEquals(originalVerifier, env.securityRepo.state!!.pinVerifier)
        assertEquals(1, env.securityRepo.state!!.failedAttempts)
        assertEquals(SecurityAuditActions.ADMIN_PIN_CHANGE_FAILED, env.auditRepo.events.last().action)

        // Simulasi kegagalan penyimpanan saat commit PIN baru -> PIN lama tetap berlaku.
        env.securityRepo.failNextUpdate = true
        val failedCommit = env.changePin(
            currentPin = "135790".toCharArray(),
            newPin = "246802".toCharArray(),
            newPinConfirmation = "246802".toCharArray(),
        )
        assertTrue(failedCommit is DomainResult.Failure)
        assertEquals(originalVerifier, env.securityRepo.state!!.pinVerifier)
        assertTrue(env.unlock("135790".toCharArray()).getOrNull() is PinVerificationResult.Unlocked)

        // Perubahan valid -> commit sukses, PIN lama ditolak, PIN baru membuka App Lock.
        val changed = env.changePin(
            currentPin = "135790".toCharArray(),
            newPin = "246802".toCharArray(),
            newPinConfirmation = "246802".toCharArray(),
        )
        assertTrue(changed is DomainResult.Success)
        assertNotEquals(originalVerifier, env.securityRepo.state!!.pinVerifier)
        assertTrue(env.unlock("135790".toCharArray()).getOrNull() is PinVerificationResult.WrongPin)
        assertTrue(env.unlock("246802".toCharArray()).getOrNull() is PinVerificationResult.Unlocked)
    }

    @Test
    fun failedBootstrapOrKeyCreation_leavesNoHalfActiveState() = runBlocking {
        // Skenario 1: Keystore gagal membuat key.
        val keyFailEnv = TestSecurityEnv()
        keyFailEnv.signingService.failNextGenerate = true
        val keyFailResult = keyFailEnv.bootstrap("246810".toCharArray(), "246810".toCharArray())
        assertTrue(keyFailResult is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, keyFailResult.errorOrNull()?.code)
        assertNull(keyFailEnv.securityRepo.state)
        assertTrue(keyFailEnv.keyRepo.keys.isEmpty())
        assertEquals(SecurityAuditActions.ADMIN_BOOTSTRAP_FAILED, keyFailEnv.auditRepo.events.last().action)

        // Skenario 2: Audit/DB commit gagal setelah key dibuat -> DB rollback & key sementara dibersihkan.
        val auditFailEnv = TestSecurityEnv()
        auditFailEnv.auditRepo.failNextAppend = true
        val auditFailResult = auditFailEnv.bootstrap("246810".toCharArray(), "246810".toCharArray())
        assertTrue(auditFailResult is DomainResult.Failure)
        assertNull(auditFailEnv.securityRepo.state)
        assertTrue(auditFailEnv.keyRepo.keys.isEmpty())
        assertTrue(auditFailEnv.signingService.generatedAliases.isEmpty())
        assertTrue(auditFailEnv.signingService.deletedAliases.isNotEmpty())
    }

    @Test
    fun signingServiceContract_doesNotExposePrivateKey_andFailsClosedOnSignAndRootAuth() = runBlocking {
        // Pastikan interface SigningService tidak pernah mengembalikan PrivateKey atau ByteArray.
        val methods = SigningService::class.java.declaredMethods
        for (method in methods) {
            assertFalse(
                "Method ${method.name} tidak boleh menyebut private key",
                method.name.contains("private", ignoreCase = true),
            )
            assertNotEquals(PrivateKey::class.java, method.returnType)
            assertNotEquals(ByteArray::class.java, method.returnType)
        }

        // SecurityModule hanya mengikat implementasi produksi AndroidKeystoreSigningService & PendingContract verifier.
        val bindSigningMethod = SecurityModule::class.java.declaredMethods.first { it.name == "bindSigningService" }
        assertEquals(AndroidKeystoreSigningService::class.java, bindSigningMethod.parameterTypes.single())
        val bindRootMethod = SecurityModule::class.java.declaredMethods.first { it.name == "bindRootAuthorizationVerifier" }
        assertEquals(PendingContractRootAuthorizationVerifier::class.java, bindRootMethod.parameterTypes.single())

        // Pastikan sign() fail-closed bila signing unavailable.
        val verifier = PendingContractRootAuthorizationVerifier()
        val keystoreService = AndroidKeystoreSigningService(verifier)
        val signRes = keystoreService.sign("adm-test", "admin_signing_adm-test", "payload".toByteArray())
        assertTrue(signRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, signRes.errorOrNull()?.code)

        // Root authorization palsu / invalid wajib ditolak dan dicatat sebagai audit FAILURE.
        val env = TestSecurityEnv()
        val rootInvalid = env.verifyRootAuth(
            RootAuthorizationEnvelope(rawEnvelope = "fake-root-signature", targetKeyId = "adm-new"),
        )
        assertTrue(rootInvalid is DomainResult.Failure)
        assertEquals(DomainErrorCode.RECOVERY_NOT_AUTHORIZED, rootInvalid.errorOrNull()?.code)
        assertEquals(SecurityAuditActions.RECOVERY_AUTHORIZATION_REJECTED, env.auditRepo.events.last().action)
        assertEquals(AuditOutcome.FAILURE, env.auditRepo.events.last().outcome)
    }

    @Test
    fun keyLifecycle_andPublicKeyExport_preserveMetadataAndAuditWithoutPrivateKey() = runBlocking {
        val env = TestSecurityEnv()
        val bootstrap = env.bootstrap("246810".toCharArray(), "246810".toCharArray()).getOrNull()!!
        val proof = (env.unlock("246810".toCharArray()).getOrNull() as PinVerificationResult.Unlocked).reauthenticationProof

        val generated = env.generateKey(proof, "adm-key-2").getOrNull()!!
        assertEquals(SigningKeyStatus.PENDING, generated.status)

        val exported = env.exportPublicKey(generated.keyId).getOrNull()!!
        assertTrue(exported.publicKeyPem.contains("BEGIN PUBLIC KEY"))
        assertFalse(exported.publicKeyPem.contains("PRIVATE KEY"))
        assertTrue(exported.publicKeyFingerprint.length == 64)

        val activated = env.manageKeyLifecycle(
            keyId = generated.keyId,
            action = SigningKeyLifecycleAction.ACTIVATE,
            reason = "Rotasi key terencana",
            reauthProof = proof,
        ).getOrNull()!!
        assertEquals(SigningKeyStatus.ACTIVE, activated.status)
        assertEquals(SigningKeyStatus.RETIRED, env.keyRepo.keys[bootstrap.signingKeyId]?.status)
        assertEquals(generated.keyId, env.securityRepo.state?.activeSigningKeyId)

        val revoked = env.manageKeyLifecycle(
            keyId = generated.keyId,
            action = SigningKeyLifecycleAction.REVOKE,
            reason = "Uji pencabutan metadata key",
            reauthProof = proof,
        ).getOrNull()!!
        assertEquals(SigningKeyStatus.REVOKED, revoked.status)
        assertNull(env.securityRepo.state?.activeSigningKeyId)
        // Metadata key lama tidak pernah dihapus.
        assertEquals(2, env.keyRepo.keys.size)
    }

    @Test
    fun authManager_locksOnBackground_andBiometricNeverBypassesLockoutOrRecovery() {
        val manager = AdministratorAuthManager()
        val setup = com.sumberbarokah.adminapp.domain.model.AdministratorSetupState(
            setupRequired = false,
            pinConfigured = true,
            activeSigningKeyId = "adm-1",
            activeSigningKeyStatus = SigningKeyStatus.ACTIVE,
            administratorDeviceStatus = AdministratorDeviceStatus.LOCKED,
            recoveryRequired = false,
            failedAttempts = 5,
            lockoutUntil = 100_000L,
        )
        manager.applySetupState(setup, nowEpochMs = 10_000L)
        assertTrue(manager.sessionState.value is AdminSessionState.Locked)
        // Biometrik tidak boleh membuka saat lockout aktif.
        assertFalse(manager.markUnlockedByBiometric(nowEpochMs = 20_000L))

        // Biometrik tidak boleh membuka saat RECOVERY_REQUIRED.
        manager.applySetupState(setup.copy(recoveryRequired = true, administratorDeviceStatus = AdministratorDeviceStatus.RECOVERY_REQUIRED, lockoutUntil = null))
        assertTrue(manager.sessionState.value is AdminSessionState.RecoveryRequired)
        assertFalse(manager.markUnlockedByBiometric(nowEpochMs = 20_000L))

        // Saat ACTIVE dan tidak lockout, biometrik boleh membuka convenience gate tapi tidak memberi reauthProof.
        manager.applySetupState(setup.copy(administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE, failedAttempts = 0, lockoutUntil = null))
        assertTrue(manager.markUnlockedByBiometric(nowEpochMs = 20_000L))
        assertTrue(manager.sessionState.value is AdminSessionState.Unlocked)
        assertNull(manager.consumeValidReauthProof(nowEpochMs = 20_000L))

        // Saat app masuk background, App Lock aktif kembali.
        manager.onAppBackgrounded()
        assertTrue(manager.sessionState.value is AdminSessionState.Locked)
    }

    @Test
    fun cancellationException_isPropagatedWithoutSwallowing() = runBlocking {
        val env = TestSecurityEnv()
        env.signingService.throwCancellationOnGenerate = true
        var cancelled = false
        try {
            env.bootstrap("246810".toCharArray(), "246810".toCharArray())
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertNull(env.securityRepo.state)
        assertTrue(env.keyRepo.keys.isEmpty())
    }

    // ===== Test Harness (hanya ada di src/test/) =====

    private class TestSecurityEnv {
        var nowMs: Long = 1_700_000_000_000L
        private var idSeq = 0
        private fun nextId(): String = "id-${++idSeq}"

        val securityRepo = InMemoryAdminSecurityStateRepository()
        val keyRepo = InMemorySigningKeyRepository()
        val auditRepo = InMemoryAuditRepository()
        val signingService = TestStubSigningService()
        val txRunner = RollbackTransactionRunner(securityRepo, keyRepo, auditRepo)
        val policy = PinSecurityPolicy(iterationCount = 1_000)
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs }, idGenerator = ::nextId)

        val getSetupState = GetAdministratorSetupStateUseCase(securityRepo, keyRepo)
        val bootstrap = BootstrapAdministratorUseCase(securityRepo, keyRepo, signingService, auditService, policy, { nowMs }, ::nextId)
        val unlock = UnlockAdministratorUseCase(securityRepo, auditService, txRunner, policy, { nowMs })
        val changePin = ChangeAdministratorPinUseCase(securityRepo, unlock, auditService, policy, { nowMs })
        val generateKey = GenerateSigningKeyUseCase(keyRepo, signingService, auditService, { nowMs }, ::nextId)
        val manageKeyLifecycle = ManageSigningKeyLifecycleUseCase(keyRepo, securityRepo, signingService, auditService, { nowMs })
        val exportPublicKey = ExportSigningPublicKeyUseCase(keyRepo, signingService, auditService)
        val verifyRootAuth = VerifyRootAuthorizationUseCase(signingService, auditService)
    }

    private class RollbackTransactionRunner(
        private val securityRepo: InMemoryAdminSecurityStateRepository,
        private val keyRepo: InMemorySigningKeyRepository,
        private val auditRepo: InMemoryAuditRepository,
    ) : TransactionRunner {
        private var depth = 0
        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            if (depth > 0) return block()
            val secSnap = securityRepo.state
            val keySnap = keyRepo.keys.toMap()
            val auditSnap = auditRepo.events.toList()
            depth++
            return try {
                val res = block()
                if (res is DomainResult.Failure) {
                    securityRepo.restore(secSnap)
                    keyRepo.restore(keySnap)
                    auditRepo.restore(auditSnap)
                }
                res
            } catch (t: Throwable) {
                securityRepo.restore(secSnap)
                keyRepo.restore(keySnap)
                auditRepo.restore(auditSnap)
                throw t
            } finally {
                depth--
            }
        }
    }

    private class InMemoryAdminSecurityStateRepository : AdminSecurityStateRepository {
        var state: AdminSecurityState? = null
        var failNextUpdate = false
        private val flow = MutableStateFlow<AdminSecurityState?>(null)

        fun restore(snapshot: AdminSecurityState?) {
            state = snapshot
            flow.value = snapshot
        }

        override suspend fun initialize(state: AdminSecurityState): DomainResult<Unit> {
            if (this.state != null) return DomainResult.Failure(DomainError(DomainErrorCode.CONFLICT, "Already exists"))
            this.state = state
            flow.value = state
            return DomainResult.Success(Unit)
        }

        override suspend fun update(state: AdminSecurityState): DomainResult<Unit> {
            if (failNextUpdate) {
                failNextUpdate = false
                return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated write failure"))
            }
            if (this.state == null) return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "Not found"))
            this.state = state
            flow.value = state
            return DomainResult.Success(Unit)
        }

        override suspend fun getSingleton(): DomainResult<AdminSecurityState?> = DomainResult.Success(state)
        override fun observeSingleton(): Flow<AdminSecurityState?> = flow
        override suspend fun count(): DomainResult<Int> = DomainResult.Success(if (state == null) 0 else 1)
    }

    private class InMemorySigningKeyRepository : SigningKeyRepository {
        val keys = linkedMapOf<String, SigningKey>()
        private val flow = MutableStateFlow<List<SigningKey>>(emptyList())

        fun restore(snapshot: Map<String, SigningKey>) {
            keys.clear()
            keys.putAll(snapshot)
            flow.value = keys.values.toList()
        }

        override suspend fun saveMetadata(signingKey: SigningKey): DomainResult<Unit> {
            if (keys.containsKey(signingKey.keyId)) {
                return DomainResult.Failure(DomainError(DomainErrorCode.CONFLICT, "Duplicate keyId"))
            }
            keys[signingKey.keyId] = signingKey
            flow.value = keys.values.toList()
            return DomainResult.Success(Unit)
        }

        override suspend fun updateMetadata(signingKey: SigningKey): DomainResult<Unit> {
            if (!keys.containsKey(signingKey.keyId)) {
                return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "Key not found"))
            }
            keys[signingKey.keyId] = signingKey
            flow.value = keys.values.toList()
            return DomainResult.Success(Unit)
        }

        override suspend fun getByKeyId(keyId: String): DomainResult<SigningKey?> = DomainResult.Success(keys[keyId])
        override suspend fun getByStatus(status: SigningKeyStatus): DomainResult<List<SigningKey>> =
            DomainResult.Success(keys.values.filter { it.status == status })
        override fun observeAll(): Flow<List<SigningKey>> = flow.map { it }
        override suspend fun count(): DomainResult<Int> = DomainResult.Success(keys.size)
    }

    private class InMemoryAuditRepository : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        var failNextAppend = false
        private val flow = MutableStateFlow<List<AuditEvent>>(emptyList())

        fun restore(snapshot: List<AuditEvent>) {
            events.clear()
            events.addAll(snapshot)
            flow.value = events.toList()
        }

        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            if (failNextAppend) {
                failNextAppend = false
                return DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulated audit failure"))
            }
            events.add(event)
            flow.value = events.toList()
            return DomainResult.Success(Unit)
        }

        override suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?> =
            DomainResult.Success(events.firstOrNull { it.eventId == eventId })

        override suspend fun getLatestEvent(): DomainResult<AuditEvent?> =
            DomainResult.Success(events.lastOrNull())

        override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> =
            DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))

        override fun observeAll(): Flow<List<AuditEvent>> = flow
        override suspend fun count(): DomainResult<Int> = DomainResult.Success(events.size)
    }

    private class TestStubSigningService : SigningService {
        val generatedAliases = mutableSetOf<String>()
        val deletedAliases = mutableSetOf<String>()
        var failNextGenerate = false
        var throwCancellationOnGenerate = false
        private val rootVerifier = PendingContractRootAuthorizationVerifier()

        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)

        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> {
            if (throwCancellationOnGenerate) throw CancellationException("cancelled")
            if (failNextGenerate) {
                failNextGenerate = false
                return DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Keystore unavailable"))
            }
            val alias = "admin_signing_$keyId"
            generatedAliases.add(alias)
            return DomainResult.Success(
                KeyCreationResult(
                    keyId = keyId,
                    keystoreAlias = alias,
                    publicKeyPem = "-----BEGIN PUBLIC KEY-----\nTEST_PUBLIC_KEY_$keyId\n-----END PUBLIC KEY-----",
                    publicKeyFingerprint = "a".repeat(64),
                    algorithm = null,
                    validFrom = 1_700_000_000_000L,
                ),
            )
        }

        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> =
            DomainResult.Success(
                PublicKeyExport(
                    keyId = keyId,
                    publicKeyPem = "-----BEGIN PUBLIC KEY-----\nTEST_PUBLIC_KEY_$keyId\n-----END PUBLIC KEY-----",
                    publicKeyFingerprint = "a".repeat(64),
                    algorithm = null,
                    status = SigningKeyStatus.ACTIVE,
                    rootCertificate = null,
                ),
            )

        override fun isKeyAvailable(keystoreAlias: String): Boolean = generatedAliases.contains(keystoreAlias)

        override fun sign(
            keyId: String,
            keystoreAlias: String,
            canonicalPayload: ByteArray,
        ): DomainResult<SigningPayloadResult> = DomainResult.Failure(
            DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Pending contract"),
        )

        override fun verifyRootAuthorization(
            authorizationEnvelope: RootAuthorizationEnvelope,
        ): DomainResult<RootAuthorizationVerification> = rootVerifier.verify(authorizationEnvelope)

        override fun activateNewAdministratorKey(
            authorizationEnvelope: RootAuthorizationEnvelope,
        ): DomainResult<PublicKeyExport> = DomainResult.Failure(
            DomainError(DomainErrorCode.RECOVERY_NOT_AUTHORIZED, "Pending contract"),
        )

        override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> {
            generatedAliases.remove(keystoreAlias)
            deletedAliases.add(keystoreAlias)
            return DomainResult.Success(Unit)
        }
    }
}
