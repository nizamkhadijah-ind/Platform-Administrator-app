package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TenantDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: TenantEntity)

    @Query("SELECT * FROM tenants WHERE tenant_id = :tenantId LIMIT 1")
    suspend fun getByTenantId(tenantId: String): TenantEntity?

    @Query("SELECT * FROM tenants ORDER BY created_at DESC")
    fun observeAll(): Flow<List<TenantEntity>>

    @Query("SELECT COUNT(*) FROM tenants")
    suspend fun count(): Int
}
