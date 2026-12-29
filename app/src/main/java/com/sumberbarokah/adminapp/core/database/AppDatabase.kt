package com.sumberbarokah.adminapp.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.sumberbarokah.adminapp.data.local.dao.AdminSecurityStateDao
import com.sumberbarokah.adminapp.data.local.dao.AuditEventDao
import com.sumberbarokah.adminapp.data.local.dao.BackupRecordDao
import com.sumberbarokah.adminapp.data.local.dao.CreditLedgerDao
import com.sumberbarokah.adminapp.data.local.dao.CreditLotDao
import com.sumberbarokah.adminapp.data.local.dao.DeviceBindingHistoryDao
import com.sumberbarokah.adminapp.data.local.dao.DeviceDao
import com.sumberbarokah.adminapp.data.local.dao.IssuanceRequestDao
import com.sumberbarokah.adminapp.data.local.dao.LicenseRecordDao
import com.sumberbarokah.adminapp.data.local.dao.PaymentAllocationDao
import com.sumberbarokah.adminapp.data.local.dao.PaymentDao
import com.sumberbarokah.adminapp.data.local.dao.PlanDao
import com.sumberbarokah.adminapp.data.local.dao.PlanEntitlementDao
import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.SigningKeyDao
import com.sumberbarokah.adminapp.data.local.dao.SubscriptionDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.entity.AdminSecurityStateEntity
import com.sumberbarokah.adminapp.data.local.entity.AuditEventEntity
import com.sumberbarokah.adminapp.data.local.entity.BackupRecordEntity
import com.sumberbarokah.adminapp.data.local.entity.CreditLedgerEntity
import com.sumberbarokah.adminapp.data.local.entity.CreditLotEntity
import com.sumberbarokah.adminapp.data.local.entity.DeviceBindingHistoryEntity
import com.sumberbarokah.adminapp.data.local.entity.DeviceEntity
import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestEntity
import com.sumberbarokah.adminapp.data.local.entity.LicenseRecordEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanEntitlementEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyEntity
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity

@Database(
    entities = [
        ProductEntity::class,
        TenantEntity::class,
        DeviceEntity::class,
        DeviceBindingHistoryEntity::class,
        PlanEntity::class,
        PlanEntitlementEntity::class,
        SubscriptionEntity::class,
        PaymentEntity::class,
        PaymentAllocationEntity::class,
        LicenseRecordEntity::class,
        IssuanceRequestEntity::class,
        SigningKeyEntity::class,
        CreditLotEntity::class,
        CreditLedgerEntity::class,
        AuditEventEntity::class,
        BackupRecordEntity::class,
        AdminSecurityStateEntity::class,
    ],
    version = AppDatabase.DATABASE_VERSION,
    exportSchema = true,
)
@TypeConverters(DatabaseTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun productDao(): ProductDao
    abstract fun tenantDao(): TenantDao
    abstract fun deviceDao(): DeviceDao
    abstract fun deviceBindingHistoryDao(): DeviceBindingHistoryDao
    abstract fun planDao(): PlanDao
    abstract fun planEntitlementDao(): PlanEntitlementDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun paymentDao(): PaymentDao
    abstract fun paymentAllocationDao(): PaymentAllocationDao
    abstract fun licenseRecordDao(): LicenseRecordDao
    abstract fun issuanceRequestDao(): IssuanceRequestDao
    abstract fun signingKeyDao(): SigningKeyDao
    abstract fun creditLotDao(): CreditLotDao
    abstract fun creditLedgerDao(): CreditLedgerDao
    abstract fun auditEventDao(): AuditEventDao
    abstract fun backupRecordDao(): BackupRecordDao
    abstract fun adminSecurityStateDao(): AdminSecurityStateDao

    companion object {
        const val DATABASE_NAME = "platform_admin.db"
        const val DATABASE_VERSION = 2
    }
}
