package com.sumberbarokah.adminapp.core.security

import android.content.Context
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.Properties
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Metadata non-rahasia dari kunci katalog tertanam P2-A.
 * Tidak pernah menyimpan byte kunci atau string Base64 kunci.
 */
data class CatalogKeyMetadata(
    val mode: String,
    val keyLengthBytes: Int,
    val fingerprintSha256: String,
)

/**
 * Metadata katalog tervalidasi (non-rahasia) untuk penerbitan envelope P2-A/v2.
 */
data class ValidatedCatalogMetadata(
    val catalogVersion: String,
    val catalogAssetSha256: String,
)

/**
 * Validator murni untuk material kunci AES-256 katalog P2-A, fingerprint SHA-256,
 * dan metadata katalog. Tidak pernah memasukkan material kunci ke dalam pesan error.
 */
object CatalogKeyValidator {
    const val CATALOG_KEY_BYTES = 32
    const val MODE_PRODUCTION = "PRODUCTION"
    const val MODE_DEBUG_FIXTURE = "DEBUG_FIXTURE"

    const val EMBEDDED_KEY_ASSET_PATH = "p2a/catalog_key.bin"
    const val EMBEDDED_META_ASSET_PATH = "p2a/catalog_key_meta.properties"

    const val META_KEY_MODE = "mode"
    const val META_KEY_LENGTH_BYTES = "key_length_bytes"
    const val META_KEY_SHA256_FINGERPRINT = "key_sha256_fingerprint"

    private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    private val STANDARD_BASE64_REGEX = Regex("^[A-Za-z0-9+/=]+$")

    /**
     * Mendekode secret Base64 standar secara ketat menjadi tepat 32 byte AES-256.
     * Menolak nilai null/kosong, karakter non-Base64, whitespace internal, padding rusak,
     * representasi tidak kanonis, maupun panjang byte selain 32.
     */
    fun decodeStrictStandardBase64Key(rawBase64: String?): DomainResult<ByteArray> {
        if (rawBase64 == null) {
            return failure(
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Kunci katalog tidak tersedia.",
                field = "catalogKey",
            )
        }
        val trimmed = rawBase64.trim()
        if (trimmed.isEmpty()) {
            return failure(
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Kunci katalog kosong.",
                field = "catalogKey",
            )
        }
        if (trimmed.length % 4 != 0 || !STANDARD_BASE64_REGEX.matches(trimmed)) {
            return failure(
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "Format Base64 kunci katalog tidak valid.",
                field = "catalogKey",
            )
        }
        val decoded = try {
            Base64.getDecoder().decode(trimmed)
        } catch (_: IllegalArgumentException) {
            return failure(
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "Encoding Base64 kunci katalog rusak.",
                field = "catalogKey",
            )
        }
        val canonicalReencoded = Base64.getEncoder().encodeToString(decoded)
        if (canonicalReencoded != trimmed) {
            zeroize(decoded)
            return failure(
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "Encoding Base64 kunci katalog tidak kanonis.",
                field = "catalogKey",
            )
        }
        if (decoded.size != CATALOG_KEY_BYTES) {
            val actualSize = decoded.size
            zeroize(decoded)
            return failure(
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "Ukuran kunci katalog wajib tepat $CATALOG_KEY_BYTES byte (ditemukan $actualSize byte).",
                field = "catalogKey",
            )
        }
        return DomainResult.Success(decoded)
    }

    fun isValidSha256Hex(value: String?): Boolean =
        value != null && SHA256_HEX_REGEX.matches(value)

