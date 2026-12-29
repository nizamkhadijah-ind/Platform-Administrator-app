package com.sumberbarokah.adminapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.security.AssetEmbeddedCatalogKeyProvider
import com.sumberbarokah.adminapp.core.security.CatalogKeyValidator
import com.sumberbarokah.adminapp.core.security.InMemoryCatalogKeyProvider
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.MessageDigest
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
class CatalogKeyEmbeddingAndProviderTest {

    @Test
    fun decodeStrictStandardBase64Key_rejectsMissingBlankMalformedAndNonCanonical() {
        val missing = CatalogKeyValidator.decodeStrictStandardBase64Key(null)
        assertTrue(missing is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, (missing as DomainResult.Failure).error.code)

        val blank = CatalogKeyValidator.decodeStrictStandardBase64Key("   \n\t  ")
        assertTrue(blank is DomainResult.Failure)
        assertEquals(DomainErrorCode.SIGNING_UNAVAILABLE, (blank as DomainResult.Failure).error.code)

        val malformed = CatalogKeyValidator.decodeStrictStandardBase64Key("not!valid@base64###")
        assertTrue(malformed is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (malformed as DomainResult.Failure).error.code)

        val embeddedWhitespace = CatalogKeyValidator.decodeStrictStandardBase64Key("AAAA AAAA")
        assertTrue(embeddedWhitespace is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (embeddedWhitespace as DomainResult.Failure).error.code)

        // Base64URL characters ('-' / '_') must be rejected by strict standard Base64 decoder.
        val urlSafeOnly = Base64.getUrlEncoder().encodeToString(ByteArray(32) { 0xFB.toByte() })
        val urlSafeRes = CatalogKeyValidator.decodeStrictStandardBase64Key(urlSafeOnly)
        assertTrue(urlSafeRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.VALIDATION_ERROR, (urlSafeRes as DomainResult.Failure).error.code)

        // Never echo input secret in failure messages.
        val sentinel = "SECRET_SENTINEL_VALUE_NOT_BASE64!"
        val sentinelRes = CatalogKeyValidator.decodeStrictStandardBase64Key(sentinel)
        assertTrue(sentinelRes is DomainResult.Failure)
        assertFalse((sentinelRes as DomainResult.Failure).error.message.contains(sentinel))
    }

    @Test
    fun decodeStrictStandardBase64Key_rejectsNon32ByteLengths() {
        val wrongSizes = listOf(0, 1, 16, 31, 33, 48, 64)
        for (size in wrongSizes) {
            val encoded = Base64.getEncoder().encodeToString(ByteArray(size) { it.toByte() })
            val res = CatalogKeyValidator.decodeStrictStandardBase64Key(encoded)
            assertTrue("Expected failure for size $size", res is DomainResult.Failure)
            val expectedCode = if (size == 0) DomainErrorCode.SIGNING_UNAVAILABLE else DomainErrorCode.VALIDATION_ERROR
            assertEquals(expectedCode, (res as DomainResult.Failure).error.code)
        }
    }

    @Test
    fun decodeStrictStandardBase64Key_acceptsExact32Bytes_andComputesFingerprint() {
        val fixtureBytes = ByteArray(32) { (it * 7 + 3).toByte() }
        val encoded = Base64.getEncoder().encodeToString(fixtureBytes)
        val res = CatalogKeyValidator.decodeStrictStandardBase64Key("  $encoded\n")
        assertTrue(res is DomainResult.Success)
        val decoded = (res as DomainResult.Success).value
        assertArrayEquals(fixtureBytes, decoded)

        val expectedFp = MessageDigest.getInstance("SHA-256")
            .digest(fixtureBytes)
            .joinToString("") { "%02x".format(it) }
        assertEquals(expectedFp, CatalogKeyValidator.computeFingerprintSha256(decoded))
        assertTrue(CatalogKeyValidator.verifyFingerprintSha256(decoded, expectedFp))
        assertFalse(CatalogKeyValidator.verifyFingerprintSha256(decoded, "0".repeat(64)))
        assertFalse(CatalogKeyValidator.verifyFingerprintSha256(decoded, "not-a-sha256"))
        CatalogKeyValidator.zeroize(decoded)
    }

    @Test
    fun inMemoryCatalogKeyProvider_zeroizesWorkingBufferOnSuccessAndException_andRedactsToString() {
        val fixtureBytes = ByteArray(32) { (it + 11).toByte() }
        val fixtureB64 = Base64.getEncoder().encodeToString(fixtureBytes)
        val provider = InMemoryCatalogKeyProvider.fromByteArrayForTest(fixtureBytes)
        assertFalse(provider.toString().contains(fixtureB64))

        var capturedBuffer: ByteArray? = null
        val successRes = provider.useCatalogKey { keyBytes ->
            capturedBuffer = keyBytes
            assertArrayEquals(fixtureBytes, keyBytes)
            "ok"
        }
        assertTrue(successRes is DomainResult.Success)
        assertNotNull(capturedBuffer)
        assertTrue("Buffer must be zeroized after callback returns", capturedBuffer!!.all { it == 0.toByte() })

        var capturedOnError: ByteArray? = null
        val threw = try {
            provider.useCatalogKey { keyBytes ->
                capturedOnError = keyBytes
                throw IllegalStateException("boom")
            }
            false
        } catch (_: IllegalStateException) {
            true
        }
        assertTrue(threw)
        assertNotNull(capturedOnError)
        assertTrue("Buffer must be zeroized even if callback throws", capturedOnError!!.all { it == 0.toByte() })

        val mismatchRes = provider.useCatalogKey(expectedFingerprintSha256 = "f".repeat(64)) { "nope" }
        assertTrue(mismatchRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, (mismatchRes as DomainResult.Failure).error.code)
    }

    @Test
    fun assetEmbeddedCatalogKeyProvider_readsDebugFixtureAsset_notProduction_andZeroizesBuffer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = AssetEmbeddedCatalogKeyProvider(context)
        val metaRes = provider.getMetadata()
        assertTrue(metaRes is DomainResult.Success)
        val meta = (metaRes as DomainResult.Success).value
        assertEquals(CatalogKeyValidator.MODE_DEBUG_FIXTURE, meta.mode)
        assertEquals(32, meta.keyLengthBytes)
        assertTrue(CatalogKeyValidator.isValidSha256Hex(meta.fingerprintSha256))
        assertEquals("DEBUG_FIXTURE", BuildConfig.CATALOG_KEY_EMBEDDED_MODE)

        var captured: ByteArray? = null
        var keyB64 = ""
        val useRes = provider.useCatalogKey(expectedFingerprintSha256 = meta.fingerprintSha256) { bytes ->
            captured = bytes
            keyB64 = Base64.getEncoder().encodeToString(bytes)
            assertEquals(32, bytes.size)
            assertEquals(meta.fingerprintSha256, CatalogKeyValidator.computeFingerprintSha256(bytes))
            true
        }
        assertTrue(useRes is DomainResult.Success)
        assertTrue(captured!!.all { it == 0.toByte() })
        assertFalse(provider.toString().contains(keyB64))

        val mismatchRes = provider.useCatalogKey(expectedFingerprintSha256 = "a".repeat(64)) { true }
        assertTrue(mismatchRes is DomainResult.Failure)
        assertEquals(DomainErrorCode.CONFLICT, (mismatchRes as DomainResult.Failure).error.code)
    }
}
