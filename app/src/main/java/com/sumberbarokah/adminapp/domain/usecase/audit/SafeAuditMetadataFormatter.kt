package com.sumberbarokah.adminapp.domain.usecase.audit

import java.text.Normalizer

data class SanitizedAuditMetadataView(
    val beforeEntries: List<Pair<String, String>> = emptyList(),
    val afterEntries: List<Pair<String, String>> = emptyList(),
    val otherEntries: List<Pair<String, String>> = emptyList(),
    val isMalformed: Boolean = false,
    val hadRedactions: Boolean = false,
) {
    val hasBeforeAfter: Boolean get() = beforeEntries.isNotEmpty() || afterEntries.isNotEmpty()
    val isEmpty: Boolean get() = beforeEntries.isEmpty() && afterEntries.isEmpty() && otherEntries.isEmpty()
}

/**
 * Parser & sanitizer murni Kotlin untuk menampilkan metadata_json audit (termasuk before/after)
 * secara aman pada Audit UI.
 *
 * Defense-in-depth: walau AuditMetadataValidator menolak secret saat tulis, formatter ini tetap
 * menyamarkan field atau nilai sensitif apabila ditemukan saat baca/tampil.
 */
object SafeAuditMetadataFormatter {

    const val REDACTED_PLACEHOLDER = "[DISEMBUNYIKAN]"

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

    fun sanitizeText(raw: String?): String? {
        if (raw == null) return null
        return if (containsForbiddenValuePattern(raw)) {
            REDACTED_PLACEHOLDER
        } else {
            raw
        }
    }

    fun format(metadataJson: String?): SanitizedAuditMetadataView {
        val trimmed = metadataJson?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "{}") {
            return SanitizedAuditMetadataView()
        }

        val parsed = try {
            SimpleJsonReader(trimmed).parseObject()
        } catch (_: Throwable) {
            return SanitizedAuditMetadataView(isMalformed = true)
        } ?: return SanitizedAuditMetadataView(isMalformed = true)

        var redacted = false
        val beforeEntries = mutableListOf<Pair<String, String>>()
        val afterEntries = mutableListOf<Pair<String, String>>()
        val otherEntries = mutableListOf<Pair<String, String>>()

        fun sanitizeValue(key: String, value: Any?): String {
            if (isForbiddenKey(key)) {
                redacted = true
                return REDACTED_PLACEHOLDER
            }
            return when (value) {
                null -> "null"
                is String -> if (containsForbiddenValuePattern(value)) {
                    redacted = true
                    REDACTED_PLACEHOLDER
                } else {
                    value
                }
                is Map<*, *> -> {
                    val flat = value.entries.joinToString(", ") { (k, v) ->
                        val kStr = k?.toString().orEmpty()
                        "$kStr=${sanitizeValue(kStr, v)}"
                    }
                    "{$flat}"
                }
                is List<*> -> {
                    val flat = value.joinToString(", ") { elem ->
                        when (elem) {
                            is String -> if (containsForbiddenValuePattern(elem)) {
                                redacted = true
                                REDACTED_PLACEHOLDER
                            } else {
                                elem
                            }
                            is Map<*, *> -> sanitizeValue(key, elem)
                            else -> elem?.toString() ?: "null"
                        }
                    }
                    "[$flat]"
                }
                else -> value.toString()
            }
        }

        for ((rawKey, rawValue) in parsed) {
            when {
                rawKey == "before" && rawValue is Map<*, *> -> {
                    rawValue.forEach { (k, v) ->
                        val kStr = k?.toString().orEmpty()
                        beforeEntries += kStr to sanitizeValue(kStr, v)
                    }
                }
                rawKey == "after" && rawValue is Map<*, *> -> {
                    rawValue.forEach { (k, v) ->
                        val kStr = k?.toString().orEmpty()
                        afterEntries += kStr to sanitizeValue(kStr, v)
                    }
                }
                rawKey == "before" && rawValue == null -> {
                    // Snapshot sebelum pembuatan record baru (tidak ada nilai before).
                }
                rawKey.startsWith("before") && rawKey.length > 6 && rawKey[6].isUpperCase() -> {
                    val label = rawKey.removePrefix("before").replaceFirstChar { it.lowercaseChar() }
                    beforeEntries += label to sanitizeValue(rawKey, rawValue)
                }
                rawKey.startsWith("after") && rawKey.length > 5 && rawKey[5].isUpperCase() -> {
                    val label = rawKey.removePrefix("after").replaceFirstChar { it.lowercaseChar() }
                    afterEntries += label to sanitizeValue(rawKey, rawValue)
                }
                else -> {
                    otherEntries += rawKey to sanitizeValue(rawKey, rawValue)
                }
            }
        }

