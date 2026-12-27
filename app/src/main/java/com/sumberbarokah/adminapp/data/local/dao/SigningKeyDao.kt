package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SigningKeyDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: SigningKeyEntity)

    @Query("SELECT * FROM signing_keys WHERE key_id = :keyId LIMIT 1")
    suspend fun getByKeyId(keyId: String): SigningKeyEntity?

    @Query("SELECT * FROM signing_keys ORDER BY created_at DESC")
    fun observeAll(): Flow<List<SigningKeyEntity>>

    @Query("SELECT COUNT(*) FROM signing_keys")
    suspend fun count(): Int
}
