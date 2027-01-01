package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.qr.Base45Codec
import com.sumberbarokah.adminapp.core.qr.LaundryQrParser
import com.sumberbarokah.adminapp.core.qr.LengthPrefixedUtf8Codec
import com.sumberbarokah.adminapp.core.qr.MultiProductQrParser
import com.sumberbarokah.adminapp.core.qr.PosLegacyQrParser
import com.sumberbarokah.adminapp.core.qr.PosV2QrParser
import com.sumberbarokah.adminapp.core.qr.PosV3QrParser
import com.sumberbarokah.adminapp.core.qr.QrClock
import com.sumberbarokah.adminapp.core.qr.QrParseOutcome
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.QrValidationStatus
import com.sumberbarokah.adminapp.core.qr.ZlibTransportCodec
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
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceFromQrUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.BindPosTenantAndDeviceRequest
import com.sumberbarokah.adminapp.domain.usecase.qr.IssuePosQrResponseUseCase
import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.zip.Deflater

/**
 * Uji interoperabilitas dan ketahanan keamanan POS QR Request v3 (`POSQR3:`)
 * terhadap golden fixture produksi POS commit `e61901d029cb66d6bc427b1bdf15b331fc071dfa`.
 */
class PosV3QrInteropTest {

    private val fixtureClockMs = 1_767_052_800_001L

    private fun createMultiParser(nowEpochMs: Long = fixtureClockMs): MultiProductQrParser {
        val clock = QrClock { nowEpochMs }
        val v2Parser = PosV2QrParser(clock)
        return MultiProductQrParser(
            laundryParser = LaundryQrParser(clock),
            posLegacyParser = PosLegacyQrParser(clock),
            posV2Parser = v2Parser,
            posV3Parser = PosV3QrParser(v2Parser),
        )
    }

