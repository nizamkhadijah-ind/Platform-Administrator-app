package com.sumberbarokah.adminapp.core.qr

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Codec biner ketat untuk payload `<keyByteLength>:<key>=<valueByteLength>:<value>\n`
 * dan Base64URL tanpa padding. Seluruh validasi beroperasi langsung di level byte UTF-8
 * sebelum transformasi string atau trim apa pun.
 */
object LengthPrefixedUtf8Codec {

    const val MAX_WIRE_LENGTH_CHARS = 16 * 1024
    const val MAX_DECODED_BYTES = 12 * 1024
    const val MAX_FIELD_COUNT = 32
    const val MAX_KEY_BYTES = 128
    const val MAX_VALUE_BYTES = 4096

    data class RawField(
        val key: String,
        val value: String,
    )

    sealed interface CodecResult<out T> {
        data class Success<T>(val value: T) : CodecResult<T>
        data class Failure(val reason: String) : CodecResult<Nothing>
    }

    fun decodeStrictUnpaddedBase64Url(
        rawPayload: String,
        maxDecodedBytes: Int = MAX_DECODED_BYTES,
    ): CodecResult<ByteArray> {
        if (rawPayload.isEmpty()) {
            return CodecResult.Failure("Payload Base64URL kosong.")
        }
        if (rawPayload.length > MAX_WIRE_LENGTH_CHARS) {
            return CodecResult.Failure("Ukuran payload Base64URL melebihi batas aman.")
        }
        if (rawPayload.length % 4 == 1) {
            return CodecResult.Failure("Panjang Base64URL tidak valid.")
        }
        for (ch in rawPayload) {
            val validChar = (ch in 'A'..'Z') || (ch in 'a'..'z') || (ch in '0'..'9') || ch == '-' || ch == '_'
            if (!validChar) {
                return CodecResult.Failure("Payload memuat karakter non-Base64URL atau padding terlarang.")
            }
        }
        val decoded = try {
            Base64.getUrlDecoder().decode(rawPayload)
        } catch (_: IllegalArgumentException) {
            return CodecResult.Failure("Encoding Base64URL rusak.")
        }
        if (decoded.size > maxDecodedBytes) {
            return CodecResult.Failure("Ukuran payload terdekode melebihi batas aman ($maxDecodedBytes byte).")
        }
        // Verifikasi kanonis tanpa padding & tanpa bit sisa non-nol.
        val canonicalReencoded = Base64.getUrlEncoder().withoutPadding().encodeToString(decoded)
        if (canonicalReencoded != rawPayload) {
            return CodecResult.Failure("Payload Base64URL tidak kanonis.")
        }
        return CodecResult.Success(decoded)
    }

    fun encodeStrictUnpaddedBase64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun decodeOrderedFields(payloadBytes: ByteArray): CodecResult<List<RawField>> {
        if (payloadBytes.isEmpty()) {
            return CodecResult.Failure("Payload terdekode kosong.")
        }
        if (payloadBytes.size > MAX_DECODED_BYTES) {
            return CodecResult.Failure("Ukuran payload melebihi batas aman.")
        }

        val fields = mutableListOf<RawField>()
        var cursor = 0

        while (cursor < payloadBytes.size) {
            if (fields.size >= MAX_FIELD_COUNT) {
                return CodecResult.Failure("Jumlah field melebihi batas aman.")
            }

            val keyLenParsed = readNonNegativeLengthPrefix(
                bytes = payloadBytes,
                start = cursor,
                expectedDelimiter = ':'.code.toByte(),
                allowZero = false,
                maxLen = MAX_KEY_BYTES,
            ) ?: return CodecResult.Failure("Panjang byte key tidak valid.")
            val keyLen = keyLenParsed.length
            val keyStart = keyLenParsed.nextIndex
            if (keyStart + keyLen > payloadBytes.size) {
                return CodecResult.Failure("Payload terpotong di tengah key.")
            }

            val key = decodeStrictUtf8(payloadBytes, keyStart, keyLen)
                ?: return CodecResult.Failure("Key memuat urutan byte UTF-8 yang rusak.")
            cursor = keyStart + keyLen

            if (cursor >= payloadBytes.size || payloadBytes[cursor] != '='.code.toByte()) {
                return CodecResult.Failure("Delimiter '=' setelah key tidak ditemukan.")
            }
            cursor++

            val valLenParsed = readNonNegativeLengthPrefix(
                bytes = payloadBytes,
                start = cursor,
                expectedDelimiter = ':'.code.toByte(),
                allowZero = true,
                maxLen = MAX_VALUE_BYTES,
            ) ?: return CodecResult.Failure("Panjang byte value tidak valid.")
            val valLen = valLenParsed.length
            val valStart = valLenParsed.nextIndex
            if (valStart + valLen > payloadBytes.size) {
                return CodecResult.Failure("Payload terpotong di tengah value.")
            }

            val value = decodeStrictUtf8(payloadBytes, valStart, valLen)
                ?: return CodecResult.Failure("Value memuat urutan byte UTF-8 yang rusak.")
            cursor = valStart + valLen

            if (cursor >= payloadBytes.size || payloadBytes[cursor] != '\n'.code.toByte()) {
                return CodecResult.Failure("Delimiter newline '\\n' setelah value tidak ditemukan.")
            }
            cursor++

            fields += RawField(key = key, value = value)
        }

        if (cursor != payloadBytes.size) {
            return CodecResult.Failure("Terdapat byte sisa di akhir payload.")
        }

        return CodecResult.Success(fields)
    }

    fun encodeOrderedFields(fields: List<Pair<String, String>>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        for ((key, value) in fields) {
            val keyBytes = key.toByteArray(StandardCharsets.UTF_8)
            val valBytes = value.toByteArray(StandardCharsets.UTF_8)
            out.write("${keyBytes.size}:".toByteArray(StandardCharsets.US_ASCII))
            out.write(keyBytes)
            out.write('='.code)
            out.write("${valBytes.size}:".toByteArray(StandardCharsets.US_ASCII))
            out.write(valBytes)
            out.write('\n'.code)
        }
        return out.toByteArray()
    }

    fun encodeWire(prefix: String, fields: List<Pair<String, String>>): String =
        prefix + encodeStrictUnpaddedBase64Url(encodeOrderedFields(fields))

    private data class ParsedLength(val length: Int, val nextIndex: Int)

    private fun readNonNegativeLengthPrefix(
        bytes: ByteArray,
        start: Int,
        expectedDelimiter: Byte,
        allowZero: Boolean,
        maxLen: Int,
    ): ParsedLength? {
        var i = start
        var digitCount = 0
        var value = 0L
        var firstDigit = -1

        while (i < bytes.size) {
            val b = bytes[i]
            if (b == expectedDelimiter) {
                if (digitCount == 0) return null
                if (!allowZero && value == 0L) return null
                if (digitCount > 1 && firstDigit == 0) return null
                if (value > maxLen) return null
                return ParsedLength(length = value.toInt(), nextIndex = i + 1)
            }
            if (b < '0'.code.toByte() || b > '9'.code.toByte()) {
                return null
            }
            val digit = b.toInt() - '0'.code
            if (digitCount == 0) firstDigit = digit
            value = value * 10L + digit
            if (value > maxLen) return null
            digitCount++
            i++
        }
        return null
    }

    private fun decodeStrictUtf8(bytes: ByteArray, start: Int, length: Int): String? {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes, start, length)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}
