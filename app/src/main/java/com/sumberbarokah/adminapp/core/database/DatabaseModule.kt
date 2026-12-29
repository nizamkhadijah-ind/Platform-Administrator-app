package com.sumberbarokah.adminapp.core.database

import android.content.Context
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
    fun provideDatabaseLifecycleManager(
        @ApplicationContext context: Context,
    ): DatabaseLifecycleManager = DatabaseLifecycleManager(context)

    @Provides
    fun provideAppDatabase(
        manager: DatabaseLifecycleManager,
    ): AppDatabase = manager.requireOpenDatabase()

    @Provides
    @Singleton
    fun provideProductDao(manager: DatabaseLifecycleManager): ProductDao =
        manager.daoProxy { it.productDao() }

    @Provides
    @Singleton
    fun provideTenantDao(manager: DatabaseLifecycleManager): TenantDao =
        manager.daoProxy { it.tenantDao() }

    @Provides
    @Singleton
    fun provideDeviceDao(manager: DatabaseLifecycleManager): DeviceDao =
        manager.daoProxy { it.deviceDao() }

    @Provides
    @Singleton
    fun provideDeviceBindingHistoryDao(manager: DatabaseLifecycleManager): DeviceBindingHistoryDao =
        manager.daoProxy { it.deviceBindingHistoryDao() }

    @Provides
    @Singleton
    fun providePlanDao(manager: DatabaseLifecycleManager): PlanDao =
        manager.daoProxy { it.planDao() }

    @Provides
    @Singleton
    fun providePlanEntitlementDao(manager: DatabaseLifecycleManager): PlanEntitlementDao =
        manager.daoProxy { it.planEntitlementDao() }

    @Provides
    @Singleton
    fun provideSubscriptionDao(manager: DatabaseLifecycleManager): SubscriptionDao =
        manager.daoProxy { it.subscriptionDao() }

    @Provides
    @Singleton
    fun providePaymentDao(manager: DatabaseLifecycleManager): PaymentDao =
        manager.daoProxy { it.paymentDao() }

    @Provides
    @Singleton
    fun providePaymentAllocationDao(manager: DatabaseLifecycleManager): PaymentAllocationDao =
        manager.daoProxy { it.paymentAllocationDao() }

    @Provides
    @Singleton
    fun provideLicenseRecordDao(manager: DatabaseLifecycleManager): LicenseRecordDao =
        manager.daoProxy { it.licenseRecordDao() }

    @Provides
    @Singleton
    fun provideIssuanceRequestDao(manager: DatabaseLifecycleManager): IssuanceRequestDao =
        manager.daoProxy { it.issuanceRequestDao() }

    @Provides
    @Singleton
    fun provideSigningKeyDao(manager: DatabaseLifecycleManager): SigningKeyDao =
        manager.daoProxy { it.signingKeyDao() }

    @Provides
    @Singleton
    fun provideCreditLotDao(manager: DatabaseLifecycleManager): CreditLotDao =
        manager.daoProxy { it.creditLotDao() }

    @Provides
    @Singleton
    fun provideCreditLedgerDao(manager: DatabaseLifecycleManager): CreditLedgerDao =
        manager.daoProxy { it.creditLedgerDao() }

    @Provides
    @Singleton
    fun provideAuditEventDao(manager: DatabaseLifecycleManager): AuditEventDao =
        manager.daoProxy { it.auditEventDao() }

    @Provides
    @Singleton
    fun provideBackupRecordDao(manager: DatabaseLifecycleManager): BackupRecordDao =
        manager.daoProxy { it.backupRecordDao() }

    @Provides
    @Singleton
    fun provideAdminSecurityStateDao(manager: DatabaseLifecycleManager): AdminSecurityStateDao =
        manager.daoProxy { it.adminSecurityStateDao() }
}
