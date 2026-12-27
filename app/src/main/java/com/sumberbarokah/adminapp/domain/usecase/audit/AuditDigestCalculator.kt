package com.sumberbarokah.adminapp.domain.usecase.audit

import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import java.security.MessageDigest

/**
 * Menghitung digest rantai SHA-256 secara deterministik dari field audit event.
 *
 * Catatan keamanan: digest chaining membantu mendeteksi perubahan atau penghapusan
 * tidak sah secara lokal, tetapi BUKAN perlindungan anti-tamper sempurna apabila
 * seluruh database dikuasai penyerang. Backup terenkripsi berkala tetap diperlukan.
 */
object AuditDigestCalculator {

    private const val ALGORITHM = "SHA-256"

    fun computeDigest(
        id: String,
        eventId: String,
        actorType: AuditActorType,
        actorId: String?,
        action: String,
        entityType: String,
        entityId: String?,
        outcome: AuditOutcome,
        reason: String?,
        metadataJson: String,
        occurredAt: Long,
        previousEventDigest: String?,
    ): String {
        val digest = MessageDigest.getInstance(ALGORITHM)
        val fields = listOf(
            id,
            eventId,
            actorType.name,
            actorId,
            action,
            entityType,
            entityId,
            outcome.name,
            reason,
            metadataJson,
            occurredAt.toString(),
            previousEventDigest,
        )
        for (field in fields) {
            if (field == null) {
                digest.update("-1:".toByteArray(Charsets.UTF_8))
            } else {
                val bytes = field.toByteArray(Charsets.UTF_8)
                digest.update("${bytes.size}:".toByteArray(Charsets.UTF_8))
                digest.update(bytes)
            }
            digest.update('\n'.code.toByte())
        }
        return digest.digest().joinToString(separator = "") { byte ->
            "%02x".format(byte)
        }
    }

    fun computeDigest(event: AuditEvent): String = computeDigest(
        id = event.id,
        eventId = event.eventId,
        actorType = event.actorType,
        actorId = event.actorId,
        action = event.action,
        entityType = event.entityType,
        entityId = event.entityId,
        outcome = event.outcome,
        reason = event.reason,
        metadataJson = event.metadataJson,
        occurredAt = event.occurredAt,
        previousEventDigest = event.previousEventDigest,
    )
}
