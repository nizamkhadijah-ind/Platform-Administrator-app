package com.sumberbarokah.adminapp.core.database

import android.content.Context
import androidx.room.Room
import com.sumberbarokah.adminapp.core.database.migration.AppDatabaseMigrations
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
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context,
    ): AppDatabase = Room.databaseBuilder(
        context,
        AppDatabase::class.java,
        AppDatabase.DATABASE_NAME,
    )
        .addMigrations(*AppDatabaseMigrations.ALL_MIGRATIONS)
        .addCallback(AppDatabaseCallback())
        .build()

    @Provides
    fun provideProductDao(db: AppDatabase): ProductDao = db.productDao()

    @Provides
    fun provideTenantDao(db: AppDatabase): TenantDao = db.tenantDao()

    @Provides
    fun provideDeviceDao(db: AppDatabase): DeviceDao = db.deviceDao()

    @Provides
    fun provideDeviceBindingHistoryDao(db: AppDatabase): DeviceBindingHistoryDao =
        db.deviceBindingHistoryDao()

    @Provides
    fun providePlanDao(db: AppDatabase): PlanDao = db.planDao()

    @Provides
    fun providePlanEntitlementDao(db: AppDatabase): PlanEntitlementDao = db.planEntitlementDao()

    @Provides
    fun provideSubscriptionDao(db: AppDatabase): SubscriptionDao = db.subscriptionDao()

    @Provides
    fun providePaymentDao(db: AppDatabase): PaymentDao = db.paymentDao()

    @Provides
    fun providePaymentAllocationDao(db: AppDatabase): PaymentAllocationDao =
        db.paymentAllocationDao()

    @Provides
    fun provideLicenseRecordDao(db: AppDatabase): LicenseRecordDao = db.licenseRecordDao()

    @Provides
    fun provideIssuanceRequestDao(db: AppDatabase): IssuanceRequestDao = db.issuanceRequestDao()

    @Provides
    fun provideSigningKeyDao(db: AppDatabase): SigningKeyDao = db.signingKeyDao()

    @Provides
    fun provideCreditLotDao(db: AppDatabase): CreditLotDao = db.creditLotDao()

    @Provides
    fun provideCreditLedgerDao(db: AppDatabase): CreditLedgerDao = db.creditLedgerDao()

    @Provides
    fun provideAuditEventDao(db: AppDatabase): AuditEventDao = db.auditEventDao()

    @Provides
    fun provideBackupRecordDao(db: AppDatabase): BackupRecordDao = db.backupRecordDao()

    @Provides
    fun provideAdminSecurityStateDao(db: AppDatabase): AdminSecurityStateDao =
        db.adminSecurityStateDao()
}
