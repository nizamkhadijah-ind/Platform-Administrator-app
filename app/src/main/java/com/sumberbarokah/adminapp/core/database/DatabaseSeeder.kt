package com.sumberbarokah.adminapp.core.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus

/**
 * Seed awal produk dan trigger integritas SQLite untuk fondasi T01.
 *
 * Status integrasi bersifat jujur:
 * - POS_PARFUM tetap DISABLED_PENDING_CONTRACT hingga kontrak POS & kriptografi final diverifikasi.
 * - LAUNDRY_MANAGEMENT wajib DISABLED_PENDING_CONTRACT.
 */
object DatabaseSeeder {

    const val SEED_TIMESTAMP_EPOCH_MS: Long = 0L

    val INITIAL_PRODUCTS: List<ProductEntity> = listOf(
        ProductEntity(
            id = "00000000-0000-4000-8000-000000000001",
            productId = "POS_PARFUM",
            name = "POS Parfum Refill",
            applicationId = "com.sumberbarokah.parfummatrix",
            androidNamespace = "com.sumberbarokah.posparfumrefill",
            currentContractVersion = "PENDING_VERIFICATION",
            adapterKey = "pos_parfum",
            integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
            status = ProductStatus.ACTIVE,
            metadataJson = "{}",
            createdAt = SEED_TIMESTAMP_EPOCH_MS,
            updatedAt = SEED_TIMESTAMP_EPOCH_MS,
        ),
        ProductEntity(
            id = "00000000-0000-4000-8000-000000000002",
            productId = "LAUNDRY_MANAGEMENT",
            name = "Laundry Management / Zamira Wash",
            applicationId = "com.sumberbarokah.zamira",
            androidNamespace = "com.nizamkhadijah.laundrymanagement",
            currentContractVersion = "PENDING_CONTRACT",
            adapterKey = "laundry_management",
            integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
            status = ProductStatus.ACTIVE,
            metadataJson = "{}",
            createdAt = SEED_TIMESTAMP_EPOCH_MS,
            updatedAt = SEED_TIMESTAMP_EPOCH_MS,
        ),
    )

    private const val TRIGGER_ADMIN_SECURITY_INSERT = """
        CREATE TRIGGER IF NOT EXISTS trg_admin_security_state_singleton_insert
        BEFORE INSERT ON admin_security_state
        WHEN NEW.id != 1
        BEGIN
            SELECT RAISE(ABORT, 'admin_security_state only allows singleton row id = 1');
        END
    """

    private const val TRIGGER_ADMIN_SECURITY_UPDATE = """
        CREATE TRIGGER IF NOT EXISTS trg_admin_security_state_singleton_update
        BEFORE UPDATE OF id ON admin_security_state
        WHEN NEW.id != 1
        BEGIN
            SELECT RAISE(ABORT, 'admin_security_state only allows singleton row id = 1');
        END
    """

    fun ensureIntegrityTriggers(db: SupportSQLiteDatabase) {
        db.execSQL(TRIGGER_ADMIN_SECURITY_INSERT)
        db.execSQL(TRIGGER_ADMIN_SECURITY_UPDATE)
    }

    /**
     * Seed dua produk awal secara idempotent dalam satu transaksi SQLite.
     * INSERT OR IGNORE memastikan pembukaan ulang database tidak menduplikasi
     * maupun menimpa perubahan metadata produk yang sah.
     */
    fun seedInitialProducts(db: SupportSQLiteDatabase) {
        db.beginTransaction()
        try {
            ensureIntegrityTriggers(db)
            for (product in INITIAL_PRODUCTS) {
                val values = ContentValues().apply {
                    put("id", product.id)
                    put("product_id", product.productId)
                    put("name", product.name)
                    put("application_id", product.applicationId)
                    put("android_namespace", product.androidNamespace)
                    put("current_contract_version", product.currentContractVersion)
                    put("adapter_key", product.adapterKey)
                    put("integration_status", product.integrationStatus.name)
                    put("status", product.status.name)
                    put("metadata_json", product.metadataJson)
                    put("created_at", product.createdAt)
                    put("updated_at", product.updatedAt)
                }
                db.insert("products", SQLiteDatabase.CONFLICT_IGNORE, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}

class AppDatabaseCallback : RoomDatabase.Callback() {

    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        DatabaseSeeder.seedInitialProducts(db)
    }

    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        if (!db.inTransaction()) {
            db.setForeignKeyConstraintsEnabled(true)
        }
        if (!db.isReadOnly) {
            DatabaseSeeder.seedInitialProducts(db)
        }
    }
}
