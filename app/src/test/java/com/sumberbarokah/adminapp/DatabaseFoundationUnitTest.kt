package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.DatabaseSeeder
import com.sumberbarokah.adminapp.core.database.DatabaseTypeConverters
import com.sumberbarokah.adminapp.core.database.migration.AppDatabaseMigrations
import com.sumberbarokah.adminapp.data.local.entity.AdminSecurityStateEntity
import com.sumberbarokah.adminapp.data.local.entity.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.AuditActorType
import com.sumberbarokah.adminapp.data.local.entity.AuditOutcome
import com.sumberbarokah.adminapp.data.local.entity.BackupStatus
import com.sumberbarokah.adminapp.data.local.entity.CreditEvidenceStatus
import com.sumberbarokah.adminapp.data.local.entity.CreditLedgerEntryType
import com.sumberbarokah.adminapp.data.local.entity.CreditLotStatus
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.DeviceBindingAction
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestStatus
import com.sumberbarokah.adminapp.data.local.entity.LicenseStatus
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.data.local.entity.PaymentMethod
import com.sumberbarokah.adminapp.data.local.entity.PaymentStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanType
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyRole
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyStatus
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionSource
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseFoundationUnitTest {

    private val converters = DatabaseTypeConverters()

    @Test
    fun typeConverters_roundTripAllEnumValues() {
        IntegrationStatus.entries.forEach {
            assertEquals(it, converters.toIntegrationStatus(converters.fromIntegrationStatus(it)))
        }
        ProductStatus.entries.forEach {
            assertEquals(it, converters.toProductStatus(converters.fromProductStatus(it)))
        }
        CustomerModel.entries.forEach {
            assertEquals(it, converters.toCustomerModel(converters.fromCustomerModel(it)))
        }
        TenantStatus.entries.forEach {
            assertEquals(it, converters.toTenantStatus(converters.fromTenantStatus(it)))
        }
        DeviceStatus.entries.forEach {
            assertEquals(it, converters.toDeviceStatus(converters.fromDeviceStatus(it)))
        }
        assertNull(converters.fromDeviceStatus(null))
        assertNull(converters.toDeviceStatus(null))
        DeviceBindingAction.entries.forEach {
            assertEquals(it, converters.toDeviceBindingAction(converters.fromDeviceBindingAction(it)))
        }
        PlanType.entries.forEach {
            assertEquals(it, converters.toPlanType(converters.fromPlanType(it)))
        }
        PlanStatus.entries.forEach {
            assertEquals(it, converters.toPlanStatus(converters.fromPlanStatus(it)))
        }
        SubscriptionStatus.entries.forEach {
            assertEquals(it, converters.toSubscriptionStatus(converters.fromSubscriptionStatus(it)))
        }
        SubscriptionSource.entries.forEach {
            assertEquals(it, converters.toSubscriptionSource(converters.fromSubscriptionSource(it)))
        }
        PaymentMethod.entries.forEach {
            assertEquals(it, converters.toPaymentMethod(converters.fromPaymentMethod(it)))
        }
        PaymentStatus.entries.forEach {
            assertEquals(it, converters.toPaymentStatus(converters.fromPaymentStatus(it)))
        }
        PaymentAllocationTargetType.entries.forEach {
            assertEquals(
                it,
                converters.toPaymentAllocationTargetType(
                    converters.fromPaymentAllocationTargetType(it),
                ),
            )
        }
        LicenseStatus.entries.forEach {
            assertEquals(it, converters.toLicenseStatus(converters.fromLicenseStatus(it)))
        }
        IssuanceRequestStatus.entries.forEach {
            assertEquals(
                it,
                converters.toIssuanceRequestStatus(converters.fromIssuanceRequestStatus(it)),
            )
        }
        SigningKeyRole.entries.forEach {
            assertEquals(it, converters.toSigningKeyRole(converters.fromSigningKeyRole(it)))
        }
        SigningKeyStatus.entries.forEach {
            assertEquals(it, converters.toSigningKeyStatus(converters.fromSigningKeyStatus(it)))
        }
        CreditLotStatus.entries.forEach {
            assertEquals(it, converters.toCreditLotStatus(converters.fromCreditLotStatus(it)))
        }
        CreditLedgerEntryType.entries.forEach {
            assertEquals(
                it,
                converters.toCreditLedgerEntryType(converters.fromCreditLedgerEntryType(it)),
            )
        }
        CreditEvidenceStatus.entries.forEach {
            assertEquals(
                it,
                converters.toCreditEvidenceStatus(converters.fromCreditEvidenceStatus(it)),
            )
        }
        AuditActorType.entries.forEach {
            assertEquals(it, converters.toAuditActorType(converters.fromAuditActorType(it)))
        }
        AuditOutcome.entries.forEach {
            assertEquals(it, converters.toAuditOutcome(converters.fromAuditOutcome(it)))
        }
        BackupStatus.entries.forEach {
            assertEquals(it, converters.toBackupStatus(converters.fromBackupStatus(it)))
        }
        AdministratorDeviceStatus.entries.forEach {
            assertEquals(
                it,
                converters.toAdministratorDeviceStatus(converters.fromAdministratorDeviceStatus(it)),
            )
        }
    }

    @Test
    fun typeConverters_rejectUnknownValuesInsteadOfDefaulting() {
        val unknown = "UNKNOWN_VALUE"
        assertThrows(IllegalArgumentException::class.java) { converters.toIntegrationStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toProductStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toCustomerModel(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toTenantStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toDeviceStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toDeviceBindingAction(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toPlanType(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toPlanStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toSubscriptionStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toSubscriptionSource(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toPaymentMethod(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toPaymentStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toPaymentAllocationTargetType(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toLicenseStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toIssuanceRequestStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toSigningKeyRole(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toSigningKeyStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toCreditLotStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toCreditLedgerEntryType(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toCreditEvidenceStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toAuditActorType(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toAuditOutcome(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toBackupStatus(unknown) }
        assertThrows(IllegalArgumentException::class.java) { converters.toAdministratorDeviceStatus(unknown) }
    }

    @Test
    fun initialSeed_containsOnlyPosAndLaundryWithHonestDisabledStatus() {
        val products = DatabaseSeeder.INITIAL_PRODUCTS
        assertEquals(2, products.size)
        assertEquals(2, products.map { it.id }.toSet().size)
        assertEquals(2, products.map { it.productId }.toSet().size)

        val pos = products.single { it.productId == "POS_PARFUM" }
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, pos.integrationStatus)
        assertEquals(ProductStatus.ACTIVE, pos.status)
        assertEquals("com.sumberbarokah.parfummatrix", pos.applicationId)
        assertEquals("com.sumberbarokah.posparfumrefill", pos.androidNamespace)

        val laundry = products.single { it.productId == "LAUNDRY_MANAGEMENT" }
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, laundry.integrationStatus)
        assertEquals(ProductStatus.ACTIVE, laundry.status)
        assertEquals("com.sumberbarokah.zamira", laundry.applicationId)
        assertEquals("com.nizamkhadijah.laundrymanagement", laundry.androidNamespace)
    }

    @Test
    fun databaseVersionAndMigrationRegistry_matchT01Baseline() {
        assertEquals(2, AppDatabase.DATABASE_VERSION)
        assertEquals(1, AppDatabaseMigrations.ALL_MIGRATIONS.size)
        assertEquals(1, AppDatabaseMigrations.MIGRATION_1_2.startVersion)
        assertEquals(2, AppDatabaseMigrations.MIGRATION_1_2.endVersion)
        assertEquals(1, AdminSecurityStateEntity.SINGLETON_ID)
    }
}
