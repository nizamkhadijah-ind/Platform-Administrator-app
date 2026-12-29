package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.usecase.audit.SafeAuditMetadataFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeAuditMetadataFormatterUnitTest {

    @Test
    fun `extracts nested before and after objects safely`() {
        val json = """
            {
              "before": {"status": "ACTIVE", "note": "Normal"},
              "after": {"status": "SUSPENDED", "note": "Tunggakan"},
              "reauthenticated": true
            }
        """.trimIndent()

        val view = SafeAuditMetadataFormatter.format(json)

        assertFalse(view.isMalformed)
        assertFalse(view.hadRedactions)
        assertTrue(view.hasBeforeAfter)
        assertEquals(listOf("status" to "ACTIVE", "note" to "Normal"), view.beforeEntries)
        assertEquals(listOf("status" to "SUSPENDED", "note" to "Tunggakan"), view.afterEntries)
        assertEquals(listOf("reauthenticated" to "true"), view.otherEntries)
    }

    @Test
    fun `extracts flat beforeStatus and afterStatus keys`() {
        val json = """
            {
              "licenseId": "LIC-001",
              "beforeStatus": "ACTIVE",
              "afterStatus": "REVOKED",
              "reauthenticated": true
            }
        """.trimIndent()

        val view = SafeAuditMetadataFormatter.format(json)

        assertFalse(view.isMalformed)
        assertTrue(view.hasBeforeAfter)
        assertEquals(listOf("status" to "ACTIVE"), view.beforeEntries)
        assertEquals(listOf("status" to "REVOKED"), view.afterEntries)
        assertTrue(view.otherEntries.contains("licenseId" to "LIC-001"))
    }

    @Test
    fun `redacts forbidden keys and sensitive value patterns`() {
        val json = """
            {
              "pin": "246810",
              "password": "secret-password",
              "privateKey": "-----BEGIN EC PRIVATE KEY-----ABC",
              "authToken": "tok-12345678",
              "proofUri": "content://com.android.providers/receipt/99",
              "customNote": "Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
              "safeField": "POS_PARFUM"
            }
        """.trimIndent()

        val view = SafeAuditMetadataFormatter.format(json)

        assertTrue(view.hadRedactions)
        val map = view.otherEntries.toMap()
        assertEquals(SafeAuditMetadataFormatter.REDACTED_PLACEHOLDER, map["pin"])
        assertEquals(SafeAuditMetadataFormatter.REDACTED_PLACEHOLDER, map["password"])
        assertEquals(SafeAuditMetadataFormatter.REDACTED_PLACEHOLDER, map["privateKey"])
        assertEquals(SafeAuditMetadataFormatter.REDACTED_PLACEHOLDER, map["authToken"])
        assertEquals(SafeAuditMetadataFormatter.REDACTED_PLACEHOLDER, map["proofUri"])
        assertEquals(SafeAuditMetadataFormatter.REDACTED_PLACEHOLDER, map["customNote"])
        assertEquals("POS_PARFUM", map["safeField"])
    }

    @Test
    fun `handles malformed json without throwing`() {
        val view = SafeAuditMetadataFormatter.format("{broken-json")
        assertTrue(view.isMalformed)
        assertTrue(view.isEmpty)
    }

    @Test
    fun `parseKeyValueEntries parses entitlement snapshot and redacts secrets`() {
        val entries = SafeAuditMetadataFormatter.parseKeyValueEntries(
            """{"tier":"PRO","maxOutlets":3,"apiToken":"secret-999"}""",
        ).toMap()

        assertEquals("PRO", entries["tier"])
        assertEquals("3", entries["maxOutlets"])
        assertEquals(SafeAuditMetadataFormatter.REDACTED_PLACEHOLDER, entries["apiToken"])
    }
}
