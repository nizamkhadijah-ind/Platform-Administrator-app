package com.sumberbarokah.adminapp.core.backup

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.CancellationException
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedBackupSummary(
    val header: BackupEnvelope.Header,
    val totalEncryptedBytes: Long,
    val integrityDigestSha256Hex: String,
    val saltBase64: String,
)

data class DecryptedBackupSummary(
    val header: BackupEnvelope.Header,
    val fileIntegrityDigestSha256Hex: String,
    val totalFileBytes: Long,
)

/**
 * Layanan kriptografi backup berbasis Argon2id (Bouncy Castle) dan AES-256-GCM.
 *
 * Parameter kriptografi dikunci secara ketat:
 * - Argon2id: memory 19 MiB (19.456 KiB), iterations 2, parallelism 1, output 32 byte, salt 16 byte.
 * - AES-256-GCM: nonce 12 byte baru per enkripsi, tag 16 byte, seluruh header sebagai AAD.
 * - Tidak pernah menyimpan password/derived key ke log/DB/file; seluruh buffer dibersihkan di finally.
 */
class BackupCrypto(
    private val secureRandom: SecureRandom = SecureRandom(),
) {

    fun validateNewPassword(
        password: CharArray,
        confirmation: CharArray,
    ): DomainResult<Unit> {
        if (password.isEmpty()) {
            return validationError("Password backup wajib diisi.", "password")
        }
        if (password.size < MIN_BACKUP_PASSWORD_LENGTH) {
            return validationError(
                "Password backup minimal $MIN_BACKUP_PASSWORD_LENGTH karakter.",
                "password",
            )
        }
        if (password.all { it.isWhitespace() }) {
            return validationError("Password backup tidak boleh hanya spasi.", "password")
        }
        if (confirmation.isEmpty()) {
            return validationError("Konfirmasi password backup wajib diisi.", "passwordConfirmation")
        }
        if (!constantTimeEquals(password, confirmation)) {
            return validationError("Password dan konfirmasi password tidak cocok.", "passwordConfirmation")
        }
        return DomainResult.Success(Unit)
    }

    fun deriveArgon2idKey(
        password: CharArray,
        salt: ByteArray,
    ): ByteArray {
        require(salt.size == BackupEnvelope.SALT_BYTES) {
            "Salt Argon2id wajib tepat ${BackupEnvelope.SALT_BYTES} byte."
        }
        val passwordBytes = charArrayToUtf8Bytes(password)
        val derivedKey = ByteArray(BackupEnvelope.ARGON2_OUTPUT_BYTES)
        return try {
            val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(BackupEnvelope.ARGON2_VERSION_13)
                .withMemoryAsKB(BackupEnvelope.ARGON2_MEMORY_KIB)
                .withIterations(BackupEnvelope.ARGON2_ITERATIONS)
                .withParallelism(BackupEnvelope.ARGON2_PARALLELISM)
                .withSalt(salt)
                .build()
            val generator = Argon2BytesGenerator()
            generator.init(params)
            generator.generateBytes(passwordBytes, derivedKey, 0, derivedKey.size)
            derivedKey
        } finally {
            passwordBytes.fill(0)
        }
    }

    fun encryptFile(
        plaintextFile: File,
        destinationStream: OutputStream,
        password: CharArray,
        backupId: String,
        createdAtEpochMs: Long,
        schemaVersion: Int,
        appVersion: String,
    ): DomainResult<EncryptedBackupSummary> {
        if (!plaintextFile.exists() || !plaintextFile.isFile) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.STORAGE_FAILURE, "Snapshot database sementara tidak ditemukan."),
            )
        }
        val plaintextLength = plaintextFile.length()
        if (plaintextLength <= 0L) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.STORAGE_FAILURE, "Snapshot database kosong dan tidak valid."),
            )
        }
        if (password.isEmpty()) {
            return validationError("Password backup wajib diisi.", "password")
        }

        val salt = ByteArray(BackupEnvelope.SALT_BYTES)
        val nonce = ByteArray(BackupEnvelope.NONCE_BYTES)
        secureRandom.nextBytes(salt)
        secureRandom.nextBytes(nonce)

        val headerResult = BackupEnvelope.encodeHeader(
            backupId = backupId,
            createdAtEpochMs = createdAtEpochMs,
            schemaVersion = schemaVersion,
            appVersion = appVersion,
            salt = salt,
            nonce = nonce,
            ciphertextLength = plaintextLength,
        )
        val header = when (headerResult) {
            is DomainResult.Success -> headerResult.value
            is DomainResult.Failure -> {
                salt.fill(0)
                nonce.fill(0)
                return headerResult
            }
        }

        var derivedKey: ByteArray? = null
        val ioBuffer = ByteArray(STREAM_BUFFER_BYTES)
        val digest = MessageDigest.getInstance("SHA-256")
        var totalWritten = 0L

        return try {
            derivedKey = deriveArgon2idKey(password, salt)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(BackupEnvelope.GCM_TAG_BYTES * 8, nonce),
            )
            cipher.updateAAD(header.rawHeaderBytes)

            destinationStream.write(header.rawHeaderBytes)
            digest.update(header.rawHeaderBytes)
            totalWritten += header.rawHeaderBytes.size.toLong()

            FileInputStream(plaintextFile).use { input ->
                while (true) {
                    val read = input.read(ioBuffer)
                    if (read <= 0) break
                    val encryptedChunk = cipher.update(ioBuffer, 0, read)
                    if (encryptedChunk != null && encryptedChunk.isNotEmpty()) {
                        destinationStream.write(encryptedChunk)
                        digest.update(encryptedChunk)
                        totalWritten += encryptedChunk.size.toLong()
                    }
                }
            }

            val finalBlock = cipher.doFinal()
            if (finalBlock != null && finalBlock.isNotEmpty()) {
                destinationStream.write(finalBlock)
                digest.update(finalBlock)
                totalWritten += finalBlock.size.toLong()
            }
            destinationStream.flush()

            if (totalWritten != header.totalExpectedFileSize) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.STORAGE_FAILURE,
                        "Ukuran output enkripsi backup tidak sesuai header.",
                    ),
                )
            }

            DomainResult.Success(
                EncryptedBackupSummary(
                    header = header,
                    totalEncryptedBytes = totalWritten,
                    integrityDigestSha256Hex = toHexLower(digest.digest()),
                    saltBase64 = Base64.getEncoder().encodeToString(salt),
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            DomainResult.Failure(
                DomainError(
                    DomainErrorCode.STORAGE_FAILURE,
                    "Gagal mengenkripsi atau menulis file backup ke penyimpanan tujuan.",
                ),
            )
        } finally {
            ioBuffer.fill(0)
            derivedKey?.fill(0)
            salt.fill(0)
            nonce.fill(0)
        }
    }

    /**
     * Memvalidasi header, menurunkan kunci Argon2id, memverifikasi tag AES-256-GCM + AAD,
     * dan mendekripsi ke `destinationPlaintextFile`. Jika gagal atau ada trailing bytes,
     * `destinationPlaintextFile` selalu dihapus sebelum return.
     */
    fun decryptAndVerifyStream(
        sourceStream: InputStream,
        knownFileSize: Long?,
        password: CharArray,
        destinationPlaintextFile: File,
    ): DomainResult<DecryptedBackupSummary> {
        if (password.isEmpty()) {
            return validationError("Password backup wajib diisi.", "password")
        }

        val buffered = BufferedInputStream(sourceStream, STREAM_BUFFER_BYTES)
        val header = when (val parsed = BackupEnvelope.readAndValidateHeader(buffered, knownFileSize)) {
            is DomainResult.Success -> parsed.value
            is DomainResult.Failure -> return parsed
        }

        var derivedKey: ByteArray? = null
        val ioBuffer = ByteArray(STREAM_BUFFER_BYTES)
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(header.rawHeaderBytes)

        var success = false
        return try {
            derivedKey = deriveArgon2idKey(password, header.salt)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(BackupEnvelope.GCM_TAG_BYTES * 8, header.nonce),
            )
            cipher.updateAAD(header.rawHeaderBytes)

            val expectedEncryptedBytes = header.ciphertextLength + header.tagLength.toLong()
            var remaining = expectedEncryptedBytes

            destinationPlaintextFile.parentFile?.mkdirs()
            FileOutputStream(destinationPlaintextFile).use { output ->
                while (remaining > 0L) {
                    val toRead = minOf(remaining, ioBuffer.size.toLong()).toInt()
                    val read = buffered.read(ioBuffer, 0, toRead)
                    if (read <= 0) {
                        return DomainResult.Failure(
                            DomainError(
                                DomainErrorCode.BACKUP_INVALID,
                                "File backup terpotong sebelum seluruh data terenkripsi selesai dibaca.",
                            ),
                        )
                    }
                    digest.update(ioBuffer, 0, read)
                    remaining -= read.toLong()
                    val decryptedChunk = cipher.update(ioBuffer, 0, read)
                    if (decryptedChunk != null && decryptedChunk.isNotEmpty()) {
                        output.write(decryptedChunk)
                    }
                }

                // Pastikan tidak ada trailing bytes setelah ciphertext + tag.
                val extraByte = buffered.read()
                if (extraByte != -1) {
                    return DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.BACKUP_INVALID,
                            "File backup mengandung data tambahan tidak sah di akhir file.",
                        ),
                    )
                }

                val finalPlaintext = cipher.doFinal()
                if (finalPlaintext != null && finalPlaintext.isNotEmpty()) {
                    output.write(finalPlaintext)
                }
                output.fd.sync()
            }

            if (destinationPlaintextFile.length() != header.ciphertextLength) {
                return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.BACKUP_INVALID,
                        "Ukuran plaintext hasil dekripsi tidak cocok dengan panjang pada header.",
                    ),
                )
            }

            success = true
            DomainResult.Success(
                DecryptedBackupSummary(
                    header = header,
                    fileIntegrityDigestSha256Hex = toHexLower(digest.digest()),
                    totalFileBytes = header.totalExpectedFileSize,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: AEADBadTagException) {
            DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BACKUP_INVALID,
                    "Password backup salah atau file/header telah dimodifikasi (autentikasi GCM gagal).",
                ),
            )
        } catch (_: GeneralSecurityException) {
            DomainResult.Failure(
                DomainError(
                    DomainErrorCode.BACKUP_INVALID,
                    "Dekripsi atau verifikasi integritas backup gagal.",
                ),
            )
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    DomainErrorCode.STORAGE_FAILURE,
                    "Gagal membaca atau memproses file backup dari penyimpanan.",
                ),
            )
        } finally {
            ioBuffer.fill(0)
            derivedKey?.fill(0)
            if (!success) {
                secureDeleteTempFile(destinationPlaintextFile)
            }
        }
    }

    private fun charArrayToUtf8Bytes(chars: CharArray): ByteArray {
        val byteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        val result = ByteArray(byteBuffer.remaining())
        byteBuffer.get(result)
        if (byteBuffer.hasArray()) {
            byteBuffer.array().fill(0)
        }
        return result
    }

    private fun constantTimeEquals(a: CharArray, b: CharArray): Boolean {
        val maxLen = maxOf(a.size, b.size)
        var diff = a.size xor b.size
        for (i in 0 until maxLen) {
            val ca = if (i < a.size) a[i].code else 0
            val cb = if (i < b.size) b[i].code else 0
            diff = diff or (ca xor cb)
        }
        return diff == 0
    }

    private fun validationError(message: String, field: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(DomainErrorCode.VALIDATION_ERROR, message, field))

    companion object {
        const val MIN_BACKUP_PASSWORD_LENGTH: Int = 8
        private const val STREAM_BUFFER_BYTES: Int = 64 * 1024
        private const val AES_GCM_TRANSFORMATION: String = "AES/GCM/NoPadding"

        fun zeroize(chars: CharArray?) {
            chars?.fill('\u0000')
        }

        fun zeroize(bytes: ByteArray?) {
            bytes?.fill(0)
        }

        fun secureDeleteTempFile(file: File?) {
            if (file == null) return
            deleteSingleFileSecurely(file)
            val name = file.name
            if (!name.endsWith("-wal") && !name.endsWith("-shm") && !name.endsWith("-journal")) {
                deleteSingleFileSecurely(File("${file.path}-wal"))
                deleteSingleFileSecurely(File("${file.path}-shm"))
                deleteSingleFileSecurely(File("${file.path}-journal"))
            }
        }

        private fun deleteSingleFileSecurely(file: File) {
            if (!file.exists()) return
            try {
                if (file.isFile && file.length() in 1L..MAX_WIPE_BYTES) {
                    val zeros = ByteArray(8192)
                    var remaining = file.length()
                    FileOutputStream(file, false).use { out ->
                        while (remaining > 0L) {
                            val chunk = minOf(remaining, zeros.size.toLong()).toInt()
                            out.write(zeros, 0, chunk)
                            remaining -= chunk.toLong()
                        }
                        out.fd.sync()
                    }
                }
            } catch (_: Throwable) {
                // Tetap lanjut menghapus file meski overwrite gagal.
            } finally {
                file.delete()
            }
        }

        fun sha256FileHex(file: File): String? {
            if (!file.exists() || !file.isFile) return null
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(STREAM_BUFFER_BYTES)
            return try {
                FileInputStream(file).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                toHexLower(digest.digest())
            } catch (_: Throwable) {
                null
            } finally {
                buffer.fill(0)
            }
        }

        fun sha256StreamHex(input: InputStream, maxBytes: Long = BackupEnvelope.MAX_FILE_BYTES): Pair<String, Long>? {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(STREAM_BUFFER_BYTES)
            var total = 0L
            return try {
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read.toLong()
                    if (total > maxBytes) return null
                    digest.update(buffer, 0, read)
                }
                toHexLower(digest.digest()) to total
            } catch (_: Throwable) {
                null
            } finally {
                buffer.fill(0)
            }
        }

        private fun toHexLower(bytes: ByteArray): String =
            bytes.joinToString(separator = "") { b -> "%02x".format(b) }

        private const val MAX_WIPE_BYTES: Long = 32L * 1024L * 1024L
    }
}