    /**
     * Menghitung SHA-256 hex lowercase 64 karakter dari 32 byte kunci katalog.
     * Fingerprint hanya dipakai untuk validasi kompatibilitas build, bukan untuk menurunkan kunci.
     */
    fun computeFingerprintSha256(keyBytes: ByteArray): String {
        require(keyBytes.size == CATALOG_KEY_BYTES) {
            "Panjang kunci katalog harus tepat $CATALOG_KEY_BYTES byte."
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
        return try {
            bytesToLowerHex(digest)
        } finally {
            zeroize(digest)
        }
    }

    /**
     * Memvalidasi fingerprint SHA-256 yang diharapkan secara wajib (fail-closed).
     * Menolak null, kosong/blank, panjang selain 64, maupun karakter non-hexadecimal.
     */
    fun validateExpectedFingerprintSha256(rawFingerprint: String?): DomainResult<String> {
        if (rawFingerprint.isNullOrBlank()) {
            return failure(
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Fingerprint SHA-256 kunci katalog yang diharapkan wajib diisi.",
                field = "catalogKeyFingerprintSha256",
            )
        }
        val normalized = rawFingerprint.trim().lowercase()
        if (!isValidSha256Hex(normalized)) {
            return failure(
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "Fingerprint SHA-256 kunci katalog wajib tepat 64 karakter hexadecimal.",
                field = "catalogKeyFingerprintSha256",
            )
        }
        return DomainResult.Success(normalized)
    }

    /**
     * Validasi produksi lengkap (fail-closed): decode ketat Base64 standar tepat 32 byte,
     * validasi fingerprint wajib 64 karakter hexadecimal, serta verifikasi kesesuaian SHA-256
     * dalam waktu konstan. Buffer dibersihkan jika validasi gagal.
     */
    fun validateProductionCatalogKey(
        rawBase64: String?,
        expectedFingerprintSha256: String?,
    ): DomainResult<ByteArray> {
        val expectedFp = when (val fpRes = validateExpectedFingerprintSha256(expectedFingerprintSha256)) {
            is DomainResult.Success -> fpRes.value
            is DomainResult.Failure -> return fpRes
        }
        val keyBytes = when (val keyRes = decodeStrictStandardBase64Key(rawBase64)) {
            is DomainResult.Success -> keyRes.value
            is DomainResult.Failure -> return keyRes
        }
        if (!verifyFingerprintSha256(keyBytes, expectedFp)) {
            zeroize(keyBytes)
            return failure(
                code = DomainErrorCode.CONFLICT,
                message = "Fingerprint SHA-256 kunci katalog tidak cocok dengan fingerprint yang diharapkan.",
                field = "catalogKeyFingerprintSha256",
            )
        }
        return DomainResult.Success(keyBytes)
    }

    /**
     * Verifikasi fingerprint SHA-256 dalam waktu konstan (constant-time).
     */
    fun verifyFingerprintSha256(keyBytes: ByteArray, expectedHex: String): Boolean {
        if (keyBytes.size != CATALOG_KEY_BYTES) return false
        val normalizedExpected = expectedHex.trim().lowercase()
        if (!isValidSha256Hex(normalizedExpected)) return false
        val actualBytes = computeFingerprintSha256(keyBytes).toByteArray(StandardCharsets.US_ASCII)
        val expectedBytes = normalizedExpected.toByteArray(StandardCharsets.US_ASCII)
        return MessageDigest.isEqual(actualBytes, expectedBytes)
    }

    fun validateCatalogMetadata(
        catalogVersion: String?,
        catalogAssetSha256: String?,
    ): DomainResult<ValidatedCatalogMetadata> {
        val version = catalogVersion?.trim().orEmpty()
        if (version.isEmpty() || version.any { it.isWhitespace() || it.isISOControl() }) {
            return failure(
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "catalog_version wajib diisi tanpa spasi atau karakter kontrol.",
                field = "catalogVersion",
            )
        }
        if (version.length > 128) {
            return failure(
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "catalog_version melebihi panjang maksimum 128 karakter.",
                field = "catalogVersion",
            )
        }
        val assetSha = catalogAssetSha256?.trim()?.lowercase().orEmpty()
        if (!isValidSha256Hex(assetSha)) {
            return failure(
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "catalog_asset_sha256 wajib berupa 64 karakter hex SHA-256 lowercase.",
                field = "catalogAssetSha256",
            )
        }
        return DomainResult.Success(
            ValidatedCatalogMetadata(
                catalogVersion = version,
                catalogAssetSha256 = assetSha,
            ),
        )
    }

    fun zeroize(buffer: ByteArray?) {
        buffer?.fill(0)
    }

    private fun bytesToLowerHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hexChars[v ushr 4]
            chars[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(chars)
    }

    private fun failure(
        code: DomainErrorCode,
        message: String,
        field: String? = null,
    ): DomainResult.Failure = DomainResult.Failure(
        DomainError(code = code, message = message, field = field),
    )
}

/**
 * Penyedia runtime untuk kunci AES-256 katalog tertanam P2-A.
 *
 * Kunci hanya dibuka sementara di memori di dalam callback [useCatalogKey] dan dibersihkan
 * secara best-effort pada blok `finally`. Implementasi tidak pernah menyimpan kunci ke
 * database, DataStore, SharedPreferences, backup, log, maupun file polos.
 */
interface CatalogKeyProvider {
    fun getMetadata(): DomainResult<CatalogKeyMetadata>

