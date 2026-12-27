package com.sumberbarokah.adminapp.domain.usecase.audit

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult

/**
 * Memvalidasi metadata, reason, dan actorId audit agar tidak memuat secret atau data sensitif.
 * Fail-closed: payload sensitif, malformed, atau terlalu besar ditolak sebelum masuk ledger.
 */
object AuditMetadataValidator {

    const val MAX_METADATA_BYTES: Int = 16_384
    const val MAX_REASON_LENGTH: Int = 1_000
    const val MAX_ACTOR_ID_LENGTH: Int = 128

    private val FORBIDDEN_KEY_TOKENS: Set<String> = setOf(
        "pin",
        "pinverifier",
        "pinsalt",
        "currentpin",
        "newpin",
        "pinconfirmation",
        "password",
        "backuppassword",
        "passphrase",
        "derivedkey",
        "privatekey",
        "rootprivate",
        "rootkey",
        "secret",
        "secretkey",
        "token",
        "accesstoken",
        "refreshtoken",
        "authtoken",
        "reauthenticationproof",
        "proofuri",
        "proofdata",
        "paymentproof",
        "receiptimage",
        "accountnumber",
        "cardnumber",
        "cvv",
        "rawpayload",
        "backupkey",
        "keystoresecret",
    )

    private val FORBIDDEN_KEY_SEGMENTS: Set<String> = setOf(
        "pin",
        "password",
        "passphrase",
        "secret",
        "token",
        "private",
        "cvv",
    )

    private val FORBIDDEN_VALUE_PATTERNS: List<Regex> = listOf(
        Regex("-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----", RegexOption.IGNORE_CASE),
        Regex("\\bBearer\\s+[A-Za-z0-9._~+/-]{8,}", RegexOption.IGNORE_CASE),
        Regex("\\bcontent://\\S+", RegexOption.IGNORE_CASE),
        Regex("\\bfile:///\\S+", RegexOption.IGNORE_CASE),
    )

    private val JSON_KEY_REGEX = Regex("\"((?:\\\\.|[^\"\\\\])*)\"\\s*:")

    fun validateActorId(actorId: String?): DomainResult<Unit> {
        if (actorId == null) return DomainResult.Success(Unit)
        if (actorId.length > MAX_ACTOR_ID_LENGTH) {
            return validationError("actor_id melebihi batas panjang yang diizinkan.", "actorId")
        }
        if (containsForbiddenValuePattern(actorId)) {
            return validationError("actor_id memuat pola data sensitif yang tidak diizinkan.", "actorId")
        }
        return DomainResult.Success(Unit)
    }

    fun validateReason(reason: String?): DomainResult<Unit> {
        if (reason == null) return DomainResult.Success(Unit)
        if (reason.length > MAX_REASON_LENGTH) {
            return validationError("Alasan audit melebihi batas panjang yang diizinkan.", "reason")
        }
        if (containsForbiddenValuePattern(reason)) {
            return validationError("Alasan audit memuat pola data sensitif yang tidak diizinkan.", "reason")
        }
        return DomainResult.Success(Unit)
    }

    fun validateMetadataJson(metadataJson: String): DomainResult<String> {
        val trimmed = metadataJson.trim()
        if (trimmed.isEmpty()) {
            return DomainResult.Success("{}")
        }
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_METADATA_BYTES) {
            return validationError("metadata_json melebihi batas ukuran maksimum.", "metadataJson")
        }
        if (!isStructurallyValidJsonObject(trimmed)) {
            return validationError("metadata_json harus berupa objek JSON yang valid.", "metadataJson")
        }
        if (containsForbiddenValuePattern(trimmed)) {
            return validationError("metadata_json memuat pola secret atau bukti sensitif yang dilarang.", "metadataJson")
        }

        for (match in JSON_KEY_REGEX.findAll(trimmed)) {
            val rawKey = match.groupValues[1]
            if (isForbiddenKey(rawKey)) {
                return validationError("metadata_json memuat field sensitif yang tidak diizinkan dalam audit.", "metadataJson")
            }
        }
        return DomainResult.Success(trimmed)
    }

    private fun isForbiddenKey(rawKey: String): Boolean {
        val lower = rawKey.lowercase()
        val compact = lower.replace(Regex("[^a-z0-9]"), "")
        if (compact in FORBIDDEN_KEY_TOKENS) return true
        if (compact.contains("privatekey") ||
            compact.contains("derivedkey") ||
            compact.contains("pinverifier") ||
            compact.contains("pinsalt") ||
            compact.contains("proofuri") ||
            compact.contains("paymentproof") ||
            compact.contains("backuppassword") ||
            compact.contains("accountnumber") ||
            compact.contains("cardnumber")
        ) {
            return true
        }
        val segments = rawKey
            .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2")
            .lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
        return segments.any { it in FORBIDDEN_KEY_SEGMENTS }
    }

    private fun containsForbiddenValuePattern(value: String): Boolean =
        FORBIDDEN_VALUE_PATTERNS.any { it.containsMatchIn(value) }

    /**
     * Pemeriksa struktur objek JSON murni Kotlin (tanpa bergantung pada `org.json` Android)
     * agar dapat berjalan konsisten di pure JVM unit test maupun runtime Android.
     */
    private fun isStructurallyValidJsonObject(input: String): Boolean {
        if (!input.startsWith("{") || !input.endsWith("}")) return false
        var depth = 0
        var inString = false
        var escaping = false
        for (i in input.indices) {
            val ch = input[i]
            if (escaping) {
                escaping = false
                continue
            }
            if (inString) {
                when (ch) {
                    '\\' -> escaping = true
                    '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{', '[' -> depth++
                '}', ']' -> {
                    depth--
                    if (depth < 0) return false
                    if (depth == 0 && i != input.lastIndex) return false
                }
            }
        }
        return !inString && !escaping && depth == 0
    }

    private fun validationError(message: String, field: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))
}
