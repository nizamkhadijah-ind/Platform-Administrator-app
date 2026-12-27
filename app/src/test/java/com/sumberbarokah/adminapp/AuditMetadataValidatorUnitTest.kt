package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditMetadataValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditMetadataValidatorUnitTest {

    @Test
    fun validSafeJsonObjects_areAccepted() {
        val validPayloads = listOf(
            "",
            "   ",
            "{}",
            """{"productId":"POS_PARFUM","status":"ACTIVE"}""",
            """{"before":{"status":"PENDING","graceDays":0},"after":{"status":"ACTIVE","graceDays":7}}""",
            """{"items":[{"entity":"tenant","count":2},{"entity":"device","active":true,"note":null}]}""",
            """{"ratio":1.5e-2,"negative":-42,"unicode":"caf\u00e9","emoji":"\uD83D\uDD12"}""",
            """{"changeSummary":"Updated metadata safely"}""",
        )

        for (payload in validPayloads) {
            val result = AuditMetadataValidator.validateMetadataJson(payload)
            assertTrue("Expected valid metadata to pass: $payload", result is DomainResult.Success)
        }
        assertEquals("{}", AuditMetadataValidator.validateMetadataJson("   ").getOrNull())
    }

    @Test
    fun malformedJson_isRejected() {
        val malformedPayloads = listOf(
            """{""",
            """{"a":}""",
            """{a:1}""",
            """{'a':1}""",
            """{"a":1,}""",
            """{"a":[1,2,]}""",
            """{"a":1 "b":2}""",
            """{"a":01}""",
            """{"a":1.}""",
            """{"a":.5}""",
            """{"a":1e}""",
            """{"a":tru}""",
            """{"a":"\x20"}""",
            """{"a":"\u123"}""",
            "{\"a\":\"line\nbreak\"}",
            """{"a":"\uD800"}""",
        )

        for (payload in malformedPayloads) {
            val result = AuditMetadataValidator.validateMetadataJson(payload)
            assertEquals(
                "Expected malformed JSON to be rejected: $payload",
                DomainErrorCode.VALIDATION_ERROR,
                result.errorOrNull()?.code,
            )
        }
    }

    @Test
    fun trailingGarbage_andNonObjectRoots_areRejected() {
        val invalidRootsAndTrailing = listOf(
            """{"a":1} trailing""",
            """{"a":1}{"b":2}""",
            """{"a":1},""",
            """["a","b"]""",
            """"plain string"""",
            """123""",
            """true""",
            """null""",
        )

        for (payload in invalidRootsAndTrailing) {
            val result = AuditMetadataValidator.validateMetadataJson(payload)
            assertEquals(
                "Expected non-object or trailing garbage to be rejected: $payload",
                DomainErrorCode.VALIDATION_ERROR,
                result.errorOrNull()?.code,
            )
        }
    }

    @Test
    fun sensitiveKeys_plainNestedArrayUnicodeEscapedAndNormalized_areRejectedWithoutLeaking() {
        val sensitivePayloads = listOf(
            """{"pin":"123456"}""",
            """{"backup_password":"secret-value-1"}""",
            """{"private_key":"raw-key-value"}""",
            """{"access_token":"tok-value-1"}""",
            """{"proof_uri":"file:///data/private/receipt.jpg"}""",
            // Nested objects and arrays
            """{"outer":{"inner":{"password":"nested-secret"}}}""",
            """{"changes":[{"before":{"pin_verifier":"hash-secret"}}]}""",
            // Unicode-escaped keys that previously bypassed regex matching
            """{"\u0070\u0069\u006e":"654321"}""",
            """{"\u0070assword":"escaped-pass"}""",
            """{"nested":{"\u0070rivate\u005fkey":"escaped-key"}}""",
            """{"items":[{"\u0074oken":"escaped-token"}]}""",
            // Full-width / zero-width obfuscation normalized via NFKC
            "{\"\uFF50\uFF49\uFF4E\":\"fullwidth-pin\"}",
            "{\"p\u200Bin\":\"zero-width-pin\"}",
            // Unicode-escaped sensitive values
            """{"note":"\u0042earer abcdefgh123456"}""",
            """{"note":"content:\/\/provider\/receipt\/42"}""",
            """{"note":"-----BEGIN RSA PRIVATE KEY-----"}""",
        )

        for (payload in sensitivePayloads) {
            val result = AuditMetadataValidator.validateMetadataJson(payload)
            assertEquals(
                "Expected sensitive payload to be rejected: $payload",
                DomainErrorCode.VALIDATION_ERROR,
                result.errorOrNull()?.code,
            )
            val msg = result.errorOrNull()?.message.orEmpty()
            assertFalse(msg.contains("123456"))
            assertFalse(msg.contains("secret-value-1"))
            assertFalse(msg.contains("escaped-pass"))
            assertFalse(msg.contains("escaped-token"))
        }
    }

    @Test
    fun oversizedMetadata_andExcessiveNesting_areRejected() {
        val exactLimit = """{"note":"${"a".repeat(AuditMetadataValidator.MAX_METADATA_BYTES - 11)}"}"""
        assertEquals(AuditMetadataValidator.MAX_METADATA_BYTES, exactLimit.toByteArray(Charsets.UTF_8).size)
        assertTrue(AuditMetadataValidator.validateMetadataJson(exactLimit) is DomainResult.Success)

        val overLimit = """{"note":"${"a".repeat(AuditMetadataValidator.MAX_METADATA_BYTES - 10)}"}"""
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            AuditMetadataValidator.validateMetadataJson(overLimit).errorOrNull()?.code,
        )

        val deepNesting = "{\"a\":".repeat(35) + "1" + "}".repeat(35)
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            AuditMetadataValidator.validateMetadataJson(deepNesting).errorOrNull()?.code,
        )
    }
}
