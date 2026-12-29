package com.sumberbarokah.adminapp.core.backup

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Spesifikasi dan parser ketat untuk binary envelope backup terenkripsi `SBADM-BKP` (T14).
 *
 * Seluruh header (dari byte 0 sampai `headerLength`) diautentikasi sebagai AAD AES-256-GCM.
 * Parser menolak header > 4 KiB, file > 512 MiB, magic/version/algoritma/parameter KDF tidak cocok,
 * field duplikat, panjang tidak konsisten, integer overflow, file terpotong, maupun trailing bytes
 * sebelum melakukan alokasi buffer besar atau dekripsi.
 */
object BackupEnvelope {

    val MAGIC_BYTES: ByteArray = "SBADM-BKP".toByteArray(StandardCharsets.US_ASCII)
    const val MAGIC_STRING: String = "SBADM-BKP"

    const val FORMAT_VERSION: Int = 1

    const val CIPHER_ID_AES_256_GCM: Int = 1
    const val CIPHER_SUITE_NAME: String = "AES-256-GCM"

    const val KDF_ID_ARGON2ID: Int = 1
    const val KDF_NAME: String = "ARGON2ID"
    const val ARGON2_VERSION_13: Int = 0x13

    // Parameter Argon2id tetap yang tidak boleh diturunkan atau dinegosiasikan.
    const val ARGON2_MEMORY_MIB: Int = 19
    const val ARGON2_MEMORY_KIB: Int = ARGON2_MEMORY_MIB * 1024 // 19.456 KiB
    const val ARGON2_ITERATIONS: Int = 2
    const val ARGON2_PARALLELISM: Int = 1
    const val ARGON2_OUTPUT_BYTES: Int = 32

    const val SALT_BYTES: Int = 16
    const val NONCE_BYTES: Int = 12
    const val GCM_TAG_BYTES: Int = 16

    const val MAX_HEADER_BYTES: Int = 4 * 1024 // 4 KiB
    const val MAX_FILE_BYTES: Long = 512L * 1024L * 1024L // 512 MiB

    // Prefix: 9 (magic) + 2 (version) + 4 (headerLength) = 15 byte
    const val PREFIX_BYTES: Int = 15

    // Fixed body dalam header sebelum bagian TLV:
    // 1(cipher) + 1(kdf) + 1(argonVer) + 4(mem) + 4(iter) + 4(par) + 2(keyLen) +
    // 1(saltLen) + 16(salt) + 1(nonceLen) + 12(nonce) + 1(tagLen) +
    // 8(createdAt) + 4(schemaVersion) + 8(ciphertextLength) + 2(tlvCount) = 70 byte
    const val FIXED_HEADER_END_OFFSET: Int = PREFIX_BYTES + 70 // 85 byte

    private const val TLV_TAG_BACKUP_ID: Int = 0x0001
    private const val TLV_TAG_APP_VERSION: Int = 0x0002

    private const val MAX_BACKUP_ID_BYTES: Int = 128
    private const val MAX_APP_VERSION_BYTES: Int = 64

