package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import kotlinx.coroutines.flow.Flow

data class TenantRelatedCountsTuple(
    val devicesCount: Int,
    val subscriptionsCount: Int,
    val paymentsCount: Int,
    val licenseRecordsCount: Int,
    val issuanceRequestsCount: Int,
    val creditLotsCount: Int,
    val creditLedgerCount: Int,
)

@Dao
interface TenantDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: TenantEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: TenantEntity): Long

    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(entity: TenantEntity): Int

    @Query("SELECT * FROM tenants WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TenantEntity?

    @Query("SELECT * FROM tenants WHERE tenant_id = :tenantId LIMIT 1")
    suspend fun getByTenantId(tenantId: String): TenantEntity?

    @Query("SELECT * FROM tenants WHERE product_id = :productId AND tenant_id = :tenantId LIMIT 1")
    suspend fun getByProductAndTenantId(productId: String, tenantId: String): TenantEntity?

    @Query("SELECT * FROM tenants WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<TenantEntity?>

    @Query("SELECT * FROM tenants ORDER BY created_at DESC")
    fun observeAll(): Flow<List<TenantEntity>>

    @Query("SELECT COUNT(*) FROM tenants")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM tenants WHERE status = :status")
    suspend fun countByStatus(status: com.sumberbarokah.adminapp.data.local.entity.TenantStatus): Int

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM devices WHERE tenant_id = :tenantId) AS devicesCount,
            (SELECT COUNT(*) FROM subscriptions WHERE tenant_id = :tenantId) AS subscriptionsCount,
            (SELECT COUNT(*) FROM payments WHERE tenant_id = :tenantId) AS paymentsCount,
            (SELECT COUNT(*) FROM license_records WHERE tenant_id = :tenantId) AS licenseRecordsCount,
            (SELECT COUNT(*) FROM issuance_requests WHERE tenant_id = :tenantId) AS issuanceRequestsCount,
            (SELECT COUNT(*) FROM credit_lots WHERE tenant_id = :tenantId) AS creditLotsCount,
            (SELECT COUNT(*) FROM credit_ledger WHERE tenant_id = :tenantId) AS creditLedgerCount
        """,
    )
    suspend fun getRelatedCounts(tenantId: String): TenantRelatedCountsTuple
}
