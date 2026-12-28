package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.LicenseRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LicenseRecordDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: LicenseRecordEntity)

    @Query("SELECT * FROM license_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LicenseRecordEntity?

    @Query("SELECT * FROM license_records WHERE license_id = :licenseId LIMIT 1")
    suspend fun getByLicenseId(licenseId: String): LicenseRecordEntity?

    @Query(
        "SELECT MAX(license_sequence) FROM license_records " +
            "WHERE product_id = :productId AND tenant_id = :tenantId AND device_id_ref = :deviceIdRef",
    )
    suspend fun getMaxSequenceForBinding(
        productId: String,
        tenantId: String,
        deviceIdRef: String,
    ): Long?

    @Query("SELECT * FROM license_records ORDER BY issued_at DESC")
    fun observeAll(): Flow<List<LicenseRecordEntity>>

    @Query("SELECT COUNT(*) FROM license_records")
    suspend fun count(): Int
}
