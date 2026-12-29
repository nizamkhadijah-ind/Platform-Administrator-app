package com.sumberbarokah.adminapp.core.backup

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import java.io.InputStream
import java.io.OutputStream

data class BackupDocumentMetadata(
    val displayName: String?,
    val sizeBytes: Long?,
)

/**
 * Abstraksi akses file Android Storage Access Framework (SAF) untuk ekspor dan impor backup.
 */
interface BackupStorageGateway {
    fun queryMetadata(uriString: String): DomainResult<BackupDocumentMetadata>
    fun openInputStream(uriString: String): DomainResult<InputStream>
    fun openOutputStream(uriString: String): DomainResult<OutputStream>
    fun deleteFailedExport(uriString: String)
}

class SafBackupStorageGateway(
    private val context: android.content.Context,
) : BackupStorageGateway {

    override fun queryMetadata(uriString: String): DomainResult<BackupDocumentMetadata> {
        val uri = parseSafeUri(uriString) ?: return invalidUriFailure()
        return try {
            var displayName: String? = null
            var sizeBytes: Long? = null
            context.contentResolver.query(
                uri,
                arrayOf(
                    android.provider.OpenableColumns.DISPLAY_NAME,
                    android.provider.OpenableColumns.SIZE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        val size = cursor.getLong(sizeIdx)
                        if (size >= 0L) sizeBytes = size
                    }
                }
            }
            if (sizeBytes == null) {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length >= 0L) {
                        sizeBytes = afd.length
                    }
                }
            }
            DomainResult.Success(BackupDocumentMetadata(displayName = displayName, sizeBytes = sizeBytes))
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    DomainErrorCode.STORAGE_FAILURE,
                    "Gagal membaca metadata file backup dari penyimpanan.",
                ),
            )
        }
    }

    override fun openInputStream(uriString: String): DomainResult<InputStream> {
        val uri = parseSafeUri(uriString) ?: return invalidUriFailure()
        return try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.STORAGE_FAILURE,
                        "File backup tidak dapat dibuka dari lokasi yang dipilih.",
                    ),
                )
            DomainResult.Success(stream)
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    DomainErrorCode.STORAGE_FAILURE,
                    "Izin atau akses baca ke file backup gagal.",
                ),
            )
        }
    }

    override fun openOutputStream(uriString: String): DomainResult<OutputStream> {
        val uri = parseSafeUri(uriString) ?: return invalidUriFailure()
        return try {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: context.contentResolver.openOutputStream(uri)
                ?: return DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.STORAGE_FAILURE,
                        "Lokasi ekspor SAF tidak dapat ditulisi.",
                    ),
                )
            DomainResult.Success(stream)
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    DomainErrorCode.STORAGE_FAILURE,
                    "Gagal membuka lokasi tujuan ekspor backup SAF.",
                ),
            )
        }
    }

    override fun deleteFailedExport(uriString: String) {
        val uri = parseSafeUri(uriString) ?: return
        try {
            if (android.provider.DocumentsContract.isDocumentUri(context, uri)) {
                android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri)
            } else {
                context.contentResolver.delete(uri, null, null)
            }
        } catch (_: Throwable) {
            // Best-effort cleanup untuk ekspor SAF yang gagal.
        }
    }

    private fun parseSafeUri(raw: String): android.net.Uri? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val uri = android.net.Uri.parse(trimmed)
        val scheme = uri.scheme?.lowercase() ?: return null
        return if (scheme == "content" || scheme == "file") uri else null
    }

    private fun invalidUriFailure(): DomainResult.Failure =
        DomainResult.Failure(
            DomainError(
                DomainErrorCode.VALIDATION_ERROR,
                "Lokasi file SAF backup tidak valid.",
                "uri",
            ),
        )
}
