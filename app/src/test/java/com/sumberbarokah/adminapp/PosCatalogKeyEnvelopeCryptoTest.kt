package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosCatalogEnvelopeIssuanceParams
import com.sumberbarokah.adminapp.core.qr.PosCatalogKeyEnvelopeCodec
import com.sumberbarokah.adminapp.core.qr.PosCatalogKeyEnvelopeContext
import com.sumberbarokah.adminapp.core.qr.PosCatalogMetadata
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponsePayload
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.qr.PosQrV2DecodeOutcome
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.adapter.LaundryAdapter
import com.sumberbarokah.adminapp.core.security.CatalogKeyValidator
import com.sumberbarokah.adminapp.core.security.InMemoryCatalogKeyProvider
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningGate
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductRelatedCounts
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantRelatedCounts
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.repository.DeviceRepository
import com.sumberbarokah.adminapp.domain.repository.LicenseRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID

class PosCatalogKeyEnvelopeCryptoTest {

    private val testCatalogKey = ByteArray(32) { i -> (0xA5 xor (i * 13)).toByte() }
    private val testCatalogKeyB64 = Base64.getEncoder().encodeToString(testCatalogKey)
    private val testCatalogKeyB64Url = Base64.getUrlEncoder().withoutPadding().encodeToString(testCatalogKey)
    private val testCatalogKeyFp = CatalogKeyValidator.computeFingerprintSha256(testCatalogKey)
    private val testCatalogVersion = "2026.12.29-r1"
    private val testCatalogAssetSha = "a".repeat(64)
    private val deviceSigningFp = "b".repeat(64)
    private val posTenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val posDeviceId = "pos-dev-p2a-01"
    private val requestId = "11111111-2222-4333-8444-555555555555"
    private val challengeB64 = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32) { i -> (i + 5).toByte() })
    private val issuedAtMs = 1_735_000_000_000L
    private val nowMs = 1_735_000_050_000L
    private val expiresAtMs = 1_735_000_600_000L

    private fun generateP256KeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()

    private fun defaultContext() = PosCatalogKeyEnvelopeContext(
        envelopeVersion = "v2",
        wireProductId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
        tenantId = posTenantId,
        deviceId = posDeviceId,
        requestId = requestId,
        challengeId = challengeB64,
        deviceSigningKeyFingerprintSha256 = deviceSigningFp,
        catalogVersion = testCatalogVersion,
        catalogAssetSha256 = testCatalogAssetSha,
    )

    private fun flipFirstByte(b64Url: String): String {
        val bytes = Base64.getUrlDecoder().decode(b64Url)
        bytes[0] = (bytes[0].toInt() xor 0x01).toByte()
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun flipLastByte(b64Url: String): String {
        val bytes = Base64.getUrlDecoder().decode(b64Url)
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0x01).toByte()
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    @Test
    fun sealAndOpenEnvelope_roundTripSucceeds_andRejectsWrongDeviceOrTampering() {
        val provider = InMemoryCatalogKeyProvider.fromByteArrayForTest(testCatalogKey)
        val posKp = generateP256KeyPair()
        val wrongPosKp = generateP256KeyPair()
        val posSpkiB64Url = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(posKp.public.encoded)
        val ctx = defaultContext()

        val sealedRes = PosCatalogKeyEnvelopeCodec.sealEnvelope(
            catalogKeyProvider = provider,
            context = ctx,
            recipientEcdhPublicKeySpkiB64Url = posSpkiB64Url,
            expectedCatalogKeyFingerprintSha256 = testCatalogKeyFp,
            nowEpochMs = nowMs,
            requestExpiresAtEpochMs = expiresAtMs,
        )
        assertTrue(sealedRes is DomainResult.Success)
        val env = (sealedRes as DomainResult.Success).value
        assertEquals("v2", env.envelopeVersion)
        assertEquals(testCatalogKeyFp, env.keyFingerprintSha256)
        assertFalse(env.toString().contains(testCatalogKeyB64))
        assertFalse(env.toString().contains(testCatalogKeyB64Url))

        // Valid round-trip
        val openedRes = PosCatalogKeyEnvelopeCodec.openEnvelope(
            envelope = env,
            context = ctx,
            recipientEcdhPrivateKey = posKp.private,
            expectedCatalogKeyFingerprintSha256 = testCatalogKeyFp,
            nowEpochMs = nowMs,
            requestExpiresAtEpochMs = expiresAtMs,
        )
        assertTrue(openedRes is DomainResult.Success)
        val recovered = (openedRes as DomainResult.Success).value
        assertArrayEquals(testCatalogKey, recovered)
        CatalogKeyValidator.zeroize(recovered)

        // Wrong device private key must fail GCM unwrap
        val wrongDeviceRes = PosCatalogKeyEnvelopeCodec.openEnvelope(
            envelope = env,
            context = ctx,
            recipientEcdhPrivateKey = wrongPosKp.private,
            nowEpochMs = nowMs,
            requestExpiresAtEpochMs = expiresAtMs,
        )
        assertTrue(wrongDeviceRes is DomainResult.Failure)

        // Tamper ciphertext, GCM auth tag, IV, salt, and Admin ephemeral SPKI
        val tamperedCiphertext = env.copy(ciphertextWithTagB64Url = flipFirstByte(env.ciphertextWithTagB64Url))
        val tamperedTag = env.copy(ciphertextWithTagB64Url = flipLastByte(env.ciphertextWithTagB64Url))
        val tamperedIv = env.copy(ivB64Url = flipFirstByte(env.ivB64Url))
        val tamperedSalt = env.copy(saltB64Url = flipFirstByte(env.saltB64Url))
        val tamperedSpki = env.copy(adminEphemeralPublicKeySpkiB64Url = flipLastByte(env.adminEphemeralPublicKeySpkiB64Url))
        for (bad in listOf(tamperedCiphertext, tamperedTag, tamperedIv, tamperedSalt, tamperedSpki)) {
            val res = PosCatalogKeyEnvelopeCodec.openEnvelope(
                envelope = bad,
                context = ctx,
                recipientEcdhPrivateKey = posKp.private,
                nowEpochMs = nowMs,
                requestExpiresAtEpochMs = expiresAtMs,
            )
            assertTrue("Expected failure for tampered envelope", res is DomainResult.Failure)
        }

        // Tamper each AAD/context binding field
        val altChal = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 0x42 })
        val badContexts = listOf(
            ctx.copy(tenantId = "99999999-8888-4777-8666-555555555555"),
            ctx.copy(deviceId = "pos-dev-other"),
            ctx.copy(requestId = "22222222-3333-4444-8555-666666666666"),
            ctx.copy(challengeId = altChal),
            ctx.copy(deviceSigningKeyFingerprintSha256 = "c".repeat(64)),
            ctx.copy(catalogVersion = "2026.99.99-other"),
            ctx.copy(catalogAssetSha256 = "d".repeat(64)),
        )
        for (badCtx in badContexts) {
            val res = PosCatalogKeyEnvelopeCodec.openEnvelope(
                envelope = env,
                context = badCtx,
                recipientEcdhPrivateKey = posKp.private,
                nowEpochMs = nowMs,
                requestExpiresAtEpochMs = expiresAtMs,
            )
            assertTrue("Expected failure for mismatched AAD context: $badCtx", res is DomainResult.Failure)
        }

        // Expiry rejected both at seal and open
        val expiredSeal = PosCatalogKeyEnvelopeCodec.sealEnvelope(
            catalogKeyProvider = provider,
            context = ctx,
            recipientEcdhPublicKeySpkiB64Url = posSpkiB64Url,
            nowEpochMs = expiresAtMs,
            requestExpiresAtEpochMs = expiresAtMs,
        )
        assertTrue(expiredSeal is DomainResult.Failure)
        assertEquals(DomainErrorCode.REQUEST_EXPIRED, (expiredSeal as DomainResult.Failure).error.code)

        val expiredOpen = PosCatalogKeyEnvelopeCodec.openEnvelope(
            envelope = env,
            context = ctx,
            recipientEcdhPrivateKey = posKp.private,
            nowEpochMs = expiresAtMs,
            requestExpiresAtEpochMs = expiresAtMs,
        )
        assertTrue(expiredOpen is DomainResult.Failure)
        assertEquals(DomainErrorCode.REQUEST_EXPIRED, (expiredOpen as DomainResult.Failure).error.code)

        // Fingerprint mismatch rejected fail-closed at seal
        val fpMismatchSeal = PosCatalogKeyEnvelopeCodec.sealEnvelope(
            catalogKeyProvider = provider,
            context = ctx,
            recipientEcdhPublicKeySpkiB64Url = posSpkiB64Url,
            expectedCatalogKeyFingerprintSha256 = "0".repeat(64),
            nowEpochMs = nowMs,
            requestExpiresAtEpochMs = expiresAtMs,
        )
        assertTrue(fpMismatchSeal is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, (fpMismatchSeal as DomainResult.Failure).error.code)
    }

    @Test
    fun sealEnvelope_rejectsNonP256CurvePublicKey() {
        val provider = InMemoryCatalogKeyProvider.fromByteArrayForTest(testCatalogKey)
        val p384Kp = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp384r1"))
        }.generateKeyPair()
        val p384Spki = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(p384Kp.public.encoded)
        val res = PosCatalogKeyEnvelopeCodec.sealEnvelope(
            catalogKeyProvider = provider,
            context = defaultContext(),
            recipientEcdhPublicKeySpkiB64Url = p384Spki,
            nowEpochMs = nowMs,
            requestExpiresAtEpochMs = expiresAtMs,
        )
        assertTrue(res is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (res as DomainResult.Failure).error.code)
    }

    @Test
    fun v2WireCodec_forbidsPlaintextCatalogKeyB64_onEncodeAndDecode() {
        val provider = InMemoryCatalogKeyProvider.fromByteArrayForTest(testCatalogKey)
        val posKp = generateP256KeyPair()
        val posSpkiB64Url = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(posKp.public.encoded)
        val env = (
            PosCatalogKeyEnvelopeCodec.sealEnvelope(
                catalogKeyProvider = provider,
                context = defaultContext(),
                recipientEcdhPublicKeySpkiB64Url = posSpkiB64Url,
                nowEpochMs = nowMs,
                requestExpiresAtEpochMs = expiresAtMs,
            ) as DomainResult.Success
        ).value

        val payloadWithPlaintext = PosQrResponsePayload(
            schemaVersion = "v2",
            responseId = UUID.randomUUID().toString(),
            requestId = requestId,
            challengeId = challengeB64,
            tenantId = posTenantId,
            deviceId = posDeviceId,
            licenseId = "LIC-01",
            planCode = "PRO",
            subscriptionStatus = "ACTIVE",
            entitlements = listOf("pos.sales"),
            issuedAtEpochMs = nowMs,
            validFromEpochMs = issuedAtMs,
            validUntilEpochMs = expiresAtMs + 86_400_000L,
            sequenceNumber = 1L,
            keyId = "admin-key-v1",
            catalogVersion = testCatalogVersion,
            catalogAssetSha256 = testCatalogAssetSha,
            catalogKeyB64 = testCatalogKeyB64,
        )

        var threw = false
        try {
            PosCatalogKeyEnvelopeCodec.encodeV2EnvelopeCanonicalPayload(payloadWithPlaintext, env)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("v2 encoder must reject plaintext catalog_key_b64", threw)

        // Forged wire containing catalog_key_b64 must also be rejected on decode
        val cleanBytes = PosCatalogKeyEnvelopeCodec.encodeV2EnvelopeCanonicalPayload(
            payloadWithPlaintext.copy(catalogKeyB64 = null),
            env,
        )
        val injectedBytes = cleanBytes + LengthPrefixedUtf8Codec.encodeOrderedFields(
            listOf(PosQrResponseCodec.FIELD_CATALOG_KEY_B64 to testCatalogKeyB64),
        )
        val dummySig = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(ByteArray(70) { 0x30 })
        val forgedWire = PosCatalogKeyEnvelopeCodec.encodeV2EnvelopeWire(injectedBytes, dummySig)
        val decodeRes = PosCatalogKeyEnvelopeCodec.decodeV2EnvelopeWire(forgedWire)
        assertTrue(decodeRes is PosQrV2DecodeOutcome.Invalid)
    }

    @Test
    fun endToEndIssuance_issuesSignedV2Envelope_blocksReplay_forbidsPlaintext_andLeaksNoSecrets() = runBlocking {
        val env = P2aIssuanceEnv(testCatalogKey)
        env.seedFixture()
        val posKp = generateP256KeyPair()
        val posSpkiB64Url = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(posKp.public.encoded)
        val rawQr = PosLegacyQrParser.encodeToWire(
            requestId = requestId,
            challengeId = challengeB64,
            issuedAtEpochMs = issuedAtMs.toString(),
            expiresAtEpochMs = expiresAtMs.toString(),
            productId = PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            tenantId = posTenantId,
            deviceId = posDeviceId,
            deviceFingerprint = deviceSigningFp,
            requestType = "LICENSE_REFRESH",
            currentSequence = "1",
        )
        val proof = ReauthenticationProof(verifiedAtEpochMs = nowMs - 1_000L, expiresAtEpochMs = nowMs + 60_000L)
        val params = PosCatalogEnvelopeIssuanceParams(
            recipientEcdhPublicKeySpkiB64Url = posSpkiB64Url,
            deviceSigningKeyFingerprintSha256 = deviceSigningFp,
            catalogVersion = testCatalogVersion,
            catalogAssetSha256 = testCatalogAssetSha,
            expectedCatalogKeyFingerprintSha256 = testCatalogKeyFp,
        )

        // Plaintext catalog_key_b64 must be rejected before issuing
        val plaintextRejected = env.useCase.issueWithCatalogEnvelope(
            rawQrString = rawQr,
            reauthProof = proof,
            envelopeParams = params,
            catalogMetadata = PosCatalogMetadata(
                catalogVersion = testCatalogVersion,
                catalogAssetSha256 = testCatalogAssetSha,
                catalogKeyB64 = testCatalogKeyB64,
            ),
        )
        assertTrue(plaintextRejected is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (plaintextRejected as DomainResult.Failure).error.code)
        assertTrue(env.licenses.records.isEmpty())

        // Valid v2 encrypted envelope issuance
        val res = env.useCase.issueWithCatalogEnvelope(
            rawQrString = rawQr,
            reauthProof = proof,
            envelopeParams = params,
        )
        assertTrue(res is DomainResult.Success)
        val issued = (res as DomainResult.Success).value
        assertTrue(issued.wireResponse.startsWith("POSQR-RES|v2|"))
        assertNull(issued.payload.catalogKeyB64)
        assertNotNull(issued.catalogEnvelope)

        // Decode wire & verify real Admin ECDSA P-256 signature
        val decodedOutcome = PosCatalogKeyEnvelopeCodec.decodeV2EnvelopeWire(issued.wireResponse)
        assertTrue(decodedOutcome is PosQrV2DecodeOutcome.Valid)
        val decoded = (decodedOutcome as PosQrV2DecodeOutcome.Valid).decoded
        val adminPub = PosQrSignatureVerifier.decodeX509SpkiPublicKey(env.activeKey.publicKeyPem!!)!!
        assertTrue(
            PosQrSignatureVerifier.verifyCanonicalPayload(
                decoded.canonicalPayloadBytes,
                decoded.signatureDerBytes,
                adminPub,
            ),
        )

        // Unwrap envelope with matching POS private key
        val unwrapped = PosCatalogKeyEnvelopeCodec.openEnvelope(
            envelope = decoded.envelope,
            context = defaultContext(),
            recipientEcdhPrivateKey = posKp.private,
            expectedCatalogKeyFingerprintSha256 = testCatalogKeyFp,
            nowEpochMs = nowMs,
            requestExpiresAtEpochMs = expiresAtMs,
        )
        assertTrue(unwrapped is DomainResult.Success)
        val recovered = (unwrapped as DomainResult.Success).value
        assertArrayEquals(testCatalogKey, recovered)
        CatalogKeyValidator.zeroize(recovered)

        // Ensure NO plaintext key appears in wire response, DB snapshot, audit metadata, or toString()
        val combinedSerialized = buildString {
            append(issued.wireResponse)
            append(issued.licenseRecord.entitlementSnapshotJson)
            append(issued.auditEvent?.metadataJson.orEmpty())
            append(issued.payload.toString())
            append(issued.catalogEnvelope.toString())
            append(decoded.toString())
        }
        assertFalse(combinedSerialized.contains(testCatalogKeyB64))
        assertFalse(combinedSerialized.contains(testCatalogKeyB64Url))
        assertFalse(issued.licenseRecord.entitlementSnapshotJson.contains("catalogKeyB64"))
        assertFalse(issued.licenseRecord.entitlementSnapshotJson.contains("ciphertext"))

        // Idempotent retry returns the same signed envelope without extending the license or sequence.
        val replay = env.useCase.issueWithCatalogEnvelope(
            rawQrString = rawQr,
            reauthProof = proof,
            envelopeParams = params,
        )
        assertTrue(replay is DomainResult.Success)
        val replayed = (replay as DomainResult.Success).value
        assertTrue(replayed.isIdempotentRetry)
        assertEquals(issued.wireResponse, replayed.wireResponse)
        assertEquals(issued.payload.sequenceNumber, replayed.payload.sequenceNumber)
        assertEquals(1, env.licenses.records.size)

        // Laundry adapter must remain DISABLED_PENDING_CONTRACT
        val laundry = LaundryAdapter()
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, laundry.integrationStatus)
        assertFalse(laundry.isEnabled())
    }

    private inner class P2aIssuanceEnv(catalogKey: ByteArray) {
        val adminKp: KeyPair = generateP256KeyPair()
        val activeKey = SigningKey(
            id = "sk-int-1",
            keyId = "admin-key-p2a",
            keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = "ECDSA_P256_SHA256",
            publicKeyPem = encodePublicKeyPem(adminKp.public.encoded),
            publicKeyFingerprint = PosQrSignatureVerifier.sha256Hex(adminKp.public.encoded),
            keystoreAlias = "admin_p2a_alias",
            status = SigningKeyStatus.ACTIVE,
            validFrom = issuedAtMs,
            validUntil = null,
            rootCertificate = null,
            createdAt = issuedAtMs,
            updatedAt = issuedAtMs,
        )
        val clock = QrClock { nowMs }
        val products = MemProductRepo()
        val tenants = MemTenantRepo()
        val devices = MemDeviceRepo()
        val plans = MemPlanRepo()
        val subs = MemSubRepo()
        val licenses = MemLicenseRepo()
        val signingKeys = MemSigningKeyRepo(activeKey)
        val securityState = MemSecurityStateRepo(activeKey.keyId)
        val audits = MemAuditRepo()
        val txRunner = object : TransactionRunner {
            override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> = block()
        }
        val auditService = DefaultAuditService(audits, txRunner, clockEpochMs = { nowMs })
        val signingService = object : SigningService {
            override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
            override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
            override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
            override fun isKeyAvailable(keystoreAlias: String): Boolean = keystoreAlias == activeKey.keystoreAlias
            override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> = error("unused")
            override fun signPosCanonicalResponse(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> {
                val sig = Signature.getInstance("SHA256withECDSA").run {
                    initSign(adminKp.private)
                    update(canonicalPayload)
                    sign()
                }
                return DomainResult.Success(
                    SigningPayloadResult(
                        keyId = keyId,
                        signatureBase64 = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(sig),
                        algorithm = "ECDSA_P256",
                        digestAlgorithm = "SHA256withECDSA",
                    ),
                )
            }
            override fun verifyRootAuthorization(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> = error("unused")
            override fun activateNewAdministratorKey(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<PublicKeyExport> = error("unused")
            override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> = DomainResult.Success(Unit)
        }
        val gate = object : PosTrustedKeyProvisioningGate {
            override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> = DomainResult.Success(Unit)
        }
        val keyProvider = InMemoryCatalogKeyProvider.fromByteArrayForTest(catalogKey)
        val useCase = IssuePosQrResponseUseCase(
            multiProductQrParser = MultiProductQrParser(LaundryQrParser(clock), PosLegacyQrParser(clock)),
            productRepository = products,
            tenantRepository = tenants,
            deviceRepository = devices,
            subscriptionRepository = subs,
            planRepository = plans,
            licenseRepository = licenses,
            signingKeyRepository = signingKeys,
            adminSecurityStateRepository = securityState,
            signingService = signingService,
            posTrustedKeyProvisioningGate = gate,
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
            reauthClockEpochMs = { nowMs },
            catalogKeyProvider = keyProvider,
        )

        fun seedFixture() {
            products.record = Product(
                id = "prod-int-1",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum",
                applicationId = "com.sumberbarokah.pos",
                androidNamespace = "com.sumberbarokah.pos",
                currentContractVersion = "v2",
                adapterKey = "pos_parfum",
                integrationStatus = IntegrationStatus.ENABLED,
                status = ProductStatus.ACTIVE,
                metadataJson = "{}",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            tenants.record = Tenant(
                id = "tenant-int-1",
                tenantId = posTenantId,
                productId = PlatformProductIds.POS_PARFUM,
                customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                displayName = "Toko Wangi",
                ownerName = null,
                contactPhone = null,
                email = null,
                businessReference = null,
                status = TenantStatus.ACTIVE,
                notes = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            devices.record = Device(
                id = "dev-int-1",
                deviceId = posDeviceId,
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                deviceLabel = "Kasir 1",
                appVersion = "2.0.0",
                contractVersion = "v2",
                status = DeviceStatus.ACTIVE,
                firstSeenAt = issuedAtMs,
                authorizedAt = issuedAtMs,
                revokedAt = null,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            plans.plan = Plan(
                id = "plan-int-1",
                planId = "PRO_ANNUAL",
                productId = PlatformProductIds.POS_PARFUM,
                name = "Pro Annual",
                priceAmount = 500_000L,
                currency = "IDR",
                durationDays = 365,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = 3,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            plans.entitlements = listOf(
                PlanEntitlement("ent-1", "plan-int-1", "pos.sales", "true", issuedAtMs),
                PlanEntitlement("ent-2", "plan-int-1", "CENTRAL_CATALOG", "true", issuedAtMs),
            )
            subs.record = Subscription(
                id = "sub-int-1",
                subscriptionId = "SUB-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                planIdRef = "plan-int-1",
                status = SubscriptionStatus.ACTIVE,
                startedAt = issuedAtMs,
                validUntil = expiresAtMs + 86_400_000L,
                graceUntil = null,
                autoRenew = false,
                source = SubscriptionSource.DEMO,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
        }
    }

    private fun encodePublicKeyPem(encoded: ByteArray): String {
        val b64 = Base64.getEncoder().encodeToString(encoded).chunked(64).joinToString("\n")
        return "-----BEGIN PUBLIC KEY-----\n$b64\n-----END PUBLIC KEY-----"
    }

    private class MemProductRepo : ProductRepository {
        var record: Product? = null
        override suspend fun create(product: Product) = DomainResult.Success(Unit)
        override suspend fun insertIgnore(product: Product) = DomainResult.Success(true)
        override suspend fun update(product: Product) = DomainResult.Success(Unit)
        override suspend fun deleteById(id: String) = DomainResult.Success(false)
        override suspend fun getById(id: String) = DomainResult.Success(record?.takeIf { it.id == id })
        override suspend fun getByProductId(productId: String) = DomainResult.Success(record?.takeIf { it.productId == productId })
        override fun observeByProductId(productId: String) = flowOf(record?.takeIf { it.productId == productId })
        override fun observeAll() = flowOf(listOfNotNull(record))
        override suspend fun count() = DomainResult.Success(if (record != null) 1 else 0)
        override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts(0, 0, 0, 0))
    }

    private class MemTenantRepo : TenantRepository {
        var record: Tenant? = null
        override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit)
        override suspend fun insertIgnore(tenant: Tenant) = DomainResult.Success(true)
        override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(record?.takeIf { it.id == id })
        override suspend fun getByTenantId(tenantId: String) = DomainResult.Success(record?.takeIf { it.tenantId == tenantId })
        override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
            DomainResult.Success(record?.takeIf { it.productId == productId && it.tenantId == tenantId })
        override fun observeById(id: String) = flowOf(record?.takeIf { it.id == id })
        override fun observeAll() = flowOf(listOfNotNull(record))
        override suspend fun count() = DomainResult.Success(if (record != null) 1 else 0)
        override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts(0, 0, 0, 0, 0))
    }

    private class MemDeviceRepo : DeviceRepository {
        var record: Device? = null
        override suspend fun create(device: Device) = DomainResult.Success(Unit)
        override suspend fun insertIgnore(device: Device) = DomainResult.Success(true)
        override suspend fun update(device: Device) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(record?.takeIf { it.id == id })
        override suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String) =
            DomainResult.Success(record?.takeIf { it.productId == productId && it.tenantId == tenantId && it.deviceId == deviceId })
        override suspend fun getAllByDeviceId(deviceId: String) = DomainResult.Success(emptyList<Device>())
        override suspend fun getByTenant(productId: String, tenantId: String) = DomainResult.Success(emptyList<Device>())
        override suspend fun countActiveByBinding(productId: String, tenantId: String) =
            DomainResult.Success(if (record?.status == DeviceStatus.ACTIVE) 1 else 0)
        override fun observeById(id: String) = flowOf(record?.takeIf { it.id == id })
        override fun observeAll() = flowOf(listOfNotNull(record))
        override suspend fun count() = DomainResult.Success(if (record != null) 1 else 0)
        override suspend fun recordBindingHistory(history: DeviceBindingHistory) = DomainResult.Success(Unit)
        override suspend fun getBindingHistoryById(id: String) = DomainResult.Success(null)
        override suspend fun getBindingHistoryForDevice(deviceIdRef: String) = DomainResult.Success(emptyList<DeviceBindingHistory>())
        override fun observeBindingHistoryForDevice(deviceIdRef: String) = flowOf(emptyList<DeviceBindingHistory>())
        override fun observeAllBindingHistory() = flowOf(emptyList<DeviceBindingHistory>())
        override suspend fun countBindingHistory() = DomainResult.Success(0)
        override suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String) = DomainResult.Success(0)
        override suspend fun deleteOwnBindingHistory(deviceIdRef: String) = DomainResult.Success(0)
        override suspend fun deleteById(id: String) = DomainResult.Success(Unit).also { if (record?.id == id) record = null }
    }

    private class MemPlanRepo : PlanRepository {
        var plan: Plan? = null
        var entitlements: List<PlanEntitlement> = emptyList()
        override suspend fun createPlan(plan: Plan) = DomainResult.Success(Unit)
        override suspend fun getById(id: String) = DomainResult.Success(plan?.takeIf { it.id == id })
        override suspend fun getByPlanId(planId: String) = DomainResult.Success(plan?.takeIf { it.planId == planId })
        override fun observeAllPlans() = flowOf(listOfNotNull(plan))
        override suspend fun countPlans() = DomainResult.Success(if (plan != null) 1 else 0)
        override suspend fun addEntitlement(entitlement: PlanEntitlement) = DomainResult.Success(Unit)
        override suspend fun getEntitlementById(id: String) = DomainResult.Success(null)
        override suspend fun getEntitlementsByPlan(planIdRef: String) = DomainResult.Success(entitlements)
        override fun observeEntitlementsByPlan(planIdRef: String) = flowOf(entitlements)
        override suspend fun countEntitlements() = DomainResult.Success(entitlements.size)
    }

    private class MemSubRepo : SubscriptionRepository {
        var record: Subscription? = null
        override suspend fun create(subscription: Subscription) = DomainResult.Success(Unit)
        override suspend fun getBySubscriptionId(subscriptionId: String) = DomainResult.Success(record?.takeIf { it.subscriptionId == subscriptionId })
        override suspend fun getByProductAndTenant(productId: String, tenantId: String) =
            DomainResult.Success(listOfNotNull(record?.takeIf { it.productId == productId && it.tenantId == tenantId }))
        override fun observeAll() = flowOf(listOfNotNull(record))
        override suspend fun count() = DomainResult.Success(if (record != null) 1 else 0)
    }

    private class MemLicenseRepo : LicenseRepository {
        val records = mutableListOf<LicenseRecord>()
        val requests = mutableListOf<IssuanceRequest>()
        override suspend fun recordLicense(license: LicenseRecord): DomainResult<Unit> {
            records += license
            return DomainResult.Success(Unit)
        }
        override suspend fun getLicenseById(id: String) = DomainResult.Success(records.find { it.id == id })
        override suspend fun getByLicenseId(licenseId: String) = DomainResult.Success(records.find { it.licenseId == licenseId })
        override suspend fun getMaxSequenceForBinding(productId: String, tenantId: String, deviceIdRef: String) =
            DomainResult.Success(records.filter { it.productId == productId && it.tenantId == tenantId && it.deviceIdRef == deviceIdRef }.maxOfOrNull { it.licenseSequence } ?: 0L)
        override fun observeAllLicenses() = flowOf(records.toList())
        override suspend fun countLicenses() = DomainResult.Success(records.size)
        override suspend fun countLicensesForDevice(deviceIdRef: String) =
            DomainResult.Success(records.count { it.deviceIdRef == deviceIdRef })
        override suspend fun recordIssuanceRequest(request: IssuanceRequest): DomainResult<Unit> {
            requests += request
            return DomainResult.Success(Unit)
        }
        override suspend fun getIssuanceRequest(productId: String, requestId: String) =
            DomainResult.Success(requests.find { it.productId == productId && it.requestId == requestId })
        override fun observeAllIssuanceRequests() = flowOf(requests.toList())
        override suspend fun countIssuanceRequests() = DomainResult.Success(requests.size)
    }

    private class MemSigningKeyRepo(private val active: SigningKey) : SigningKeyRepository {
        override suspend fun saveMetadata(signingKey: SigningKey) = DomainResult.Success(Unit)
        override suspend fun updateMetadata(signingKey: SigningKey) = DomainResult.Success(Unit)
        override suspend fun getByKeyId(keyId: String) = DomainResult.Success(active.takeIf { it.keyId == keyId })
        override suspend fun getByStatus(status: SigningKeyStatus) = DomainResult.Success(listOf(active).filter { it.status == status })
        override fun observeAll() = flowOf(listOf(active))
        override suspend fun count() = DomainResult.Success(1)
    }

    private class MemSecurityStateRepo(activeKeyId: String) : AdminSecurityStateRepository {
        private val state = AdminSecurityState(
            id = 1,
            pinVerifier = "v",
            pinSalt = "s",
            failedAttempts = 0,
            lockoutUntil = null,
            activeSigningKeyId = activeKeyId,
            administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
            lastSecurityCheckAt = 1L,
            createdAt = 1L,
            updatedAt = 1L,
        )
        override suspend fun initialize(state: AdminSecurityState) = DomainResult.Success(Unit)
        override suspend fun update(state: AdminSecurityState) = DomainResult.Success(Unit)
        override suspend fun getSingleton() = DomainResult.Success(state)
        override fun observeSingleton(): Flow<AdminSecurityState?> = MutableStateFlow(state)
        override suspend fun count() = DomainResult.Success(1)
    }

    private class MemAuditRepo : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            events += event
            return DomainResult.Success(Unit)
        }
        override suspend fun getByEventId(eventId: String) = DomainResult.Success(events.find { it.eventId == eventId })
        override suspend fun getLatestEvent() = DomainResult.Success(events.lastOrNull())
        override suspend fun query(filter: AuditQueryFilter) =
            DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))
        override fun observeAll() = flowOf(events.toList())
        override suspend fun count() = DomainResult.Success(events.size)
    }
}
