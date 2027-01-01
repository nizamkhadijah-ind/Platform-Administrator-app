package com.sumberbarokah.adminapp.core.qr

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Codec Base45 ketat sesuai RFC 9285 untuk transport QR Request POS v3 (`POSQR3:`).
 *
 * Alfabet RFC 9285 mencakup 45 karakter termasuk spasi (`' '`, indeks 36):
 * `0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:`
 */
object Base45Codec {

    const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"

    private val DECODE_TABLE = IntArray(128) { -1 }.apply {
        ALPHABET.forEachIndexed { index, ch ->
            this[ch.code] = index
        }
    }

    fun isValidAlphabetString(value: String): Boolean {
        for (i in value.indices) {
            val code = value[i].code
            if (code >= DECODE_TABLE.size || DECODE_TABLE[code] < 0) {
                return false
            }
        }
        return true
    }

    fun encode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val outSize = (input.size / 2) * 3 + (input.size % 2) * 2
        val sb = StringBuilder(outSize)
        var i = 0
        while (i + 1 < input.size) {
            val n = ((input[i].toInt() and 0xFF) shl 8) or (input[i + 1].toInt() and 0xFF)
            val c = n % 45
            val d = (n / 45) % 45
            val e = n / 2_025
            sb.append(ALPHABET[c])
            sb.append(ALPHABET[d])
            sb.append(ALPHABET[e])
            i += 2
        }
        if (i < input.size) {
            val n = input[i].toInt() and 0xFF
            val c = n % 45
            val d = n / 45
            sb.append(ALPHABET[c])
            sb.append(ALPHABET[d])
        }
        return sb.toString()
    }

    fun decodeStrict(encoded: String): LengthPrefixedUtf8Codec.CodecResult<ByteArray> {
        if (encoded.isEmpty()) {
            return LengthPrefixedUtf8Codec.CodecResult.Failure("Payload Base45 QR POS v3 kosong.")
        }
        if (encoded.length > LengthPrefixedUtf8Codec.MAX_WIRE_LENGTH_CHARS) {
            return LengthPrefixedUtf8Codec.CodecResult.Failure("Ukuran payload Base45 melebihi batas aman.")
        }
        if (encoded.length % 3 == 1) {
            return LengthPrefixedUtf8Codec.CodecResult.Failure(
                "Panjang string Base45 tidak valid menurut RFC 9285.",
            )
        }

        val outSize = (encoded.length / 3) * 2 + if (encoded.length % 3 == 2) 1 else 0
        val out = ByteArray(outSize)
        var outIdx = 0
        var i = 0

        while (i + 2 < encoded.length) {
            val c = decodeChar(encoded[i])
                ?: return LengthPrefixedUtf8Codec.CodecResult.Failure(
                    "Karakter Base45 tidak valid pada posisi $i.",
                )
            val d = decodeChar(encoded[i + 1])
                ?: return LengthPrefixedUtf8Codec.CodecResult.Failure(
                    "Karakter Base45 tidak valid pada posisi ${i + 1}.",
                )
            val e = decodeChar(encoded[i + 2])
                ?: return LengthPrefixedUtf8Codec.CodecResult.Failure(
                    "Karakter Base45 tidak valid pada posisi ${i + 2}.",
                )
            val n = c + (45 * d) + (2_025 * e)
            if (n > 0xFFFF) {
                return LengthPrefixedUtf8Codec.CodecResult.Failure(
                    "Nilai 3-karakter Base45 melebihi batas 16-bit (RFC 9285).",
                )
            }
            out[outIdx++] = (n ushr 8).toByte()
            out[outIdx++] = (n and 0xFF).toByte()
            i += 3
        }

        if (i < encoded.length) {
            val c = decodeChar(encoded[i])
                ?: return LengthPrefixedUtf8Codec.CodecResult.Failure(
                    "Karakter Base45 tidak valid pada posisi $i.",
                )
            val d = decodeChar(encoded[i + 1])
                ?: return LengthPrefixedUtf8Codec.CodecResult.Failure(
                    "Karakter Base45 tidak valid pada posisi ${i + 1}.",
                )
            val n = c + (45 * d)
            if (n > 0xFF) {
                return LengthPrefixedUtf8Codec.CodecResult.Failure(
                    "Nilai 2-karakter Base45 melebihi batas 8-bit (RFC 9285).",
                )
            }
            out[outIdx] = n.toByte()
        }

        return LengthPrefixedUtf8Codec.CodecResult.Success(out)
    }

    private fun decodeChar(ch: Char): Int? {
        val code = ch.code
        if (code < 0 || code >= DECODE_TABLE.size) return null
        val value = DECODE_TABLE[code]
        return if (value >= 0) value else null
    }
}

/**
 * Codec dekompresi/kompresi ZLIB (RFC 1950 wrapper standar) untuk transport QR Request POS v3
 * dengan batas ketat maksimum 4.096 byte untuk mencegah zip-bomb.
 */
