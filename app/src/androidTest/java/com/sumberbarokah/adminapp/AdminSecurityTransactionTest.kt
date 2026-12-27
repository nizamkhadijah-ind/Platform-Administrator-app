package com.sumberbarokah.adminapp

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.security.AndroidKeystoreSigningService
import com.sumberbarokah.adminapp.core.security.PendingContractRootAuthorizationVerifier
import com.sumberbarokah.adminapp.data.repository.AdminSecurityStateRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.data.repository.SigningKeyRepositoryImpl
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PinVerificationResult
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.SigningKeyLifecycleAction
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.security.BootstrapAdministratorUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ChangeAdministratorPinUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ExportSigningPublicKeyUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ManageSigningKeyLifecycleUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.PinSecurityPolicy
import com.sumberbarokah.adminapp.domain.usecase.security.SecurityAuditActions
import com.sumberbarokah.adminapp.domain.usecase.security.UnlockAdministratorUseCase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdminSecurityTransactionTest {

    private lateinit var database: AppDatabase
    private lateinit var signingService: AndroidKeystoreSigningService
    private val createdAliases = mutableListOf<String>()

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        signingService = AndroidKeystoreSigningService(PendingContractRootAuthorizationVerifier())
    }

    @After
    fun tearDown() {
        createdAliases.forEach { signingService.deleteUncommittedKey(it) }
        createdAliases.clear()
        database.close()
    }

    @Test
    fun androidKeystore_bootstrapUnlockChangePinAndLifecycle_areAtomicAndSafe() = runTest {
        val securityRepo = AdminSecurityStateRepositoryImpl(database.adminSecurityStateDao())
        val keyRepo = SigningKeyRepositoryImpl(database.signingKeyDao())
        val auditRepo = AuditRepositoryImpl(database.auditEventDao())
        val txRunner = RoomTransactionRunner(database)
        val policy = PinSecurityPolicy()
        var nowMs = 1_700_000_000_000L
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { nowMs })

        val keyId = "adm-it-${System.nanoTime()}"
        createdAliases.add(AndroidKeystoreSigningService.aliasFor(keyId))

        val bootstrap = BootstrapAdministratorUseCase(
            securityStateRepository = securityRepo,
            signingKeyRepository = keyRepo,
            signingService = signingService,
            auditService = auditService,
            pinSecurityPolicy = policy,
            clockEpochMs = { nowMs },
        )
        val unlock = UnlockAdministratorUseCase(
            securityStateRepository = securityRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            pinSecurityPolicy = policy,
            clockEpochMs = { nowMs },
        )
        val changePin = ChangeAdministratorPinUseCase(
            securityStateRepository = securityRepo,
            unlockAdministratorUseCase = unlock,
            auditService = auditService,
            pinSecurityPolicy = policy,
            clockEpochMs = { nowMs },
        )
        val exportPublicKey = ExportSigningPublicKeyUseCase(keyRepo, signingService, auditService)
        val lifecycle = ManageSigningKeyLifecycleUseCase(keyRepo, securityRepo, signingService, auditService, { nowMs })

        // Bootstrap atomik + Keystore nyata.
        val bootResult = bootstrap("258963".toCharArray(), "258963".toCharArray(), requestedKeyId = keyId)
        assertTrue(bootResult is DomainResult.Success)
        val storedState = securityRepo.getSingleton().getOrNull()!!
        assertFalse(storedState.pinVerifier!!.contains("258963"))
        assertEquals(AdministratorDeviceStatus.ACTIVE, storedState.administratorDeviceStatus)
        assertEquals(keyId, storedState.activeSigningKeyId)

        // Public key dapat diekspor tanpa private key.
        val exported = exportPublicKey(keyId).getOrNull()!!
        assertTrue(exported.publicKeyPem.contains("BEGIN PUBLIC KEY"))
        assertFalse(exported.publicKeyPem.contains("PRIVATE KEY"))
        assertEquals(64, exported.publicKeyFingerprint.length)

        // Signing produksi tetap fail-closed (SIGNING_UNAVAILABLE).
        val signResult = signingService.sign(
            keyId = keyId,
            keystoreAlias = AndroidKeystoreSigningService.aliasFor(keyId),
            canonicalPayload = "canonical".toByteArray(),
        )
        assertTrue(signResult is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, signResult.errorOrNull()?.code)

        // Root authorization palsu wajib ditolak.
        val rootResult = signingService.verifyRootAuthorization(
            RootAuthorizationEnvelope("invalid-envelope", keyId),
        )
        assertTrue(rootResult is DomainResult.Failure)
        assertEquals(DomainErrorCode.RECOVERY_NOT_AUTHORIZED, rootResult.errorOrNull()?.code)

        // Ubah PIN memerlukan autentikasi ulang.
        val changeResult = changePin("258963".toCharArray(), "369147".toCharArray(), "369147".toCharArray())
        assertTrue(changeResult is DomainResult.Success)
        assertTrue(unlock("258963".toCharArray()).getOrNull() is PinVerificationResult.WrongPin)
        val unlocked = unlock("369147".toCharArray()).getOrNull() as PinVerificationResult.Unlocked

        // Retire metadata key tercatat atomik tanpa menghapus baris historis.
        val retired = lifecycle(keyId, SigningKeyLifecycleAction.RETIRE, "Pengujian lifecycle", unlocked.reauthenticationProof)
        assertTrue(retired is DomainResult.Success)
        assertEquals(SigningKeyStatus.RETIRED, keyRepo.getByKeyId(keyId).getOrNull()?.status)
        assertNull(securityRepo.getSingleton().getOrNull()?.activeSigningKeyId)

        // Seluruh audit event terekam dan bebas secret.
        val latest = auditRepo.getLatestEvent().getOrNull()
        assertNotNull(latest)
        assertEquals(SecurityAuditActions.SIGNING_KEY_RETIRED, latest!!.action)
        assertFalse(latest.metadataJson.contains("258963"))
        assertFalse(latest.metadataJson.contains("369147"))
    }
}
