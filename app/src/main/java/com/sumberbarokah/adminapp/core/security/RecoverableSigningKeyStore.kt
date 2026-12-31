package com.sumberbarokah.adminapp.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.Properties
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

data class WrappedKeyPayload(
    val iv: ByteArray,
    val ciphertext: ByteArray,
)

/**
 * Abstraksi pembungkusan AES-256-GCM lokal agar kunci pembungkus di Android Keystore
 * dapat diuji secara nyata di JVM/Robolectric tanpa mem-mock kriptografi.
 */
interface LocalKeyWrappingCipher {
    fun wrap(plaintext: ByteArray, aad: ByteArray): WrappedKeyPayload
    fun unwrap(payload: WrappedKeyPayload, aad: ByteArray): ByteArray
}

@Singleton
class AndroidKeystoreKeyWrappingCipher @Inject constructor() : LocalKeyWrappingCipher {

    private fun getOrCreateWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(WRAPPING_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            WRAPPING_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(AES_KEY_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun wrap(plaintext: ByteArray, aad: ByteArray): WrappedKeyPayload {
        val key = getOrCreateWrappingKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plaintext)
        return WrappedKeyPayload(iv = cipher.iv.copyOf(), ciphertext = ciphertext)
    }

    override fun unwrap(payload: WrappedKeyPayload, aad: ByteArray): ByteArray {
        val key = getOrCreateWrappingKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, payload.iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(payload.ciphertext)
    }

    companion object {
        const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val WRAPPING_KEY_ALIAS = "admin_signing_wrapper_v1"
        private const val AES_KEY_BITS = 256
        private const val GCM_TAG_BITS = 128
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/**
 * Penyimpanan lokal terenkripsi untuk Administrator Signing Key yang dapat dipulihkan.
 *
 * Ketentuan keamanan:
 * - Private key PKCS#8 selalu dibungkus AES-256-GCM menggunakan kunci pembungkus Android Keystore.
 * - Disimpan sebagai file biner berversi di internal app storage (bukan Room, DataStore, SharedPreferences).
 * - Tidak pernah menyimpan atau mencatat private key plaintext ke disk, audit, atau log.
 * - Saat signing atau ekspor cadangan terenkripsi, PKCS#8 hanya didekripsi sementara di memori dan
 *   selalu di-zeroize di blok `finally`.
 * - Tidak pernah menghapus atau menimpa alias legacy `admin_signing_*` di Android Keystore.
 */
@Singleton
class RecoverableSigningKeyStore internal constructor(
    private val storageDir: File,
    private val wrappingCipher: LocalKeyWrappingCipher,
    private val clockEpochMs: () -> Long,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        wrappingCipher: LocalKeyWrappingCipher,
    ) : this(
        storageDir = File(context.filesDir, STORAGE_DIR_NAME),
        wrappingCipher = wrappingCipher,
        clockEpochMs = System::currentTimeMillis,
    )

    private data class StoredKeyRecord(
        val formatVersion: Int,
        val keyId: String,
        val fingerprintSha256: String,
        val spkiBytes: ByteArray,
        val iv: ByteArray,
        val ciphertext: ByteArray,
        val aadBytes: ByteArray,
        val createdAtEpochMs: Long,
    )

    private val ioLock = Any()

    fun generateAndStore(): DomainResult<KeyCreationResult> {
        var pkcs8Bytes: ByteArray? = null
        var privateKeyRef: PrivateKey? = null
        return try {
            val generator = KeyPairGenerator.getInstance("EC")
            generator.initialize(ECGenParameterSpec(AdminKeyIdentity.JCA_CURVE_NAME))
            val keyPair = generator.generateKeyPair()
            privateKeyRef = keyPair.private
            val spkiBytes = keyPair.public.encoded
            val ecPub = AdminKeyIdentity.decodeEcP256Spki(spkiBytes)
                ?: return failure(DomainErrorCode.SIGNING_UNAVAILABLE, "Public key hasil generate bukan EC P-256 valid.")
            val canonicalSpki = ecPub.encoded
            val fingerprint = AdminKeyIdentity.computeFingerprintSha256Hex(canonicalSpki)
            val keyId = AdminKeyIdentity.deriveKeyId(fingerprint)
            val rawPkcs8 = keyPair.private.encoded
                ?: return failure(DomainErrorCode.SIGNING_UNAVAILABLE, "Private key PKCS#8 tidak tersedia dari provider.")
            pkcs8Bytes = rawPkcs8

            if (!AdminKeyIdentity.verifyKeyPairMatch(keyPair.private, ecPub)) {
                return failure(DomainErrorCode.SIGNING_UNAVAILABLE, "Verifikasi pasangan kunci EC P-256 gagal.")
            }

            synchronized(ioLock) {
                val targetFile = safeKeyFile(keyId)
                    ?: return failure(DomainErrorCode.VALIDATION_ERROR, "Identitas kunci tidak valid.")
                if (targetFile.exists()) {
                    return failure(
                        DomainErrorCode.CONFLICT,
                        "Kunci dengan identitas $keyId sudah ada pada penyimpanan lokal.",
                    )
                }
                val now = clockEpochMs()
                writeWrappedKeyAtomically(
                    targetFile = targetFile,
                    keyId = keyId,
                    fingerprintSha256 = fingerprint,
                    spkiBytes = canonicalSpki,
                    pkcs8Bytes = pkcs8Bytes,
                    createdAtEpochMs = now,
                )
                DomainResult.Success(
                    KeyCreationResult(
                        keyId = keyId,
                        keystoreAlias = AdminKeyIdentity.recoverableAliasFor(keyId),
                        publicKeyPem = AdminKeyIdentity.encodePublicKeyPem(canonicalSpki),
                        publicKeyFingerprint = fingerprint,
                        algorithm = AdminKeyIdentity.ALGORITHM,
                        validFrom = now,
                    ),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Gagal membuat atau membungkus signing key recoverable pada perangkat.",
            )
        } finally {
            pkcs8Bytes?.fill(0)
            AdminKeyIdentity.bestEffortDestroyPrivateKey(privateKeyRef)
        }
    }

    /**
     * Menyimpan kembali key pair yang telah lolos seluruh tahap validasi pemulihan.
     * Menolak menimpa file bila `keyId` sama namun fingerprint berbeda.
     */
    fun storeRecoveredKey(
        keyId: String,
        spkiBytes: ByteArray,
        fingerprintSha256: String,
        pkcs8Bytes: ByteArray,
        createdAtEpochMs: Long = clockEpochMs(),
    ): DomainResult<KeyCreationResult> {
        val cleanKeyId = keyId.trim()
        val cleanFp = fingerprintSha256.trim().lowercase()
        if (!AdminKeyIdentity.DETERMINISTIC_KEY_ID_REGEX.matches(cleanKeyId) ||
            !AdminKeyIdentity.FINGERPRINT_SHA256_REGEX.matches(cleanFp)
        ) {
            return failure(DomainErrorCode.VALIDATION_ERROR, "Metadata identitas kunci pemulihan tidak valid.")
        }

        val ecPub = AdminKeyIdentity.decodeEcP256Spki(spkiBytes)
            ?: return failure(DomainErrorCode.VALIDATION_ERROR, "Public key SPKI pemulihan bukan EC P-256 valid.")
        val canonicalSpki = ecPub.encoded
        val computedFp = AdminKeyIdentity.computeFingerprintSha256Hex(canonicalSpki)
        if (!AdminKeyIdentity.constantTimeHexEquals(computedFp, cleanFp)) {
            return failure(DomainErrorCode.BINDING_MISMATCH, "Fingerprint SHA-256 tidak cocok dengan public key SPKI.")
        }
        if (AdminKeyIdentity.deriveKeyId(computedFp) != cleanKeyId) {
            return failure(DomainErrorCode.BINDING_MISMATCH, "key_id tidak cocok dengan hash SHA-256 public key SPKI.")
        }

        var privateKeyRef: PrivateKey? = null
        return try {
            val ecPriv = AdminKeyIdentity.decodeEcP256Pkcs8(pkcs8Bytes)
                ?: return failure(DomainErrorCode.VALIDATION_ERROR, "Private key PKCS#8 bukan EC P-256 valid.")
            privateKeyRef = ecPriv
            if (!AdminKeyIdentity.verifyKeyPairMatch(ecPriv, ecPub)) {
                return failure(DomainErrorCode.BINDING_MISMATCH, "Private key dan public key pemulihan tidak berpasangan.")
            }

            synchronized(ioLock) {
                val targetFile = safeKeyFile(cleanKeyId)
                    ?: return failure(DomainErrorCode.VALIDATION_ERROR, "Identitas kunci tidak valid.")
                if (targetFile.exists()) {
                    val existing = readRecord(cleanKeyId)
                        ?: return failure(
                            DomainErrorCode.CONFLICT,
                            "File kunci $cleanKeyId sudah ada namun tidak dapat dibaca; penyimpanan ditolak.",
                        )
                    if (!AdminKeyIdentity.constantTimeHexEquals(existing.fingerprintSha256, computedFp) ||
                        !AdminKeyIdentity.constantTimeEquals(existing.spkiBytes, canonicalSpki)
                    ) {
                        return failure(
                            DomainErrorCode.CONFLICT,
                            "Kunci lokal $cleanKeyId memiliki material kriptografi berbeda dan tidak boleh ditimpa.",
                        )
                    }
                    return DomainResult.Success(
                        KeyCreationResult(
                            keyId = cleanKeyId,
                            keystoreAlias = AdminKeyIdentity.recoverableAliasFor(cleanKeyId),
                            publicKeyPem = AdminKeyIdentity.encodePublicKeyPem(canonicalSpki),
                            publicKeyFingerprint = computedFp,
                            algorithm = AdminKeyIdentity.ALGORITHM,
                            validFrom = existing.createdAtEpochMs,
                        ),
                    )
                }

                writeWrappedKeyAtomically(
                    targetFile = targetFile,
                    keyId = cleanKeyId,
                    fingerprintSha256 = computedFp,
                    spkiBytes = canonicalSpki,
                    pkcs8Bytes = pkcs8Bytes,
                    createdAtEpochMs = createdAtEpochMs,
                )
                DomainResult.Success(
                    KeyCreationResult(
                        keyId = cleanKeyId,
                        keystoreAlias = AdminKeyIdentity.recoverableAliasFor(cleanKeyId),
                        publicKeyPem = AdminKeyIdentity.encodePublicKeyPem(canonicalSpki),
                        publicKeyFingerprint = computedFp,
                        algorithm = AdminKeyIdentity.ALGORITHM,
                        validFrom = createdAtEpochMs,
                    ),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            failure(DomainErrorCode.STORAGE_FAILURE, "Gagal menyimpan signing key terenkripsi ke penyimpanan lokal.")
        } finally {
            AdminKeyIdentity.bestEffortDestroyPrivateKey(privateKeyRef)
        }
    }

    fun hasKey(keyId: String): Boolean {
        val cleanKeyId = keyId.trim()
        if (!AdminKeyIdentity.DETERMINISTIC_KEY_ID_REGEX.matches(cleanKeyId)) return false
        return synchronized(ioLock) {
            val file = safeKeyFile(cleanKeyId) ?: return false
            file.exists() && file.isFile && readRecord(cleanKeyId) != null
        }
    }

    fun isAliasAvailable(alias: String): Boolean {
        if (!AdminKeyIdentity.isRecoverableAlias(alias)) return false
        val keyId = alias.removePrefix(AdminKeyIdentity.RECOVERABLE_ALIAS_PREFIX)
        return hasKey(keyId)
    }

    fun getLatestPublicKeyMetadata(): PublicKeyExport? = synchronized(ioLock) {
        if (!storageDir.exists() || !storageDir.isDirectory) return null
        val files = storageDir.listFiles { f -> f.isFile && f.name.endsWith(KEY_FILE_SUFFIX) } ?: return null
        var best: StoredKeyRecord? = null
        for (file in files) {
            val keyId = file.name.removeSuffix(KEY_FILE_SUFFIX)
            val rec = readRecord(keyId) ?: continue
            if (best == null || rec.createdAtEpochMs >= best.createdAtEpochMs) {
                best = rec
            }
        }
        best?.let {
            PublicKeyExport(
                keyId = it.keyId,
                publicKeyPem = AdminKeyIdentity.encodePublicKeyPem(it.spkiBytes),
                publicKeyFingerprint = it.fingerprintSha256,
                algorithm = AdminKeyIdentity.ALGORITHM,
                status = SigningKeyStatus.ACTIVE,
                rootCertificate = null,
            )
        }
    }

    fun exportPublicKey(keyId: String, status: SigningKeyStatus): DomainResult<PublicKeyExport> {
        val record = synchronized(ioLock) { readRecord(keyId.trim()) }
            ?: return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Metadata kunci publik untuk $keyId tidak ditemukan di penyimpanan lokal.",
            )
        return DomainResult.Success(
            PublicKeyExport(
                keyId = record.keyId,
                publicKeyPem = AdminKeyIdentity.encodePublicKeyPem(record.spkiBytes),
                publicKeyFingerprint = record.fingerprintSha256,
                algorithm = AdminKeyIdentity.ALGORITHM,
                status = status,
                rootCertificate = null,
            ),
        )
    }

    /**
     * Mendekripsi private key sementara di memori untuk menandatangani canonical payload POS,
     * memverifikasi signature dengan public key tersimpan, lalu membersihkan buffer PKCS#8.
     */
    fun signCanonicalPayload(
        keyId: String,
        canonicalPayload: ByteArray,
    ): DomainResult<SigningPayloadResult> {
        val cleanKeyId = keyId.trim()
        if (!AdminKeyIdentity.DETERMINISTIC_KEY_ID_REGEX.matches(cleanKeyId) || canonicalPayload.isEmpty()) {
            return failure(DomainErrorCode.VALIDATION_ERROR, "Parameter signing tidak valid.")
        }
        return withDecryptedKeyMaterial(cleanKeyId) { verifiedKeyId, _, spkiBytes, pkcs8Bytes ->
            val ecPub = AdminKeyIdentity.decodeEcP256Spki(spkiBytes)
                ?: return@withDecryptedKeyMaterial failure(
                    DomainErrorCode.SIGNING_UNAVAILABLE,
                    "Public key tersimpan tidak valid.",
                )
            var privateKeyRef: PrivateKey? = null
            try {
                val ecPriv = AdminKeyIdentity.decodeEcP256Pkcs8(pkcs8Bytes)
                    ?: return@withDecryptedKeyMaterial failure(
                        DomainErrorCode.SIGNING_UNAVAILABLE,
                        "Private key tersimpan tidak valid.",
                    )
                privateKeyRef = ecPriv
                val signer = Signature.getInstance(AdminKeyIdentity.ALGORITHM)
                signer.initSign(ecPriv)
                signer.update(canonicalPayload)
                val derSignature = signer.sign()
                if (derSignature.isEmpty()) {
                    return@withDecryptedKeyMaterial failure(
                        DomainErrorCode.SIGNING_UNAVAILABLE,
                        "Hasil signature ECDSA P-256 kosong.",
                    )
                }
                val verifier = Signature.getInstance(AdminKeyIdentity.ALGORITHM)
                verifier.initVerify(ecPub)
                verifier.update(canonicalPayload)
                if (!verifier.verify(derSignature)) {
                    return@withDecryptedKeyMaterial failure(
                        DomainErrorCode.SIGNING_UNAVAILABLE,
                        "Verifikasi mandiri signature ECDSA P-256 gagal.",
                    )
                }
                DomainResult.Success(
                    SigningPayloadResult(
                        keyId = verifiedKeyId,
                        signatureBase64 = Base64.getUrlEncoder().withoutPadding().encodeToString(derSignature),
                        algorithm = AdminKeyIdentity.CURVE_LABEL,
                        digestAlgorithm = AdminKeyIdentity.ALGORITHM,
                    ),
                )
            } finally {
                AdminKeyIdentity.bestEffortDestroyPrivateKey(privateKeyRef)
            }
        }
    }

    /**
     * Akses terkontrol sementara ke byte PKCS#8 yang sudah didekripsi (khusus signing dan
     * pembuatan file cadangan terenkripsi `SBADM-KEY`). Buffer PKCS#8 selalu di-zeroize di `finally`.
     */
    internal fun <T> withDecryptedKeyMaterial(
        keyId: String,
        block: (
            keyId: String,
            fingerprintSha256: String,
            spkiBytes: ByteArray,
            pkcs8Bytes: ByteArray,
        ) -> DomainResult<T>,
    ): DomainResult<T> {
        val cleanKeyId = keyId.trim()
        val record = synchronized(ioLock) { readRecord(cleanKeyId) }
            ?: return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Signing key recoverable ($cleanKeyId) tidak ditemukan pada perangkat ini.",
            )

        val computedFp = AdminKeyIdentity.computeFingerprintSha256Hex(record.spkiBytes)
        if (!AdminKeyIdentity.constantTimeHexEquals(computedFp, record.fingerprintSha256) ||
            AdminKeyIdentity.deriveKeyId(computedFp) != record.keyId
        ) {
            return failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Integritas metadata public key lokal gagal diverifikasi.",
            )
        }

        var pkcs8Bytes: ByteArray? = null
        return try {
            val unwrapped = wrappingCipher.unwrap(
                payload = WrappedKeyPayload(iv = record.iv, ciphertext = record.ciphertext),
                aad = record.aadBytes,
            )
            pkcs8Bytes = unwrapped
            block(record.keyId, record.fingerprintSha256, record.spkiBytes.copyOf(), unwrapped)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            failure(
                DomainErrorCode.SIGNING_UNAVAILABLE,
                "Gagal membuka kunci privat terenkripsi lokal (wrapping key tidak tersedia atau data rusak).",
            )
        } finally {
            pkcs8Bytes?.fill(0)
        }
    }

    fun deleteUncommittedAlias(alias: String): DomainResult<Unit> {
        if (!AdminKeyIdentity.isRecoverableAlias(alias)) {
            return failure(DomainErrorCode.VALIDATION_ERROR, "Alias bukan lingkup recoverable signing key.")
        }
        val keyId = alias.removePrefix(AdminKeyIdentity.RECOVERABLE_ALIAS_PREFIX)
        return synchronized(ioLock) {
            val file = safeKeyFile(keyId)
                ?: return failure(DomainErrorCode.VALIDATION_ERROR, "Identitas kunci tidak valid.")
            if (file.exists()) {
                file.delete()
            }
            DomainResult.Success(Unit)
        }
    }

    fun recordBackupCompleted(keyId: String, epochMs: Long = clockEpochMs()) {
        val cleanKeyId = keyId.trim()
        if (!AdminKeyIdentity.DETERMINISTIC_KEY_ID_REGEX.matches(cleanKeyId)) return
        synchronized(ioLock) {
            ensureDir()
            val props = loadBackupStatusProps()
            props.setProperty(cleanKeyId, epochMs.toString())
            saveBackupStatusProps(props)
        }
    }

    fun getLastBackupAt(keyId: String): Long? = synchronized(ioLock) {
        loadBackupStatusProps().getProperty(keyId.trim())?.toLongOrNull()
    }

    fun getAllBackupTimestamps(): Map<String, Long> = synchronized(ioLock) {
        val props = loadBackupStatusProps()
        val result = linkedMapOf<String, Long>()
        for (name in props.stringPropertyNames()) {
            val ts = props.getProperty(name)?.toLongOrNull()
            if (ts != null && ts > 0L) result[name] = ts
        }
        result
    }

    private fun writeWrappedKeyAtomically(
        targetFile: File,
        keyId: String,
        fingerprintSha256: String,
        spkiBytes: ByteArray,
        pkcs8Bytes: ByteArray,
        createdAtEpochMs: Long,
    ) {
        ensureDir()
        val keyIdBytes = keyId.toByteArray(StandardCharsets.UTF_8)
        val fpBytes = fingerprintSha256.toByteArray(StandardCharsets.US_ASCII)
        val aadBytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { dos ->
                dos.write(FILE_MAGIC)
                dos.writeShort(FORMAT_VERSION)
                dos.writeLong(createdAtEpochMs)
                dos.writeShort(keyIdBytes.size)
                dos.write(keyIdBytes)
                dos.writeShort(fpBytes.size)
                dos.write(fpBytes)
                dos.writeInt(spkiBytes.size)
                dos.write(spkiBytes)
            }
            baos.toByteArray()
        }

        val wrapped = wrappingCipher.wrap(plaintext = pkcs8Bytes, aad = aadBytes)
        val tempFile = File(storageDir, "${targetFile.name}.tmp")
        try {
            FileOutputStream(tempFile).use { fos ->
                val dos = DataOutputStream(fos)
                dos.write(aadBytes)
                dos.writeShort(wrapped.iv.size)
                dos.write(wrapped.iv)
                dos.writeInt(wrapped.ciphertext.size)
                dos.write(wrapped.ciphertext)
                dos.flush()
                fos.fd.sync()
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    private fun readRecord(keyId: String): StoredKeyRecord? {
        val file = safeKeyFile(keyId) ?: return null
        if (!file.exists() || !file.isFile || file.length() > MAX_RECORD_FILE_BYTES) return null
        return try {
            FileInputStream(file).use { fis ->
                DataInputStream(fis).use { dis ->
                    val magic = ByteArray(FILE_MAGIC.size)
                    dis.readFully(magic)
                    if (!magic.contentEquals(FILE_MAGIC)) return null
                    val version = dis.readUnsignedShort()
                    if (version != FORMAT_VERSION) return null
                    val createdAt = dis.readLong()
                    val keyIdLen = dis.readUnsignedShort()
                    if (keyIdLen <= 0 || keyIdLen > 64) return null
                    val keyIdBytes = ByteArray(keyIdLen)
                    dis.readFully(keyIdBytes)
                    val parsedKeyId = String(keyIdBytes, StandardCharsets.UTF_8)
                    if (parsedKeyId != keyId) return null

                    val fpLen = dis.readUnsignedShort()
                    if (fpLen != 64) return null
                    val fpBytes = ByteArray(fpLen)
                    dis.readFully(fpBytes)
                    val parsedFp = String(fpBytes, StandardCharsets.US_ASCII)

                    val spkiLen = dis.readInt()
                    if (spkiLen <= 0 || spkiLen > MAX_SPKI_BYTES) return null
                    val spkiBytes = ByteArray(spkiLen)
                    dis.readFully(spkiBytes)

                    val aadBytes = ByteArrayOutputStream().use { baos ->
                        DataOutputStream(baos).use { dos ->
                            dos.write(FILE_MAGIC)
                            dos.writeShort(version)
                            dos.writeLong(createdAt)
                            dos.writeShort(keyIdLen)
                            dos.write(keyIdBytes)
                            dos.writeShort(fpLen)
                            dos.write(fpBytes)
                            dos.writeInt(spkiLen)
                            dos.write(spkiBytes)
                        }
                        baos.toByteArray()
                    }

                    val ivLen = dis.readUnsignedShort()
                    if (ivLen !in 12..16) return null
                    val ivBytes = ByteArray(ivLen)
                    dis.readFully(ivBytes)

                    val ctLen = dis.readInt()
                    if (ctLen <= 0 || ctLen > MAX_CIPHERTEXT_BYTES) return null
                    val ctBytes = ByteArray(ctLen)
                    dis.readFully(ctBytes)

                    if (dis.read() != -1) return null

                    StoredKeyRecord(
                        formatVersion = version,
                        keyId = parsedKeyId,
                        fingerprintSha256 = parsedFp,
                        spkiBytes = spkiBytes,
                        iv = ivBytes,
                        ciphertext = ctBytes,
                        aadBytes = aadBytes,
                        createdAtEpochMs = createdAt,
                    )
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun safeKeyFile(keyId: String): File? {
        if (!AdminKeyIdentity.DETERMINISTIC_KEY_ID_REGEX.matches(keyId)) return null
        val baseCanonical = storageDir.canonicalFile.toPath()
        val candidate = File(storageDir, "$keyId$KEY_FILE_SUFFIX").canonicalFile.toPath()
        return if (candidate.startsWith(baseCanonical)) candidate.toFile() else null
    }

    private fun ensureDir() {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
    }

    private fun loadBackupStatusProps(): Properties {
        val props = Properties()
        val file = File(storageDir, BACKUP_STATUS_FILE)
        if (file.exists() && file.isFile) {
            try {
                FileInputStream(file).use { props.load(it) }
            } catch (_: Throwable) {
                // Metadata status cadangan saja — tidak memengaruhi material kunci.
            }
        }
        return props
    }

    private fun saveBackupStatusProps(props: Properties) {
        val target = File(storageDir, BACKUP_STATUS_FILE)
        val tmp = File(storageDir, "$BACKUP_STATUS_FILE.tmp")
        FileOutputStream(tmp).use { out ->
            props.store(out, "non-secret backup timestamps")
            out.fd.sync()
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun failure(code: DomainErrorCode, message: String): DomainResult.Failure =
        DomainResult.Failure(DomainError(code = code, message = message))

    companion object {
        private const val STORAGE_DIR_NAME = "recoverable_signing_keys"
        private const val KEY_FILE_SUFFIX = ".enc"
        private const val BACKUP_STATUS_FILE = "backup_status.properties"
        private val FILE_MAGIC = "SBADM-RK".toByteArray(StandardCharsets.US_ASCII)
        private const val FORMAT_VERSION = 1
        private const val MAX_SPKI_BYTES = 1024
        private const val MAX_CIPHERTEXT_BYTES = 4096
        private const val MAX_RECORD_FILE_BYTES = 16L * 1024L
    }
}
