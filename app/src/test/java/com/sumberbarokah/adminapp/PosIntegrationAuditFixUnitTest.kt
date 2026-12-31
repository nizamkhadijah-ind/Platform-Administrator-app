package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.ParsedQrRequest
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.adapter.LaundryAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.PosParfumAdapter
import com.sumberbarokah.adminapp.core.security.PendingPosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyAttestation
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyAttestationStore
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningContract
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.core.security.VerifiedPosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.AuditedTransactionResult
import com.sumberbarokah.adminapp.domain.usecase.product.PosActivationPrerequisites
import com.sumberbarokah.adminapp.domain.usecase.product.ProductRegistryPolicy
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.ClearPosTrustedKeyAttestationUseCase
import com.sumberbarokah.adminapp.domain.usecase.security.RecordPosTrustedKeyAttestationUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID

class PosIntegrationAuditFixUnitTest {

    private val nowMs = 1_735_000_100_000L

    private fun generateEcP256KeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"))
        return gen.generateKeyPair()
    }

    private fun spkiB64(keyPair: KeyPair): String =
        Base64.getEncoder().encodeToString(keyPair.public.encoded)

    private fun fingerprintHex(keyPair: KeyPair): String =
        PosQrSignatureVerifier.sha256Hex(keyPair.public.encoded)

    private fun signingKeyEntity(
        keyId: String,
        fingerprint: String,
        status: SigningKeyStatus = SigningKeyStatus.ACTIVE,
        alias: String = "admin_signing_$keyId",
    ): SigningKey = SigningKey(
        id = UUID.randomUUID().toString(),
        keyId = keyId,
        keyRole = SigningKeyRole.ADMIN_SIGNING,
        algorithm = null,
        publicKeyPem = null,
        publicKeyFingerprint = fingerprint,
        keystoreAlias = alias,
        status = status,
        validFrom = nowMs,
        validUntil = null,
        rootCertificate = null,
        createdAt = nowMs,
        updatedAt = nowMs,
    )

    @Test
    fun computeRequestDigest_posV2MatchesPosParfumAdapter_andDiffersFromLaundryV1() {
        val kp = generateEcP256KeyPair()
        val request = ParsedQrRequest(
            protocol = QrProtocol.POS_V2,
            schemaVersion = "v2",
            requestId = "11111111-2222-4333-8444-555555555555",
            challengeId = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 7 }),
            issuedAtEpochMs = nowMs - 1_000L,
            expiresAtEpochMs = nowMs + 60_000L,
            wireProductId = "pos-parfum-refill",
            canonicalProductId = PlatformProductIds.POS_PARFUM,
            tenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee",
            deviceId = "pos-dev-01",
            deviceFingerprint = "0".repeat(64),
            requestType = "INITIAL_ACTIVATION",
            currentSequence = 0L,
            deviceSigningPublicKeySpkiB64 = spkiB64(kp),
            deviceSigningKeyFingerprintSha256 = fingerprintHex(kp),
            requestEcdhPublicKeySpkiB64 = spkiB64(kp),
            pairingCode = "123456",
            requestSignature = byteArrayOf(1, 2, 3),
            catalogVersion = "2026.01",
            catalogAssetSha256 = "a".repeat(64),
        )

        val expectedPosDigest = PosParfumAdapter(PendingPosTrustedKeyProvisioningGate())
            .computeRequestDigest(request)
        val actualUseCaseDigest = IssuePosQrResponseUseCase.computeRequestDigest(request)
        val legacyLaundryDigest = LaundryAdapter().computeRequestDigest(request)

        assertEquals(expectedPosDigest, actualUseCaseDigest)
        assertNotEquals(legacyLaundryDigest, actualUseCaseDigest)
    }

    @Test
    fun verifiedGate_failsClosedWhenEmpty_andPassesAfterMatchingAttestationAcrossRestart() {
        val kp = generateEcP256KeyPair()
        val fp = fingerprintHex(kp)
        val keyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID
        val key = signingKeyEntity(keyId = keyId, fingerprint = fp)
        val store = InMemoryAttestationStore()
        val signingService = EcTestSigningService(mapOf(key.keystoreAlias!! to kp))

        // 1. Default kosong wajib fail-closed dan menyebut adm-a88d1f1c78ca.
        val gateBefore = VerifiedPosTrustedKeyProvisioningGate(store, signingService)
        val blocked = gateBefore.verifyTrustedForPos(key) as DomainResult.Failure
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, blocked.error.code)
        assertTrue(blocked.error.message.contains(PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID))

        // 2. Simpan attestation cocok dan simulasikan restart dengan instance gate baru.
        store.save(
            PosTrustedKeyAttestation(
                keyId = keyId,
                algorithm = PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM,
                keyFormat = PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT,
                publicKeySpkiB64 = spkiB64(kp),
                fingerprintSha256 = fp,
                verifiedAtEpochMs = nowMs,
            ),
        )
        val gateAfterRestart = VerifiedPosTrustedKeyProvisioningGate(store, signingService)
        assertTrue(gateAfterRestart.verifyTrustedForPos(key) is DomainResult.Success)
    }

    @Test
    fun verifiedGate_rejectsKeyMismatch_wrongAlgorithm_wrongFormat_rotatedKey_andMissingPrivateKey() {
        val kp1 = generateEcP256KeyPair()
        val kp2 = generateEcP256KeyPair()
        val key1 = signingKeyEntity(keyId = "adm-key-1111", fingerprint = fingerprintHex(kp1))
        val key2 = signingKeyEntity(keyId = "adm-key-2222", fingerprint = fingerprintHex(kp2))
        val store = InMemoryAttestationStore()
        val signingService = EcTestSigningService(
            mapOf(
                key1.keystoreAlias!! to kp1,
                key2.keystoreAlias!! to kp2,
            ),
        )
        val gate = VerifiedPosTrustedKeyProvisioningGate(store, signingService)

        // Rotasi key: attestation masih mengarah ke key1, key aktif sudah key2.
        store.save(
            PosTrustedKeyAttestation(
                keyId = key1.keyId,
                algorithm = "SHA256withECDSA",
                keyFormat = "X.509 SPKI",
                publicKeySpkiB64 = spkiB64(kp1),
                fingerprintSha256 = fingerprintHex(kp1),
                verifiedAtEpochMs = nowMs,
            ),
        )
        val rotatedRes = gate.verifyTrustedForPos(key2)
        assertTrue(rotatedRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, (rotatedRes as DomainResult.Failure).error.code)

        // Algoritma salah.
        store.save(
            store.load()!!.copy(algorithm = "SHA256withRSA"),
        )
        assertTrue(gate.verifyTrustedForPos(key1) is DomainResult.Failure)

        // Format salah.
        store.save(
            PosTrustedKeyAttestation(
                keyId = key1.keyId,
                algorithm = "SHA256withECDSA",
                keyFormat = "PKCS#8",
                publicKeySpkiB64 = spkiB64(kp1),
                fingerprintSha256 = fingerprintHex(kp1),
                verifiedAtEpochMs = nowMs,
            ),
        )
        assertTrue(gate.verifyTrustedForPos(key1) is DomainResult.Failure)

        // Private key tidak tersedia di Keystore.
        store.save(
            PosTrustedKeyAttestation(
                keyId = key1.keyId,
                algorithm = "SHA256withECDSA",
                keyFormat = "X.509 SPKI",
                publicKeySpkiB64 = spkiB64(kp1),
                fingerprintSha256 = fingerprintHex(kp1),
                verifiedAtEpochMs = nowMs,
            ),
        )
        val missingKeyGate = VerifiedPosTrustedKeyProvisioningGate(store, EcTestSigningService(emptyMap()))
        assertTrue(missingKeyGate.verifyTrustedForPos(key1) is DomainResult.Failure)

        // Fingerprint/SPKI tidak cocok.
        store.save(
            PosTrustedKeyAttestation(
                keyId = key1.keyId,
                algorithm = "SHA256withECDSA",
                keyFormat = "X.509 SPKI",
                publicKeySpkiB64 = spkiB64(kp2),
                fingerprintSha256 = fingerprintHex(kp1),
                verifiedAtEpochMs = nowMs,
            ),
        )
        assertTrue(gate.verifyTrustedForPos(key1) is DomainResult.Failure)
    }

    @Test
    fun recordAndClearAttestationUseCases_enforceReauth_selfTest_andAuditEvents() = runBlocking {
        val kp = generateEcP256KeyPair()
        val otherKp = generateEcP256KeyPair()
        val activeKey = signingKeyEntity(
            keyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID,
            fingerprint = fingerprintHex(kp),
        )
        val store = InMemoryAttestationStore()
        val audit = RecordingAuditService()
        val keyRepo = InMemorySigningKeyRepo(listOf(activeKey))
        val signingService = EcTestSigningService(mapOf(activeKey.keystoreAlias!! to kp))

        val recordUseCase = RecordPosTrustedKeyAttestationUseCase(
            signingKeyRepository = keyRepo,
            signingService = signingService,
            attestationStore = store,
            auditService = audit,
            clockEpochMs = { nowMs },
        )
        val clearUseCase = ClearPosTrustedKeyAttestationUseCase(
            attestationStore = store,
            auditService = audit,
            clockEpochMs = { nowMs },
        )
        val validProof = ReauthenticationProof(nowMs - 5_000L, nowMs + 60_000L)

        // Tanpa reauth ditolak.
        val noProof = recordUseCase(null, activeKey.keyId, spkiB64(kp), fingerprintHex(kp))
        assertTrue(noProof is DomainResult.Failure)

        // Public key POS berbeda ditolak dan diaudit.
        val mismatch = recordUseCase(validProof, activeKey.keyId, spkiB64(otherKp), fingerprintHex(otherKp))
        assertTrue(mismatch is DomainResult.Failure)
        assertEquals(DomainErrorCode.BINDING_MISMATCH, (mismatch as DomainResult.Failure).error.code)
        assertTrue(audit.recorded.any { it.action == RecordPosTrustedKeyAttestationUseCase.AUDIT_ACTION_POS_TRUSTED_KEY_VERIFICATION_FAILED })

        // Cocok -> tersimpan + audit sukses.
        val ok = recordUseCase(validProof, activeKey.keyId, spkiB64(kp), fingerprintHex(kp))
        assertTrue(ok is DomainResult.Success)
        assertEquals(activeKey.keyId, store.load()?.keyId)
        assertTrue(audit.recorded.any { it.action == RecordPosTrustedKeyAttestationUseCase.AUDIT_ACTION_POS_TRUSTED_KEY_VERIFIED })

        // Cabut verifikasi -> kosong + audit sukses.
        val cleared = clearUseCase(validProof, "Uji pencabutan")
        assertTrue(cleared is DomainResult.Success)
        assertNull(store.load())
        assertTrue(audit.recorded.any { it.action == RecordPosTrustedKeyAttestationUseCase.AUDIT_ACTION_POS_TRUSTED_KEY_CLEARED })
    }

    @Test
    fun productRegistryPolicy_gatesPosByPrerequisites_andKeepsLaundryLocked() {
        val laundry = ProductRegistryPolicy.validateIntegrationStatusWithPrerequisites(
            productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            requestedStatus = IntegrationStatus.ENABLED,
            posPrerequisites = PosActivationPrerequisites(
                contractVerified = true,
                adapterRegisteredAndEnabled = true,
                activeSigningKeyAvailable = true,
                trustedKeyVerifiedForPos = true,
            ),
        )
        assertTrue(laundry is DomainResult.Failure)

        val missingContract = ProductRegistryPolicy.validateIntegrationStatusWithPrerequisites(
            productId = PlatformProductIds.POS_PARFUM,
            requestedStatus = IntegrationStatus.ENABLED,
            posPrerequisites = PosActivationPrerequisites(
                contractVerified = false,
                adapterRegisteredAndEnabled = true,
                activeSigningKeyAvailable = true,
                trustedKeyVerifiedForPos = true,
            ),
        )
        assertTrue(missingContract is DomainResult.Failure)

        val missingTrustedKey = ProductRegistryPolicy.validateIntegrationStatusWithPrerequisites(
            productId = PlatformProductIds.POS_PARFUM,
            requestedStatus = IntegrationStatus.ENABLED,
            posPrerequisites = PosActivationPrerequisites(
                contractVerified = true,
                adapterRegisteredAndEnabled = true,
                activeSigningKeyAvailable = true,
                trustedKeyVerifiedForPos = false,
            ),
        )
        assertTrue(missingTrustedKey is DomainResult.Failure)

        val allOk = ProductRegistryPolicy.validateIntegrationStatusWithPrerequisites(
            productId = PlatformProductIds.POS_PARFUM,
            requestedStatus = IntegrationStatus.ENABLED,
            posPrerequisites = PosActivationPrerequisites(
                contractVerified = true,
                adapterRegisteredAndEnabled = true,
                activeSigningKeyAvailable = true,
                trustedKeyVerifiedForPos = true,
            ),
        )
        assertTrue(allOk is DomainResult.Success)

        val draftCheck = ProductRegistryPolicy.validateProductDraft(
            product = Product(
                id = "p-1",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum Refill",
                applicationId = "com.sumberbarokah.parfummatrix",
                androidNamespace = "com.sumberbarokah.posparfumrefill",
                currentContractVersion = "POSQR-V2",
                adapterKey = "pos_parfum",
                integrationStatus = IntegrationStatus.ENABLED,
                status = ProductStatus.ACTIVE,
                metadataJson = "{}",
                createdAt = nowMs,
                updatedAt = nowMs,
            ),
            posPrerequisites = null,
        )
        assertTrue(draftCheck is DomainResult.Failure)
    }

    private class InMemoryAttestationStore : PosTrustedKeyAttestationStore {
        private var current: PosTrustedKeyAttestation? = null
        override fun load(): PosTrustedKeyAttestation? = current
        override fun save(attestation: PosTrustedKeyAttestation) { current = attestation }
        override fun clear() { current = null }
    }

    private class InMemorySigningKeyRepo(
        private val keys: List<SigningKey>,
    ) : SigningKeyRepository {
        override suspend fun saveMetadata(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun updateMetadata(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun getByKeyId(keyId: String): DomainResult<SigningKey?> =
            DomainResult.Success(keys.firstOrNull { it.keyId == keyId })
        override suspend fun getByStatus(status: SigningKeyStatus): DomainResult<List<SigningKey>> =
            DomainResult.Success(keys.filter { it.status == status })
        override fun observeAll(): Flow<List<SigningKey>> = flowOf(keys)
        override suspend fun count(): DomainResult<Int> = DomainResult.Success(keys.size)
    }

    private class RecordingAuditService : AuditService {
        val recorded = mutableListOf<AuditRecordRequest>()
        override suspend fun record(request: AuditRecordRequest): DomainResult<AuditEvent> {
            recorded += request
            return DomainResult.Success(
                AuditEvent(
                    id = UUID.randomUUID().toString(),
                    eventId = UUID.randomUUID().toString(),
                    actorType = request.actorType,
                    actorId = request.actorId,
                    action = request.action,
                    entityType = request.entityType,
                    entityId = request.entityId,
                    outcome = request.outcome,
                    reason = request.reason,
                    metadataJson = request.metadataJson,
                    occurredAt = 1_735_000_100_000L,
                    previousEventDigest = null,
                    eventDigest = "0".repeat(64),
                ),
            )
        }

        override suspend fun <T> executeWithAudit(
            mutation: suspend () -> DomainResult<T>,
            auditRequestBuilder: (T) -> AuditRecordRequest,
        ): DomainResult<AuditedTransactionResult<T>> {
            val res = mutation()
            if (res is DomainResult.Failure) return res
            val value = (res as DomainResult.Success).value
            val audit = (record(auditRequestBuilder(value)) as DomainResult.Success).value
            return DomainResult.Success(AuditedTransactionResult(value, audit))
        }
    }

    private class EcTestSigningService(
        private val keysByAlias: Map<String, KeyPair>,
    ) : SigningService {
        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
        override fun isKeyAvailable(keystoreAlias: String): Boolean = keysByAlias.containsKey(keystoreAlias)
        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "unused"))

        override fun signPosCanonicalResponse(
            keyId: String,
            keystoreAlias: String,
            canonicalPayload: ByteArray,
        ): DomainResult<SigningPayloadResult> {
            val kp = keysByAlias[keystoreAlias]
                ?: return DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "missing key"))
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initSign(kp.private)
            sig.update(canonicalPayload)
            val der = sig.sign()
            return DomainResult.Success(
                SigningPayloadResult(
                    keyId = keyId,
                    signatureBase64 = Base64.getUrlEncoder().withoutPadding().encodeToString(der),
                    algorithm = "ECDSA_P256",
                    digestAlgorithm = "SHA256withECDSA",
                ),
            )
        }

        override fun verifyRootAuthorization(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> =
            DomainResult.Failure(DomainError(DomainErrorCode.RECOVERY_NOT_AUTHORIZED, "unused"))

        override fun activateNewAdministratorKey(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<PublicKeyExport> =
            DomainResult.Failure(DomainError(DomainErrorCode.RECOVERY_NOT_AUTHORIZED, "unused"))

        override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }
}
