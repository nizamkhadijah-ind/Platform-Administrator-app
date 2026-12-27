package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sumberbarokah.adminapp.data.local.entity.AdminSecurityStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AdminSecurityStateDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: AdminSecurityStateEntity)

    @Update
    suspend fun update(entity: AdminSecurityStateEntity): Int

    @Query("SELECT * FROM admin_security_state WHERE id = :id LIMIT 1")
    suspend fun getById(id: Int = AdminSecurityStateEntity.SINGLETON_ID): AdminSecurityStateEntity?

    @Query("SELECT * FROM admin_security_state WHERE id = 1 LIMIT 1")
    fun observeSingleton(): Flow<AdminSecurityStateEntity?>

    @Query("SELECT COUNT(*) FROM admin_security_state")
    suspend fun count(): Int
}
