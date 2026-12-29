package com.sumberbarokah.adminapp.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import kotlinx.coroutines.flow.Flow

data class ProductRelatedCountsTuple(
    val tenantsCount: Int,
    val devicesCount: Int,
    val plansCount: Int,
    val subscriptionsCount: Int,
    val paymentsCount: Int,
    val licenseRecordsCount: Int,
    val issuanceRequestsCount: Int,
    val creditLotsCount: Int,
)

@Dao
interface ProductDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: ProductEntity): Long

    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(entity: ProductEntity): Int

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProductEntity?

    @Query("SELECT * FROM products WHERE product_id = :productId LIMIT 1")
    suspend fun getByProductId(productId: String): ProductEntity?

    @Query("SELECT * FROM products WHERE product_id = :productId LIMIT 1")
    fun observeByProductId(productId: String): Flow<ProductEntity?>

    @Query("SELECT * FROM products ORDER BY product_id ASC")
    fun observeAll(): Flow<List<ProductEntity>>

    @Query("SELECT COUNT(*) FROM products")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM products WHERE status = :status")
    suspend fun countByStatus(status: com.sumberbarokah.adminapp.data.local.entity.ProductStatus): Int

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM tenants WHERE product_id = :productId) AS tenantsCount,
            (SELECT COUNT(*) FROM devices WHERE product_id = :productId) AS devicesCount,
            (SELECT COUNT(*) FROM plans WHERE product_id = :productId) AS plansCount,
            (SELECT COUNT(*) FROM subscriptions WHERE product_id = :productId) AS subscriptionsCount,
            (SELECT COUNT(*) FROM payments WHERE product_id = :productId) AS paymentsCount,
            (SELECT COUNT(*) FROM license_records WHERE product_id = :productId) AS licenseRecordsCount,
            (SELECT COUNT(*) FROM issuance_requests WHERE product_id = :productId) AS issuanceRequestsCount,
            (SELECT COUNT(*) FROM credit_lots WHERE product_id = :productId) AS creditLotsCount
        """,
    )
    suspend fun getRelatedCounts(productId: String): ProductRelatedCountsTuple
}