    fun <T> useCatalogKey(
        expectedFingerprintSha256: String? = null,
        block: (keyBytes: ByteArray) -> T,
    ): DomainResult<T>
}

/**
 * Implementasi produksi/debug yang membaca kunci biner 32 byte dan metadata non-rahasia
 * yang ditanam ke assets APK saat build oleh Gradle task `generate*CatalogKey`.
 *
 * Catatan risiko MVP (P2-A): kunci yang ditanam pada APK Administrator dapat diekstrak
 * melalui reverse engineering APK; risiko ini diterima secara sadar sesuai keputusan arsitektur.
 */
@Singleton
class AssetEmbeddedCatalogKeyProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : CatalogKeyProvider {

    override fun getMetadata(): DomainResult<CatalogKeyMetadata> = readMetadata()

    override fun <T> useCatalogKey(
        expectedFingerprintSha256: String?,
        block: (keyBytes: ByteArray) -> T,
    ): DomainResult<T> {
        val metadata = when (val metaRes = readMetadata()) {
            is DomainResult.Success -> metaRes.value
            is DomainResult.Failure -> return metaRes
        }

        if (expectedFingerprintSha256 != null) {
            val normalizedExpected = expectedFingerprintSha256.trim().lowercase()
            if (!CatalogKeyValidator.isValidSha256Hex(normalizedExpected)) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.VALIDATION_ERROR,
                        message = "Fingerprint SHA-256 kunci katalog yang diharapkan tidak valid.",
                        field = "catalogKeyFingerprintSha256",
                    ),
                )
            }
            if (!constantTimeHexEquals(metadata.fingerprintSha256, normalizedExpected)) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.CONFLICT,
                        message = "Fingerprint kunci katalog tertanam tidak cocok dengan metadata katalog yang diharapkan.",
                        field = "catalogKeyFingerprintSha256",
                    ),
                )
            }
        }

        val keyBytes = try {
            context.assets.open(CatalogKeyValidator.EMBEDDED_KEY_ASSET_PATH).use { input ->
                readBoundedBytes(input, CatalogKeyValidator.CATALOG_KEY_BYTES + 1)
            }
        } catch (_: Throwable) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SIGNING_UNAVAILABLE,
                    message = "Asset kunci katalog tertanam tidak tersedia atau tidak dapat dibaca.",
                    field = "catalogKey",
                ),
            )
        }

        return try {
            if (keyBytes.size != CatalogKeyValidator.CATALOG_KEY_BYTES) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.VALIDATION_ERROR,
                        message = "Ukuran kunci katalog tertanam wajib tepat ${CatalogKeyValidator.CATALOG_KEY_BYTES} byte.",
                        field = "catalogKey",
                    ),
                )
            }
            if (!CatalogKeyValidator.verifyFingerprintSha256(keyBytes, metadata.fingerprintSha256)) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.CONFLICT,
                        message = "Integritas fingerprint SHA-256 kunci katalog tertanam tidak cocok.",
                        field = "catalogKeyFingerprintSha256",
                    ),
                )
            }
            if (expectedFingerprintSha256 != null &&
                !CatalogKeyValidator.verifyFingerprintSha256(keyBytes, expectedFingerprintSha256)
            ) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.CONFLICT,
                        message = "Fingerprint kunci katalog tertanam tidak cocok dengan katalog yang diminta.",
                        field = "catalogKeyFingerprintSha256",
                    ),
                )
            }
            DomainResult.Success(block(keyBytes))
        } finally {
            CatalogKeyValidator.zeroize(keyBytes)
        }
    }

    private fun readMetadata(): DomainResult<CatalogKeyMetadata> {
        val props = Properties()
        try {
            context.assets.open(CatalogKeyValidator.EMBEDDED_META_ASSET_PATH).use { input ->
                props.load(input)
            }
        } catch (_: Throwable) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SIGNING_UNAVAILABLE,
                    message = "Metadata kunci katalog tertanam tidak tersedia atau rusak.",
                    field = "catalogKeyMetadata",
                ),
            )
        }

        val mode = props.getProperty(CatalogKeyValidator.META_KEY_MODE)?.trim().orEmpty()
        if (mode != CatalogKeyValidator.MODE_PRODUCTION && mode != CatalogKeyValidator.MODE_DEBUG_FIXTURE) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Mode kunci katalog tertanam tidak valid.",
                    field = "catalogKeyMetadata",
                ),
            )
        }
        val length = props.getProperty(CatalogKeyValidator.META_KEY_LENGTH_BYTES)?.trim()?.toIntOrNull()
        if (length != CatalogKeyValidator.CATALOG_KEY_BYTES) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Panjang kunci pada metadata katalog tertanam tidak valid.",
                    field = "catalogKeyMetadata",
                ),
            )
        }
        val fingerprint = props.getProperty(CatalogKeyValidator.META_KEY_SHA256_FINGERPRINT)?.trim()?.lowercase().orEmpty()
        if (!CatalogKeyValidator.isValidSha256Hex(fingerprint)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Fingerprint SHA-256 pada metadata kunci katalog tertanam tidak valid.",
                    field = "catalogKeyMetadata",
                ),
            )
        }

        return DomainResult.Success(
            CatalogKeyMetadata(
                mode = mode,
                keyLengthBytes = length,
                fingerprintSha256 = fingerprint,
            ),
        )
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 64))
        val buf = ByteArray(64)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                CatalogKeyValidator.zeroize(buf)
                return ByteArray(maxBytes)
            }
            out.write(buf, 0, read)
        }
        CatalogKeyValidator.zeroize(buf)
        return out.toByteArray()
    }

    private fun constantTimeHexEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(
            a.toByteArray(StandardCharsets.US_ASCII),
            b.toByteArray(StandardCharsets.US_ASCII),
        )

    override fun toString(): String =
        "AssetEmbeddedCatalogKeyProvider(assetPath=${CatalogKeyValidator.EMBEDDED_KEY_ASSET_PATH})"
}

