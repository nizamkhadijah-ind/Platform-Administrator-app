package com.sumberbarokah.adminapp.core.security

import com.sumberbarokah.adminapp.core.backup.BackupCrypto
import com.sumberbarokah.adminapp.core.backup.BackupEnvelope
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Header publik terautentikasi (AAD) dari file cadangan kunci Administrator (`SBADM-KEY` v1).
 */
data class SigningKeyBackupHeader(
    val formatVersion: Int,
    val formatId: String,
    val keyId: String,
    val algorithm: String,
    val curve: String,
    val fingerprintSha256: String,
    val spkiBytes: ByteArray,
    val createdAtEpochMs: Long,
    val appVersion: String,
    val salt: ByteArray,
    val nonce: ByteArray,
    val ciphertextLength: Int,
    val rawHeaderBytes: ByteArray,
)

/**
 * Hasil dekripsi dan verifikasi penuh cadangan kunci (`SBADM-KEY` v1).
 *
 * Pemanggil WAJIB memanggil [clearSensitive] di blok `finally` segera setelah selesai memakai [pkcs8Bytes].
 */
class ValidatedKeyBackupPayload(
    val header: SigningKeyBackupHeader,
    internal val pkcs8Bytes: ByteArray,
) {
    fun clearSensitive() {
        pkcs8Bytes.fill(0)
    }
}

/**
 * Ringkasan non-rahasia cadangan kunci untuk pratinjau UI & audit (tidak pernah memuat private key).
 */
data class SigningKeyBackupPreview(
    val formatId: String,
    val formatVersion: Int,
    val keyId: String,
    val algorithm: String,
    val curve: String,
    val fingerprintSha256: String,
    val createdAtEpochMs: Long,
    val appVersion: String,
    val alreadyExistsLocally: Boolean,
    val activeKeyIdToReplace: String?,
) {
    val willReplaceDifferentActiveKey: Boolean
        get() = activeKeyIdToReplace != null && activeKeyIdToReplace != keyId
}

/**
 * Kriptografi envelope terpisah (`SBADM-KEY` v1) khusus cadangan & pemulihan
 * Administrator Signing Key ECDSA P-256.
 *
 * Menggunakan ulang parameter kuat dari `BackupCrypto` / `BackupEnvelope`:
 * - KDF: Argon2id (19 MiB, iterations=2, parallelism=1, output=32 byte, salt acak 16 byte).
 * - Cipher: AES-256-GCM (nonce acak 12 byte, tag 16 byte, seluruh raw header sebagai AAD).
 * - Payload terenkripsi memuat PKCS#8 plus duplikasi `key_id`, `fingerprint`, dan `spki` untuk
 *   deteksi mismatch tambahan setelah dekripsi.
 */
