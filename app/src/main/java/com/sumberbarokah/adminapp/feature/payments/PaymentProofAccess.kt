package com.sumberbarokah.adminapp.feature.payments

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentPolicy
import java.io.FileNotFoundException

/**
 * Helper aman untuk lampiran bukti pembayaran melalui Android Storage Access Framework (SAF).
 * - Tidak meminta izin penyimpanan luas.
 * - Tidak menyalin file ke penyimpanan publik.
 * - Tidak pernah mencatat isi bukti atau URI mentah ke log.
 */
object PaymentProofAccess {

    sealed interface PickResult {
        data class Accepted(
            val uriString: String,
            val displayName: String,
            val mimeType: String,
        ) : PickResult

        data class Rejected(val message: String) : PickResult
    }

    fun handlePickedDocument(
        contentResolver: ContentResolver,
        uri: Uri,
    ): PickResult {
        val uriString = uri.toString()
        val uriCheck = PaymentPolicy.validateProofUri(uriString)
        if (uriCheck.isFailure) {
            return PickResult.Rejected("URI dokumen tidak didukung. Pilih file melalui pemilih dokumen SAF.")
        }

        val mimeType = try {
            contentResolver.getType(uri)
        } catch (_: SecurityException) {
            return PickResult.Rejected("Akses ke dokumen ditolak oleh sistem.")
        } catch (_: Exception) {
            null
        }

        if (!PaymentPolicy.isSupportedProofMimeType(mimeType)) {
            return PickResult.Rejected("Format file tidak didukung. Gunakan gambar (JPG/PNG/WEBP) atau PDF.")
        }

        // Ambil izin baca persisten agar bukti tetap dapat diperiksa setelah aplikasi ditutup.
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // Beberapa provider dokumen hanya memberikan izin sementara; tetap periksa akses baca.
        } catch (_: IllegalArgumentException) {
            // Abaikan bila provider tidak mendukung persistable flag.
        }

        return when (val status = checkProofAccess(contentResolver, uriString)) {
            is ProofAccessStatus.Accessible -> PickResult.Accepted(
                uriString = uriString,
                displayName = status.displayName,
                mimeType = status.mimeType,
            )
            is ProofAccessStatus.UnsupportedFormat ->
                PickResult.Rejected("Format file tidak didukung. Gunakan gambar atau PDF.")
            ProofAccessStatus.AccessRevoked ->
                PickResult.Rejected("Izin akses file bukti dicabut. Pilih ulang dokumen melalui SAF.")
            ProofAccessStatus.MissingOrDeleted, ProofAccessStatus.NoProof ->
                PickResult.Rejected("File bukti tidak ditemukan atau sudah tidak tersedia.")
        }
    }

    fun checkProofAccess(
        contentResolver: ContentResolver,
        proofUriString: String?,
    ): ProofAccessStatus {
        val trimmed = proofUriString?.trim()?.takeIf { it.isNotEmpty() }
            ?: return ProofAccessStatus.NoProof

        val uri = try {
            Uri.parse(trimmed)
        } catch (_: Exception) {
            return ProofAccessStatus.MissingOrDeleted
        }

        val mimeType = try {
            contentResolver.getType(uri)
        } catch (_: SecurityException) {
            return ProofAccessStatus.AccessRevoked
        } catch (_: Exception) {
            return ProofAccessStatus.MissingOrDeleted
        }

        if (mimeType != null && !PaymentPolicy.isSupportedProofMimeType(mimeType)) {
            return ProofAccessStatus.UnsupportedFormat(mimeType)
        }

        var displayName = "Dokumen Bukti"
        var sizeBytes: Long? = null
        try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) {
                    return ProofAccessStatus.MissingOrDeleted
                }
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    val value = cursor.getLong(sizeIndex)
                    if (value >= 0L) sizeBytes = value
                }
            }
        } catch (_: SecurityException) {
            return ProofAccessStatus.AccessRevoked
        } catch (_: FileNotFoundException) {
            return ProofAccessStatus.MissingOrDeleted
        } catch (_: IllegalArgumentException) {
            return ProofAccessStatus.MissingOrDeleted
        }

        return try {
            contentResolver.openInputStream(uri)?.use { _ ->
                ProofAccessStatus.Accessible(
                    displayName = displayName,
                    mimeType = mimeType ?: "application/octet-stream",
                    sizeBytes = sizeBytes,
                )
            } ?: ProofAccessStatus.MissingOrDeleted
        } catch (_: SecurityException) {
            ProofAccessStatus.AccessRevoked
        } catch (_: FileNotFoundException) {
            ProofAccessStatus.MissingOrDeleted
        } catch (_: Exception) {
            ProofAccessStatus.MissingOrDeleted
        }
    }

    fun formatFileSize(sizeBytes: Long?): String {
        if (sizeBytes == null || sizeBytes < 0L) return "-"
        return when {
            sizeBytes < 1024L -> "$sizeBytes B"
            sizeBytes < 1024L * 1024L -> "${sizeBytes / 1024L} KB"
            else -> String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1f MB", sizeBytes / (1024.0 * 1024.0))
        }
    }
}