    private fun loadGoldenVectorJson(): String =
        requireNotNull(
            javaClass.classLoader?.getResourceAsStream("qr_interop/pos_qr_v3_request_golden_vector.json"),
        ).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }

    private fun extractJsonString(json: String, key: String): String {
        val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        val match = regex.find(json)
            ?: error("Key '$key' not found in golden fixture JSON")
        return match.groupValues[1]
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\n", "\n")
    }

    private fun extractJsonInt(json: String, key: String): Int {
        val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(\\d+)")
        val match = regex.find(json)
            ?: error("Int key '$key' not found in golden fixture JSON")
        return match.groupValues[1].toInt()
    }

    @Test
    fun goldenFixtureFromPosProduction_decodesAndValidatesIdenticallyThroughAdminParser() {
        val json = loadGoldenVectorJson()
        val wireV3 = extractJsonString(json, "wire_request_v3")
        val wireV2 = extractJsonString(json, "wire_request_v2_equivalent")
        val expectedCompressedB64 = extractJsonString(json, "zlib_compressed_bytes_b64")
        val expectedCanonicalB64 = extractJsonString(json, "canonical_payload_bytes_b64")
        val expectedRequestId = extractJsonString(json, "request_id")
        val expectedTenantId = extractJsonString(json, "tenant_id")
        val expectedDeviceId = extractJsonString(json, "device_id")
        val expectedPairingCode = extractJsonString(json, "pairing_code")
        val expectedCatalogVersion = extractJsonString(json, "catalog_version")
        val expectedCatalogAssetSha256 = extractJsonString(json, "catalog_asset_sha256")
        val expectedSigningSpkiB64 = extractJsonString(json, "device_signing_public_key_spki_b64url")
        val expectedSigningFp = extractJsonString(json, "device_signing_key_fingerprint_sha256")
        val expectedEcdhSpkiB64 = extractJsonString(json, "request_ecdh_public_key_spki_b64url")
        val expectedSignatureB64Url = extractJsonString(json, "request_signature_b64url")

        assertTrue(wireV3.startsWith("POSQR3:"))
        assertEquals(extractJsonInt(json, "wire_request_v3_length"), wireV3.length)
        assertTrue("POS v3 golden fixture contains valid RFC 9285 spaces", wireV3.contains(' '))

        // 1. Verifikasi Base45 & ZLIB menghasilkan byte kanonis persis sama dengan fixture POS.
        val base45Body = wireV3.removePrefix("POSQR3:")
        val compressedResult = Base45Codec.decodeStrict(base45Body)
        assertTrue(
            "Expected Base45 decode success, got $compressedResult",
            compressedResult is LengthPrefixedUtf8Codec.CodecResult.Success,
        )
        val compressedBytes = (compressedResult as LengthPrefixedUtf8Codec.CodecResult.Success).value
        assertArrayEquals(Base64.getDecoder().decode(expectedCompressedB64), compressedBytes)

        val decompressedResult = ZlibTransportCodec.decompressStrict(compressedBytes)
        assertTrue(
            "Expected ZLIB decompress success, got $decompressedResult",
            decompressedResult is LengthPrefixedUtf8Codec.CodecResult.Success,
        )
        val canonicalBytes = (decompressedResult as LengthPrefixedUtf8Codec.CodecResult.Success).value
        val expectedCanonicalBytes = Base64.getDecoder().decode(expectedCanonicalB64)
        assertEquals(extractJsonInt(json, "canonical_payload_size_bytes"), canonicalBytes.size)
        assertArrayEquals(expectedCanonicalBytes, canonicalBytes)

        // 2. Verifikasi parser produksi Admin (MultiProductQrParser + ParseQrRequestUseCase) menerima POSQR3.
        val multiParser = createMultiParser()
        val outcomeV3 = multiParser.parse(wireV3)
        assertTrue("Admin MultiProductQrParser rejected POS v3 fixture: $outcomeV3", outcomeV3 is QrParseOutcome.Valid)
        val reqV3 = (outcomeV3 as QrParseOutcome.Valid).request

        assertEquals(QrProtocol.POS_V3, reqV3.protocol)
        assertEquals("v2", reqV3.schemaVersion)
        assertEquals(expectedRequestId, reqV3.requestId)
        assertEquals(expectedTenantId, reqV3.tenantId)
        assertEquals(expectedDeviceId, reqV3.deviceId)
        assertEquals(expectedPairingCode, reqV3.pairingCode)
        assertEquals(expectedCatalogVersion, reqV3.catalogVersion)
        assertEquals(expectedCatalogAssetSha256, reqV3.catalogAssetSha256)
        assertEquals(expectedSigningSpkiB64, reqV3.deviceSigningPublicKeySpkiB64)
        assertEquals(expectedSigningFp, reqV3.deviceSigningKeyFingerprintSha256)
        assertEquals(expectedEcdhSpkiB64, reqV3.requestEcdhPublicKeySpkiB64)
        assertEquals(PlatformProductIds.POS_PARFUM, reqV3.canonicalProductId)
        assertEquals("pos-parfum-refill", reqV3.wireProductId)
        assertArrayEquals(Base64.getUrlDecoder().decode(expectedSignatureB64Url), reqV3.requestSignature)

        // 3. Verifikasi ParseQrRequestUseCase mengembalikan QrScanPreview VALID untuk v3.
        val preview = ParseQrRequestUseCase(multiParser)(wireV3)
        assertEquals(QrValidationStatus.VALID, preview.status)
        assertEquals(QrProtocol.POS_V3, preview.protocol)
        assertEquals(expectedRequestId, preview.requestId)
        assertEquals(expectedTenantId, preview.tenantId)
        assertEquals(expectedDeviceId, preview.deviceId)
        assertEquals(expectedPairingCode, preview.pairingCode)
        assertEquals(expectedCatalogVersion, preview.catalogVersion)

        // 4. Verifikasi kompatibilitas mundur v2 pada fixture ekuivalen dan kesamaan digest request.
        val outcomeV2 = multiParser.parse(wireV2)
        assertTrue(outcomeV2 is QrParseOutcome.Valid)
        val reqV2 = (outcomeV2 as QrParseOutcome.Valid).request
        assertEquals(QrProtocol.POS_V2, reqV2.protocol)
        assertEquals(reqV2.requestId, reqV3.requestId)
        assertEquals(reqV2.tenantId, reqV3.tenantId)
        assertEquals(reqV2.deviceId, reqV3.deviceId)
        assertEquals(reqV2.pairingCode, reqV3.pairingCode)
        assertEquals(reqV2.catalogVersion, reqV3.catalogVersion)

        val adapter = PosParfumAdapter(
            posTrustedKeyProvisioningGate = object : PosTrustedKeyProvisioningGate {
                override fun verifyTrustedForPos(signingKey: SigningKey) = DomainResult.Success(Unit)
            },
        )
        assertEquals(adapter.computeRequestDigest(reqV2), adapter.computeRequestDigest(reqV3))
    }

    @Test
    fun base45Codec_acceptsValidSpacesAndRejectsCorruptOrNonCanonicalPayloads() {
        // Round-trip termasuk spasi (indeks 36 dalam RFC 9285).
        val spaceSource = byteArrayOf(36) // 36 -> " 0"
        val encodedSpace = Base45Codec.encode(spaceSource)
        assertEquals(" 0", encodedSpace)
        val decodedSpace = Base45Codec.decodeStrict(encodedSpace)
        assertTrue(decodedSpace is LengthPrefixedUtf8Codec.CodecResult.Success)
        assertArrayEquals(spaceSource, (decodedSpace as LengthPrefixedUtf8Codec.CodecResult.Success).value)

        // Tolak payload kosong, panjang mod 3 == 1, karakter ilegal, serta overflow 8-bit/16-bit.
        assertTrue(Base45Codec.decodeStrict("") is LengthPrefixedUtf8Codec.CodecResult.Failure)
        assertTrue(Base45Codec.decodeStrict("A") is LengthPrefixedUtf8Codec.CodecResult.Failure)
        assertTrue(Base45Codec.decodeStrict("ABCD") is LengthPrefixedUtf8Codec.CodecResult.Failure)
        assertTrue(Base45Codec.decodeStrict("abc") is LengthPrefixedUtf8Codec.CodecResult.Failure)
        assertTrue(Base45Codec.decodeStrict("AB_") is LengthPrefixedUtf8Codec.CodecResult.Failure)
        assertTrue(Base45Codec.decodeStrict("AB=") is LengthPrefixedUtf8Codec.CodecResult.Failure)
        assertTrue(Base45Codec.decodeStrict(":::") is LengthPrefixedUtf8Codec.CodecResult.Failure) // > 0xFFFF
        assertTrue(Base45Codec.decodeStrict("::") is LengthPrefixedUtf8Codec.CodecResult.Failure) // > 0xFF

        val parser = createMultiParser()
        val json = loadGoldenVectorJson()
        val validV3 = extractJsonString(json, "wire_request_v3")

        // Tolak spasi di luar payload (mis. sebelum prefix POSQR3:), newline/tab, dan karakter ilegal.
        assertTrue(parser.parse(" $validV3") is QrParseOutcome.Invalid)
        assertTrue(parser.parse("${validV3}\n") is QrParseOutcome.Invalid)
        assertTrue(parser.parse("${validV3}\t") is QrParseOutcome.Invalid)
        assertTrue(parser.parse("POSQR3:") is QrParseOutcome.Invalid)
        assertTrue(parser.parse("POSQR3:A") is QrParseOutcome.Invalid)
        assertTrue(parser.parse("POSQR3:invalid_base45!") is QrParseOutcome.Invalid)
        assertTrue(parser.parse("POSQR4:${validV3.removePrefix("POSQR3:")}") is QrParseOutcome.Invalid)
    }

    @Test
    fun zlibCodecAndParser_rejectCorruptTruncatedTrailingBytesAndOver4096ByteZipBombs() {
        val parser = createMultiParser()

        // 1. Batas tepat 4.096 byte diizinkan oleh ZlibTransportCodec, sedangkan 4.097 byte ditolak.
        val exactLimit = ByteArray(4_096) { (it % 251).toByte() }
        val exactCompressed = (ZlibTransportCodec.compress(exactLimit) as LengthPrefixedUtf8Codec.CodecResult.Success).value
        val exactDecompressed = ZlibTransportCodec.decompressStrict(exactCompressed)
        assertTrue(exactDecompressed is LengthPrefixedUtf8Codec.CodecResult.Success)
        assertArrayEquals(exactLimit, (exactDecompressed as LengthPrefixedUtf8Codec.CodecResult.Success).value)

        // 2. Zip-bomb: payload terkompresi kecil yang membengkak > 4.096 byte saat dekompresi wajib ditolak.
        val bombPlaintext = ByteArray(4_097) { 'A'.code.toByte() }
        val bombCompressed = compressRawZlibForTest(bombPlaintext)
        assertTrue("Bomb compressed bytes should stay tiny (< 100 bytes)", bombCompressed.size < 100)
        assertTrue(
            ZlibTransportCodec.decompressStrict(bombCompressed) is LengthPrefixedUtf8Codec.CodecResult.Failure,
        )
        val bombWireV3 = "POSQR3:" + Base45Codec.encode(bombCompressed)
        val bombOutcome = parser.parse(bombWireV3)
        assertTrue(bombOutcome is QrParseOutcome.Invalid)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (bombOutcome as QrParseOutcome.Invalid).errorCode)

        // 3. ZLIB rusak, terpotong, nowrap/raw deflate tanpa header ZLIB, serta trailing garbage.
        val json = loadGoldenVectorJson()
        val validCompressed = Base64.getDecoder().decode(extractJsonString(json, "zlib_compressed_bytes_b64"))

        val corruptCompressed = validCompressed.clone().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
        assertTrue(parser.parse("POSQR3:" + Base45Codec.encode(corruptCompressed)) is QrParseOutcome.Invalid)

        val truncatedCompressed = validCompressed.copyOf(validCompressed.size / 2)
        assertTrue(parser.parse("POSQR3:" + Base45Codec.encode(truncatedCompressed)) is QrParseOutcome.Invalid)

        val trailingGarbageCompressed = validCompressed + byteArrayOf(0x01, 0x02, 0x03)
        assertTrue(parser.parse("POSQR3:" + Base45Codec.encode(trailingGarbageCompressed)) is QrParseOutcome.Invalid)

        val rawDeflateWithoutZlibHeader = compressDeflateNoWrapForTest("14:schema_version=2:v2\n".toByteArray())
        assertTrue(parser.parse("POSQR3:" + Base45Codec.encode(rawDeflateWithoutZlibHeader)) is QrParseOutcome.Invalid)
    }

    @Test
    fun v3SecurityRules_rejectTamperedSignatureAndExpiredFixtureAndSupportContractVerifier() {
        val json = loadGoldenVectorJson()
        val wireV3 = extractJsonString(json, "wire_request_v3")
        val canonicalBytes = Base64.getDecoder().decode(extractJsonString(json, "canonical_payload_bytes_b64"))

        // 1. Mutasi 1 byte pada canonical bytes yang dikompresi ulang menjadi POSQR3: wajib ditolak (signature invalid).
        val tamperedCanonical = canonicalBytes.clone().also {
            val idx = it.lastIndex - 5
            it[idx] = if (it[idx] == 'A'.code.toByte()) 'B'.code.toByte() else 'A'.code.toByte()
        }
        val tamperedWireV3 = "POSQR3:" + Base45Codec.encode(compressRawZlibForTest(tamperedCanonical))
        val tamperedOutcome = createMultiParser().parse(tamperedWireV3)
        assertTrue(tamperedOutcome is QrParseOutcome.Invalid)
        assertEquals(QrValidationStatus.IDENTITY_MISMATCH, (tamperedOutcome as QrParseOutcome.Invalid).status)
        assertEquals(DomainErrorCode.BINDING_MISMATCH, tamperedOutcome.errorCode)

        // 2. Fixture yang kedaluwarsa ditolak dengan status EXPIRED dan protocol POS_V3 pada safeSummary.
        val expiresAt = extractJsonString(json, "expires_at").toLong()
        val expiredOutcome = createMultiParser(nowEpochMs = expiresAt).parse(wireV3)
        assertTrue(expiredOutcome is QrParseOutcome.Invalid)
        val invalid = expiredOutcome as QrParseOutcome.Invalid
        assertEquals(QrValidationStatus.EXPIRED, invalid.status)
        assertEquals(DomainErrorCode.REQUEST_EXPIRED, invalid.errorCode)
        assertEquals(QrProtocol.POS_V3, invalid.safeSummary?.protocol)

        // 3. PosParfumAdapter dan PosV2ReleaseContractVerifier mendukung POS_V2 + POS_V3, dan menolak jika POS_V3 hilang.
        val adapter = PosParfumAdapter(
            posTrustedKeyProvisioningGate = object : PosTrustedKeyProvisioningGate {
                override fun verifyTrustedForPos(signingKey: SigningKey) = DomainResult.Success(Unit)
            },
        )
        assertTrue(QrProtocol.POS_V2 in adapter.supportedProtocols)
        assertTrue(QrProtocol.POS_V3 in adapter.supportedProtocols)

        val verifier = PosV2ReleaseContractVerifier(adapter)
        val pinnedKey = SigningKey(
            id = "sk-pinned",
            keyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID,
            keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = "ECDSA_P256",
            publicKeyPem = null,
            publicKeyFingerprint = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_FINGERPRINT_SHA256,
            keystoreAlias = "alias-pinned",
            status = SigningKeyStatus.ACTIVE,
            validFrom = fixtureClockMs - 10_000L,
            validUntil = null,
            rootCertificate = null,
            createdAt = fixtureClockMs - 10_000L,
            updatedAt = fixtureClockMs - 10_000L,
        )
        val validProduct = Product(
            id = "prod-pos",
            productId = PlatformProductIds.POS_PARFUM,
            name = "POS Parfum",
            applicationId = "com.sumberbarokah.posparfumrefill",
            androidNamespace = "com.sumberbarokah.posparfumrefill",
            currentContractVersion = "POSQR-V2",
            status = ProductStatus.ACTIVE,
            adapterKey = PosParfumAdapter.ADAPTER_KEY,
            integrationStatus = IntegrationStatus.ENABLED,
            metadataJson = "{}",
            createdAt = fixtureClockMs - 10_000L,
            updatedAt = fixtureClockMs - 10_000L,
        )
        assertTrue(verifier.verify(validProduct, pinnedKey).verified)

        val v2OnlyAdapter: ProductAdapter = object : ProductAdapter by adapter {
            override val supportedProtocols: Set<QrProtocol> = setOf(QrProtocol.POS_LEGACY_V1, QrProtocol.POS_V2)
        }
        assertFalse(PosV2ReleaseContractVerifier(v2OnlyAdapter).verify(validProduct, pinnedKey).verified)
    }

    @Test
    fun endToEndBindAuthorizeIssueAndReplayProtection_workWithPosV3AndEmitUnchangedPosqrResV2() = runBlocking {
        val env = V3InteropEnv(clockNowMs = fixtureClockMs)
        val json = loadGoldenVectorJson()
        val wireV3 = extractJsonString(json, "wire_request_v3")
        val wireV2 = extractJsonString(json, "wire_request_v2_equivalent")
        val expectedRequestId = extractJsonString(json, "request_id")
        val expectedTenantId = extractJsonString(json, "tenant_id")
        val expectedDeviceId = extractJsonString(json, "device_id")

        // 1. Registrasi & binding tenant + device dari QR Request v3.
        val bindResult = env.bindUseCase(BindPosTenantAndDeviceRequest(wireV3, tenantDisplayName = "Outlet V3"))
        assertTrue("Expected bind success for v3, got $bindResult", bindResult is DomainResult.Success)
        val bound = (bindResult as DomainResult.Success).value
        assertEquals(expectedTenantId, bound.tenantId)
        assertEquals(expectedDeviceId, bound.device.deviceId)
        assertNotEquals(bound.centralBusinessId, bound.tenantId)

        // 2. Aktifkan subscription + otorisasi device, lalu terbitkan QR Response POS.
        env.seedActiveSubscription(tenantId = expectedTenantId)
        val authRes = env.authorizeUseCase(bound.device.id, "Aktivasi POS v3", env.validProof())
        assertTrue("Expected authorize success, got $authRes", authRes is DomainResult.Success)

        val issueRes = env.issueUseCase.issueForPosV2(wireV3, env.validProof())
        assertTrue("Expected issue success for v3, got $issueRes", issueRes is DomainResult.Success)
        val issued = (issueRes as DomainResult.Success).value

        // QR Response tetap POSQR-RES|v2|... (tidak berubah!).
        assertTrue(issued.wireResponse.startsWith("POSQR-RES|v2|"))
        assertEquals(expectedRequestId, issued.payload.requestId)
        assertEquals(expectedTenantId, issued.payload.tenantId)
        assertEquals(expectedDeviceId, issued.payload.deviceId)
        assertNotNull(issued.catalogEnvelope)

        // 3. Idempotent retry dengan QR v3 yang sama dan QR v2 ekuivalen sama-sama mengembalikan respons identik.
        val retryV3 = env.issueUseCase.issueForPosV2(wireV3, env.validProof())
        assertTrue(retryV3 is DomainResult.Success)
        assertTrue((retryV3 as DomainResult.Success).value.isIdempotentRetry)
        assertEquals(issued.wireResponse, retryV3.value.wireResponse)

        val retryV2 = env.issueUseCase.issueForPosV2(wireV2, env.validProof())
        assertTrue(retryV2 is DomainResult.Success)
        assertTrue((retryV2 as DomainResult.Success).value.isIdempotentRetry)
        assertEquals(issued.wireResponse, retryV2.value.wireResponse)

        // 4. Replay dengan request_id sama tetapi challenge berbeda (dikemas dalam POSQR3:) wajib REPLAY_DETECTED.
        val signingKp = generateP256()
        val ecdhKp = generateP256()
        val replayFields = buildSignedV2Fields(
            requestId = expectedRequestId,
            challengeId = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 0x55 }),
            issuedAtEpochMs = fixtureClockMs - 1_000L,
            expiresAtEpochMs = fixtureClockMs + 300_000L,
            tenantId = expectedTenantId,
            deviceId = expectedDeviceId,
            signingKp = signingKp,
            ecdhKp = ecdhKp,
            catalogVersion = extractJsonString(json, "catalog_version"),
            catalogAssetSha256 = extractJsonString(json, "catalog_asset_sha256"),
        )
        val replayV3 = "POSQR3:" + Base45Codec.encode(
            compressRawZlibForTest(LengthPrefixedUtf8Codec.encodeOrderedFields(replayFields)),
        )
        val replayRes = env.issueUseCase.issueForPosV2(replayV3, env.validProof())
        assertTrue(replayRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.REPLAY_DETECTED, replayRes.errorOrNull()?.code)
    }

    private fun compressRawZlibForTest(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION, false)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun compressDeflateNoWrapForTest(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(256)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun generateP256(): KeyPair = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"))
        generateKeyPair()
    }

    private fun b64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun sha256HexLower(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun buildSignedV2Fields(
        requestId: String,
        challengeId: String,
        issuedAtEpochMs: Long,
        expiresAtEpochMs: Long,
        tenantId: String,
        deviceId: String,
        signingKp: KeyPair,
        ecdhKp: KeyPair,
        catalogVersion: String,
        catalogAssetSha256: String,
    ): List<Pair<String, String>> {
        val fp = sha256HexLower(signingKp.public.encoded)
        val base16 = listOf(
            "schema_version" to "v2",
            "request_id" to requestId,
            "challenge_id" to challengeId,
            "issued_at" to issuedAtEpochMs.toString(),
            "expires_at" to expiresAtEpochMs.toString(),
            "product_id" to PosLegacyQrParser.POS_WIRE_PRODUCT_ID,
            "tenant_id" to tenantId,
            "device_id" to deviceId,
            "device_fingerprint" to "fp-synthetic-0123456789abcdef0123456789abcdef",
            "request_type" to "ACTIVATE_LICENSE",
            "current_sequence" to "0",
            "device_signing_public_key_spki_b64" to b64Url(signingKp.public.encoded),
            "device_signing_key_fingerprint_sha256" to fp,
            "request_ecdh_public_key_spki_b64" to b64Url(ecdhKp.public.encoded),
            "catalog_version" to catalogVersion,
            "catalog_asset_sha256" to catalogAssetSha256,
        )
        val pairingDigest = MessageDigest.getInstance("SHA-256").digest(
            PosV2QrParser.PAIRING_DOMAIN.toByteArray(StandardCharsets.UTF_8) +
                LengthPrefixedUtf8Codec.encodeOrderedFields(base16),
        )
        val pairingNum = (
            ((pairingDigest[0].toLong() and 0xffL) shl 24) or
                ((pairingDigest[1].toLong() and 0xffL) shl 16) or
                ((pairingDigest[2].toLong() and 0xffL) shl 8) or
                (pairingDigest[3].toLong() and 0xffL)
            ) % 100_000_000L
        val first17 = base16 + ("pairing_code" to pairingNum.toString().padStart(8, '0'))
        val sig = Signature.getInstance("SHA256withECDSA").run {
            initSign(signingKp.private)
            update(LengthPrefixedUtf8Codec.encodeOrderedFields(first17))
            sign()
        }
        return first17 + ("request_signature_b64url" to b64Url(sig))
    }

    private inner class V3InteropEnv(private val clockNowMs: Long) {
        val adminKp = generateP256()
        val activeKey = SigningKey(
            id = "sk-v3-interop",
            keyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID,
            keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = "ECDSA_P256",
            publicKeyPem = "-----BEGIN PUBLIC KEY-----\n" +
                Base64.getEncoder().encodeToString(adminKp.public.encoded).chunked(64).joinToString("\n") +
                "\n-----END PUBLIC KEY-----",
            publicKeyFingerprint = sha256HexLower(adminKp.public.encoded),
            keystoreAlias = "alias-v3-interop",
            status = SigningKeyStatus.ACTIVE,
            validFrom = clockNowMs - 10_000L,
            validUntil = null,
            rootCertificate = null,
            createdAt = clockNowMs - 10_000L,
            updatedAt = clockNowMs - 10_000L,
        )

        private val clock = QrClock { clockNowMs }
        private val parser = createMultiParser(nowEpochMs = clockNowMs)
        private val productRepo = InMemoryProductRepo(
            Product(
                id = "prod-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "POS Parfum",
                applicationId = "com.sumberbarokah.posparfumrefill",
                androidNamespace = "com.sumberbarokah.posparfumrefill",
                currentContractVersion = "POSQR-V2",
                status = ProductStatus.ACTIVE,
                adapterKey = PosParfumAdapter.ADAPTER_KEY,
                integrationStatus = IntegrationStatus.ENABLED,
                metadataJson = "{}",
                createdAt = clockNowMs - 10_000L,
                updatedAt = clockNowMs - 10_000L,
            ),
        )
        private val tenantRepo = InMemoryTenantRepo()
        private val deviceRepo = InMemoryDeviceRepo()
        private val subRepo = InMemorySubscriptionRepo()
        private val planRepo = InMemoryPlanRepo()
        private val licenseRepo = InMemoryLicenseRepo()
        private val paymentRepo = InMemoryPaymentRepo()
        private val keyRepo = InMemorySigningKeyRepo(activeKey)
        private val adminStateRepo = InMemoryAdminStateRepo(activeKey)
        private val auditRepo = InMemoryAuditRepo()
        private val txRunner = SimpleTxRunner(auditRepo)
        private val auditService = DefaultAuditService(auditRepo, txRunner, clockEpochMs = { clockNowMs })

        private val signingService = object : SigningService {
            override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> = DomainResult.Success(null)
            override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> = error("unused")
            override fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport> = error("unused")
            override fun isKeyAvailable(keystoreAlias: String): Boolean = keystoreAlias == activeKey.keystoreAlias
            override fun sign(keyId: String, keystoreAlias: String, canonicalPayload: ByteArray): DomainResult<SigningPayloadResult> =
                signPosCanonicalResponse(keyId, keystoreAlias, canonicalPayload)
            override fun signPosCanonicalResponse(
                keyId: String,
                keystoreAlias: String,
                canonicalPayload: ByteArray,
            ): DomainResult<SigningPayloadResult> {
                val der = Signature.getInstance("SHA256withECDSA").run {
                    initSign(adminKp.private)
                    update(canonicalPayload)
                    sign()
                }
                return DomainResult.Success(
                    SigningPayloadResult(
                        keyId = keyId,
                        signatureBase64 = b64Url(der),
                        algorithm = "ECDSA_P256",
                        digestAlgorithm = "SHA256withECDSA",
                    ),
                )
            }
            override fun verifyRootAuthorization(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> =
                error("unused")
            override fun activateNewAdministratorKey(authorizationEnvelope: RootAuthorizationEnvelope): DomainResult<PublicKeyExport> =
                error("unused")
            override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> = DomainResult.Success(Unit)
        }

        private val trustedGate = object : PosTrustedKeyProvisioningGate {
            override fun verifyTrustedForPos(signingKey: SigningKey) = DomainResult.Success(Unit)
        }

        val bindUseCase = BindPosTenantAndDeviceFromQrUseCase(
            multiProductQrParser = parser,
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            createOrResolveTenantUseCase = CreateOrResolveTenantFromProductRequestUseCase(
                productRepo,
                tenantRepo,
                auditService,
                txRunner,
                { clockNowMs },
            ),
            registerOrResolveDeviceUseCase = RegisterOrResolveDeviceUseCase(
                productRepo,
                tenantRepo,
                deviceRepo,
                auditService,
                txRunner,
                { clockNowMs },
            ),
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
        )

        val authorizeUseCase = AuthorizeDeviceUseCase(
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            auditService = auditService,
            transactionRunner = txRunner,
            clockEpochMs = { clockNowMs },
        )

        private val catalogKey = ByteArray(32) { i -> (0xA0 + i).toByte() }
        val issueUseCase = IssuePosQrResponseUseCase(
            multiProductQrParser = parser,
            productRepository = productRepo,
            tenantRepository = tenantRepo,
            deviceRepository = deviceRepo,
            subscriptionRepository = subRepo,
            planRepository = planRepo,
            licenseRepository = licenseRepo,
            signingKeyRepository = keyRepo,
            adminSecurityStateRepository = adminStateRepo,
            signingService = signingService,
            posTrustedKeyProvisioningGate = trustedGate,
            auditService = auditService,
            transactionRunner = txRunner,
            qrClock = clock,
            reauthClockEpochMs = { clockNowMs },
            paymentRepository = paymentRepo,
            catalogKeyProvider = InMemoryCatalogKeyProvider.fromByteArrayForTest(catalogKey),
        )

        fun validProof() = ReauthenticationProof(clockNowMs - 1_000L, clockNowMs + 60_000L)

        fun seedActiveSubscription(tenantId: String) {
            val plan = Plan(
                id = "plan-1",
                planId = "pro-pos",
                productId = PlatformProductIds.POS_PARFUM,
                name = "Pro POS",
                priceAmount = 500_000L,
                currency = "IDR",
                durationDays = 365,
                planType = PlanType.SUBSCRIPTION,
                status = PlanStatus.ACTIVE,
                graceDays = 7,
                maxDevices = 5,
                createdAt = clockNowMs - 10_000L,
                updatedAt = clockNowMs - 10_000L,
            )
            planRepo.plans[plan.id] = plan
            planRepo.entitlements[plan.id] = listOf(
                PlanEntitlement("pe-1", plan.id, "CENTRAL_CATALOG", "true", clockNowMs - 10_000L),
            )
            subRepo.subs["sub-1"] = Subscription(
                id = "sub-1",
                subscriptionId = "sub-v3-1",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenantId,
                planIdRef = plan.id,
                status = SubscriptionStatus.ACTIVE,
                startedAt = clockNowMs - 86_400_000L,
                validUntil = clockNowMs + 30L * 86_400_000L,
                graceUntil = clockNowMs + 37L * 86_400_000L,
                autoRenew = false,
                source = SubscriptionSource.MANUAL_PAYMENT,
                createdAt = clockNowMs - 86_400_000L,
                updatedAt = clockNowMs - 86_400_000L,
            )
            paymentRepo.payments["pay-1"] = Payment(
                id = "pay-1",
                paymentId = "PAY-V3-001",
                productId = PlatformProductIds.POS_PARFUM,
                tenantId = tenantId,
                amount = 500_000L,
                method = PaymentMethod.BANK_TRANSFER,
                referenceNumber = "TRF-V3-001",
                proofUri = "content://proof/pos-v3-interop-1",
                paidAt = clockNowMs - 86_400_000L,
                status = PaymentStatus.VERIFIED,
                verifiedAt = clockNowMs - 86_400_000L,
                verificationNote = "Terverifikasi",
                createdAt = clockNowMs - 86_400_000L,
                updatedAt = clockNowMs - 86_400_000L,
            )
            paymentRepo.allocations += PaymentAllocation(
                id = "alloc-1",
                paymentIdRef = "pay-1",
                targetType = PaymentAllocationTargetType.SUBSCRIPTION,
                targetId = "sub-1",
                allocatedAmount = 500_000L,
                createdAt = clockNowMs - 86_400_000L,
            )
        }
    }

    private class SimpleTxRunner(private val auditRepo: InMemoryAuditRepo) : TransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            val snap = auditRepo.events.toList()
            val res = block()
            if (res is DomainResult.Failure) {
                auditRepo.events.clear()
                auditRepo.events.addAll(snap)
            }
            return res
        }
    }

    private class InMemoryProductRepo(posProduct: Product) : ProductRepository {
        val products = linkedMapOf(posProduct.productId to posProduct)
        override suspend fun create(product: Product) = DomainResult.Success(Unit).also { products[product.productId] = product }
        override suspend fun insertIgnore(product: Product) = DomainResult.Success(products.putIfAbsent(product.productId, product) == null)
        override suspend fun update(product: Product) = DomainResult.Success(Unit).also { products[product.productId] = product }
        override suspend fun deleteById(id: String) = DomainResult.Success(false)
        override suspend fun getById(id: String) = DomainResult.Success(products.values.firstOrNull { it.id == id })
        override suspend fun getByProductId(productId: String) = DomainResult.Success(products[productId])
        override fun observeByProductId(productId: String) = flowOf(products[productId])
        override fun observeAll() = flowOf(products.values.toList())
        override suspend fun count() = DomainResult.Success(products.size)
        override suspend fun getRelatedCounts(productId: String) = DomainResult.Success(ProductRelatedCounts())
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
            DomainResult.Success(
                licenses.values
                    .filter { it.productId == productId && it.tenantId == tenantId && it.deviceIdRef == deviceIdRef }
                    .maxOfOrNull { it.licenseSequence } ?: 0L,
            )
        override fun observeAllLicenses() = flowOf(licenses.values.toList())
        override suspend fun countLicenses() = DomainResult.Success(licenses.size)
        override suspend fun countLicensesForDevice(deviceIdRef: String) =
            DomainResult.Success(licenses.values.count { it.deviceIdRef == deviceIdRef })
        override suspend fun recordIssuanceRequest(request: IssuanceRequest) =
            DomainResult.Success(Unit).also { requests["${request.productId}|${request.requestId}"] = request }
        override suspend fun getIssuanceRequest(productId: String, requestId: String) =
            DomainResult.Success(requests["$productId|$requestId"])
        override fun observeAllIssuanceRequests() = flowOf(requests.values.toList())
        override suspend fun countIssuanceRequests() = DomainResult.Success(requests.size)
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

    private class InMemorySigningKeyRepo(key: SigningKey) : SigningKeyRepository {
        val keys = linkedMapOf(key.keyId to key)
        override suspend fun saveMetadata(signingKey: SigningKey) = DomainResult.Success(Unit).also { keys[signingKey.keyId] = signingKey }
        override suspend fun updateMetadata(signingKey: SigningKey) = DomainResult.Success(Unit).also { keys[signingKey.keyId] = signingKey }
        override suspend fun getByKeyId(keyId: String) = DomainResult.Success(keys[keyId])
        override suspend fun getByStatus(status: SigningKeyStatus) = DomainResult.Success(keys.values.filter { it.status == status })
        override fun observeAll() = flowOf(keys.values.toList())
        override suspend fun count() = DomainResult.Success(keys.size)
    }

    private class InMemoryAdminStateRepo(activeKey: SigningKey) : AdminSecurityStateRepository {
        var state: AdminSecurityState? = AdminSecurityState(
            pinVerifier = "hash",
            pinSalt = "salt",
            failedAttempts = 0,
            lockoutUntil = null,
            activeSigningKeyId = activeKey.keyId,
            administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
            lastSecurityCheckAt = activeKey.createdAt,
            createdAt = activeKey.createdAt,
            updatedAt = activeKey.updatedAt,
        )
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
}