        return SanitizedAuditMetadataView(
            beforeEntries = beforeEntries,
            afterEntries = afterEntries,
            otherEntries = otherEntries,
            isMalformed = false,
            hadRedactions = redacted,
        )
    }

    /**
     * Mem-parse entitlement_snapshot_json pada license_records menjadi daftar key-value aman
     * tanpa bergantung pada org.json Android (murni Kotlin agar aman di unit test JVM).
     */
    fun parseKeyValueEntries(json: String?): List<Pair<String, String>> {
        val trimmed = json?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "{}") return emptyList()
        val parsed = try {
            SimpleJsonReader(trimmed).parseObject()
        } catch (_: Throwable) {
            return emptyList()
        } ?: return emptyList()
        return parsed.entries.map { (k, v) ->
            k to when {
                isForbiddenKey(k) -> REDACTED_PLACEHOLDER
                v is String && containsForbiddenValuePattern(v) -> REDACTED_PLACEHOLDER
                v == null -> "null"
                v is Map<*, *> -> v.entries.joinToString(", ") { (nk, nv) -> "$nk=$nv" }
                v is List<*> -> v.joinToString(", ") { it?.toString() ?: "null" }
                else -> v.toString()
            }
        }
    }

    fun isForbiddenKey(rawKey: String): Boolean {
        val normalized = Normalizer.normalize(rawKey, Normalizer.Form.NFKC)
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

    fun containsForbiddenValuePattern(value: String): Boolean =
        FORBIDDEN_VALUE_PATTERNS.any { it.containsMatchIn(value) }

    private class SimpleJsonReader(private val input: String) {
        private var pos = 0

        fun parseObject(): LinkedHashMap<String, Any?>? {
            skipWhitespace()
            if (!consume('{')) return null
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (consume('}')) return map
            while (pos < input.length) {
                skipWhitespace()
                val key = parseString() ?: return null
                skipWhitespace()
                if (!consume(':')) return null
                skipWhitespace()
                val value = parseValue(depth = 1)
                map[key] = value
                skipWhitespace()
                when {
                    consume(',') -> continue
                    consume('}') -> return map
                    else -> return null
                }
            }
            return null
        }

        private fun parseValue(depth: Int): Any? {
            if (depth > 16) return null
            skipWhitespace()
            return when (peek()) {
                '{' -> parseObjectNested(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> parseString() ?: error("invalid string")
                't' -> if (consumeLiteral("true")) true else error("invalid literal")
                'f' -> if (consumeLiteral("false")) false else error("invalid literal")
                'n' -> if (consumeLiteral("null")) null else error("invalid literal")
                '-', in '0'..'9' -> parseNumberToken()
                else -> error("invalid token")
            }
        }

        private fun parseObjectNested(depth: Int): LinkedHashMap<String, Any?> {
            if (!consume('{')) error("expected {")
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (consume('}')) return map
            while (pos < input.length) {
                skipWhitespace()
                val key = parseString() ?: error("expected key")
                skipWhitespace()
                if (!consume(':')) error("expected :")
                skipWhitespace()
                map[key] = parseValue(depth)
                skipWhitespace()
                when {
                    consume(',') -> continue
                    consume('}') -> return map
                    else -> error("expected , or }")
                }
            }
            error("unterminated object")
        }

        private fun parseArray(depth: Int): List<Any?> {
            if (!consume('[')) error("expected [")
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (consume(']')) return list
            while (pos < input.length) {
                skipWhitespace()
                list += parseValue(depth)
                skipWhitespace()
                when {
                    consume(',') -> continue
                    consume(']') -> return list
                    else -> error("expected , or ]")
                }
            }
            error("unterminated array")
        }

        private fun parseString(): String? {
            if (!consume('"')) return null
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) return null
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > input.length) return null
                                val code = input.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                                pos += 4
                                sb.append(code.toChar())
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        private fun parseNumberToken(): String {
            val start = pos
            if (pos < input.length && input[pos] == '-') pos++
            while (pos < input.length && input[pos] in "0123456789.eE+-") pos++
            return input.substring(start, pos)
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos] in " \t\r\n") pos++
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
    }
}
