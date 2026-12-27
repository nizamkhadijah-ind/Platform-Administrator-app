package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "signing_keys",
    indices = [
        Index(value = ["key_id"], unique = true),
    ],
)
data class SigningKeyEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "key_id")
    val keyId: String,
    @ColumnInfo(name = "key_role")
    val keyRole: SigningKeyRole,
    @ColumnInfo(name = "algorithm")
    val algorithm: String?,
    @ColumnInfo(name = "public_key_pem")
    val publicKeyPem: String?,
    @ColumnInfo(name = "public_key_fingerprint")
    val publicKeyFingerprint: String?,
    @ColumnInfo(name = "keystore_alias")
    val keystoreAlias: String?,
    @ColumnInfo(name = "status")
    val status: SigningKeyStatus,
    @ColumnInfo(name = "valid_from")
    val validFrom: Long?,
    @ColumnInfo(name = "valid_until")
    val validUntil: Long?,
    @ColumnInfo(name = "root_certificate")
    val rootCertificate: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
