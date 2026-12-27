package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "admin_security_state",
    foreignKeys = [
        ForeignKey(
            entity = SigningKeyEntity::class,
            parentColumns = ["key_id"],
            childColumns = ["active_signing_key_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["active_signing_key_id"]),
    ],
)
data class AdminSecurityStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Int = SINGLETON_ID,
    @ColumnInfo(name = "pin_verifier")
    val pinVerifier: String?,
    @ColumnInfo(name = "pin_salt")
    val pinSalt: String?,
    @ColumnInfo(name = "failed_attempts", defaultValue = "0")
    val failedAttempts: Int = 0,
    @ColumnInfo(name = "lockout_until")
    val lockoutUntil: Long?,
    @ColumnInfo(name = "active_signing_key_id")
    val activeSigningKeyId: String?,
    @ColumnInfo(name = "administrator_device_status")
    val administratorDeviceStatus: AdministratorDeviceStatus,
    @ColumnInfo(name = "last_security_check_at")
    val lastSecurityCheckAt: Long?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    companion object {
        const val SINGLETON_ID: Int = 1
    }
}
