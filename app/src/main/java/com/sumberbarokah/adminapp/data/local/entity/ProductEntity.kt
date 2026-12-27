package com.sumberbarokah.adminapp.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "products",
    indices = [
        Index(value = ["product_id"], unique = true),
    ],
)
data class ProductEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "product_id")
    val productId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "application_id")
    val applicationId: String?,
    @ColumnInfo(name = "android_namespace")
    val androidNamespace: String?,
    @ColumnInfo(name = "current_contract_version")
    val currentContractVersion: String,
    @ColumnInfo(name = "adapter_key")
    val adapterKey: String,
    @ColumnInfo(name = "integration_status")
    val integrationStatus: IntegrationStatus,
    @ColumnInfo(name = "status")
    val status: ProductStatus,
    @ColumnInfo(name = "metadata_json", defaultValue = "'{}'")
    val metadataJson: String = "{}",
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
