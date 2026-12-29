package com.sumberbarokah.adminapp.core.backup

import com.sumberbarokah.adminapp.domain.usecase.security.SecurityAuditActions

/**
 * Konstanta dan formatter metadata audit aman untuk modul Backup, Restore, dan Recovery (T14).
 * Tidak pernah mencatat password backup, derived key, PIN, private key, atau plaintext snapshot.
 */
object BackupAuditActions {
    const val ENTITY_BACKUP = "backup_records"
    const val ENTITY_RECOVERY = SecurityAuditActions.ENTITY_ADMIN_SECURITY
    const val ADMIN_ACTOR_ID = SecurityAuditActions.ADMIN_ACTOR_ID

    const val BACKUP_EXPORTED = "BACKUP_EXPORTED"
    const val BACKUP_EXPORT_FAILED = "BACKUP_EXPORT_FAILED"
    const val BACKUP_RESTORED = "BACKUP_RESTORED"
    const val BACKUP_RESTORE_FAILED = "BACKUP_RESTORE_FAILED"
    const val RECOVERY_KEYPAIR_GENERATED = "RECOVERY_KEYPAIR_GENERATED"
    const val RECOVERY_AUTHORIZATION_REJECTED = SecurityAuditActions.RECOVERY_AUTHORIZATION_REJECTED

    fun jsonObject(vararg fields: Pair<String, Any?>): String =
        SecurityAuditActions.jsonObject(*fields)
}
