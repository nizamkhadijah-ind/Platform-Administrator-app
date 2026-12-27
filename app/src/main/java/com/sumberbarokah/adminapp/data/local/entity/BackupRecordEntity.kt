package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "backup_records",
    indices = [
        Index(value = ["backup_id"], unique = true),
    ],
)
data class BackupRecordEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "backup_id")
    val backupId: String,
    @ColumnInfo(name = "file_uri")
    val fileUri: String?,
    @ColumnInfo(name = "schema_version")
    val schemaVersion: Int,
    @ColumnInfo(name = "app_version")
    val appVersion: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "file_size")
    val fileSize: Long?,
    @ColumnInfo(name = "cipher_suite")
    val cipherSuite: String,
    @ColumnInfo(name = "kdf_id")
    val kdfId: String,
    @ColumnInfo(name = "salt_base64")
    val saltBase64: String,
    @ColumnInfo(name = "integrity_digest")
    val integrityDigest: String,
    @ColumnInfo(name = "status")
    val status: BackupStatus,
    @ColumnInfo(name = "note")
    val note: String?,
)