class SigningKeyBackupCrypto(
    private val backupCrypto: BackupCrypto,
    private val secureRandom: SecureRandom = SecureRandom(),
) {

    fun encryptKeyBackup(
        keyId: String,
        fingerprintSha256: String,
        spkiBytes: ByteArray,
        pkcs8Bytes: ByteArray,
        password: CharArray,
        appVersion: String,
        createdAtEpochMs: Long = System.currentTimeMillis(),
    ): DomainResult<ByteArray> {
        val cleanKeyId = keyId.trim()
        val cleanFp = fingerprintSha256.trim().lowercase()
        val cleanAppVersion = appVersion.trim().ifEmpty { "unknown" }

        if (password.size < BackupCrypto.MIN_BACKUP_PASSWORD_LENGTH || password.all { it.isWhitespace() }) {
            return backupInvalid("Password cadangan kunci minimal ${BackupCrypto.MIN_BACKUP_PASSWORD_LENGTH} karakter.")
        }
        if (!AdminKeyIdentity.DETERMINISTIC_KEY_ID_REGEX.matches(cleanKeyId) ||
            !AdminKeyIdentity.FINGERPRINT_SHA256_REGEX.matches(cleanFp)
        ) {
            return backupInvalid("Identitas atau fingerprint kunci tidak valid untuk dicadangkan.")
        }
        val ecPub = AdminKeyIdentity.decodeEcP256Spki(spkiBytes)
            ?: return backupInvalid("Public key SPKI bukan EC P-256 yang valid.")
        val canonicalSpki = ecPub.encoded
        val computedFp = AdminKeyIdentity.computeFingerprintSha256Hex(canonicalSpki)
        if (!AdminKeyIdentity.constantTimeHexEquals(computedFp, cleanFp) ||
            AdminKeyIdentity.deriveKeyId(computedFp) != cleanKeyId
        ) {
            return backupInvalid("Fingerprint atau key_id tidak sesuai dengan public key SPKI.")
        }

        var ecPriv: java.security.PrivateKey? = null
        val salt = ByteArray(BackupEnvelope.SALT_BYTES)
        val nonce = ByteArray(BackupEnvelope.NONCE_BYTES)
        var derivedKey: ByteArray? = null
        var payloadBytes: ByteArray? = null

        return try {
            val decodedPriv = AdminKeyIdentity.decodeEcP256Pkcs8(pkcs8Bytes)
                ?: return backupInvalid("Private key PKCS#8 bukan EC P-256 yang valid.")
            ecPriv = decodedPriv
            if (!AdminKeyIdentity.verifyKeyPairMatch(decodedPriv, ecPub)) {
                return backupInvalid("Private key dan public key tidak cocok saat uji tanda tangan.")
            }

            payloadBytes = encodePlaintextPayload(
                keyId = cleanKeyId,
                fingerprintSha256 = computedFp,
                spkiBytes = canonicalSpki,
                pkcs8Bytes = pkcs8Bytes,
            )

            secureRandom.nextBytes(salt)
            secureRandom.nextBytes(nonce)

            val rawHeaderBytes = encodeRawHeader(
                keyId = cleanKeyId,
                fingerprintSha256 = computedFp,
                spkiBytes = canonicalSpki,
                createdAtEpochMs = createdAtEpochMs,
                appVersion = cleanAppVersion,
                salt = salt,
                nonce = nonce,
                ciphertextLength = payloadBytes.size,
            )
            if (rawHeaderBytes.size > MAX_HEADER_BYTES) {
                return backupInvalid("Header cadangan kunci melebihi batas maksimum $MAX_HEADER_BYTES byte.")
            }

            derivedKey = backupCrypto.deriveArgon2idKey(password, salt)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(BackupEnvelope.GCM_TAG_BYTES * 8, nonce),
            )
            cipher.updateAAD(rawHeaderBytes)
            val ciphertextAndTag = cipher.doFinal(payloadBytes)

            val totalSize = rawHeaderBytes.size + ciphertextAndTag.size
            if (totalSize > MAX_FILE_BYTES) {
                return backupInvalid("Ukuran file cadangan kunci melebihi batas aman.")
            }

            val output = ByteArrayOutputStream(totalSize)
            output.write(rawHeaderBytes)
            output.write(ciphertextAndTag)
            DomainResult.Success(output.toByteArray())
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.STORAGE_FAILURE,
                    message = "Gagal mengenkripsi file cadangan kunci Administrator.",
                ),
            )
        } finally {
            payloadBytes?.fill(0)
            derivedKey?.fill(0)
            salt.fill(0)
            nonce.fill(0)
            AdminKeyIdentity.bestEffortDestroyPrivateKey(ecPriv)
        }
    }

    /**
     * Memvalidasi ukuran, magic, versi, parameter KDF, autentikasi AES-256-GCM + AAD,
     * duplikasi metadata, format PKCS#8 & SPKI EC P-256, kecocokan pasangan kunci lewat
     * random challenge sign & verify, serta recompute fingerprint dan `key_id`.
     */
    fun decryptAndValidateKeyBackup(
        backupBytes: ByteArray,
        password: CharArray,
    ): DomainResult<ValidatedKeyBackupPayload> {
        if (backupBytes.isEmpty()) {
            return backupInvalid("File cadangan kunci kosong.")
        }
        if (backupBytes.size > MAX_FILE_BYTES) {
            return backupInvalid("Ukuran file cadangan kunci melebihi batas maksimum 64 KiB.")
        }
        if (password.isEmpty()) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.VALIDATION_ERROR, "Password cadangan kunci wajib diisi.", "password"),
            )
        }

        val header = when (val parsed = parseAndValidateHeader(backupBytes)) {
            is DomainResult.Success -> parsed.value
            is DomainResult.Failure -> return parsed
        }

        val expectedEncryptedLength = header.ciphertextLength + BackupEnvelope.GCM_TAG_BYTES
        val expectedTotal = header.rawHeaderBytes.size + expectedEncryptedLength
        if (backupBytes.size != expectedTotal) {
            return backupInvalid("Ukuran file cadangan kunci tidak konsisten atau terdapat data tambahan.")
        }

        var derivedKey: ByteArray? = null
        var decryptedPayload: ByteArray? = null
        var pkcs8Bytes: ByteArray? = null
        var privRef: java.security.PrivateKey? = null
        var ownershipTransferred = false

        return try {
            derivedKey = backupCrypto.deriveArgon2idKey(password, header.salt)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(BackupEnvelope.GCM_TAG_BYTES * 8, header.nonce),
            )
            cipher.updateAAD(header.rawHeaderBytes)

            val encryptedOffset = header.rawHeaderBytes.size
            decryptedPayload = cipher.doFinal(backupBytes, encryptedOffset, expectedEncryptedLength)
            if (decryptedPayload.size != header.ciphertextLength) {
                return backupInvalid("Panjang payload cadangan kunci tidak cocok dengan header.")
            }

            val parsedPayload = decodePlaintextPayload(decryptedPayload)
                ?: return backupInvalid("Struktur isi cadangan kunci tidak valid atau rusak.")
            pkcs8Bytes = parsedPayload.pkcs8Bytes

            // Verifikasi kecocokan metadata terenkripsi vs header publik.
            if (parsedPayload.keyId != header.keyId ||
                !AdminKeyIdentity.constantTimeHexEquals(parsedPayload.fingerprintSha256, header.fingerprintSha256) ||
                !AdminKeyIdentity.constantTimeEquals(parsedPayload.spkiBytes, header.spkiBytes)
            ) {
                return backupInvalid("Metadata kunci di dalam file cadangan tidak cocok dengan header.")
            }

            // Recompute fingerprint dan key_id dari SPKI yang sudah diverifikasi.
            val ecPub = AdminKeyIdentity.decodeEcP256Spki(parsedPayload.spkiBytes)
                ?: return backupInvalid("Public key SPKI di dalam file cadangan bukan EC P-256 valid.")
            val canonicalSpki = ecPub.encoded
            val computedFp = AdminKeyIdentity.computeFingerprintSha256Hex(canonicalSpki)
            if (!AdminKeyIdentity.constantTimeHexEquals(computedFp, header.fingerprintSha256) ||
                !AdminKeyIdentity.constantTimeHexEquals(computedFp, parsedPayload.fingerprintSha256)
            ) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.BINDING_MISMATCH,
                        message = "Kode pengenal kunci (fingerprint SHA-256) tidak cocok dengan kunci publik di file cadangan.",
                    ),
                )
            }
            val recomputedKeyId = AdminKeyIdentity.deriveKeyId(computedFp)
            if (recomputedKeyId != header.keyId || recomputedKeyId != parsedPayload.keyId) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.BINDING_MISMATCH,
                        message = "ID kunci ($recomputedKeyId) tidak cocok dengan metadata file cadangan (${header.keyId}).",
                    ),
                )
            }

            // Verifikasi private key PKCS#8 dan buktikan berpasangan dengan SPKI via challenge signature.
            val ecPriv = AdminKeyIdentity.decodeEcP256Pkcs8(parsedPayload.pkcs8Bytes)
                ?: return backupInvalid("Kunci privat di dalam file cadangan bukan PKCS#8 EC P-256 yang valid.")
            privRef = ecPriv
            if (!AdminKeyIdentity.verifyKeyPairMatch(ecPriv, ecPub)) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.BINDING_MISMATCH,
                        message = "Kunci privat dan kunci publik di dalam file cadangan tidak saling berpasangan.",
                    ),
                )
            }

            ownershipTransferred = true
            DomainResult.Success(
                ValidatedKeyBackupPayload(
                    header = header.copy(spkiBytes = canonicalSpki),
                    pkcs8Bytes = parsedPayload.pkcs8Bytes,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: AEADBadTagException) {
            backupInvalid("Password salah atau file cadangan kunci telah diubah/rusak.")
        } catch (_: GeneralSecurityException) {
            backupInvalid("Autentikasi atau dekripsi file cadangan kunci gagal.")
        } catch (_: Throwable) {
            backupInvalid("File cadangan kunci tidak dapat dibaca atau formatnya tidak valid.")
        } finally {
            derivedKey?.fill(0)
            decryptedPayload?.fill(0)
            if (!ownershipTransferred) {
                pkcs8Bytes?.fill(0)
            }
            AdminKeyIdentity.bestEffortDestroyPrivateKey(privRef)
        }
    }

    private fun encodeRawHeader(
        keyId: String,
        fingerprintSha256: String,
        spkiBytes: ByteArray,
        createdAtEpochMs: Long,
        appVersion: String,
        salt: ByteArray,
        nonce: ByteArray,
        ciphertextLength: Int,
    ): ByteArray {
        val formatIdBytes = FORMAT_ID.toByteArray(StandardCharsets.US_ASCII)
        val keyIdBytes = keyId.toByteArray(StandardCharsets.UTF_8)
        val algBytes = AdminKeyIdentity.ALGORITHM.toByteArray(StandardCharsets.US_ASCII)
        val curveBytes = AdminKeyIdentity.JCA_CURVE_NAME.toByteArray(StandardCharsets.US_ASCII)
        val fpBytes = fingerprintSha256.toByteArray(StandardCharsets.US_ASCII)
        val appVerBytes = appVersion.toByteArray(StandardCharsets.UTF_8)

        val bodyBytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { dos ->
                // KDF & cipher metadata (strictly pinned, non-negotiable)
                dos.writeByte(BackupEnvelope.CIPHER_ID_AES_256_GCM)
                dos.writeByte(BackupEnvelope.KDF_ID_ARGON2ID)
                dos.writeByte(BackupEnvelope.ARGON2_VERSION_13)
                dos.writeInt(BackupEnvelope.ARGON2_MEMORY_KIB)
                dos.writeInt(BackupEnvelope.ARGON2_ITERATIONS)
                dos.writeInt(BackupEnvelope.ARGON2_PARALLELISM)
                dos.writeShort(BackupEnvelope.ARGON2_OUTPUT_BYTES)
                dos.writeByte(salt.size)
                dos.write(salt)
                dos.writeByte(nonce.size)
                dos.write(nonce)
                dos.writeByte(BackupEnvelope.GCM_TAG_BYTES)

                // Key identity metadata
                dos.writeLong(createdAtEpochMs)
                dos.writeInt(ciphertextLength)
                writeLenPrefixed(dos, formatIdBytes)
                writeLenPrefixed(dos, keyIdBytes)
                writeLenPrefixed(dos, algBytes)
                writeLenPrefixed(dos, curveBytes)
                writeLenPrefixed(dos, fpBytes)
                dos.writeShort(spkiBytes.size)
                dos.write(spkiBytes)
                writeLenPrefixed(dos, appVerBytes)
            }
            baos.toByteArray()
        }

        val totalHeaderLength = FILE_MAGIC.size + 2 + 4 + bodyBytes.size
        return ByteArrayOutputStream(totalHeaderLength).use { out ->
            DataOutputStream(out).use { dos ->
                dos.write(FILE_MAGIC)
                dos.writeShort(FORMAT_VERSION)
                dos.writeInt(totalHeaderLength)
                dos.write(bodyBytes)
            }
            out.toByteArray()
        }
    }

    private fun parseAndValidateHeader(fileBytes: ByteArray): DomainResult<SigningKeyBackupHeader> {
        val minPrefix = FILE_MAGIC.size + 2 + 4
        if (fileBytes.size < minPrefix + BackupEnvelope.GCM_TAG_BYTES) {
            return backupInvalid("File cadangan kunci terlalu kecil atau terpotong.")
        }
        return try {
            val prefixIn = DataInputStream(ByteArrayInputStream(fileBytes, 0, minPrefix))
            val magic = ByteArray(FILE_MAGIC.size)
            prefixIn.readFully(magic)
            if (!magic.contentEquals(FILE_MAGIC)) {
                return backupInvalid("Format file tidak dikenali sebagai cadangan kunci Administrator.")
            }
            val version = prefixIn.readUnsignedShort()
            if (version != FORMAT_VERSION) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.BACKUP_INCOMPATIBLE,
                        message = "Versi file cadangan kunci ($version) tidak didukung.",
                    ),
                )
            }
            val headerLength = prefixIn.readInt()
            if (headerLength < minPrefix || headerLength > MAX_HEADER_BYTES) {
                return backupInvalid("Ukuran header file cadangan kunci tidak valid.")
            }
            if (headerLength + BackupEnvelope.GCM_TAG_BYTES > fileBytes.size) {
                return backupInvalid("Header file cadangan kunci terpotong.")
            }

            val rawHeaderBytes = fileBytes.copyOfRange(0, headerLength)
            val bodyIn = DataInputStream(ByteArrayInputStream(rawHeaderBytes, minPrefix, headerLength - minPrefix))

            val cipherId = bodyIn.readUnsignedByte()
            val kdfId = bodyIn.readUnsignedByte()
            val argonVer = bodyIn.readUnsignedByte()
            val memoryKiB = bodyIn.readInt()
            val iterations = bodyIn.readInt()
            val parallelism = bodyIn.readInt()
            val derivedKeyLen = bodyIn.readUnsignedShort()

            if (cipherId != BackupEnvelope.CIPHER_ID_AES_256_GCM ||
                kdfId != BackupEnvelope.KDF_ID_ARGON2ID ||
                argonVer != BackupEnvelope.ARGON2_VERSION_13 ||
                memoryKiB != BackupEnvelope.ARGON2_MEMORY_KIB ||
                iterations != BackupEnvelope.ARGON2_ITERATIONS ||
                parallelism != BackupEnvelope.ARGON2_PARALLELISM ||
                derivedKeyLen != BackupEnvelope.ARGON2_OUTPUT_BYTES
            ) {
                return backupInvalid("Parameter keamanan file cadangan kunci tidak sesuai standar.")
            }

            val saltLen = bodyIn.readUnsignedByte()
            if (saltLen != BackupEnvelope.SALT_BYTES) return backupInvalid("Panjang salt cadangan kunci tidak valid.")
            val salt = ByteArray(saltLen)
            bodyIn.readFully(salt)

            val nonceLen = bodyIn.readUnsignedByte()
            if (nonceLen != BackupEnvelope.NONCE_BYTES) return backupInvalid("Panjang nonce cadangan kunci tidak valid.")
            val nonce = ByteArray(nonceLen)
            bodyIn.readFully(nonce)

            val tagLen = bodyIn.readUnsignedByte()
            if (tagLen != BackupEnvelope.GCM_TAG_BYTES) return backupInvalid("Panjang tag autentikasi tidak valid.")

            val createdAt = bodyIn.readLong()
            if (createdAt <= 0L) return backupInvalid("Waktu pembuatan cadangan kunci tidak valid.")

            val ciphertextLength = bodyIn.readInt()
            if (ciphertextLength <= 0 || ciphertextLength > MAX_FILE_BYTES) {
                return backupInvalid("Panjang isi terenkripsi cadangan kunci tidak valid.")
            }

            val formatId = readLenPrefixedString(bodyIn, maxLen = 64, ascii = true)
                ?: return backupInvalid("formatId cadangan kunci tidak valid.")
            if (formatId != FORMAT_ID) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.BACKUP_INCOMPATIBLE,
                        message = "Jenis file cadangan ($formatId) tidak didukung.",
                    ),
                )
            }

            val keyId = readLenPrefixedString(bodyIn, maxLen = 64, ascii = false)
                ?: return backupInvalid("key_id pada header cadangan kunci tidak valid.")
            if (!AdminKeyIdentity.DETERMINISTIC_KEY_ID_REGEX.matches(keyId)) {
                return backupInvalid("Format key_id pada cadangan kunci tidak valid.")
            }

            val algorithm = readLenPrefixedString(bodyIn, maxLen = 64, ascii = true)
                ?: return backupInvalid("Algoritma pada cadangan kunci tidak valid.")
            if (algorithm != AdminKeyIdentity.ALGORITHM) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.BACKUP_INCOMPATIBLE,
                        message = "Algoritma kunci ($algorithm) tidak didukung.",
                    ),
                )
            }

            val curve = readLenPrefixedString(bodyIn, maxLen = 32, ascii = true)
                ?: return backupInvalid("Kurva kriptografi pada cadangan kunci tidak valid.")
            if (curve != AdminKeyIdentity.JCA_CURVE_NAME) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.BACKUP_INCOMPATIBLE,
                        message = "Kurva kriptografi ($curve) tidak didukung.",
                    ),
                )
            }

            val fingerprint = readLenPrefixedString(bodyIn, maxLen = 64, ascii = true)
                ?: return backupInvalid("Fingerprint pada header cadangan kunci tidak valid.")
            if (!AdminKeyIdentity.FINGERPRINT_SHA256_REGEX.matches(fingerprint)) {
                return backupInvalid("Format fingerprint SHA-256 pada cadangan kunci tidak valid.")
            }

            val spkiLen = bodyIn.readUnsignedShort()
            if (spkiLen <= 0 || spkiLen > MAX_SPKI_BYTES) {
                return backupInvalid("Panjang kunci publik SPKI tidak valid.")
            }
            val spkiBytes = ByteArray(spkiLen)
            bodyIn.readFully(spkiBytes)

            val appVersion = readLenPrefixedString(bodyIn, maxLen = 64, ascii = false)
                ?: return backupInvalid("Versi aplikasi pada header cadangan kunci tidak valid.")

            if (bodyIn.available() != 0) {
                return backupInvalid("Terdapat byte tidak dikenal di dalam header cadangan kunci.")
            }

            DomainResult.Success(
                SigningKeyBackupHeader(
                    formatVersion = version,
                    formatId = formatId,
                    keyId = keyId,
                    algorithm = algorithm,
                    curve = curve,
                    fingerprintSha256 = fingerprint,
                    spkiBytes = spkiBytes,
                    createdAtEpochMs = createdAt,
                    appVersion = appVersion,
                    salt = salt,
                    nonce = nonce,
                    ciphertextLength = ciphertextLength,
                    rawHeaderBytes = rawHeaderBytes,
                ),
            )
        } catch (_: Throwable) {
            backupInvalid("Header file cadangan kunci rusak atau tidak lengkap.")
        }
    }

    private data class DecodedPayload(
        val keyId: String,
        val fingerprintSha256: String,
        val spkiBytes: ByteArray,
        val pkcs8Bytes: ByteArray,
    )

    private fun encodePlaintextPayload(
        keyId: String,
        fingerprintSha256: String,
        spkiBytes: ByteArray,
        pkcs8Bytes: ByteArray,
    ): ByteArray = ByteArrayOutputStream().use { baos ->
        DataOutputStream(baos).use { dos ->
            dos.write(PAYLOAD_MAGIC)
            writeLenPrefixed(dos, keyId.toByteArray(StandardCharsets.UTF_8))
            writeLenPrefixed(dos, fingerprintSha256.toByteArray(StandardCharsets.US_ASCII))
            dos.writeShort(spkiBytes.size)
            dos.write(spkiBytes)
            dos.writeShort(pkcs8Bytes.size)
            dos.write(pkcs8Bytes)
        }
        baos.toByteArray()
    }

    private fun decodePlaintextPayload(bytes: ByteArray): DecodedPayload? {
        return try {
            val dis = DataInputStream(ByteArrayInputStream(bytes))
            val magic = ByteArray(PAYLOAD_MAGIC.size)
            dis.readFully(magic)
            if (!magic.contentEquals(PAYLOAD_MAGIC)) return null

            val keyId = readLenPrefixedString(dis, maxLen = 64, ascii = false) ?: return null
            val fp = readLenPrefixedString(dis, maxLen = 64, ascii = true) ?: return null

            val spkiLen = dis.readUnsignedShort()
            if (spkiLen <= 0 || spkiLen > MAX_SPKI_BYTES) return null
            val spkiBytes = ByteArray(spkiLen)
            dis.readFully(spkiBytes)

            val pkcs8Len = dis.readUnsignedShort()
            if (pkcs8Len <= 0 || pkcs8Len > MAX_PKCS8_BYTES) return null
            val pkcs8Bytes = ByteArray(pkcs8Len)
            dis.readFully(pkcs8Bytes)

            if (dis.available() != 0) {
                pkcs8Bytes.fill(0)
                return null
            }

            DecodedPayload(
                keyId = keyId,
                fingerprintSha256 = fp,
                spkiBytes = spkiBytes,
                pkcs8Bytes = pkcs8Bytes,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeLenPrefixed(dos: DataOutputStream, data: ByteArray) {
        dos.writeShort(data.size)
        dos.write(data)
    }

    private fun readLenPrefixedString(dis: DataInputStream, maxLen: Int, ascii: Boolean): String? {
        val len = dis.readUnsignedShort()
        if (len <= 0 || len > maxLen || len > dis.available()) return null
        val bytes = ByteArray(len)
        dis.readFully(bytes)
        val charset = if (ascii) StandardCharsets.US_ASCII else StandardCharsets.UTF_8
        return String(bytes, charset)
    }

    private fun backupInvalid(message: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(code = DomainErrorCode.BACKUP_INVALID, message = message))

    companion object {
        const val FORMAT_ID: String = "ADMIN_SIGNING_KEY_BACKUP_V1"
        const val FORMAT_VERSION: Int = 1
        const val MAX_HEADER_BYTES: Int = 4 * 1024 // 4 KiB
        const val MAX_FILE_BYTES: Int = 64 * 1024 // 64 KiB
        const val FILE_EXTENSION: String = "sbkey"

        private val FILE_MAGIC = "SBADM-KEY".toByteArray(StandardCharsets.US_ASCII)
        private val PAYLOAD_MAGIC = "SKP1".toByteArray(StandardCharsets.US_ASCII)
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val MAX_SPKI_BYTES = 1024
        private const val MAX_PKCS8_BYTES = 2048
    }
}
