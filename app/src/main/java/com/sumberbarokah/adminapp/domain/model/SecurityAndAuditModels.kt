package com.sumberbarokah.adminapp.domain.model

data class AuditEvent(
    val id: String,
    val eventId: String,
    val actorType: AuditActorType,
    val actorId: String?,
    val action: String,
    val entityType: String,
    val entityId: String?,
    val outcome: AuditOutcome,
    val reason: String?,
    val metadataJson: String = "{}",
    val occurredAt: Long,
    val previousEventDigest: String?,
    val eventDigest: String,
)

data class BackupRecord(
    val id: String,
    val backupId: String,
    val fileUri: String?,
    val schemaVersion: Int,
    val appVersion: String,
    val createdAt: Long,
    val fileSize: Long?,
    val cipherSuite: String,
    val kdfId: String,
    val saltBase64: String,
    val integrityDigest: String,
    val status: BackupStatus,
    val note: String?,
)

data class AdminSecurityState(
    val id: Int = SINGLETON_ID,
    val pinVerifier: String?,
    val pinSalt: String?,
    val failedAttempts: Int = 0,
    val lockoutUntil: Long?,
    val activeSigningKeyId: String?,
    val administratorDeviceStatus: AdministratorDeviceStatus,
    val lastSecurityCheckAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
) {
    companion object {
        const val SINGLETON_ID: Int = 1
    }
}
