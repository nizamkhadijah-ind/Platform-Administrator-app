package com.sumberbarokah.adminapp.domain.usecase.audit

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult

import java.text.Normalizer

/**
 * Memvalidasi metadata, reason, dan actorId audit agar tidak memuat secret atau data sensitif.
 * Fail-closed: payload sensitif, malformed, memiliki trailing garbage, root selain object,
 * atau terlalu besar ditolak sebelum masuk ledger.
 *
 * Menggunakan parser rekursif ketat RFC-8259 murni Kotlin (tanpa menambah dependency baru
 * dan tanpa bergantung pada `org.json` Android yang permisif serta tidak tersedia di pure JVM test).
 */
object AuditMetadataValidator {

    const val MAX_METADATA_BYTES: Int = 16_384
    const val MAX_REASON_LENGTH: Int = 1_000
    const val MAX_ACTOR_ID_LENGTH: Int = 128
    private const val MAX_JSON_DEPTH: Int = 32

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

    private val ZERO_WIDTH_OR_FORMAT_CHARS = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]")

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
        val validationError = StrictJsonObjectValidator(trimmed).validate()
        if (validationError != null) {
            return validationError
        }
        return DomainResult.Success(trimmed)
    }

    private fun isForbiddenKey(decodedKey: String): Boolean {
        val normalized = Normalizer.normalize(decodedKey, Normalizer.Form.NFKC)
            .replace(ZERO_WIDTH_OR_FORMAT_CHARS, "")
        val compact = normalized.lowercase().replace(Regex("[^a-z0-9]"), "")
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
        val segments = normalized
            .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2")
            .lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
        return segments.any { it in FORBIDDEN_KEY_SEGMENTS }
    }

    private fun containsForbiddenValuePattern(value: String): Boolean =
        FORBIDDEN_VALUE_PATTERNS.any { it.containsMatchIn(value) }

    private fun validationError(message: String, field: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))

    /**
     * Parser rekursif ketat sesuai tata bahasa RFC-8259:
     * - Root wajib berupa JSON object (`{ ... }`).
     * - Menolak trailing garbage, trailing comma, unquoted/single-quoted key, kontrol char mentah,
     *   escape sequence tidak sah, surrogate tidak berpasangan, angka tidak valid, dan nesting berlebih.
     * - Mendecode escape Unicode (`\uXXXX` & surrogate pair) lalu memeriksa setiap key dan string
     *   secara rekursif termasuk di dalam object bersarang dan array.
     */
    private class StrictJsonObjectValidator(private val input: String) {
        private var pos = 0

        fun validate(): DomainResult.Failure? {
            skipWhitespace()
            if (peek() != '{') {
                return validationError("metadata_json harus berupa objek JSON yang valid.", "metadataJson")
            }
            val objError = parseObject(depth = 1)
            if (objError != null) return objError
            skipWhitespace()
            if (pos != input.length) {
                return validationError("metadata_json memuat karakter tambahan tidak valid setelah objek JSON.", "metadataJson")
            }
            return null
        }

        private fun parseObject(depth: Int): DomainResult.Failure? {
            if (depth > MAX_JSON_DEPTH) {
                return validationError("metadata_json melebihi batas kedalaman objek bersarang.", "metadataJson")
            }
            if (!consume('{')) return malformedError()
            skipWhitespace()
            if (consume('}')) return null

            while (true) {
                skipWhitespace()
                if (peek() != '"') return malformedError()
                val decodedKey = parseString() ?: return malformedError()
                if (isForbiddenKey(decodedKey)) {
                    return validationError(
                        "metadata_json memuat field sensitif yang tidak diizinkan dalam audit.",
                        "metadataJson",
                    )
                }
                skipWhitespace()
                if (!consume(':')) return malformedError()
                skipWhitespace()
                val valueError = parseValue(depth)
                if (valueError != null) return valueError
                skipWhitespace()
                when {
                    consume(',') -> {
                        skipWhitespace()
                        if (peek() == '}') return malformedError()
                    }
                    consume('}') -> return null
                    else -> return malformedError()
                }
            }
        }

        private fun parseArray(depth: Int): DomainResult.Failure? {
            if (depth > MAX_JSON_DEPTH) {
                return validationError("metadata_json melebihi batas kedalaman array bersarang.", "metadataJson")
            }
            if (!consume('[')) return malformedError()
            skipWhitespace()
            if (consume(']')) return null

            while (true) {
                skipWhitespace()
                val valueError = parseValue(depth)
                if (valueError != null) return valueError
                skipWhitespace()
                when {
                    consume(',') -> {
                        skipWhitespace()
                        if (peek() == ']') return malformedError()
                    }
                    consume(']') -> return null
                    else -> return malformedError()
                }
            }
        }

        private fun parseValue(depth: Int): DomainResult.Failure? = when (peek()) {
            '{' -> parseObject(depth + 1)
            '[' -> parseArray(depth + 1)
            '"' -> {
                val decodedValue = parseString() ?: return malformedError()
                if (containsForbiddenValuePattern(decodedValue)) {
                    validationError(
                        "metadata_json memuat pola secret atau bukti sensitif yang dilarang.",
                        "metadataJson",
                    )
                } else {
                    null
                }
            }
            't' -> if (consumeLiteral("true")) null else malformedError()
            'f' -> if (consumeLiteral("false")) null else malformedError()
            'n' -> if (consumeLiteral("null")) null else malformedError()
            '-', in '0'..'9' -> if (parseNumber()) null else malformedError()
            else -> malformedError()
        }

        private fun parseString(): String? {
            if (!consume('"')) return null
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch.code in 0..0x1F -> return null // RFC-8259 melarang control char tanpa escape
                    ch == '\\' -> {
                        if (pos >= input.length) return null
                        val escaped = input[pos++]
                        when (escaped) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val unit = parseHex4() ?: return null
                                if (unit.isHighSurrogate()) {
                                    if (pos + 1 >= input.length || input[pos] != '\\' || input[pos + 1] != 'u') {
                                        return null
                                    }
                                    pos += 2
                                    val low = parseHex4() ?: return null
                                    if (!low.isLowSurrogate()) return null
                                    sb.append(unit)
                                    sb.append(low)
                                } else if (unit.isLowSurrogate()) {
                                    return null
                                } else {
                                    sb.append(unit)
                                }
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        private fun parseHex4(): Char? {
            if (pos + 4 > input.length) return null
            var code = 0
            repeat(4) {
                val digit = when (val c = input[pos++]) {
                    in '0'..'9' -> c - '0'
                    in 'a'..'f' -> c - 'a' + 10
                    in 'A'..'F' -> c - 'A' + 10
                    else -> return null
                }
                code = (code shl 4) or digit
            }
            return code.toChar()
        }

        private fun parseNumber(): Boolean {
            if (pos < input.length && input[pos] == '-') pos++
            if (pos >= input.length) return false

            when (input[pos]) {
                '0' -> pos++
                in '1'..'9' -> {
                    pos++
                    while (pos < input.length && input[pos] in '0'..'9') pos++
                }
                else -> return false
            }

            if (pos < input.length && input[pos] == '.') {
                pos++
                val fracStart = pos
                while (pos < input.length && input[pos] in '0'..'9') pos++
                if (pos == fracStart) return false
            }

            if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
                pos++
                if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
                val expStart = pos
                while (pos < input.length && input[pos] in '0'..'9') pos++
                if (pos == expStart) return false
            }
            return true
        }

        private fun skipWhitespace() {
            while (pos < input.length) {
                when (input[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        private fun peek(): Char? = if (pos < input.length) input[pos] else null

        private fun consume(expected: Char): Boolean {
            if (pos < input.length && input[pos] == expected) {
                pos++
                return true
            }
            return false
        }

        private fun consumeLiteral(literal: String): Boolean {
            if (input.startsWith(literal, pos)) {
                pos += literal.length
                return true
            }
            return false
        }

        private fun malformedError(): DomainResult.Failure =
            validationError("metadata_json harus berupa objek JSON yang valid.", "metadataJson")
    }
}
