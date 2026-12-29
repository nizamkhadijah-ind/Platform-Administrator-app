package com.sumberbarokah.adminapp.core.backup

import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Token validasi sementara di memori yang mengikat hasil ValidateBackup
 * ke digest file terenkripsi, sesi proses aplikasi saat ini, dan masa berlaku TTL.
 */
data class ValidatedBackupToken(
    val tokenId: String,
    val processSessionId: String,
    val sourceUri: String,
    val fileIntegrityDigestSha256Hex: String,
    val backupId: String,
    val createdAtEpochMs: Long,
    val schemaVersion: Int,
    val appVersion: String,
    val totalFileBytes: Long,
    val expiresAtEpochMs: Long,
)

internal data class StagedValidatedBackup(
    val token: ValidatedBackupToken,
    val stagedPlaintextFile: File,
    val stagedPlaintextSha256Hex: String,
    var consumed: Boolean = false,
)

/**
 * Penyimpan in-memory terikat sesi proses untuk hasil ValidateBackup sementara.
 * Tidak pernah ditulis ke Room/DataStore dan otomatis membersihkan file staging saat kadaluarsa/diganti.
 */
@Singleton
class ValidatedBackupRegistry @Inject constructor() {

    val processSessionId: String = UUID.randomUUID().toString()

    private val lock = Any()
    private val entries = mutableMapOf<String, StagedValidatedBackup>()

    internal fun register(
        sourceUri: String,
        fileDigestHex: String,
        header: BackupEnvelope.Header,
        totalFileBytes: Long,
        stagedFile: File,
        stagedPlaintextSha256Hex: String,
        nowEpochMs: Long,
        ttlMs: Long = DEFAULT_TOKEN_TTL_MS,
    ): ValidatedBackupToken {
        val token = ValidatedBackupToken(
            tokenId = UUID.randomUUID().toString(),
            processSessionId = processSessionId,
            sourceUri = sourceUri,
            fileIntegrityDigestSha256Hex = fileDigestHex,
            backupId = header.backupId,
            createdAtEpochMs = header.createdAtEpochMs,
            schemaVersion = header.schemaVersion,
            appVersion = header.appVersion,
            totalFileBytes = totalFileBytes,
            expiresAtEpochMs = nowEpochMs + ttlMs,
        )
        val entry = StagedValidatedBackup(
            token = token,
            stagedPlaintextFile = stagedFile,
            stagedPlaintextSha256Hex = stagedPlaintextSha256Hex,
        )
        val evictedFiles = mutableListOf<File>()
        synchronized(lock) {
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                val existing = iterator.next().value
                evictedFiles.add(existing.stagedPlaintextFile)
                iterator.remove()
            }
            entries[token.tokenId] = entry
        }
        evictedFiles.forEach { BackupCrypto.secureDeleteTempFile(it) }
        return token
    }

    internal fun claimForRestore(
        token: ValidatedBackupToken,
        nowEpochMs: Long,
    ): StagedValidatedBackup? = synchronized(lock) {
        if (token.processSessionId != processSessionId) return@synchronized null
        val entry = entries[token.tokenId] ?: return@synchronized null
        if (entry.consumed) return@synchronized null
        if (entry.token != token) return@synchronized null
        if (nowEpochMs > entry.token.expiresAtEpochMs) {
            entries.remove(token.tokenId)
            BackupCrypto.secureDeleteTempFile(entry.stagedPlaintextFile)
            return@synchronized null
        }
        entry.consumed = true
        entries.remove(token.tokenId)
        entry
    }

    fun discard(tokenId: String?) {
        val removed = synchronized(lock) {
            if (tokenId == null) {
                val all = entries.values.map { it.stagedPlaintextFile }
                entries.clear()
                all
            } else {
                entries.remove(tokenId)?.stagedPlaintextFile?.let { listOf(it) } ?: emptyList()
            }
        }
        removed.forEach { BackupCrypto.secureDeleteTempFile(it) }
    }

    companion object {
        const val DEFAULT_TOKEN_TTL_MS: Long = 5 * 60 * 1000L
    }
}
