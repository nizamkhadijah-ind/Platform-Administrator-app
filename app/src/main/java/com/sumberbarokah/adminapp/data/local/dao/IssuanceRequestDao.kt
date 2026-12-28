package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface IssuanceRequestDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: IssuanceRequestEntity)

    @Query("SELECT * FROM issuance_requests WHERE product_id = :productId AND request_id = :requestId LIMIT 1")
    suspend fun getByProductAndRequestId(productId: String, requestId: String): IssuanceRequestEntity?

    @Query("SELECT * FROM issuance_requests WHERE product_id = :productId AND challenge_digest = :challengeDigest LIMIT 1")
    suspend fun getByProductAndChallengeDigest(productId: String, challengeDigest: String): IssuanceRequestEntity?

    @Query("SELECT * FROM issuance_requests ORDER BY received_at DESC")
    fun observeAll(): Flow<List<IssuanceRequestEntity>>

    @Query("SELECT COUNT(*) FROM issuance_requests")
    suspend fun count(): Int
}