object ZlibTransportCodec {

    const val MAX_DECOMPRESSED_BYTES = 4_096

    fun compress(
        input: ByteArray,
        maxInputBytes: Int = MAX_DECOMPRESSED_BYTES,
        level: Int = Deflater.BEST_COMPRESSION,
    ): LengthPrefixedUtf8Codec.CodecResult<ByteArray> {
        if (input.isEmpty()) {
            return LengthPrefixedUtf8Codec.CodecResult.Failure("Input kompresi ZLIB kosong.")
        }
        if (maxInputBytes <= 0 || input.size > maxInputBytes) {
            return LengthPrefixedUtf8Codec.CodecResult.Failure(
                "Ukuran payload melebihi batas maksimum $maxInputBytes byte.",
            )
        }
        val deflater = Deflater(level, false)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(input.size)
            val buffer = ByteArray(1024)
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                if (count > 0) {
                    out.write(buffer, 0, count)
                } else if (!deflater.finished()) {
                    return LengthPrefixedUtf8Codec.CodecResult.Failure(
                        "Kompresi ZLIB gagal diselesaikan.",
                    )
                }
            }
            val compressed = out.toByteArray()
            if (compressed.size < 6) {
                return LengthPrefixedUtf8Codec.CodecResult.Failure("Keluaran stream ZLIB tidak valid.")
            }
            LengthPrefixedUtf8Codec.CodecResult.Success(compressed)
        } catch (ex: Exception) {
            LengthPrefixedUtf8Codec.CodecResult.Failure(
                ex.message ?: "Kompresi ZLIB gagal.",
            )
        } finally {
            deflater.end()
        }
    }

    fun decompressStrict(
        compressed: ByteArray,
        maxDecompressedBytes: Int = MAX_DECOMPRESSED_BYTES,
    ): LengthPrefixedUtf8Codec.CodecResult<ByteArray> = decompressStrict(
        compressed = compressed,
        maxDecompressedBytes = maxDecompressedBytes,
        inflaterFactory = { Inflater(false) },
    )

    internal fun decompressStrict(
        compressed: ByteArray,
        maxDecompressedBytes: Int,
        inflaterFactory: () -> Inflater,
    ): LengthPrefixedUtf8Codec.CodecResult<ByteArray> {
        if (compressed.isEmpty()) {
            return LengthPrefixedUtf8Codec.CodecResult.Failure("Stream ZLIB kosong.")
        }
        if (maxDecompressedBytes <= 0) {
            return LengthPrefixedUtf8Codec.CodecResult.Failure(
                "Batas ukuran dekompresi ZLIB harus lebih dari nol.",
            )
        }

        val inflater = inflaterFactory()
        return try {
            inflater.setInput(compressed)
            val out = ByteArrayOutputStream(minOf(compressed.size * 2, maxDecompressedBytes))
            val buffer = ByteArray(1024)
            var totalBytes = 0

            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count > 0) {
                    totalBytes += count
                    if (totalBytes > maxDecompressedBytes) {
                        return LengthPrefixedUtf8Codec.CodecResult.Failure(
                            "Hasil dekompresi ZLIB melebihi batas maksimum $maxDecompressedBytes byte.",
                        )
                    }
                    out.write(buffer, 0, count)
                } else {
                    if (inflater.finished()) {
                        break
                    }
                    if (inflater.needsInput()) {
                        return LengthPrefixedUtf8Codec.CodecResult.Failure(
                            "Stream ZLIB terpotong atau tidak lengkap.",
                        )
                    }
                    if (inflater.needsDictionary()) {
                        return LengthPrefixedUtf8Codec.CodecResult.Failure(
                            "Stream ZLIB memerlukan dictionary yang tidak didukung.",
                        )
                    }
                    return LengthPrefixedUtf8Codec.CodecResult.Failure(
                        "Dekompresi ZLIB berhenti tanpa kemajuan pada stream tidak valid.",
                    )
                }
            }

            if (inflater.remaining != 0 || inflater.bytesRead != compressed.size.toLong()) {
                return LengthPrefixedUtf8Codec.CodecResult.Failure(
                    "Ditemukan trailing data setelah akhir stream ZLIB.",
                )
            }

            val decompressed = out.toByteArray()
            if (decompressed.isEmpty()) {
                return LengthPrefixedUtf8Codec.CodecResult.Failure("Hasil dekompresi ZLIB kosong.")
            }

            LengthPrefixedUtf8Codec.CodecResult.Success(decompressed)
        } catch (_: DataFormatException) {
            LengthPrefixedUtf8Codec.CodecResult.Failure(
                "Data ZLIB rusak atau bukan stream ZLIB standar.",
            )
        } catch (ex: Exception) {
            LengthPrefixedUtf8Codec.CodecResult.Failure(
                ex.message ?: "Dekompresi ZLIB gagal.",
            )
        } finally {
            inflater.end()
        }
    }
}