    data class Header(
        val formatVersion: Int,
        val headerLength: Int,
        val cipherId: Int,
        val kdfId: Int,
        val argon2Version: Int,
        val memoryKiB: Int,
        val iterations: Int,
        val parallelism: Int,
        val derivedKeyLength: Int,
        val salt: ByteArray,
        val nonce: ByteArray,
        val tagLength: Int,
        val createdAtEpochMs: Long,
        val schemaVersion: Int,
        val ciphertextLength: Long,
        val backupId: String,
        val appVersion: String,
        val rawHeaderBytes: ByteArray,
    ) {
        val totalExpectedFileSize: Long
            get() = headerLength.toLong() + ciphertextLength + tagLength.toLong()

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Header) return false
            return formatVersion == other.formatVersion &&
                headerLength == other.headerLength &&
                cipherId == other.cipherId &&
                kdfId == other.kdfId &&
                argon2Version == other.argon2Version &&
                memoryKiB == other.memoryKiB &&
                iterations == other.iterations &&
                parallelism == other.parallelism &&
                derivedKeyLength == other.derivedKeyLength &&
                salt.contentEquals(other.salt) &&
                nonce.contentEquals(other.nonce) &&
                tagLength == other.tagLength &&
                createdAtEpochMs == other.createdAtEpochMs &&
                schemaVersion == other.schemaVersion &&
                ciphertextLength == other.ciphertextLength &&
                backupId == other.backupId &&
                appVersion == other.appVersion &&
                rawHeaderBytes.contentEquals(other.rawHeaderBytes)
        }

        override fun hashCode(): Int {
            var result = formatVersion
            result = 31 * result + headerLength
            result = 31 * result + cipherId
            result = 31 * result + kdfId
            result = 31 * result + argon2Version
            result = 31 * result + memoryKiB
            result = 31 * result + iterations
            result = 31 * result + parallelism
            result = 31 * result + derivedKeyLength
            result = 31 * result + salt.contentHashCode()
            result = 31 * result + nonce.contentHashCode()
            result = 31 * result + tagLength
            result = 31 * result + createdAtEpochMs.hashCode()
            result = 31 * result + schemaVersion
            result = 31 * result + ciphertextLength.hashCode()
            result = 31 * result + backupId.hashCode()
            result = 31 * result + appVersion.hashCode()
            result = 31 * result + rawHeaderBytes.contentHashCode()
            return result
        }
    }

    fun encodeHeader(
        backupId: String,
        createdAtEpochMs: Long,
        schemaVersion: Int,
        appVersion: String,
        salt: ByteArray,
        nonce: ByteArray,
        ciphertextLength: Long,
    ): DomainResult<Header> {
        val cleanBackupId = backupId.trim()
        val cleanAppVersion = appVersion.trim()
        if (cleanBackupId.isEmpty() || cleanAppVersion.isEmpty()) {
            return invalid("Metadata backup_id dan app_version wajib terisi.")
        }
        if (salt.size != SALT_BYTES || nonce.size != NONCE_BYTES) {
            return invalid("Panjang salt atau nonce tidak sesuai spesifikasi keamanan.")
        }
        if (createdAtEpochMs <= 0L || schemaVersion <= 0) {
            return invalid("Timestamp atau schema_version backup tidak valid.")
        }
        if (ciphertextLength < 0L) {
            return invalid("Panjang ciphertext tidak valid.")
        }

        val backupIdBytes = cleanBackupId.toByteArray(StandardCharsets.UTF_8)
        val appVersionBytes = cleanAppVersion.toByteArray(StandardCharsets.UTF_8)
        if (backupIdBytes.size > MAX_BACKUP_ID_BYTES || appVersionBytes.size > MAX_APP_VERSION_BYTES) {
            return invalid("Panjang metadata backup melebihi batas header.")
        }

        val headerLengthLong = FIXED_HEADER_END_OFFSET.toLong() +
            4L + backupIdBytes.size.toLong() +
            4L + appVersionBytes.size.toLong()
        if (headerLengthLong > MAX_HEADER_BYTES.toLong()) {
            return invalid("Header backup melebihi batas maksimum $MAX_HEADER_BYTES byte.")
        }
        val headerLength = headerLengthLong.toInt()
        if (headerLengthLong + ciphertextLength + GCM_TAG_BYTES.toLong() > MAX_FILE_BYTES) {
            return invalid("Ukuran backup melebihi batas maksimum 512 MiB.")
        }

        val buffer = ByteBuffer.allocate(headerLength).order(ByteOrder.BIG_ENDIAN)
        buffer.put(MAGIC_BYTES)
        buffer.putShort(FORMAT_VERSION.toShort())
        buffer.putInt(headerLength)

        buffer.put(CIPHER_ID_AES_256_GCM.toByte())
        buffer.put(KDF_ID_ARGON2ID.toByte())
        buffer.put(ARGON2_VERSION_13.toByte())
        buffer.putInt(ARGON2_MEMORY_KIB)
        buffer.putInt(ARGON2_ITERATIONS)
        buffer.putInt(ARGON2_PARALLELISM)
        buffer.putShort(ARGON2_OUTPUT_BYTES.toShort())
        buffer.put(SALT_BYTES.toByte())
        buffer.put(salt)
        buffer.put(NONCE_BYTES.toByte())
        buffer.put(nonce)
        buffer.put(GCM_TAG_BYTES.toByte())
        buffer.putLong(createdAtEpochMs)
        buffer.putInt(schemaVersion)
        buffer.putLong(ciphertextLength)
        buffer.putShort(2.toShort())

        buffer.putShort(TLV_TAG_BACKUP_ID.toShort())
        buffer.putShort(backupIdBytes.size.toShort())
        buffer.put(backupIdBytes)

        buffer.putShort(TLV_TAG_APP_VERSION.toShort())
        buffer.putShort(appVersionBytes.size.toShort())
        buffer.put(appVersionBytes)

        val rawBytes = buffer.array()
        return DomainResult.Success(
            Header(
                formatVersion = FORMAT_VERSION,
                headerLength = headerLength,
                cipherId = CIPHER_ID_AES_256_GCM,
                kdfId = KDF_ID_ARGON2ID,
                argon2Version = ARGON2_VERSION_13,
                memoryKiB = ARGON2_MEMORY_KIB,
                iterations = ARGON2_ITERATIONS,
                parallelism = ARGON2_PARALLELISM,
                derivedKeyLength = ARGON2_OUTPUT_BYTES,
                salt = salt.copyOf(),
                nonce = nonce.copyOf(),
                tagLength = GCM_TAG_BYTES,
                createdAtEpochMs = createdAtEpochMs,
                schemaVersion = schemaVersion,
                ciphertextLength = ciphertextLength,
                backupId = cleanBackupId,
                appVersion = cleanAppVersion,
                rawHeaderBytes = rawBytes,
            ),
        )
    }

    /**
     * Membaca dan memvalidasi header secara ketat dari awal stream sebelum membaca payload.
     * Stream berada tepat pada byte pertama ciphertext setelah method ini mengembalikan Success.
     */
    fun readAndValidateHeader(
        input: InputStream,
        knownFileSize: Long? = null,
    ): DomainResult<Header> {
        if (knownFileSize != null) {
            if (knownFileSize > MAX_FILE_BYTES) {
                return invalid("Ukuran file backup melebihi batas maksimum 512 MiB.")
            }
            if (knownFileSize < FIXED_HEADER_END_OFFSET.toLong() + GCM_TAG_BYTES.toLong()) {
                return invalid("File backup terlalu kecil atau terpotong.")
            }
        }

        val prefix = ByteArray(PREFIX_BYTES)
        if (!readExact(input, prefix)) {
            return invalid("File backup terpotong atau gagal membaca header awal.")
        }

        for (i in MAGIC_BYTES.indices) {
            if (prefix[i] != MAGIC_BYTES[i]) {
                return invalid("Format file backup tidak dikenal (magic header tidak valid).")
            }
        }

        val prefixBuf = ByteBuffer.wrap(prefix).order(ByteOrder.BIG_ENDIAN)
        prefixBuf.position(MAGIC_BYTES.size)
        val formatVersion = prefixBuf.short.toInt() and 0xFFFF
        if (formatVersion != FORMAT_VERSION) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.BACKUP_INCOMPATIBLE,
                    message = "Versi format envelope backup ($formatVersion) tidak didukung.",
                ),
            )
        }

        val rawHeaderLen = prefixBuf.int
        if (rawHeaderLen < FIXED_HEADER_END_OFFSET || rawHeaderLen > MAX_HEADER_BYTES) {
            return invalid("Panjang header backup ($rawHeaderLen byte) di luar batas aman (maksimum $MAX_HEADER_BYTES byte).")
        }
        if (knownFileSize != null && rawHeaderLen.toLong() + GCM_TAG_BYTES.toLong() > knownFileSize) {
            return invalid("Panjang header melebihi ukuran file backup.")
        }

        val rawHeader = ByteArray(rawHeaderLen)
        System.arraycopy(prefix, 0, rawHeader, 0, PREFIX_BYTES)
        if (!readExact(input, rawHeader, PREFIX_BYTES, rawHeaderLen - PREFIX_BYTES)) {
            return invalid("Header backup terpotong sebelum selesai dibaca.")
        }

        val buf = ByteBuffer.wrap(rawHeader).order(ByteOrder.BIG_ENDIAN)
        buf.position(PREFIX_BYTES)

        val cipherId = buf.get().toInt() and 0xFF
        if (cipherId != CIPHER_ID_AES_256_GCM) {
            return invalid("Algoritma enkripsi backup tidak didukung.")
        }
        val kdfId = buf.get().toInt() and 0xFF
        if (kdfId != KDF_ID_ARGON2ID) {
            return invalid("Algoritma KDF backup tidak didukung.")
        }
        val argon2Version = buf.get().toInt() and 0xFF
        if (argon2Version != ARGON2_VERSION_13) {
            return invalid("Versi Argon2id backup tidak didukung.")
        }

        val memoryKiB = buf.int
        val iterations = buf.int
        val parallelism = buf.int
        val derivedKeyLength = buf.short.toInt() and 0xFFFF

        if (memoryKiB != ARGON2_MEMORY_KIB ||
            iterations != ARGON2_ITERATIONS ||
            parallelism != ARGON2_PARALLELISM ||
            derivedKeyLength != ARGON2_OUTPUT_BYTES
        ) {
            return invalid("Parameter Argon2id backup tidak sesuai kebijakan keamanan tetap.")
        }

        val saltLength = buf.get().toInt() and 0xFF
        if (saltLength != SALT_BYTES) {
            return invalid("Panjang salt backup ($saltLength) tidak valid.")
        }
        val salt = ByteArray(SALT_BYTES)
        buf.get(salt)

        val nonceLength = buf.get().toInt() and 0xFF
        if (nonceLength != NONCE_BYTES) {
            return invalid("Panjang nonce AES-GCM ($nonceLength) tidak valid.")
        }
        val nonce = ByteArray(NONCE_BYTES)
        buf.get(nonce)

        val tagLength = buf.get().toInt() and 0xFF
        if (tagLength != GCM_TAG_BYTES) {
            return invalid("Panjang tag autentikasi AES-GCM ($tagLength) tidak valid.")
        }

        val createdAtEpochMs = buf.long
        if (createdAtEpochMs <= 0L) {
            return invalid("Timestamp pembuatan backup tidak valid.")
        }
        val schemaVersion = buf.int
        if (schemaVersion <= 0) {
            return invalid("Schema version di header backup tidak valid.")
        }

        val ciphertextLength = buf.long
        if (ciphertextLength <= 0L) {
            return invalid("Panjang ciphertext backup tidak valid.")
        }
        val totalExpectedSize = try {
            val withTag = Math.addExact(ciphertextLength, tagLength.toLong())
            Math.addExact(rawHeaderLen.toLong(), withTag)
        } catch (_: ArithmeticException) {
            return invalid("Ukuran payload backup menyebabkan integer overflow.")
        }
        if (totalExpectedSize > MAX_FILE_BYTES) {
            return invalid("Total ukuran backup melebihi batas maksimum 512 MiB.")
        }
        if (knownFileSize != null && totalExpectedSize != knownFileSize) {
            return invalid("Ukuran file backup tidak konsisten dengan panjang payload header.")
        }

        val tlvCount = buf.short.toInt() and 0xFFFF
        if (tlvCount < 2 || tlvCount > 16) {
            return invalid("Jumlah field metadata header backup tidak valid.")
        }

        val seenTags = HashSet<Int>(tlvCount)
        var backupId: String? = null
        var appVersion: String? = null

        for (index in 0 until tlvCount) {
            if (buf.remaining() < 4) {
                return invalid("Field metadata header terpotong.")
            }
            val tag = buf.short.toInt() and 0xFFFF
            val fieldLen = buf.short.toInt() and 0xFFFF
            if (!seenTags.add(tag)) {
                return invalid("Header backup memiliki field metadata duplikat.")
            }
            if (fieldLen <= 0 || buf.remaining() < fieldLen) {
                return invalid("Panjang field metadata header tidak konsisten.")
            }
            val valueBytes = ByteArray(fieldLen)
            buf.get(valueBytes)
            val decoded = decodeStrictUtf8(valueBytes)
                ?: return invalid("Encoding UTF-8 pada metadata header backup tidak valid.")

            when (tag) {
                TLV_TAG_BACKUP_ID -> {
                    if (fieldLen > MAX_BACKUP_ID_BYTES || decoded.isBlank()) {
                        return invalid("Field backup_id pada header tidak valid.")
                    }
                    backupId = decoded.trim()
                }
                TLV_TAG_APP_VERSION -> {
                    if (fieldLen > MAX_APP_VERSION_BYTES || decoded.isBlank()) {
                        return invalid("Field app_version pada header tidak valid.")
                    }
                    appVersion = decoded.trim()
                }
                else -> return invalid("Field metadata header tidak dikenal (tag 0x${tag.toString(16)}).")
            }
        }

        if (buf.remaining() != 0) {
            return invalid("Terdapat byte sisa tidak sah di dalam header backup.")
        }
        if (backupId == null || appVersion == null) {
            return invalid("Metadata wajib backup_id atau app_version hilang dari header.")
        }

        return DomainResult.Success(
            Header(
                formatVersion = formatVersion,
                headerLength = rawHeaderLen,
                cipherId = cipherId,
                kdfId = kdfId,
                argon2Version = argon2Version,
                memoryKiB = memoryKiB,
                iterations = iterations,
                parallelism = parallelism,
                derivedKeyLength = derivedKeyLength,
                salt = salt,
                nonce = nonce,
                tagLength = tagLength,
                createdAtEpochMs = createdAtEpochMs,
                schemaVersion = schemaVersion,
                ciphertextLength = ciphertextLength,
                backupId = backupId,
                appVersion = appVersion,
                rawHeaderBytes = rawHeader,
            ),
        )
    }

    private fun decodeStrictUtf8(bytes: ByteArray): String? = try {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: Throwable) {
        null
    }

    private fun readExact(
        input: InputStream,
        target: ByteArray,
        offset: Int = 0,
        length: Int = target.size,
    ): Boolean {
        var totalRead = 0
        while (totalRead < length) {
            val read = try {
                input.read(target, offset + totalRead, length - totalRead)
            } catch (_: EOFException) {
                return false
            }
            if (read < 0) return false
            totalRead += read
        }
        return true
    }

    private fun invalid(message: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.BACKUP_INVALID, message))
}
