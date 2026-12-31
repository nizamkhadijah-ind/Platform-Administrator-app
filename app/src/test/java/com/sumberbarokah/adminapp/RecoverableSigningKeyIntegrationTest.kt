package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.backup.BackupCrypto
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.security.AdminKeyIdentity
import com.sumberbarokah.adminapp.core.security.AndroidKeystoreSigningService
import com.sumberbarokah.adminapp.core.security.LocalKeyWrappingCipher
import com.sumberbarokah.adminapp.core.security.PendingContractRootAuthorizationVerifier
import com.sumberbarokah.adminapp.core.security.RecoverableSigningKeyStore
import com.sumberbarokah.adminapp.core.security.SigningKeyBackupCrypto
import com.sumberbarokah.adminapp.core.security.WrappedKeyPayload
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditEvent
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
import com.sumberbarokah.adminapp.domain.service.AuditedTransactionResult
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditMetadataValidator
import com.sumberbarokah.adminapp.domain.usecase.security.ExportSigningKeyBackupUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.RestoreSigningKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.SecurityAuditActions
import com.sumberbarokah.adminapp.domain.usecase.security.ValidateSigningKeyBackupUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Pengujian integrasi nyata (kriptografi AES-256-GCM, Argon2id, ECDSA P-256, X.509 SPKI, PKCS#8,
 * dan PosQrSignatureVerifier) untuk identitas deterministik, penyimpanan lokal terenkripsi,
 * pencadangan `SBADM-KEY` v1, dan pemulihan 13 langkah Administrator Signing Key.
 */
class RecoverableSigningKeyIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /**
     * Implementasi nyata AES-256-GCM di JVM untuk mensimulasikan kunci pembungkus Android Keystore
     * tanpa mem-mock operasi kriptografi.
     */
    private class JcaAesGcmWrappingCipher : LocalKeyWrappingCipher {
        private val secretKey: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        private val random = SecureRandom()

        override fun wrap(plaintext: ByteArray, aad: ByteArray): WrappedKeyPayload {
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            return WrappedKeyPayload(iv = iv, ciphertext = cipher.doFinal(plaintext))
        }

        override fun unwrap(payload: WrappedKeyPayload, aad: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, payload.iv))
            cipher.updateAAD(aad)
            return cipher.doFinal(payload.ciphertext)
        }
    }

    private class InMemorySigningKeyRepository : SigningKeyRepository {
        private val state = MutableStateFlow<Map<String, SigningKey>>(emptyMap())

        override suspend fun saveMetadata(signingKey: SigningKey): DomainResult<Unit> {
            if (state.value.containsKey(signingKey.keyId)) {
                return DomainResult.Failure(DomainError(DomainErrorCode.CONFLICT, "Duplicate keyId"))
            }
            state.value = state.value + (signingKey.keyId to signingKey)
            return DomainResult.Success(Unit)
        }

        override suspend fun updateMetadata(signingKey: SigningKey): DomainResult<Unit> {
            if (!state.value.containsKey(signingKey.keyId)) {
                return DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "Missing keyId"))
            }
            state.value = state.value + (signingKey.keyId to signingKey)
            return DomainResult.Success(Unit)
        }

        override suspend fun getByKeyId(keyId: String): DomainResult<SigningKey?> =
            DomainResult.Success(state.value[keyId])

        override suspend fun getByStatus(status: SigningKeyStatus): DomainResult<List<SigningKey>> =
            DomainResult.Success(state.value.values.filter { it.status == status })

        override fun observeAll(): Flow<List<SigningKey>> = state.map { it.values.toList() }

        override suspend fun count(): DomainResult<Int> = DomainResult.Success(state.value.size)

        fun all(): List<SigningKey> = state.value.values.toList()
    }

    private class InMemoryAdminSecurityStateRepository(
        initial: AdminSecurityState? = null,
    ) : AdminSecurityStateRepository {
        private val flow = MutableStateFlow(initial)

        override suspend fun initialize(state: AdminSecurityState): DomainResult<Unit> {
            flow.value = state
            return DomainResult.Success(Unit)
        }

        override suspend fun update(state: AdminSecurityState): DomainResult<Unit> {
            flow.value = state
            return DomainResult.Success(Unit)
        }

        override suspend fun getSingleton(): DomainResult<AdminSecurityState?> = DomainResult.Success(flow.value)

        override fun observeSingleton(): Flow<AdminSecurityState?> = flow

        override suspend fun count(): DomainResult<Int> = DomainResult.Success(if (flow.value == null) 0 else 1)
    }

    private class ValidatingAuditService(private val clockMs: () -> Long) : AuditService {
        val events = mutableListOf<AuditEvent>()

        override suspend fun record(request: AuditRecordRequest): DomainResult<AuditEvent> {
            val validated = AuditMetadataValidator.validateMetadataJson(request.metadataJson)
            if (validated is DomainResult.Failure) return validated
            val event = AuditEvent(
                id = "id-${events.size + 1}",
                eventId = "evt-${events.size + 1}",
                actorType = request.actorType,
                actorId = request.actorId,
                action = request.action,
                entityType = request.entityType,
                entityId = request.entityId,
                outcome = request.outcome,
                reason = request.reason,
                metadataJson = (validated as DomainResult.Success).value,
                occurredAt = clockMs(),
                previousEventDigest = null,
                eventDigest = "digest-${events.size + 1}",
            )
            events += event
            return DomainResult.Success(event)
        }

        override suspend fun <T> executeWithAudit(
            mutation: suspend () -> DomainResult<T>,
            auditRequestBuilder: (T) -> AuditRecordRequest,
        ): DomainResult<AuditedTransactionResult<T>> {
            val res = mutation()
            if (res is DomainResult.Failure) return res
            val value = (res as DomainResult.Success).value
            val auditRes = record(auditRequestBuilder(value))
            if (auditRes is DomainResult.Failure) return auditRes
            return DomainResult.Success(AuditedTransactionResult(value, (auditRes as DomainResult.Success).value))
        }
    }

    private val backupCrypto = BackupCrypto()
    private val keyBackupCrypto = SigningKeyBackupCrypto(backupCrypto)
    private var nowMs = 1_767_200_000_000L

    private fun proof(): ReauthenticationProof = ReauthenticationProof(
        verifiedAtEpochMs = nowMs,
        expiresAtEpochMs = nowMs + 60_000L,
    )

    private fun newStore(subDir: String): Pair<File, RecoverableSigningKeyStore> {
        val dir = tempFolder.newFolder(subDir)
        return dir to RecoverableSigningKeyStore(dir, JcaAesGcmWrappingCipher()) { nowMs }
    }

    private fun generateRawEcP256(): Pair<ByteArray, ByteArray> {
        val kp = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        return kp.public.encoded to kp.private.encoded
    }

    private fun buildDeviceSecurityState(activeKeyId: String?): AdminSecurityState = AdminSecurityState(
        id = AdminSecurityState.SINGLETON_ID,
        pinVerifier = "verifier",
        pinSalt = "salt",
        failedAttempts = 0,
        lockoutUntil = null,
        activeSigningKeyId = activeKeyId,
        administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
        lastSecurityCheckAt = nowMs,
        createdAt = nowMs,
        updatedAt = nowMs,
    )

    private fun <T> DomainResult<T>.requireSuccess(label: String): T = when (this) {
        is DomainResult.Success -> value
        is DomainResult.Failure -> throw AssertionError("$label failed [${error.code}]: ${error.message}")
    }

    @Test
    fun deterministicKeyId_andValidEcP256Generation_andPosSignatureCompatibility() = runBlocking {
        val (_, store) = newStore("device_a_gen")
        val service = AndroidKeystoreSigningService(PendingContractRootAuthorizationVerifier(), store)

        val created = service.generateAdminSigningKey("ignored-random-id").requireSuccess("generateAdminSigningKey")
        val ecPub = AdminKeyIdentity.decodeEcP256SpkiPemOrBase64(created.publicKeyPem)?.first
        assertNotNull(ecPub)
        assertEquals(256, ecPub!!.params.order.bitLength())

        val recomputedFp = AdminKeyIdentity.computeFingerprintSha256Hex(ecPub.encoded)
        val expectedKeyId = "adm-${recomputedFp.take(12)}"
        assertEquals(recomputedFp, created.publicKeyFingerprint)
        assertEquals(expectedKeyId, created.keyId)
        assertEquals(AdminKeyIdentity.ALGORITHM, created.algorithm)
        assertTrue(AdminKeyIdentity.isRecoverableAlias(created.keystoreAlias))
        assertTrue(service.isRecoverableKey(created.keystoreAlias))
        assertTrue(service.isKeyAvailable(created.keystoreAlias))

        // Signing canonical POS payload produces DER Base64URL without padding verifiable by POS verifier.
        val payload = "POSQR-RES|v2|tenant-1|device-1|req-1|seq-1".toByteArray(StandardCharsets.UTF_8)
        val sigRes = (service.signPosCanonicalResponse(created.keyId, created.keystoreAlias, payload) as DomainResult.Success).value
        assertEquals(created.keyId, sigRes.keyId)
        assertEquals("ECDSA_P256", sigRes.algorithm)
        assertEquals("SHA256withECDSA", sigRes.digestAlgorithm)
        assertFalse(sigRes.signatureBase64.contains("="))
        assertFalse(sigRes.signatureBase64.contains("+"))
        assertFalse(sigRes.signatureBase64.contains("/"))

        val der = Base64.getUrlDecoder().decode(sigRes.signatureBase64)
        assertTrue(PosQrSignatureVerifier.verifyCanonicalPayload(payload, der, ecPub))

        // Generic sign() remains fail-closed.
        val genericSign = service.sign(created.keyId, created.keystoreAlias, payload)
        assertTrue(genericSign is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, (genericSign as DomainResult.Failure).error.code)
    }

    @Test
    fun backupExport_restoreAcrossNewDevice_preservesExactIdentity_andContainsNoPlaintextPrivateKey() = runBlocking {
        // Device A creates key and exports encrypted SBADM-KEY backup.
        val (dirA, storeA) = newStore("device_a")
        val keyRepoA = InMemorySigningKeyRepository()
        val stateRepoA = InMemoryAdminSecurityStateRepository()
        val auditA = ValidatingAuditService { nowMs }
        val serviceA = AndroidKeystoreSigningService(PendingContractRootAuthorizationVerifier(), storeA)

        val createdA = serviceA.generateAdminSigningKey("requested").requireSuccess("generateAdminSigningKey A")
        keyRepoA.saveMetadata(
            SigningKey(
                id = "row-a",
                keyId = createdA.keyId,
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = createdA.algorithm,
                publicKeyPem = createdA.publicKeyPem,
                publicKeyFingerprint = createdA.publicKeyFingerprint,
                keystoreAlias = createdA.keystoreAlias,
                status = SigningKeyStatus.ACTIVE,
                validFrom = nowMs,
                validUntil = null,
                rootCertificate = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        stateRepoA.initialize(buildDeviceSecurityState(createdA.keyId))

        // Grab raw PKCS#8 transiently only inside test assertion to prove zero plaintext leakage anywhere on disk/audit.
        var leakedPkcs8Copy = ByteArray(0)
        val probePrivRes = storeA.withDecryptedKeyMaterial(createdA.keyId) { _, _, _, pkcs8 ->
            leakedPkcs8Copy = pkcs8.copyOf()
            DomainResult.Success(Unit)
        }
        assertTrue(probePrivRes is DomainResult.Success)
        assertTrue(leakedPkcs8Copy.isNotEmpty())

        var exportedBytes = ByteArray(0)
        val exportUseCase = ExportSigningKeyBackupUseCase(
            signingKeyRepository = keyRepoA,
            recoverableKeyStore = storeA,
            backupCrypto = backupCrypto,
            keyBackupCrypto = keyBackupCrypto,
            auditService = auditA,
            appVersion = "0.1.0",
            clockEpochMs = { nowMs },
        )
        val exportRes = exportUseCase(
            keyId = createdA.keyId,
            password = "StrongBackupPassword!2026".toCharArray(),
            passwordConfirmation = "StrongBackupPassword!2026".toCharArray(),
            reauthProof = proof(),
            writeBackupBytes = { bytes ->
                exportedBytes = bytes
                DomainResult.Success(Unit)
            },
        )
        assertTrue(exportRes is DomainResult.Success)
        assertTrue(exportedBytes.isNotEmpty())
        assertEquals(nowMs, storeA.getLastBackupAt(createdA.keyId))

        // Verify NO plaintext private key bytes in .enc file, properties file, backup file, or audit JSON.
        val encFile = File(dirA, "${createdA.keyId}.enc")
        assertTrue(encFile.exists())
        assertFalse(containsSubsequence(encFile.readBytes(), leakedPkcs8Copy))
        assertFalse(containsSubsequence(exportedBytes, leakedPkcs8Copy))
        val propsFile = File(dirA, "backup_status.properties")
        assertFalse(containsSubsequence(propsFile.readBytes(), leakedPkcs8Copy))
        val pkcs8B64 = Base64.getEncoder().encodeToString(leakedPkcs8Copy)
        auditA.events.forEach { evt ->
            assertFalse(evt.metadataJson.contains(pkcs8B64))
            assertFalse(evt.metadataJson.contains("StrongBackupPassword"))
        }

        // Device B starts with a completely different wrapping key and an existing legacy + active key.
        val (dirB, storeB) = newStore("device_b")
        val serviceB = AndroidKeystoreSigningService(PendingContractRootAuthorizationVerifier(), storeB)
        val keyRepoB = InMemorySigningKeyRepository()
        val stateRepoB = InMemoryAdminSecurityStateRepository()
        val auditB = ValidatingAuditService { nowMs }

        val legacyKey = SigningKey(
            id = "row-legacy",
            keyId = "adm-legacy000001",
            keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = null,
            publicKeyPem = "-----BEGIN PUBLIC KEY-----\nAAAA\n-----END PUBLIC KEY-----",
            publicKeyFingerprint = "0".repeat(64),
            keystoreAlias = "admin_signing_adm-legacy000001",
            status = SigningKeyStatus.RETIRED,
            validFrom = nowMs - 10_000L,
            validUntil = nowMs - 5_000L,
            rootCertificate = null,
            createdAt = nowMs - 10_000L,
            updatedAt = nowMs - 5_000L,
        )
        keyRepoB.saveMetadata(legacyKey)

        val currentActiveB = (serviceB.generateAdminSigningKey("new-b") as DomainResult.Success).value
        assertNotEquals(createdA.keyId, currentActiveB.keyId)
        keyRepoB.saveMetadata(
            SigningKey(
                id = "row-b-active",
                keyId = currentActiveB.keyId,
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = currentActiveB.algorithm,
                publicKeyPem = currentActiveB.publicKeyPem,
                publicKeyFingerprint = currentActiveB.publicKeyFingerprint,
                keystoreAlias = currentActiveB.keystoreAlias,
                status = SigningKeyStatus.ACTIVE,
                validFrom = nowMs,
                validUntil = null,
                rootCertificate = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        stateRepoB.initialize(buildDeviceSecurityState(currentActiveB.keyId))

        // Validate preview does not expose private key or mutate active key.
        val validateUseCase = ValidateSigningKeyBackupUseCase(keyRepoB, keyBackupCrypto)
        val preview = (validateUseCase(exportedBytes, "StrongBackupPassword!2026".toCharArray()) as DomainResult.Success).value
        assertEquals(createdA.keyId, preview.keyId)
        assertEquals(createdA.publicKeyFingerprint, preview.fingerprintSha256)
        assertTrue(preview.willReplaceDifferentActiveKey)
        assertEquals(currentActiveB.keyId, (stateRepoB.getSingleton() as DomainResult.Success).value?.activeSigningKeyId)

        // Restore without explicit confirmation must fail and keep active key unchanged.
        val restoreUseCase = RestoreSigningKeyUseCase(
            signingKeyRepository = keyRepoB,
            securityStateRepository = stateRepoB,
            recoverableKeyStore = storeB,
            keyBackupCrypto = keyBackupCrypto,
            auditService = auditB,
            clockEpochMs = { nowMs },
        )
        val rejectedNoConfirm = restoreUseCase(
            backupBytes = exportedBytes,
            password = "StrongBackupPassword!2026".toCharArray(),
            reauthProof = proof(),
            confirmReplaceActiveKey = false,
            activateRestoredKey = true,
        )
        assertTrue(rejectedNoConfirm is DomainResult.Failure)
        assertEquals(currentActiveB.keyId, (stateRepoB.getSingleton() as DomainResult.Success).value?.activeSigningKeyId)

        // Restore WITH explicit confirmation succeeds, preserves exact key_id & fingerprint, and retains old keys!
        val restored = (
            restoreUseCase(
                backupBytes = exportedBytes,
                password = "StrongBackupPassword!2026".toCharArray(),
                reauthProof = proof(),
                confirmReplaceActiveKey = true,
                activateRestoredKey = true,
            ) as DomainResult.Success
            ).value
        assertEquals(createdA.keyId, restored.keyId)
        assertEquals(createdA.publicKeyFingerprint, restored.publicKeyFingerprint)
        assertEquals(SigningKeyStatus.ACTIVE, restored.status)
        assertEquals(createdA.keyId, (stateRepoB.getSingleton() as DomainResult.Success).value?.activeSigningKeyId)

        // Old active key B is retired (NOT deleted), legacy key is untouched!
        assertEquals(SigningKeyStatus.RETIRED, (keyRepoB.getByKeyId(currentActiveB.keyId) as DomainResult.Success).value?.status)
        assertEquals(SigningKeyStatus.RETIRED, (keyRepoB.getByKeyId(legacyKey.keyId) as DomainResult.Success).value?.status)
        assertTrue(storeB.hasKey(currentActiveB.keyId))
        assertTrue(storeB.hasKey(createdA.keyId))
        assertFalse(containsSubsequence(File(dirB, "${createdA.keyId}.enc").readBytes(), leakedPkcs8Copy))
        assertTrue(auditB.events.any { it.action == SecurityAuditActions.SIGNING_KEY_RESTORED })

        // Restored key signs payload verifiable by Device A's original public key!
        val posPayload = "POSQR-RES|v2|tenant-x|device-y|req-z|seq-42".toByteArray(StandardCharsets.UTF_8)
        val restoredSig = (serviceB.signPosCanonicalResponse(restored.keyId, restored.keystoreAlias!!, posPayload) as DomainResult.Success).value
        val originalPubKey = PosQrSignatureVerifier.decodeX509SpkiPublicKey(
            AdminKeyIdentity.normalizeSpkiBase64(createdA.publicKeyPem),
        )!!
        assertTrue(
            PosQrSignatureVerifier.verifyCanonicalPayload(
                posPayload,
                Base64.getUrlDecoder().decode(restoredSig.signatureBase64),
                originalPubKey,
            ),
        )
    }

    @Test
    fun backupRejectsWrongPassword_tamperedBytes_oversized_andTrailingBytes() = runBlocking {
        val (spki, pkcs8) = generateRawEcP256()
        val fp = AdminKeyIdentity.computeFingerprintSha256Hex(spki)
        val keyId = AdminKeyIdentity.deriveKeyId(fp)
        val password = "CorrectPassword#99".toCharArray()

        val validBackup = (
            keyBackupCrypto.encryptKeyBackup(
                keyId = keyId,
                fingerprintSha256 = fp,
                spkiBytes = spki,
                pkcs8Bytes = pkcs8,
                password = password,
                appVersion = "0.1.0",
                createdAtEpochMs = nowMs,
            ) as DomainResult.Success
            ).value

        // 1. Wrong password rejected.
        val wrongPw = keyBackupCrypto.decryptAndValidateKeyBackup(validBackup, "WrongPassword#99".toCharArray())
        assertTrue(wrongPw is DomainResult.Failure)

        // 2. Flip 1 byte in header, ciphertext, and GCM tag -> all rejected.
        for (pos in listOf(0, 12, 40, validBackup.size / 2, validBackup.size - 1)) {
            val tampered = validBackup.copyOf()
            tampered[pos] = (tampered[pos].toInt() xor 0x01).toByte()
            val res = keyBackupCrypto.decryptAndValidateKeyBackup(tampered, password)
            assertTrue("Tamper at byte $pos must fail", res is DomainResult.Failure)
        }

        // 3. Trailing byte rejected.
        val withTrailing = validBackup + byteArrayOf(0x00)
        assertTrue(keyBackupCrypto.decryptAndValidateKeyBackup(withTrailing, password) is DomainResult.Failure)

        // 4. Oversized file (> 64 KiB) rejected.
        val oversized = ByteArray(SigningKeyBackupCrypto.MAX_FILE_BYTES + 1)
        assertTrue(keyBackupCrypto.decryptAndValidateKeyBackup(oversized, password) is DomainResult.Failure)

        // 5. Failed restore does not mutate active key in repository/state.
        val (_, store) = newStore("failed_restore_store")
        val keyRepo = InMemorySigningKeyRepository()
        val stateRepo = InMemoryAdminSecurityStateRepository()
        val audit = ValidatingAuditService { nowMs }
        val active = store.generateAndStore().requireSuccess("generateAndStore active")
        keyRepo.saveMetadata(
            SigningKey("id1", active.keyId, SigningKeyRole.ADMIN_SIGNING, active.algorithm, active.publicKeyPem, active.publicKeyFingerprint, active.keystoreAlias, SigningKeyStatus.ACTIVE, nowMs, null, null, nowMs, nowMs),
        )
        stateRepo.initialize(buildDeviceSecurityState(active.keyId))

        val restoreUseCase = RestoreSigningKeyUseCase(keyRepo, stateRepo, store, keyBackupCrypto, audit, clockEpochMs = { nowMs })
        val badRestore = restoreUseCase(
            backupBytes = validBackup,
            password = "WrongPassword#99".toCharArray(),
            reauthProof = proof(),
            confirmReplaceActiveKey = true,
        )
        assertTrue(badRestore is DomainResult.Failure)
        assertEquals(active.keyId, (stateRepo.getSingleton() as DomainResult.Success).value?.activeSigningKeyId)
        assertEquals(1, keyRepo.all().size)
        assertTrue(audit.events.any { it.action == SecurityAuditActions.SIGNING_KEY_RESTORE_FAILED })
    }

    @Test
    fun mismatchedKeyPair_andTamperedFingerprint_andLegacyBackupAttempt_areRejected() = runBlocking {
        val (spkiA, pkcs8A) = generateRawEcP256()
        val (_, pkcs8B) = generateRawEcP256()
        val fpA = AdminKeyIdentity.computeFingerprintSha256Hex(spkiA)
        val keyIdA = AdminKeyIdentity.deriveKeyId(fpA)
        val pw = "StrongPassword#123".toCharArray()

        // Mismatched public/private key rejected during encryption.
        val mismatchEncrypt = keyBackupCrypto.encryptKeyBackup(
            keyId = keyIdA,
            fingerprintSha256 = fpA,
            spkiBytes = spkiA,
            pkcs8Bytes = pkcs8B,
            password = pw,
            appVersion = "0.1.0",
            createdAtEpochMs = nowMs,
        )
        assertTrue(mismatchEncrypt is DomainResult.Failure)

        // Mismatched public/private key rejected by storeRecoveredKey.
        val (_, store) = newStore("mismatch_store")
        val mismatchStore = store.storeRecoveredKey(
            keyId = keyIdA,
            spkiBytes = spkiA,
            fingerprintSha256 = fpA,
            pkcs8Bytes = pkcs8B,
            createdAtEpochMs = nowMs,
        )
        assertTrue(mismatchStore is DomainResult.Failure)
        assertEquals(DomainErrorCode.BINDING_MISMATCH, (mismatchStore as DomainResult.Failure).error.code)

        // Tampered fingerprint rejected during encryption and storeRecoveredKey.
        val fakeFp = if (fpA.startsWith("0")) "1" + fpA.substring(1) else "0" + fpA.substring(1)
        val tamperedFpEncrypt = keyBackupCrypto.encryptKeyBackup(
            keyId = keyIdA,
            fingerprintSha256 = fakeFp,
            spkiBytes = spkiA,
            pkcs8Bytes = pkcs8A,
            password = pw,
            appVersion = "0.1.0",
            createdAtEpochMs = nowMs,
        )
        assertTrue(tamperedFpEncrypt is DomainResult.Failure)
        val tamperedFpStore = store.storeRecoveredKey(
            keyId = keyIdA,
            spkiBytes = spkiA,
            fingerprintSha256 = fakeFp,
            pkcs8Bytes = pkcs8A,
            createdAtEpochMs = nowMs,
        )
        assertTrue(tamperedFpStore is DomainResult.Failure)

        // Legacy non-exportable key cannot be backed up.
        val keyRepo = InMemorySigningKeyRepository()
        val audit = ValidatingAuditService { nowMs }
        keyRepo.saveMetadata(
            SigningKey(
                id = "legacy-id",
                keyId = "adm-a88d1f1c78ca",
                keyRole = SigningKeyRole.ADMIN_SIGNING,
                algorithm = "SHA256withECDSA",
                publicKeyPem = null,
                publicKeyFingerprint = "19aadc59724bf21f7deb03c1ecc6594a0d0435244c2ef7be63bbce109cc01483",
                keystoreAlias = "admin_signing_adm-a88d1f1c78ca",
                status = SigningKeyStatus.ACTIVE,
                validFrom = nowMs,
                validUntil = null,
                rootCertificate = null,
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
        )
        val exportUseCase = ExportSigningKeyBackupUseCase(
            signingKeyRepository = keyRepo,
            recoverableKeyStore = store,
            backupCrypto = backupCrypto,
            keyBackupCrypto = keyBackupCrypto,
            auditService = audit,
            appVersion = "0.1.0",
            clockEpochMs = { nowMs },
        )
        val legacyBackupRes = exportUseCase(
            keyId = "adm-a88d1f1c78ca",
            password = pw,
            passwordConfirmation = pw,
            reauthProof = proof(),
            writeBackupBytes = { DomainResult.Success(Unit) },
        )
        assertTrue(legacyBackupRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, (legacyBackupRes as DomainResult.Failure).error.code)
    }

    private fun containsSubsequence(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || needle.size > haystack.size) return false
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }
}
