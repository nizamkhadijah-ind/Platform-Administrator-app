package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosV2QrParser
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrParseOutcome
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.adapter.PosParfumAdapter
import com.sumberbarokah.adminapp.core.qr.adapter.PosV2ReleaseContractVerifier
import com.sumberbarokah.adminapp.core.qr.adapter.ProductAdapter
import com.sumberbarokah.adminapp.core.security.InMemoryCatalogKeyProvider
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningContract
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
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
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
import com.sumberbarokah.adminapp.domain.repository.PaymentRepository
import com.sumberbarokah.adminapp.domain.repository.PlanRepository
import com.sumberbarokah.adminapp.domain.repository.ProductRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.repository.SubscriptionRepository
import com.sumberbarokah.adminapp.domain.repository.TenantRepository
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.device.AuthorizeDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.device.RegisterOrResolveDeviceUseCase
import com.sumberbarokah.adminapp.domain.usecase.product.PosActivationPrerequisiteEvaluator
import com.sumberbarokah.adminapp.domain.usecase.product.PosActivationPrerequisites
import com.sumberbarokah.adminapp.domain.usecase.product.ProductAuditActions
import com.sumberbarokah.adminapp.domain.usecase.product.UpdateProductRequest
import com.sumberbarokah.adminapp.domain.usecase.product.UpdateProductUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceFromQrUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.tenant.CreateOrResolveTenantFromProductRequestUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Clean-room interoperability & security matrix tests for the audited POS Parfum v2 wire contract.
 *
 * IMPORTANT: The POS-side serializer and decoder in this file do NOT reuse Admin's
 * `LengthPrefixedUtf8Codec`, `PosV2QrTestFactory`, `PosQrResponseCodec`, or
 * `PosCatalogKeyEnvelopeCodec`. They implement the audited specification independently from
 * standard Java crypto/encoding primitives so any contract drift between POS and Admin fails loudly.
 */
class PosV2ReleaseInteroperabilityTest {

    private var clockNowMs = 1_767_000_060_000L
    private val issuedAtMs = 1_767_000_000_000L
    private val expiresAtMs = 1_767_000_600_000L
    private val reqId1 = "11111111-2222-4333-8444-555555555555"
    private val reqId2 = "22222222-3333-4444-8555-666666666666"
    private val posTenantId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
    private val posDeviceId = "pos-release-dev-01"
    private val deviceFingerprint = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val catalogVersion = "2026.12.30"
    private val catalogAssetSha256 = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
    private val catalogKeyBytes = ByteArray(32) { i -> (0xA0 + i).toByte() }
    private val challenge1 = b64Url(ByteArray(32) { i -> (i + 7).toByte() })
    private val challenge2 = b64Url(ByteArray(32) { i -> (i + 19).toByte() })

    private val pinnedKeyId = "adm-5633038704d0"
    private val pinnedFingerprintLower =
        "5633038704d00fccc7b2bc2e10789152ce24723caf484f6da92b1eeb4306b145"
    private val pinnedPublicKeySpkiB64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEBxHlODepqOcHjFPyGeLvpYVnq97k5lyQoqi+O/fZ0MdvC1HXgdLQb+jLtvzs26MHFToufbcFqgyJqEBxLiMZjQ=="
    private val legacyKeyId = "adm-a88d1f1c78ca"
    private val legacyFingerprintLower =
        "19aadc59724bf21f7deb03c1ecc6594a0d0435244c2ef7be63bbce109cc01483"

    @Test
    fun independentPosV2WireVector_parsesLosslesslyThroughAdminParser() {
        val deviceSigningKp = generateP256()
        val requestEcdhKp = generateP256()
        val built = IndependentPosV2Wire.buildRequest(
            requestId = reqId1,
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs,
            expiresAtEpochMs = expiresAtMs,
            productId = "pos-parfum-refill",
            tenantId = posTenantId,
            deviceId = posDeviceId,
            deviceFingerprint = deviceFingerprint,
            requestType = "LICENSE_ACTIVATE",
            currentSequence = 0L,
            deviceSigningKp = deviceSigningKp,
            requestEcdhKp = requestEcdhKp,
            catalogVersion = catalogVersion,
            catalogAssetSha256 = catalogAssetSha256,
        )

        val parts = built.wire.split('|')
        assertEquals(3, parts.size)
        assertEquals("POSQR-REQ", parts[0])
        assertEquals("v2", parts[1])

        val parser = PosV2QrParser(QrClock { clockNowMs })
        val outcome = parser.parse(built.wire)
        assertTrue("Expected Valid outcome but got $outcome", outcome is QrParseOutcome.Valid)
        val parsed = (outcome as QrParseOutcome.Valid).request

        assertEquals(QrProtocol.POS_V2, parsed.protocol)
        assertEquals("v2", parsed.schemaVersion)
        assertEquals(reqId1, parsed.requestId)
        assertEquals(challenge1, parsed.challengeId)
        assertEquals(issuedAtMs, parsed.issuedAtEpochMs)
        assertEquals(expiresAtMs, parsed.expiresAtEpochMs)
        assertEquals("pos-parfum-refill", parsed.wireProductId)
        assertEquals(PlatformProductIds.POS_PARFUM, parsed.canonicalProductId)
        assertEquals(posTenantId, parsed.tenantId)
        assertEquals(posDeviceId, parsed.deviceId)
        assertEquals(deviceFingerprint, parsed.deviceFingerprint)
        assertEquals("LICENSE_ACTIVATE", parsed.requestType)
        assertEquals(0L, parsed.currentSequence)
        assertEquals(b64Url(deviceSigningKp.public.encoded), parsed.deviceSigningPublicKeySpkiB64)
        assertEquals(sha256HexLower(deviceSigningKp.public.encoded), parsed.deviceSigningKeyFingerprintSha256)
        assertEquals(b64Url(requestEcdhKp.public.encoded), parsed.requestEcdhPublicKeySpkiB64)
        assertEquals(catalogVersion, parsed.catalogVersion)
        assertEquals(catalogAssetSha256, parsed.catalogAssetSha256)
        assertEquals(built.pairingCode, parsed.pairingCode)
        assertTrue(parsed.pairingCode!!.matches(Regex("[0-9]{8}")))
        assertArrayEquals(built.signatureDer, parsed.requestSignature)
    }

