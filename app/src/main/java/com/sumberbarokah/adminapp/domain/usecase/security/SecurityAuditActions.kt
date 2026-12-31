package com.sumberbarokah.adminapp.domain.usecase.security

/**
 * Konstanta aksi/entitas dan pembentuk metadata JSON aman untuk audit keamanan T04.
 * Tidak pernah memuat PIN, verifier, salt, secret, private key, atau reauthentication proof.
 */
object SecurityAuditActions {
    const val ENTITY_ADMIN_SECURITY = "admin_security_state"
    const val ENTITY_SIGNING_KEY = "signing_keys"
    const val ADMIN_ACTOR_ID = "local_admin"

    const val ADMIN_BOOTSTRAP_COMPLETED = "ADMIN_BOOTSTRAP_COMPLETED"
    const val ADMIN_BOOTSTRAP_FAILED = "ADMIN_BOOTSTRAP_FAILED"
    const val ADMIN_UNLOCK_SUCCESS = "ADMIN_UNLOCK_SUCCESS"
    const val ADMIN_UNLOCK_FAILED = "ADMIN_UNLOCK_FAILED"
    const val ADMIN_LOCKOUT_TRIGGERED = "ADMIN_LOCKOUT_TRIGGERED"
    const val ADMIN_PIN_CHANGED = "ADMIN_PIN_CHANGED"
    const val ADMIN_PIN_CHANGE_FAILED = "ADMIN_PIN_CHANGE_FAILED"
    const val ADMIN_REAUTH_SUCCESS = "ADMIN_REAUTH_SUCCESS"
    const val ADMIN_REAUTH_FAILED = "ADMIN_REAUTH_FAILED"

    const val SIGNING_KEY_GENERATED = "SIGNING_KEY_GENERATED"
    const val SIGNING_KEY_GENERATION_FAILED = "SIGNING_KEY_GENERATION_FAILED"
    const val SIGNING_KEY_ACTIVATED = "SIGNING_KEY_ACTIVATED"
    const val SIGNING_KEY_RETIRED = "SIGNING_KEY_RETIRED"
    const val SIGNING_KEY_REVOKED = "SIGNING_KEY_REVOKED"
    const val SIGNING_KEY_PUBLIC_EXPORTED = "SIGNING_KEY_PUBLIC_EXPORTED"
    const val SIGNING_KEY_BACKUP_EXPORTED = "SIGNING_KEY_BACKUP_EXPORTED"
    const val SIGNING_KEY_BACKUP_FAILED = "SIGNING_KEY_BACKUP_FAILED"
    const val SIGNING_KEY_RESTORED = "SIGNING_KEY_RESTORED"
    const val SIGNING_KEY_RESTORE_FAILED = "SIGNING_KEY_RESTORE_FAILED"

    const val RECOVERY_AUTHORIZATION_REJECTED = "RECOVERY_AUTHORIZATION_REJECTED"

    fun jsonObject(vararg fields: Pair<String, Any?>): String {
        val parts = fields.map { (key, value) ->
            "\"${escapeJson(key)}\":${encodeJsonValue(value)}"
        }
        return "{${parts.joinToString(",")}}"
    }

    private fun encodeJsonValue(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> value.toString()
        is Int, is Long -> value.toString()
        else -> "\"${escapeJson(value.toString())}\""
    }

    private fun escapeJson(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u")
                    append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
    }
}