/**
 * Penyedia in-memory khusus pengujian unit/deterministik (tidak pernah memakai kunci produksi).
 * Selalu membuat salinan sementara untuk callback dan membersihkan salinan pada `finally`.
 */
class InMemoryCatalogKeyProvider(
    private val keyBytesSupplier: () -> ByteArray,
    private val mode: String = CatalogKeyValidator.MODE_DEBUG_FIXTURE,
) : CatalogKeyProvider {

    override fun getMetadata(): DomainResult<CatalogKeyMetadata> {
        val keyCopy = keyBytesSupplier().copyOf()
        return try {
            if (keyCopy.size != CatalogKeyValidator.CATALOG_KEY_BYTES) {
                DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.VALIDATION_ERROR,
                        message = "Ukuran kunci katalog wajib tepat ${CatalogKeyValidator.CATALOG_KEY_BYTES} byte.",
                        field = "catalogKey",
                    ),
                )
            } else {
                DomainResult.Success(
                    CatalogKeyMetadata(
                        mode = mode,
                        keyLengthBytes = CatalogKeyValidator.CATALOG_KEY_BYTES,
                        fingerprintSha256 = CatalogKeyValidator.computeFingerprintSha256(keyCopy),
                    ),
                )
            }
        } finally {
            CatalogKeyValidator.zeroize(keyCopy)
        }
    }

    override fun <T> useCatalogKey(
        expectedFingerprintSha256: String?,
        block: (keyBytes: ByteArray) -> T,
    ): DomainResult<T> {
        val keyCopy = keyBytesSupplier().copyOf()
        return try {
            if (keyCopy.size != CatalogKeyValidator.CATALOG_KEY_BYTES) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.VALIDATION_ERROR,
                        message = "Ukuran kunci katalog wajib tepat ${CatalogKeyValidator.CATALOG_KEY_BYTES} byte.",
                        field = "catalogKey",
                    ),
                )
            }
            if (expectedFingerprintSha256 != null) {
                val normalized = expectedFingerprintSha256.trim().lowercase()
                if (!CatalogKeyValidator.isValidSha256Hex(normalized)) {
                    return DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.VALIDATION_ERROR,
                            message = "Fingerprint SHA-256 kunci katalog yang diharapkan tidak valid.",
                            field = "catalogKeyFingerprintSha256",
                        ),
                    )
                }
                if (!CatalogKeyValidator.verifyFingerprintSha256(keyCopy, normalized)) {
                    return DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.CONFLICT,
                            message = "Fingerprint kunci katalog tidak cocok dengan katalog yang diharapkan.",
                            field = "catalogKeyFingerprintSha256",
                        ),
                    )
                }
            }
            DomainResult.Success(block(keyCopy))
        } finally {
            CatalogKeyValidator.zeroize(keyCopy)
        }
    }

    override fun toString(): String = "InMemoryCatalogKeyProvider(mode=$mode, key=[REDACTED])"

    companion object {
        fun fromByteArrayForTest(
            keyBytes: ByteArray,
            mode: String = CatalogKeyValidator.MODE_DEBUG_FIXTURE,
        ): InMemoryCatalogKeyProvider {
            val storedCopy = keyBytes.copyOf()
            return InMemoryCatalogKeyProvider(
                keyBytesSupplier = { storedCopy.copyOf() },
                mode = mode,
            )
        }
    }
}