    @Test
    fun negativeSecurityMatrix_rejectsFieldMutationsCorruptSignaturePairingMismatchExpiredAndExcessTtl() {
        val deviceSigningKp = generateP256()
        val wrongDeviceKp = generateP256()
        val requestEcdhKp = generateP256()
        val parser = PosV2QrParser(QrClock { clockNowMs })

        val baseline = IndependentPosV2Wire.buildRequest(
            requestId = reqId1,
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs,
            expiresAtEpochMs = expiresAtMs,
            productId = "pos-parfum-refill",
            tenantId = posTenantId,
            deviceId = posDeviceId,
            deviceFingerprint = deviceFingerprint,
            requestType = "LICENSE_ACTIVATE",
            currentSequence = 0L,
            deviceSigningKp = deviceSigningKp,
            requestEcdhKp = requestEcdhKp,
            catalogVersion = catalogVersion,
            catalogAssetSha256 = catalogAssetSha256,
        )

        // 1. Mutasi setiap 16 field dasar + pairing_code + signature tanpa tanda tangan ulang wajib gagal.
        val mutations = mapOf(
            "schema_version" to "v1",
            "request_id" to reqId2,
            "challenge_id" to challenge2,
            "issued_at" to (issuedAtMs + 1_000L).toString(),
            "expires_at" to (expiresAtMs - 1_000L).toString(),
            "product_id" to "laundry-management",
            "tenant_id" to "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff",
            "device_id" to "pos-evil-dev",
            "device_fingerprint" to "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff",
            "request_type" to "LICENSE_REFRESH",
            "current_sequence" to "9",
            "device_signing_public_key_spki_b64" to b64Url(wrongDeviceKp.public.encoded),
            "device_signing_key_fingerprint_sha256" to sha256HexLower(wrongDeviceKp.public.encoded),
            "request_ecdh_public_key_spki_b64" to b64Url(generateP256().public.encoded),
            "catalog_version" to "2099.01.01",
            "catalog_asset_sha256" to "1111111111111111111111111111111111111111111111111111111111111111",
            "pairing_code" to "00000000".takeIf { it != baseline.pairingCode }!!,
        )
        mutations.forEach { (field, newValue) ->
            val mutatedFields = baseline.fields.map { (k, v) ->
                if (k == field) k to newValue else k to v
            }
            val mutatedWire = "POSQR-REQ|v2|" + b64Url(IndependentPosV2Wire.encodeFields(mutatedFields))
            val res = parser.parse(mutatedWire)
            assertTrue("Mutation of '$field' must be rejected, got $res", res is QrParseOutcome.Invalid)
        }

        // 2. Signature DER dirusak 1 byte.
        val corruptedSig = baseline.signatureDer.clone().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x01).toByte() }
        val corruptSigWire = "POSQR-REQ|v2|" + b64Url(
            IndependentPosV2Wire.encodeFields(baseline.fields.dropLast(1) + ("request_signature_b64url" to b64Url(corruptedSig))),
        )
        assertTrue(parser.parse(corruptSigWire) is QrParseOutcome.Invalid)

        // 3. Ditandatangani private key perangkat lain.
        val wrongSignerWire = IndependentPosV2Wire.buildRequest(
            requestId = reqId1,
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs,
            expiresAtEpochMs = expiresAtMs,
            productId = "pos-parfum-refill",
            tenantId = posTenantId,
            deviceId = posDeviceId,
            deviceFingerprint = deviceFingerprint,
            requestType = "LICENSE_ACTIVATE",
            currentSequence = 0L,
            deviceSigningKp = deviceSigningKp,
            signerOverride = wrongDeviceKp.private,
            requestEcdhKp = requestEcdhKp,
            catalogVersion = catalogVersion,
            catalogAssetSha256 = catalogAssetSha256,
        ).wire
        assertTrue(parser.parse(wrongSignerWire) is QrParseOutcome.Invalid)

        // 4. Pairing code salah walau ditandatangani ulang dengan kunci perangkat valid.
        val badPairing = if (baseline.pairingCode == "12345678") "87654321" else "12345678"
        val badPairingWire = IndependentPosV2Wire.buildRequest(
            requestId = reqId1,
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs,
            expiresAtEpochMs = expiresAtMs,
            productId = "pos-parfum-refill",
            tenantId = posTenantId,
            deviceId = posDeviceId,
            deviceFingerprint = deviceFingerprint,
            requestType = "LICENSE_ACTIVATE",
            currentSequence = 0L,
            deviceSigningKp = deviceSigningKp,
            requestEcdhKp = requestEcdhKp,
            catalogVersion = catalogVersion,
            catalogAssetSha256 = catalogAssetSha256,
            pairingCodeOverride = badPairing,
        ).wire
        assertTrue(parser.parse(badPairingWire) is QrParseOutcome.Invalid)

        // 5. Fingerprint kunci tanda tangan tidak cocok walau pairing & signature dihitung ulang.
        val badFpWire = IndependentPosV2Wire.buildRequest(
            requestId = reqId1,
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs,
            expiresAtEpochMs = expiresAtMs,
            productId = "pos-parfum-refill",
            tenantId = posTenantId,
            deviceId = posDeviceId,
            deviceFingerprint = deviceFingerprint,
            requestType = "LICENSE_ACTIVATE",
            currentSequence = 0L,
            deviceSigningKp = deviceSigningKp,
            requestEcdhKp = requestEcdhKp,
            catalogVersion = catalogVersion,
            catalogAssetSha256 = catalogAssetSha256,
            signingFingerprintOverride = "0".repeat(64),
        ).wire
        assertTrue(parser.parse(badFpWire) is QrParseOutcome.Invalid)

        // 6. Expired (clock >= expiresAt).
        val expiredParser = PosV2QrParser(QrClock { expiresAtMs })
        val expiredOutcome = expiredParser.parse(baseline.wire)
        assertTrue(expiredOutcome is QrParseOutcome.Invalid)
        assertEquals(DomainErrorCode.REQUEST_EXPIRED, (expiredOutcome as QrParseOutcome.Invalid).errorCode)

        // 7. TTL > 10 menit (600_000 ms).
        val excessTtlWire = IndependentPosV2Wire.buildRequest(
            requestId = reqId1,
            challengeId = challenge1,
            issuedAtEpochMs = issuedAtMs,
            expiresAtEpochMs = issuedAtMs + 600_001L,
            productId = "pos-parfum-refill",
            tenantId = posTenantId,
            deviceId = posDeviceId,
            deviceFingerprint = deviceFingerprint,
            requestType = "LICENSE_ACTIVATE",
            currentSequence = 0L,
            deviceSigningKp = deviceSigningKp,
            requestEcdhKp = requestEcdhKp,
            catalogVersion = catalogVersion,
            catalogAssetSha256 = catalogAssetSha256,
        ).wire
        assertTrue(parser.parse(excessTtlWire) is QrParseOutcome.Invalid)
    }

    @Test
    fun posV2ReleaseContractVerifier_enforcesProtocolAdapterWireInvariantsAndPinnedKey() {
        assertEquals(pinnedKeyId, PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID)
        assertEquals(pinnedFingerprintLower, PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_FINGERPRINT_SHA256)
        assertEquals("SHA256withECDSA", PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM)
        assertEquals("ECDSA_P256", PosTrustedKeyProvisioningContract.REQUIRED_CURVE_LABEL)
        assertEquals("X.509 SPKI", PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT)

        // SPKI Base64 yang diberikan wajib valid EC P-256 dan menghasilkan fingerprint serta key_id persis.
        val decodedSpki = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(pinnedPublicKeySpkiB64)))
        val computedFp = sha256HexLower(decodedSpki.encoded)
        assertEquals(pinnedFingerprintLower, computedFp)
        assertEquals(pinnedKeyId, "adm-${computedFp.take(12)}")

        val enabledAdapter = PosParfumAdapter(
            posTrustedKeyProvisioningGate = object : PosTrustedKeyProvisioningGate {
                override fun verifyTrustedForPos(signingKey: SigningKey) = DomainResult.Success(Unit)
            },
        )
        val verifier = PosV2ReleaseContractVerifier(posParfumAdapter = enabledAdapter)

        val validProduct = productFixture(
            productId = PlatformProductIds.POS_PARFUM,
            adapterKey = PosParfumAdapter.ADAPTER_KEY,
            contractVersion = "POSQR-V2",
            integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
        )
        val pinnedActiveKey = signingKeyFixture(
            keyId = pinnedKeyId,
            fingerprint = pinnedFingerprintLower,
            status = SigningKeyStatus.ACTIVE,
        )

        // Validasi sukses penuh hanya bila semua kondisi terpenuhi.
        val ok = verifier.verify(validProduct, pinnedActiveKey)
        assertTrue("Expected verified=true, got $ok", ok.verified)
        assertEquals("POSQR-V2", ok.contractVersion)
        assertNull(ok.blockerReason)

        // Versi "v2" juga diterima karena sesuai schema wire.
        assertTrue(verifier.verify(validProduct.copy(currentContractVersion = "v2"), pinnedActiveKey).verified)

        // Tolak LAUNDRY_MANAGEMENT.
        assertFalse(
            verifier.verify(
                validProduct.copy(productId = PlatformProductIds.LAUNDRY_MANAGEMENT, adapterKey = "laundry_management"),
                pinnedActiveKey,
            ).verified,
        )

        // Tolak adapterKey salah.
        assertFalse(verifier.verify(validProduct.copy(adapterKey = "other_adapter"), pinnedActiveKey).verified)

        // Tolak adapter nonaktif atau tanpa POS_V2.
        val disabledAdapter: ProductAdapter = object : ProductAdapter by enabledAdapter {
            override val integrationStatus: IntegrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT
        }
        assertFalse(PosV2ReleaseContractVerifier(disabledAdapter).verify(validProduct, pinnedActiveKey).verified)

        val v1OnlyAdapter: ProductAdapter = object : ProductAdapter by enabledAdapter {
            override val supportedProtocols: Set<QrProtocol> = setOf(QrProtocol.POS_LEGACY_V1)
        }
        assertFalse(PosV2ReleaseContractVerifier(v1OnlyAdapter).verify(validProduct, pinnedActiveKey).verified)

        // Tolak contract version belum terverifikasi / tidak dikenal.
        assertFalse(verifier.verify(validProduct.copy(currentContractVersion = "PENDING_VERIFICATION"), pinnedActiveKey).verified)
        assertFalse(verifier.verify(validProduct.copy(currentContractVersion = "v1"), pinnedActiveKey).verified)

        // Tolak active key null, tidak aktif, role salah, key_id lama/salah, atau fingerprint lama/salah.
        assertFalse(verifier.verify(validProduct, null).verified)
        assertFalse(verifier.verify(validProduct, pinnedActiveKey.copy(status = SigningKeyStatus.PENDING)).verified)
        assertFalse(verifier.verify(validProduct, pinnedActiveKey.copy(status = SigningKeyStatus.RETIRED)).verified)
        assertFalse(verifier.verify(validProduct, pinnedActiveKey.copy(status = SigningKeyStatus.REVOKED)).verified)
        assertFalse(verifier.verify(validProduct, pinnedActiveKey.copy(keyRole = SigningKeyRole.ROOT_AUTHORITY)).verified)
        assertFalse(verifier.verify(validProduct, pinnedActiveKey.copy(keyId = legacyKeyId)).verified)
        assertFalse(verifier.verify(validProduct, pinnedActiveKey.copy(publicKeyFingerprint = legacyFingerprintLower)).verified)
        assertFalse(
            verifier.verify(
                validProduct,
                pinnedActiveKey.copy(keyId = legacyKeyId, publicKeyFingerprint = legacyFingerprintLower),
            ).verified,
        )
        assertFalse(verifier.verify(validProduct, pinnedActiveKey.copy(keyId = "adm-other-key")).verified)
        assertFalse(verifier.verify(validProduct, pinnedActiveKey.copy(publicKeyFingerprint = "a".repeat(64))).verified)
    }

    @Test
    fun legacyDisabledPendingContractPos_upgradesNonDestructivelyWithPosV2ReleaseVerifier_andKeepsLaundryLocked() =
        runBlocking {
            val productRepo = InMemoryProductRepo()
            val auditRepo = InMemoryAuditRepo()
            val txRunner = SimpleTxRunner(auditRepo)
            val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { clockNowMs })

            val legacyPos = productFixture(
                id = "prod-pos-legacy",
                productId = PlatformProductIds.POS_PARFUM,
                adapterKey = "pos_parfum",
                contractVersion = "PENDING_VERIFICATION",
                integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
            )
            val laundry = productFixture(
                id = "prod-laundry-legacy",
                productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
                adapterKey = "laundry_management",
                contractVersion = "PENDING_VERIFICATION",
                integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
            )
            productRepo.products[legacyPos.productId] = legacyPos
            productRepo.products[laundry.productId] = laundry
            val relatedCountsSnapshot = ProductRelatedCounts(
                tenantsCount = 2,
                devicesCount = 3,
                subscriptionsCount = 1,
                licenseRecordsCount = 4,
            )
            productRepo.counts[legacyPos.productId] = relatedCountsSnapshot

            val adapter = PosParfumAdapter(
                posTrustedKeyProvisioningGate = object : PosTrustedKeyProvisioningGate {
                    override fun verifyTrustedForPos(signingKey: SigningKey) = DomainResult.Success(Unit)
                },
            )
            val verifier = PosV2ReleaseContractVerifier(posParfumAdapter = adapter)
            var activeKey: SigningKey? = signingKeyFixture(pinnedKeyId, "f".repeat(64), SigningKeyStatus.ACTIVE)

            val evaluator = PosActivationPrerequisiteEvaluator { product ->
                val status = verifier.verify(product, activeKey)
                val adapterOk = product.adapterKey == PosParfumAdapter.ADAPTER_KEY &&
                    adapter.integrationStatus == IntegrationStatus.ENABLED &&
                    QrProtocol.POS_V2 in adapter.supportedProtocols
                PosActivationPrerequisites(
                    contractVerified = status.verified,
                    adapterRegisteredAndEnabled = adapterOk,
                    activeSigningKeyAvailable = activeKey != null,
                    trustedKeyVerifiedForPos = true,
                    blockerDetail = status.blockerReason,
                )
            }
            val updateProduct = UpdateProductUseCase(
                productRepository = productRepo,
                auditService = auditService,
                clockEpochMs = { clockNowMs },
                posPrerequisiteEvaluator = evaluator,
            )

            // Gagal jika masih PENDING_VERIFICATION atau fingerprint salah.
            val failVersion = updateProduct(
                UpdateProductRequest(
                    internalId = legacyPos.id,
                    productId = legacyPos.productId,
                    name = legacyPos.name,
                    applicationId = legacyPos.applicationId,
                    androidNamespace = legacyPos.androidNamespace,
                    currentContractVersion = "PENDING_VERIFICATION",
                    adapterKey = legacyPos.adapterKey,
                    integrationStatus = IntegrationStatus.ENABLED,
                    reason = "Coba aktifkan tanpa versi kontrak POSQR-V2",
                ),
            )
            assertTrue(failVersion is DomainResult.Failure)

            val failFp = updateProduct(
                UpdateProductRequest(
                    internalId = legacyPos.id,
                    productId = legacyPos.productId,
                    name = legacyPos.name,
                    applicationId = legacyPos.applicationId,
                    androidNamespace = legacyPos.androidNamespace,
                    currentContractVersion = "POSQR-V2",
                    adapterKey = legacyPos.adapterKey,
                    integrationStatus = IntegrationStatus.ENABLED,
                    reason = "Coba aktifkan dengan fingerprint tidak cocok",
                ),
            )
            assertTrue(failFp is DomainResult.Failure)

            // Setelah signing key cocok dengan RELEASE pinned key & contractVersion=POSQR-V2, aktivasi sukses non-destruktif.
            activeKey = signingKeyFixture(pinnedKeyId, pinnedFingerprintLower, SigningKeyStatus.ACTIVE)
            val upgraded = updateProduct(
                UpdateProductRequest(
                    internalId = legacyPos.id,
                    productId = legacyPos.productId,
                    name = legacyPos.name,
                    applicationId = legacyPos.applicationId,
                    androidNamespace = legacyPos.androidNamespace,
                    currentContractVersion = "POSQR-V2",
                    adapterKey = legacyPos.adapterKey,
                    integrationStatus = IntegrationStatus.ENABLED,
                    reason = "Aktivasi POS Parfum setelah verifikasi kontrak RELEASE v2",
                ),
            )
            assertTrue("Expected upgrade success, got $upgraded", upgraded is DomainResult.Success)
            val storedPos = productRepo.products.getValue(PlatformProductIds.POS_PARFUM)
            assertEquals(IntegrationStatus.ENABLED, storedPos.integrationStatus)
            assertEquals("POSQR-V2", storedPos.currentContractVersion)
            assertEquals(relatedCountsSnapshot, productRepo.counts[legacyPos.productId])
            assertTrue(auditRepo.events.any { it.action == ProductAuditActions.PRODUCT_UPDATED })

            // Laundry wajib tetap terkunci.
            val laundryAttempt = updateProduct(
                UpdateProductRequest(
                    internalId = laundry.id,
                    productId = laundry.productId,
                    name = laundry.name,
                    applicationId = laundry.applicationId,
                    androidNamespace = laundry.androidNamespace,
                    currentContractVersion = "POSQR-V2",
                    adapterKey = laundry.adapterKey,
                    integrationStatus = IntegrationStatus.ENABLED,
                    reason = "Coba aktifkan Laundry",
                ),
            )
            assertTrue(laundryAttempt is DomainResult.Failure)
            assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, productRepo.products.getValue(PlatformProductIds.LAUNDRY_MANAGEMENT).integrationStatus)
        }

    @Test
    fun bidirectionalFlow_independentRequestBindAuthorizeIssueAndIndependentResponseV2DecodeAndUnwrap() =
        runBlocking {
            val env = InteropEnv()
            val deviceSigningKp = generateP256()
            val requestEcdhKp = generateP256()

            val posRequest = IndependentPosV2Wire.buildRequest(
                requestId = reqId1,
                challengeId = challenge1,
                issuedAtEpochMs = issuedAtMs,
                expiresAtEpochMs = expiresAtMs,
                productId = "pos-parfum-refill",
                tenantId = posTenantId,
                deviceId = posDeviceId,
                deviceFingerprint = deviceFingerprint,
                requestType = "LICENSE_ACTIVATE",
                currentSequence = 0L,
                deviceSigningKp = deviceSigningKp,
                requestEcdhKp = requestEcdhKp,
                catalogVersion = catalogVersion,
                catalogAssetSha256 = catalogAssetSha256,
            )

            // 1. Binding tenant & device (device baru berstatus PENDING).
            val bindResult = env.bindUseCase(BindPosTenantAndDeviceRequest(posRequest.wire, tenantDisplayName = "Parfum Nusantara"))
            assertTrue("Expected bind success, got $bindResult", bindResult is DomainResult.Success)
            val bound = (bindResult as DomainResult.Success).value
            assertEquals(posTenantId, bound.tenantId)
            assertNotEquals(bound.centralBusinessId, bound.tenantId)
            assertEquals(DeviceStatus.PENDING, bound.device.status)

            // 2. Buat langganan aktif untuk tenant POS, lalu otorisasi perangkat dengan bukti autentikasi ulang operator.
            env.seedActiveSubscription()
            val authResult = env.authorizeUseCase(bound.device.id, "Aktivasi POS v2", validProof())
            assertTrue("Expected auth success, got $authResult", authResult is DomainResult.Success)

            // 4. Penerbitan QR Response POS v2 menggunakan IssuePosQrResponseUseCase.issueForPosV2.
            val issueResult = env.issueUseCase.issueForPosV2(posRequest.wire, validProof())
            assertTrue("Expected issue success, got $issueResult", issueResult is DomainResult.Success)
            val issued = (issueResult as DomainResult.Success).value

            // 5. Dekode & verifikasi secara INDEPENDEN di sisi POS (tanpa codec Admin).
            val decoded = IndependentPosV2Wire.decodeAndVerifyResponseV2(
                wireResponse = issued.wireResponse,
                adminPublicKeySpkiDer = env.adminKp.public.encoded,
                expectedRequestId = reqId1,
                expectedChallengeId = challenge1,
                expectedTenantId = posTenantId,
                expectedDeviceId = posDeviceId,
                expectedKeyId = env.activeKey.keyId,
                deviceSigningKeyFingerprintSha256 = sha256HexLower(deviceSigningKp.public.encoded),
                recipientEcdhPrivateKey = requestEcdhKp.private,
            )
            assertEquals("v2", decoded.fields["schema_version"])
            assertEquals(posTenantId, decoded.fields["tenant_id"])
            assertNotEquals(bound.centralBusinessId, decoded.fields["tenant_id"])
            assertEquals("1", decoded.fields["sequence_number"])
            assertEquals(env.activeKey.keyId, decoded.fields["key_id"])
            assertFalse("Plaintext catalog_key_b64 must never appear in v2", decoded.fields.containsKey("catalog_key_b64"))
            assertArrayEquals(catalogKeyBytes, decoded.unwrappedCatalogKey)

            // 6. Replay request_id sama dengan challenge berbeda wajib ditolak REPLAY_DETECTED.
            val replayReq = IndependentPosV2Wire.buildRequest(
                requestId = reqId1,
                challengeId = challenge2,
                issuedAtEpochMs = issuedAtMs,
                expiresAtEpochMs = expiresAtMs,
                productId = "pos-parfum-refill",
                tenantId = posTenantId,
                deviceId = posDeviceId,
                deviceFingerprint = deviceFingerprint,
                requestType = "LICENSE_ACTIVATE",
                currentSequence = 0L,
                deviceSigningKp = deviceSigningKp,
                requestEcdhKp = requestEcdhKp,
                catalogVersion = catalogVersion,
                catalogAssetSha256 = catalogAssetSha256,
            )
            val replayRes = env.issueUseCase.issueForPosV2(replayReq.wire, validProof())
            assertTrue(replayRes is DomainResult.Failure)
            assertEquals(DomainErrorCode.REPLAY_DETECTED, replayRes.errorOrNull()?.code)

            // 7. Tamper pada signature atau ciphertext response wajib gagal di decoder POS independen.
            val segments = issued.wireResponse.split('|')
            val tamperedSig = b64UrlDecode(segments[3]).also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x01).toByte() }
            val tamperedSigWire = "${segments[0]}|${segments[1]}|${segments[2]}|${b64Url(tamperedSig)}"
            val sigFailed = runCatching {
                IndependentPosV2Wire.decodeAndVerifyResponseV2(
                    tamperedSigWire, env.adminKp.public.encoded, reqId1, challenge1, posTenantId, posDeviceId,
                    env.activeKey.keyId, sha256HexLower(deviceSigningKp.public.encoded), requestEcdhKp.private,
                )
            }.isFailure
            assertTrue("Tampered response signature must fail POS verification", sigFailed)

            val wrongEcdhFailed = runCatching {
                IndependentPosV2Wire.decodeAndVerifyResponseV2(
                    issued.wireResponse, env.adminKp.public.encoded, reqId1, challenge1, posTenantId, posDeviceId,
                    env.activeKey.keyId, sha256HexLower(deviceSigningKp.public.encoded), generateP256().private,
                )
            }.isFailure
            assertTrue("Wrong recipient ECDH private key must fail AES-GCM unwrap", wrongEcdhFailed)
        }

    private fun validProof() = ReauthenticationProof(clockNowMs - 1_000L, clockNowMs + 60_000L)

    private fun productFixture(
        id: String = "prod-1",
        productId: String,
        adapterKey: String,
        contractVersion: String,
        integrationStatus: IntegrationStatus,
    ) = Product(
        id = id,
        productId = productId,
        name = productId,
        applicationId = if (productId == PlatformProductIds.POS_PARFUM) "com.sumberbarokah.posparfumrefill" else "com.sumberbarokah.zamira",
        androidNamespace = if (productId == PlatformProductIds.POS_PARFUM) "com.sumberbarokah.posparfumrefill" else "com.nizamkhadijah.laundrymanagement",
        currentContractVersion = contractVersion,
        status = ProductStatus.ACTIVE,
        adapterKey = adapterKey,
        integrationStatus = integrationStatus,
        metadataJson = "{}",
        createdAt = issuedAtMs,
        updatedAt = issuedAtMs,
    )

    private fun signingKeyFixture(
        keyId: String,
        fingerprint: String,
        status: SigningKeyStatus,
        pem: String? = null,
    ) = SigningKey(
        id = "sk-$keyId",
        keyId = keyId,
        keyRole = SigningKeyRole.ADMIN_SIGNING,
        algorithm = "ECDSA_P256",
        publicKeyPem = pem,
        publicKeyFingerprint = fingerprint,
        keystoreAlias = "alias-$keyId",
        status = status,
        validFrom = issuedAtMs,
        validUntil = null,
        rootCertificate = null,
        createdAt = issuedAtMs,
        updatedAt = issuedAtMs,
    )

    /**
     * Implementasi clean-room independen sisi POS Parfum v2 (tanpa memanggil codec Admin).
     */
    private object IndependentPosV2Wire {
        private val REQ_V2_ORDER = listOf(
            "schema_version", "request_id", "challenge_id", "issued_at", "expires_at",
            "product_id", "tenant_id", "device_id", "device_fingerprint", "request_type",
            "current_sequence", "device_signing_public_key_spki_b64",
            "device_signing_key_fingerprint_sha256", "request_ecdh_public_key_spki_b64",
            "catalog_version", "catalog_asset_sha256", "pairing_code", "request_signature_b64url",
        )
        private val RES_V2_ORDER = listOf(
            "schema_version", "response_id", "request_id", "challenge_id", "product_id",
            "tenant_id", "device_id", "license_id", "plan_code", "subscription_status",
            "entitlements", "issued_at", "valid_from", "valid_until", "sequence_number", "key_id",
            "envelope_version", "admin_ephemeral_public_key_spki_b64url", "salt_b64url",
            "iv_b64url", "ciphertext_with_tag_b64url", "catalog_version",
            "catalog_asset_sha256", "key_fingerprint_sha256",
        )

        data class BuiltRequest(val wire: String, val fields: List<Pair<String, String>>, val pairingCode: String, val signatureDer: ByteArray)
        data class DecodedResponse(val fields: Map<String, String>, val unwrappedCatalogKey: ByteArray)

        fun buildRequest(
            requestId: String,
            challengeId: String,
            issuedAtEpochMs: Long,
            expiresAtEpochMs: Long,
            productId: String,
            tenantId: String,
            deviceId: String,
            deviceFingerprint: String,
            requestType: String,
            currentSequence: Long,
            deviceSigningKp: KeyPair,
            requestEcdhKp: KeyPair,
            catalogVersion: String,
            catalogAssetSha256: String,
            signerOverride: PrivateKey? = null,
            pairingCodeOverride: String? = null,
            signingFingerprintOverride: String? = null,
        ): BuiltRequest {
            val base16 = listOf(
                "schema_version" to "v2",
                "request_id" to requestId,
                "challenge_id" to challengeId,
                "issued_at" to issuedAtEpochMs.toString(),
                "expires_at" to expiresAtEpochMs.toString(),
                "product_id" to productId,
                "tenant_id" to tenantId,
                "device_id" to deviceId,
                "device_fingerprint" to deviceFingerprint,
                "request_type" to requestType,
                "current_sequence" to currentSequence.toString(),
                "device_signing_public_key_spki_b64" to b64Url(deviceSigningKp.public.encoded),
                "device_signing_key_fingerprint_sha256" to (signingFingerprintOverride ?: sha256HexLower(deviceSigningKp.public.encoded)),
                "request_ecdh_public_key_spki_b64" to b64Url(requestEcdhKp.public.encoded),
                "catalog_version" to catalogVersion,
                "catalog_asset_sha256" to catalogAssetSha256,
            )
            val pairingInput = "POS-PARFUM-PAIRING-V2\n".toByteArray(StandardCharsets.UTF_8) + encodeFields(base16)
            val pairingDigest = MessageDigest.getInstance("SHA-256").digest(pairingInput)
            val pairingNumber = (
                ((pairingDigest[0].toLong() and 0xffL) shl 24) or
                    ((pairingDigest[1].toLong() and 0xffL) shl 16) or
                    ((pairingDigest[2].toLong() and 0xffL) shl 8) or
                    (pairingDigest[3].toLong() and 0xffL)
                ) % 100_000_000L
            val pairingCode = pairingCodeOverride ?: pairingNumber.toString().padStart(8, '0')
            val first17 = base16 + ("pairing_code" to pairingCode)
            val signedBytes = encodeFields(first17)
            val sig = Signature.getInstance("SHA256withECDSA").run {
                initSign(signerOverride ?: deviceSigningKp.private)
                update(signedBytes)
                sign()
            }
            val all18 = first17 + ("request_signature_b64url" to b64Url(sig))
            check(all18.map { it.first } == REQ_V2_ORDER)
            return BuiltRequest("POSQR-REQ|v2|${b64Url(encodeFields(all18))}", all18, pairingCode, sig)
        }

        fun decodeAndVerifyResponseV2(
            wireResponse: String,
            adminPublicKeySpkiDer: ByteArray,
            expectedRequestId: String,
            expectedChallengeId: String,
            expectedTenantId: String,
            expectedDeviceId: String,
            expectedKeyId: String,
            deviceSigningKeyFingerprintSha256: String,
            recipientEcdhPrivateKey: PrivateKey,
        ): DecodedResponse {
            val parts = wireResponse.split('|')
            require(parts.size == 4 && parts[0] == "POSQR-RES" && parts[1] == "v2") { "Invalid POSQR-RES v2 framing" }
            val payloadBytes = b64UrlDecode(parts[2])
            val signatureBytes = b64UrlDecode(parts[3])

            val adminPub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(adminPublicKeySpkiDer))
            val sigOk = Signature.getInstance("SHA256withECDSA").run {
                initVerify(adminPub)
                update(payloadBytes)
                verify(signatureBytes)
            }
            require(sigOk) { "Admin ECDSA signature verification failed" }

            val ordered = decodeFields(payloadBytes)
            require(ordered.map { it.first } == RES_V2_ORDER) { "Unexpected POSQR-RES v2 field order: ${ordered.map { it.first }}" }
            val map = ordered.toMap()
            require(map["request_id"] == expectedRequestId)
            require(map["challenge_id"] == expectedChallengeId)
            require(map["product_id"] == "pos-parfum-refill")
            require(map["tenant_id"] == expectedTenantId)
            require(map["device_id"] == expectedDeviceId)
            require(map["key_id"] == expectedKeyId)
            require(map["envelope_version"] == "v2")

            val aad = encodeFields(
                listOf(
                    "envelope_version" to "v2",
                    "product_id" to "pos-parfum-refill",
                    "tenant_id" to map.getValue("tenant_id"),
                    "device_id" to map.getValue("device_id"),
                    "request_id" to map.getValue("request_id"),
                    "challenge_id" to map.getValue("challenge_id"),
                    "device_signing_key_fingerprint_sha256" to deviceSigningKeyFingerprintSha256,
                    "catalog_version" to map.getValue("catalog_version"),
                    "catalog_asset_sha256" to map.getValue("catalog_asset_sha256"),
                ),
            )
            val adminEphPub = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(b64UrlDecode(map.getValue("admin_ephemeral_public_key_spki_b64url"))))
            val sharedSecret = KeyAgreement.getInstance("ECDH").run {
                init(recipientEcdhPrivateKey)
                doPhase(adminEphPub, true)
                generateSecret()
            }
            val salt = b64UrlDecode(map.getValue("salt_b64url"))
            val iv = b64UrlDecode(map.getValue("iv_b64url"))
            val ctWithTag = b64UrlDecode(map.getValue("ciphertext_with_tag_b64url"))
            val info = "POS-CATALOG-KEY-WRAP-V2\n".toByteArray(StandardCharsets.UTF_8) + aad
            val wrappingKey = hkdfSha256(sharedSecret, salt, info, 32)
            val plainKey = Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(wrappingKey, "AES"), GCMParameterSpec(128, iv))
                updateAAD(aad)
                doFinal(ctWithTag)
            }
            require(plainKey.size == 32)
            require(sha256HexLower(plainKey) == map["key_fingerprint_sha256"])
            return DecodedResponse(map, plainKey)
        }

        fun encodeFields(fields: List<Pair<String, String>>): ByteArray {
            val out = ByteArrayOutputStream()
            fields.forEach { (k, v) ->
                val kb = k.toByteArray(StandardCharsets.UTF_8)
                val vb = v.toByteArray(StandardCharsets.UTF_8)
                out.write("${kb.size}:".toByteArray(StandardCharsets.US_ASCII))
                out.write(kb)
                out.write("=${vb.size}:".toByteArray(StandardCharsets.US_ASCII))
                out.write(vb)
                out.write('\n'.code)
            }
            return out.toByteArray()
        }

        private fun decodeFields(bytes: ByteArray): List<Pair<String, String>> {
            val out = mutableListOf<Pair<String, String>>()
            var i = 0
            while (i < bytes.size) {
                val kLenEnd = indexOf(bytes, i, ':'.code.toByte())
                val kLen = String(bytes, i, kLenEnd - i, StandardCharsets.US_ASCII).toInt()
                val kStart = kLenEnd + 1
                val key = String(bytes, kStart, kLen, StandardCharsets.UTF_8)
                val eq = kStart + kLen
                require(bytes[eq] == '='.code.toByte())
                val vLenEnd = indexOf(bytes, eq + 1, ':'.code.toByte())
                val vLen = String(bytes, eq + 1, vLenEnd - (eq + 1), StandardCharsets.US_ASCII).toInt()
                val vStart = vLenEnd + 1
                val value = String(bytes, vStart, vLen, StandardCharsets.UTF_8)
                val nl = vStart + vLen
                require(bytes[nl] == '\n'.code.toByte())
                out += key to value
                i = nl + 1
            }
            return out
        }

        private fun indexOf(bytes: ByteArray, start: Int, target: Byte): Int {
            for (idx in start until bytes.size) if (bytes[idx] == target) return idx
            error("Delimiter not found")
        }

        private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
            val prk = Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(salt, "HmacSHA256"))
                doFinal(ikm)
            }
            val t1 = Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(prk, "HmacSHA256"))
                update(info)
                update(1.toByte())
                doFinal()
            }
            return t1.copyOf(length)
        }
    }

    private inner class InteropEnv {
        val clock = QrClock { clockNowMs }
        val parser = MultiProductQrParser(LaundryQrParser(clock), PosLegacyQrParser(clock), PosV2QrParser(clock))
        val productRepo = InMemoryProductRepo()
        val tenantRepo = InMemoryTenantRepo()
        val deviceRepo = InMemoryDeviceRepo()
        val subRepo = InMemorySubscriptionRepo()
        val planRepo = InMemoryPlanRepo()
        val licenseRepo = InMemoryLicenseRepo()
        val paymentRepo = InMemoryPaymentRepo()
        val keyRepo = InMemorySigningKeyRepo()
        val secRepo = InMemorySecurityStateRepo()
        val auditRepo = InMemoryAuditRepo()
        val txRunner = SimpleTxRunner(auditRepo)
        val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { clockNowMs })
        val adminKp = generateP256()
        val signingService = InMemoryEcSigningService().apply { keysByAlias["admin_signing_$pinnedKeyId"] = adminKp }
        val catalogKeyProvider = InMemoryCatalogKeyProvider.fromByteArrayForTest(catalogKeyBytes)
        val trustedGate = object : PosTrustedKeyProvisioningGate {
            override fun verifyTrustedForPos(signingKey: SigningKey) = DomainResult.Success(Unit)
        }
        val activeKey = signingKeyFixture(
            keyId = pinnedKeyId,
            fingerprint = sha256HexLower(adminKp.public.encoded),
            status = SigningKeyStatus.ACTIVE,
            pem = encodePem(adminKp.public.encoded),
        ).copy(keystoreAlias = "admin_signing_$pinnedKeyId")

        val bindUseCase = BindPosTenantAndDeviceFromQrUseCase(
            multiProductQrParser = parser,
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            createOrResolveTenantUseCase = CreateOrResolveTenantFromProductRequestUseCase(productRepo, tenantRepo, auditService, txRunner, { clockNowMs }),
            registerOrResolveDeviceUseCase = RegisterOrResolveDeviceUseCase(productRepo, tenantRepo, deviceRepo, auditService, txRunner, { clockNowMs }),
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
        )
        val authorizeUseCase = AuthorizeDeviceUseCase(productRepo, tenantRepo, deviceRepo, subRepo, planRepo, auditService, txRunner, { clockNowMs })
        val issueUseCase = IssuePosQrResponseUseCase(
            multiProductQrParser = parser,
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            signingKeyRepository = keyRepo,
            adminSecurityStateRepository = secRepo,
            signingService = signingService,
            posTrustedKeyProvisioningGate = trustedGate,
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
            reauthClockEpochMs = { clockNowMs },
            paymentRepository = paymentRepo,
            catalogKeyProvider = catalogKeyProvider,
        )

        init {
            productRepo.products[PlatformProductIds.POS_PARFUM] = productFixture(
                id = "prod-pos",
                productId = PlatformProductIds.POS_PARFUM,
                adapterKey = "pos_parfum",
                contractVersion = "POSQR-V2",
                integrationStatus = IntegrationStatus.ENABLED,
            )
            keyRepo.keys[activeKey.keyId] = activeKey
            secRepo.state = AdminSecurityState(
                pinVerifier = "hash",
                pinSalt = "salt",
                failedAttempts = 0,
                lockoutUntil = null,
                activeSigningKeyId = activeKey.keyId,
                administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                lastSecurityCheckAt = issuedAtMs,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
        }

        fun seedActiveSubscription() {
            val plan = Plan(
                id = "plan-pro",
                planId = "PRO_ANNUAL",
                productId = PlatformProductIds.POS_PARFUM,
                name = "Pro",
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
            planRepo.plans[plan.id] = plan
            planRepo.entitlements[plan.id] = listOf(
                PlanEntitlement("pe-1", plan.id, "pos.sales", "true", issuedAtMs),
                PlanEntitlement("pe-2", plan.id, "CENTRAL_CATALOG", "true", issuedAtMs),
            )
            subRepo.subs["sub-1"] = Subscription(
                id = "sub-1",
                subscriptionId = "SUB-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                planIdRef = plan.id,
                status = SubscriptionStatus.ACTIVE,
                startedAt = issuedAtMs,
                validUntil = issuedAtMs + 31_536_000_000L,
                graceUntil = issuedAtMs + 32_140_800_000L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            paymentRepo.payments["pay-1"] = Payment(
                id = "pay-1",
                paymentId = "PAY-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = posTenantId,
                amount = 500_000L,
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "TRF-001",
                proofUri = "content://proof/pos-interop-1",
                paidAt = issuedAtMs,
                status = PaymentStatus.VERIFIED,
                verifiedAt = issuedAtMs,
                verificationNote = "Terverifikasi",
                createdAt = issuedAtMs,
                updatedAt = issuedAtMs,
            )
            paymentRepo.allocations += PaymentAllocation(
                id = "alloc-1",
                paymentIdRef = "pay-1",
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-1",
                allocatedAmount = 500_000L,
                createdAt = issuedAtMs,
            )
        }
    }

    private class SimpleTxRunner(private val auditRepo: InMemoryAuditRepo) : TransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            val snap = auditRepo.events.toList()
            val res = block()
            if (res is DomainResult.Failure) { auditRepo.events.clear(); auditRepo.events.addAll(snap) }
            return res
        }
    }

    private class InMemoryEcSigningService : SigningService {
        val keysByAlias = linkedMapOf<String, KeyPair>()
        override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
        override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
        override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
        override fun isKeyAvailable(keystoreAlias: String): Boolean = keysByAlias.containsKey(keystoreAlias)
        override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
            signPosCanonicalResponse(keyId, keystoreAlias, canonicalPayload)
        override fun signPosCanonicalResponse(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> {
            val kp = keysByAlias[keystoreAlias] ?: return DomainResult.Failure(DomainError(DomainErrorCode.SIGNING_UNAVAILABLE, "Missing key"))
            val der = Signature.getInstance("SHA256withECDSA").run { initSign(kp.private); update(canonicalPayload); sign() }
            return DomainResult.Success(SigningPayloadResult(keyId, b64Url(der), "ECDSA_P256", "SHA256withECDSA"))
        }
        override fun verifyRootAuthorization(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> = error("unused")
        override fun activateNewAdministratorKey(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<PublicKeyExport> = error("unused")
        override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    private class InMemoryProductRepo : ProductRepository {
        val products = linkedMapOf<String, Product>()
        val counts = linkedMapOf<String, ProductRelatedCounts>()
        override suspend fun create(product: Product) = DomainResult.Success(Unit).also { products[product.productId] = product }
        override suspend fun insertIgnore(product: Product) = DomainResult.Success(products.putIfAbsent(product.productId, product) == null)
        override suspend fun update(product: Product) = DomainResult.Success(Unit).also { products[product.productId] = product }
        override suspend fun deleteById(id: String) = DomainResult.Success(false)
        override suspend fun getById(id: String) = DomainResult.Success(products.values.firstOrNull { it.id == id })
        override suspend fun getByProductId(productId: String) = DomainResult.Success(products[productId])
        override fun observeByProductId(productId: String) = flowOf(products[productId])
        override fun observeAll() = flowOf(products.values.toList())
        override suspend fun count() = DomainResult.Success(products.size)
        override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(counts[productId] ?: ProductRelatedCounts())
    }

    private class InMemoryTenantRepo : TenantRepository {
        val tenants = linkedMapOf<String, Tenant>()
        override suspend fun create(tenant: Tenant) = DomainResult.Success(Unit).also { tenants[tenant.tenantId] = tenant }
        override suspend fun insertIgnore(tenant: Tenant) = DomainResult.Success(tenants.putIfAbsent(tenant.tenantId, tenant) == null)
        override suspend fun update(tenant: Tenant) = DomainResult.Success(Unit).also { tenants[tenant.tenantId] = tenant }
        override suspend fun getById(id: String) = DomainResult.Success(tenants.values.firstOrNull { it.id == id })
        override suspend fun getByTenantId(tenantId: String) = DomainResult.Success(tenants[tenantId])
        override suspend fun getByProductAndTenantId(productId: String, tenantId: String) =
            DomainResult.Success(tenants.values.firstOrNull { it.productId == productId && it.tenantId == tenantId })
        override fun observeById(id: String) = flowOf(null)
        override fun observeAll() = flowOf(tenants.values.toList())
        override suspend fun count() = DomainResult.Success(tenants.size)
        override suspend fun getRelatedCounts(tenantId: String) = DomainResult.Success(TenantRelatedCounts(0, 0, 0, 0, 0))
    }

    private class InMemoryDeviceRepo : DeviceRepository {
        val devices = linkedMapOf<String, Device>()
        val histories = mutableListOf<DeviceBindingHistory>()
        override suspend fun create(device: Device) = DomainResult.Success(Unit).also { devices[device.id] = device }
        override suspend fun insertIgnore(device: Device) = DomainResult.Success(devices.putIfAbsent(device.id, device) == null)
        override suspend fun update(device: Device) = DomainResult.Success(Unit).also { devices[device.id] = device }
        override suspend fun getById(id: String) = DomainResult.Success(devices[id])
        override suspend fun getByBindingTuple(productId: String, tenantId: String, deviceId: String) =
            DomainResult.Success(devices.values.firstOrNull { it.productId == productId && it.tenantId == tenantId && it.deviceId == deviceId })
        override suspend fun getAllByDeviceId(deviceId: String) = DomainResult.Success(devices.values.filter { it.deviceId == deviceId })
        override suspend fun getByTenant(productId: String, tenantId: String) = DomainResult.Success(devices.values.filter { it.productId == productId && it.tenantId == tenantId })
        override suspend fun countActiveByBinding(productId: String, tenantId: String) =
            DomainResult.Success(devices.values.count { it.productId == productId && it.tenantId == tenantId && it.status == DeviceStatus.ACTIVE })
        override fun observeById(id: String) = flowOf(devices[id])
        override fun observeAll() = flowOf(devices.values.toList())
        override suspend fun count() = DomainResult.Success(devices.size)
        override suspend fun recordBindingHistory(history: DeviceBindingHistory) = DomainResult.Success(Unit).also { histories += history }
        override suspend fun getBindingHistoryById(id: String) = DomainResult.Success(histories.firstOrNull { it.id == id })
        override suspend fun getBindingHistoryForDevice(deviceIdRef: String) = DomainResult.Success(histories.filter { it.deviceIdRef == deviceIdRef })
        override fun observeBindingHistoryForDevice(deviceIdRef: String) = flowOf(histories.filter { it.deviceIdRef == deviceIdRef })
        override fun observeAllBindingHistory() = flowOf(histories.toList())
        override suspend fun countBindingHistory() = DomainResult.Success(histories.size)
        override suspend fun countIncomingBindingHistoryReferences(deviceIdRef: String) =
            DomainResult.Success(histories.count { it.relatedDeviceIdRef == deviceIdRef && it.deviceIdRef != deviceIdRef })
        override suspend fun deleteOwnBindingHistory(deviceIdRef: String) =
            DomainResult.Success(histories.count { it.deviceIdRef == deviceIdRef }.also { histories.removeAll { h -> h.deviceIdRef == deviceIdRef } })
        override suspend fun deleteById(id: String) =
            if (devices.remove(id) != null) DomainResult.Success(Unit) else DomainResult.Failure(DomainError(DomainErrorCode.NOT_FOUND, "missing"))
    }

    private class InMemorySubscriptionRepo : SubscriptionRepository {
        val subs = linkedMapOf<String, Subscription>()
        override suspend fun create(subscription: Subscription) = DomainResult.Success(Unit).also { subs[subscription.id] = subscription }
        override suspend fun getBySubscriptionId(subscriptionId: String) = DomainResult.Success(subs.values.firstOrNull { it.subscriptionId == subscriptionId })
        override suspend fun getByProductAndTenant(productId: String, tenantId: String) =
            DomainResult.Success(subs.values.filter { it.productId == productId && it.tenantId == tenantId })
        override fun observeAll() = flowOf(subs.values.toList())
        override suspend fun count() = DomainResult.Success(subs.size)
    }

    private class InMemoryPlanRepo : PlanRepository {
        val plans = linkedMapOf<String, Plan>()
        val entitlements = linkedMapOf<String, List<PlanEntitlement>>()
        override suspend fun createPlan(plan: Plan) = DomainResult.Success(Unit).also { plans[plan.id] = plan }
        override suspend fun getById(id: String) = DomainResult.Success(plans[id])
        override suspend fun getByPlanId(planId: String) = DomainResult.Success(plans.values.firstOrNull { it.planId == planId })
        override fun observeAllPlans() = flowOf(plans.values.toList())
        override suspend fun countPlans() = DomainResult.Success(plans.size)
        override suspend fun addEntitlement(entitlement: PlanEntitlement) = DomainResult.Success(Unit)
        override suspend fun getEntitlementById(id: String) = DomainResult.Success(null)
        override suspend fun getEntitlementsByPlan(planIdRef: String) = DomainResult.Success(entitlements[planIdRef].orEmpty())
        override fun observeEntitlementsByPlan(planIdRef: String) = flowOf(entitlements[planIdRef].orEmpty())
        override suspend fun countEntitlements() = DomainResult.Success(0)
    }

    private class InMemoryLicenseRepo : LicenseRepository {
        val licenses = linkedMapOf<String, LicenseRecord>()
        val requests = linkedMapOf<String, IssuanceRequest>()
        override suspend fun recordLicense(license: LicenseRecord) = DomainResult.Success(Unit).also { licenses[license.id] = license }
        override suspend fun getLicenseById(id: String) = DomainResult.Success(licenses[id])
        override suspend fun getByLicenseId(licenseId: String) = DomainResult.Success(licenses.values.firstOrNull { it.licenseId == licenseId })
        override suspend fun getMaxSequenceForBinding(productId: String, tenantId: String, deviceIdRef: String) =
            DomainResult.Success(licenses.values.filter { it.productId == productId && it.tenantId == tenantId && it.deviceIdRef == deviceIdRef }.maxOfOrNull { it.licenseSequence } ?: 0L)
        override fun observeAllLicenses() = flowOf(licenses.values.toList())
        override suspend fun countLicenses() = DomainResult.Success(licenses.size)
        override suspend fun countLicensesForDevice(deviceIdRef: String) =
            DomainResult.Success(licenses.values.count { it.deviceIdRef == deviceIdRef })
        override suspend fun recordIssuanceRequest(request: IssuanceRequest) = DomainResult.Success(Unit).also { requests["${request.productId}|${request.requestId}"] = request }
        override suspend fun getIssuanceRequest(productId: String, requestId: String) = DomainResult.Success(requests["$productId|$requestId"])
        override fun observeAllIssuanceRequests() = flowOf(requests.values.toList())
        override suspend fun countIssuanceRequests() = DomainResult.Success(requests.size)
    }

    private class InMemorySigningKeyRepo : SigningKeyRepository {
        val keys = linkedMapOf<String, SigningKey>()
        override suspend fun saveMetadata(signingKey: SigningKey) = DomainResult.Success(Unit).also { keys[signingKey.keyId] = signingKey }
        override suspend fun updateMetadata(signingKey: SigningKey) = DomainResult.Success(Unit).also { keys[signingKey.keyId] = signingKey }
        override suspend fun getByKeyId(keyId: String) = DomainResult.Success(keys[keyId])
        override suspend fun getByStatus(status: SigningKeyStatus) = DomainResult.Success(keys.values.filter { it.status == status })
        override fun observeAll() = flowOf(keys.values.toList())
        override suspend fun count() = DomainResult.Success(keys.size)
    }

    private class InMemorySecurityStateRepo : AdminSecurityStateRepository {
        var state: AdminSecurityState? = null
        override suspend fun initialize(state: AdminSecurityState) = DomainResult.Success(Unit).also { this.state = state }
        override suspend fun update(state: AdminSecurityState) = DomainResult.Success(Unit).also { this.state = state }
        override suspend fun getSingleton() = DomainResult.Success(state)
        override fun observeSingleton(): Flow<AdminSecurityState?> = MutableStateFlow(state)
        override suspend fun count() = DomainResult.Success(if (state == null) 0 else 1)
    }

    private class InMemoryAuditRepo : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        override suspend fun append(event: AuditEvent) = DomainResult.Success(Unit).also { events += event }
        override suspend fun getByEventId(eventId: String) = DomainResult.Success(events.firstOrNull { it.eventId == eventId })
        override suspend fun getLatestEvent() = DomainResult.Success(events.lastOrNull())
        override suspend fun query(filter: AuditQueryFilter) = DomainResult.Success(AuditQueryPage(events.toList(), events.size, filter.page, filter.pageSize))
        override fun observeAll() = flowOf(events.toList())
        override suspend fun count() = DomainResult.Success(events.size)
    }

    private class InMemoryPaymentRepo : PaymentRepository {
        val payments = linkedMapOf<String, Payment>()
        val allocations = mutableListOf<PaymentAllocation>()
        override suspend fun recordPayment(payment: Payment) = DomainResult.Success(Unit).also { payments[payment.id] = payment }
        override suspend fun getById(id: String) = DomainResult.Success(payments[id])
        override suspend fun getByPaymentId(paymentId: String) = DomainResult.Success(payments.values.firstOrNull { it.paymentId == paymentId })
        override fun observeAllPayments() = flowOf(payments.values.toList())
        override suspend fun countPayments() = DomainResult.Success(payments.size)
        override suspend fun createAllocation(allocation: PaymentAllocation) = DomainResult.Success(Unit).also { allocations += allocation }
        override suspend fun getAllocationById(id: String) = DomainResult.Success(allocations.firstOrNull { it.id == id })
        override fun observeAllocationsByPayment(paymentIdRef: String) = flowOf(allocations.filter { it.paymentIdRef == paymentIdRef })
        override suspend fun getAllocationsByPayment(paymentIdRef: String) = DomainResult.Success(allocations.filter { it.paymentIdRef == paymentIdRef })
        override suspend fun getAllocationsByTarget(targetType: PaymentAllocationTargetType, targetId: String) =
            DomainResult.Success(allocations.filter { it.targetType == targetType && it.targetId == targetId })
        override suspend fun countAllocations() = DomainResult.Success(allocations.size)
    }

    private companion object {
        fun generateP256(): KeyPair =
            KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

        fun b64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        fun b64UrlDecode(text: String): ByteArray = Base64.getUrlDecoder().decode(text)

        fun sha256HexLower(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

        fun encodePem(spkiDer: ByteArray): String =
            "-----BEGIN PUBLIC KEY-----\n${Base64.getEncoder().encodeToString(spkiDer).chunked(64).joinToString("\n")}\n-----END PUBLIC KEY-----"
    }
}
