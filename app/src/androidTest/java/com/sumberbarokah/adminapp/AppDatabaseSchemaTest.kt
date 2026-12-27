package com.sumberbarokah.adminapp

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.core.database.DatabaseSeeder
import com.sumberbarokah.adminapp.core.database.migration.AppDatabaseMigrations
import com.sumberbarokah.adminapp.data.local.entity.AdminSecurityStateEntity
import com.sumberbarokah.adminapp.data.local.entity.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.AuditActorType
import com.sumberbarokah.adminapp.data.local.entity.AuditEventEntity
import com.sumberbarokah.adminapp.data.local.entity.AuditOutcome
import com.sumberbarokah.adminapp.data.local.entity.BackupRecordEntity
import com.sumberbarokah.adminapp.data.local.entity.BackupStatus
import com.sumberbarokah.adminapp.data.local.entity.CreditEvidenceStatus
import com.sumberbarokah.adminapp.data.local.entity.CreditLedgerEntity
import com.sumberbarokah.adminapp.data.local.entity.CreditLedgerEntryType
import com.sumberbarokah.adminapp.data.local.entity.CreditLotEntity
import com.sumberbarokah.adminapp.data.local.entity.CreditLotStatus
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.DeviceBindingAction
import com.sumberbarokah.adminapp.data.local.entity.DeviceBindingHistoryEntity
import com.sumberbarokah.adminapp.data.local.entity.DeviceEntity
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.IntegrationStatus
import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestEntity
import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestStatus
import com.sumberbarokah.adminapp.data.local.entity.LicenseRecordEntity
import com.sumberbarokah.adminapp.data.local.entity.LicenseStatus
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.data.local.entity.PaymentEntity
import com.sumberbarokah.adminapp.data.local.entity.PaymentMethod
import com.sumberbarokah.adminapp.data.local.entity.PaymentStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanEntitlementEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanEntity
import com.sumberbarokah.adminapp.data.local.entity.PlanStatus
import com.sumberbarokah.adminapp.data.local.entity.PlanType
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyEntity
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyRole
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyStatus
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionEntity
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionSource
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDatabaseSchemaTest {

    private lateinit var database: AppDatabase
    private lateinit var sqliteDb: SupportSQLiteDatabase

    private val expectedTables = setOf(
        "products",
        "tenants",
        "devices",
        "device_binding_history",
        "plans",
        "plan_entitlements",
        "subscriptions",
        "payments",
        "payment_allocations",
        "license_records",
        "issuance_requests",
        "signing_keys",
        "credit_lots",
        "credit_ledger",
        "audit_events",
        "backup_records",
        "admin_security_state",
    )

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addMigrations(*AppDatabaseMigrations.ALL_MIGRATIONS)
            .addCallback(AppDatabaseCallback())
            .build()
        sqliteDb = database.openHelper.writableDatabase
    }

    @After
    fun tearDown() {
        if (::database.isInitialized && database.isOpen) {
            database.close()
        }
    }

    @Test
    fun database_createsAll17TablesWithExactColumnsAndNoSecretColumns() {
        val actualTables = mutableSetOf<String>()
        sqliteDb.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT IN ('android_metadata', 'sqlite_sequence', 'room_master_table')",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                actualTables.add(cursor.getString(0))
            }
        }
        assertEquals(expectedTables, actualTables)

        val expectedColumns = mapOf(
            "products" to listOf(
                "id", "product_id", "name", "application_id", "android_namespace",
                "current_contract_version", "adapter_key", "integration_status",
                "status", "metadata_json", "created_at", "updated_at",
            ),
            "tenants" to listOf(
                "id", "tenant_id", "product_id", "customer_model", "display_name",
                "owner_name", "contact_phone", "email", "business_reference",
                "status", "notes", "created_at", "updated_at",
            ),
            "devices" to listOf(
                "id", "device_id", "product_id", "tenant_id", "device_label",
                "app_version", "contract_version", "status", "first_seen_at",
                "authorized_at", "revoked_at", "created_at", "updated_at",
            ),
            "device_binding_history" to listOf(
                "id", "device_id_ref", "related_device_id_ref", "action",
                "previous_status", "new_status", "reason", "occurred_at", "audit_id",
            ),
            "plans" to listOf(
                "id", "plan_id", "product_id", "name", "price_amount", "currency",
                "duration_days", "plan_type", "status", "grace_days", "max_devices",
                "created_at", "updated_at",
            ),
            "plan_entitlements" to listOf(
                "id", "plan_id_ref", "entitlement_key", "entitlement_value", "created_at",
            ),
            "subscriptions" to listOf(
                "id", "subscription_id", "product_id", "tenant_id", "plan_id_ref",
                "status", "started_at", "valid_until", "grace_until", "auto_renew",
                "source", "created_at", "updated_at",
            ),
            "payments" to listOf(
                "id", "payment_id", "product_id", "tenant_id", "amount", "currency",
                "method", "reference_number", "proof_uri", "paid_at", "status",
                "verified_at", "verification_note", "created_at", "updated_at",
            ),
            "payment_allocations" to listOf(
                "id", "payment_id_ref", "target_type", "target_id",
                "allocated_amount", "created_at",
            ),
            "license_records" to listOf(
                "id", "license_id", "product_id", "tenant_id", "device_id_ref",
                "subscription_id_ref", "plan_id_ref", "license_sequence", "status",
                "issued_at", "valid_from", "valid_until", "entitlement_snapshot_json",
                "contract_version", "schema_version", "key_id", "payload_digest",
                "signature", "created_at",
            ),
            "issuance_requests" to listOf(
                "id", "request_id", "product_id", "tenant_id", "device_id",
                "challenge_digest", "request_digest", "contract_version",
                "received_at", "expires_at", "status", "rejection_code",
                "license_record_id", "response_digest", "created_at", "updated_at",
            ),
            "signing_keys" to listOf(
                "id", "key_id", "key_role", "algorithm", "public_key_pem",
                "public_key_fingerprint", "keystore_alias", "status",
                "valid_from", "valid_until", "root_certificate", "created_at", "updated_at",
            ),
            "credit_lots" to listOf(
                "id", "lot_id", "product_id", "tenant_id", "granted_quantity",
                "received_at", "expires_at", "source_payment_id_ref", "status",
                "created_at", "updated_at",
            ),
            "credit_ledger" to listOf(
                "id", "entry_id", "lot_id_ref", "tenant_id", "entry_type",
                "quantity_delta", "occurred_at", "source_reference",
                "evidence_digest", "evidence_status", "note", "created_at",
            ),
            "audit_events" to listOf(
                "id", "event_id", "actor_type", "actor_id", "action",
                "entity_type", "entity_id", "outcome", "reason", "metadata_json",
                "occurred_at", "previous_event_digest", "event_digest",
            ),
            "backup_records" to listOf(
                "id", "backup_id", "file_uri", "schema_version", "app_version",
                "created_at", "file_size", "cipher_suite", "kdf_id", "salt_base64",
                "integrity_digest", "status", "note",
            ),
            "admin_security_state" to listOf(
                "id", "pin_verifier", "pin_salt", "failed_attempts", "lockout_until",
                "active_signing_key_id", "administrator_device_status",
                "last_security_check_at", "created_at", "updated_at",
            ),
        )

        expectedColumns.forEach { (table, expected) ->
            val actual = mutableListOf<String>()
            sqliteDb.query("PRAGMA table_info(`$table`)").use { cursor ->
                while (cursor.moveToNext()) {
                    actual.add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
                }
            }
            assertEquals("Column mismatch for $table", expected, actual)
            assertFalse("Forbidden private_key column found in $table", actual.contains("private_key"))
            assertFalse("Forbidden password column found in $table", actual.contains("password"))
            assertFalse("Forbidden derived_key column found in $table", actual.contains("derived_key"))
        }
    }

    @Test
    fun seedProducts_areHonestAndIdempotent() = runTest {
        assertEquals(2, database.productDao().count())

        val pos = database.productDao().getByProductId("POS_PARFUM")
        assertNotNull(pos)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, pos!!.integrationStatus)
        assertEquals(ProductStatus.ACTIVE, pos.status)

        val laundry = database.productDao().getByProductId("LAUNDRY_MANAGEMENT")
        assertNotNull(laundry)
        assertEquals(IntegrationStatus.DISABLED_PENDING_CONTRACT, laundry!!.integrationStatus)
        assertEquals(ProductStatus.ACTIVE, laundry.status)

        // Running seed again must not duplicate or fail.
        DatabaseSeeder.seedInitialProducts(sqliteDb)
        DatabaseSeeder.seedInitialProducts(sqliteDb)
        assertEquals(2, database.productDao().count())
    }

    @Test
    fun foreignKeys_areEnabledAndRejectOrphanReferences() = runTest {
        sqliteDb.query("PRAGMA foreign_keys").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }

        assertConstraintFailure {
            database.tenantDao().insert(sampleTenant(productId = "MISSING_PRODUCT"))
        }
        assertConstraintFailure {
            database.deviceDao().insert(sampleDevice(productId = "POS_PARFUM", tenantId = "MISSING_TENANT"))
        }
        assertConstraintFailure {
            database.deviceBindingHistoryDao().insert(sampleBindingHistory(deviceIdRef = "MISSING_DEVICE"))
        }
        assertConstraintFailure {
            database.planDao().insert(samplePlan(productId = "MISSING_PRODUCT"))
        }
        assertConstraintFailure {
            database.planEntitlementDao().insert(sampleEntitlement(planIdRef = "MISSING_PLAN"))
        }
        assertConstraintFailure {
            database.subscriptionDao().insert(sampleSubscription(tenantId = "MISSING_TENANT", planIdRef = "MISSING_PLAN"))
        }
        assertConstraintFailure {
            database.paymentDao().insert(samplePayment(tenantId = "MISSING_TENANT"))
        }
        assertConstraintFailure {
            database.paymentAllocationDao().insert(sampleAllocation(paymentIdRef = "MISSING_PAYMENT"))
        }
        assertConstraintFailure {
            database.licenseRecordDao().insert(sampleLicense(tenantId = "MISSING_TENANT", deviceIdRef = "MISSING_DEVICE"))
        }
        assertConstraintFailure {
            database.issuanceRequestDao().insert(sampleIssuanceRequest(tenantId = "MISSING_TENANT"))
        }
        assertConstraintFailure {
            database.creditLotDao().insert(sampleCreditLot(tenantId = "MISSING_TENANT"))
        }
        assertConstraintFailure {
            database.creditLedgerDao().insert(sampleCreditLedger(lotIdRef = "MISSING_LOT", tenantId = "MISSING_TENANT"))
        }
        assertConstraintFailure {
            database.adminSecurityStateDao().insert(
                sampleAdminSecurityState(id = 1, activeSigningKeyId = "MISSING_KEY"),
            )
        }

        // Verify optional FK columns also reject orphan references when non-null.
        val tenant = sampleTenant(id = "fk-t1", tenantId = "FK-TENANT-1", productId = "POS_PARFUM")
        val device = sampleDevice(id = "fk-d1", deviceId = "FK-DEV-1", productId = "POS_PARFUM", tenantId = "FK-TENANT-1")
        database.tenantDao().insert(tenant)
        database.deviceDao().insert(device)

        assertConstraintFailure {
            database.deviceBindingHistoryDao().insert(
                sampleBindingHistory(deviceIdRef = "fk-d1").copy(relatedDeviceIdRef = "MISSING_DEVICE"),
            )
        }
        assertConstraintFailure {
            database.deviceBindingHistoryDao().insert(
                sampleBindingHistory(deviceIdRef = "fk-d1").copy(auditId = "MISSING_AUDIT"),
            )
        }
        assertConstraintFailure {
            database.licenseRecordDao().insert(
                sampleLicense(tenantId = "FK-TENANT-1", deviceIdRef = "fk-d1", subscriptionIdRef = "MISSING_SUB"),
            )
        }
        assertConstraintFailure {
            database.licenseRecordDao().insert(
                sampleLicense(tenantId = "FK-TENANT-1", deviceIdRef = "fk-d1", planIdRef = "MISSING_PLAN"),
            )
        }
        assertConstraintFailure {
            database.issuanceRequestDao().insert(
                sampleIssuanceRequest(tenantId = "FK-TENANT-1").copy(licenseRecordId = "MISSING_LICENSE"),
            )
        }
        assertConstraintFailure {
            database.creditLotDao().insert(
                sampleCreditLot(tenantId = "FK-TENANT-1").copy(sourcePaymentIdRef = "MISSING_PAYMENT"),
            )
        }
    }

    @Test
    fun uniqueConstraints_rejectDuplicates() = runTest {
        val tenant = sampleTenant(id = "t-1", tenantId = "TENANT-001", productId = "POS_PARFUM")
        val plan = samplePlan(id = "pl-1", planId = "PLAN-001", productId = "POS_PARFUM")
        val device = sampleDevice(id = "d-1", deviceId = "DEV-001", productId = "POS_PARFUM", tenantId = "TENANT-001")
        val payment = samplePayment(id = "pay-1", paymentId = "PAY-001", tenantId = "TENANT-001")
        val subscription = sampleSubscription(id = "sub-1", subscriptionId = "SUB-001", tenantId = "TENANT-001", planIdRef = "pl-1")
        val license = sampleLicense(id = "lic-1", licenseId = "LIC-001", tenantId = "TENANT-001", deviceIdRef = "d-1", subscriptionIdRef = "sub-1", planIdRef = "pl-1")
        val lot = sampleCreditLot(id = "lot-1", lotId = "LOT-001", tenantId = "TENANT-001")

        database.tenantDao().insert(tenant)
        database.planDao().insert(plan)
        database.deviceDao().insert(device)
        database.paymentDao().insert(payment)
        database.subscriptionDao().insert(subscription)
        database.licenseRecordDao().insert(license)
        database.creditLotDao().insert(lot)

        assertConstraintFailure {
            database.productDao().insert(sampleProduct(id = "p-dup", productId = "POS_PARFUM"))
        }
        assertConstraintFailure {
            database.tenantDao().insert(tenant.copy(id = "t-2"))
        }
        assertConstraintFailure {
            database.deviceDao().insert(device.copy(id = "d-2"))
        }
        assertConstraintFailure {
            database.planDao().insert(plan.copy(id = "pl-2"))
        }
        database.planEntitlementDao().insert(sampleEntitlement(id = "pe-1", planIdRef = "pl-1", key = "max_outlets"))
        assertConstraintFailure {
            database.planEntitlementDao().insert(sampleEntitlement(id = "pe-2", planIdRef = "pl-1", key = "max_outlets"))
        }
        assertConstraintFailure {
            database.subscriptionDao().insert(subscription.copy(id = "sub-2"))
        }
        assertConstraintFailure {
            database.paymentDao().insert(payment.copy(id = "pay-2"))
        }
        assertConstraintFailure {
            database.licenseRecordDao().insert(license.copy(id = "lic-2", licenseId = "LIC-002"))
        }
        database.issuanceRequestDao().insert(sampleIssuanceRequest(id = "ir-1", requestId = "REQ-001", tenantId = "TENANT-001"))
        assertConstraintFailure {
            database.issuanceRequestDao().insert(sampleIssuanceRequest(id = "ir-2", requestId = "REQ-001", tenantId = "TENANT-001"))
        }
        database.signingKeyDao().insert(sampleSigningKey(id = "sk-1", keyId = "KEY-001"))
        assertConstraintFailure {
            database.signingKeyDao().insert(sampleSigningKey(id = "sk-2", keyId = "KEY-001"))
        }
        assertConstraintFailure {
            database.creditLotDao().insert(lot.copy(id = "lot-2"))
        }
        database.creditLedgerDao().insert(sampleCreditLedger(id = "cl-1", entryId = "ENT-001", lotIdRef = "lot-1", tenantId = "TENANT-001"))
        assertConstraintFailure {
            database.creditLedgerDao().insert(sampleCreditLedger(id = "cl-2", entryId = "ENT-001", lotIdRef = "lot-1", tenantId = "TENANT-001"))
        }
        database.auditEventDao().insert(sampleAuditEvent(id = "ae-1", eventId = "EVT-001"))
        assertConstraintFailure {
            database.auditEventDao().insert(sampleAuditEvent(id = "ae-2", eventId = "EVT-001"))
        }
        database.backupRecordDao().insert(sampleBackupRecord(id = "br-1", backupId = "BKP-001"))
        assertConstraintFailure {
            database.backupRecordDao().insert(sampleBackupRecord(id = "br-2", backupId = "BKP-001"))
        }
    }

    @Test
    fun minimumIndexes_existPerSchemaSection6() {
        val requiredIndexes = listOf(
            "tenants" to listOf("product_id", "status"),
            "tenants" to listOf("display_name"),
            "devices" to listOf("product_id", "tenant_id", "status"),
            "plans" to listOf("product_id", "status"),
            "subscriptions" to listOf("tenant_id", "status"),
            "subscriptions" to listOf("product_id", "valid_until"),
            "payments" to listOf("tenant_id", "status"),
            "payments" to listOf("paid_at"),
            "license_records" to listOf("product_id", "tenant_id", "device_id_ref", "license_sequence"),
            "issuance_requests" to listOf("product_id", "request_id"),
            "credit_lots" to listOf("tenant_id", "status", "expires_at"),
            "credit_ledger" to listOf("lot_id_ref", "occurred_at"),
            "audit_events" to listOf("occurred_at"),
            "audit_events" to listOf("entity_type", "entity_id"),
        )

        requiredIndexes.forEach { (table, expectedCols) ->
            val found = mutableListOf<List<String>>()
            sqliteDb.query("PRAGMA index_list(`$table`)").use { listCursor ->
                while (listCursor.moveToNext()) {
                    val indexName = listCursor.getString(listCursor.getColumnIndexOrThrow("name"))
                    val cols = mutableListOf<String>()
                    sqliteDb.query("PRAGMA index_info(`$indexName`)").use { infoCursor ->
                        while (infoCursor.moveToNext()) {
                            cols.add(infoCursor.getString(infoCursor.getColumnIndexOrThrow("name")))
                        }
                    }
                    found.add(cols)
                }
            }
            assertTrue(
                "Missing index on $table($expectedCols). Found: $found",
                found.any { it == expectedCols },
            )
        }
    }

    @Test
    fun adminSecurityState_allowsOnlySingletonRowId1() = runTest {
        assertConstraintFailure {
            database.adminSecurityStateDao().insert(sampleAdminSecurityState(id = 0))
        }
        assertConstraintFailure {
            database.adminSecurityStateDao().insert(sampleAdminSecurityState(id = 2))
        }

        database.signingKeyDao().insert(sampleSigningKey(id = "sk-1", keyId = "KEY-ADMIN-1"))
        database.adminSecurityStateDao().insert(
            sampleAdminSecurityState(id = 1, activeSigningKeyId = "KEY-ADMIN-1"),
        )
        assertEquals(1, database.adminSecurityStateDao().count())
        assertNotNull(database.adminSecurityStateDao().getById(1))
    }

    @Test
    fun failedTransaction_rollsBackWithoutPartialData() = runTest {
        val tenant = sampleTenant(id = "tx-t1", tenantId = "TX-TENANT-1", productId = "POS_PARFUM")
        try {
            database.withTransaction {
                database.tenantDao().insert(tenant)
                // Force FK violation inside the same transaction
                database.deviceDao().insert(
                    sampleDevice(id = "tx-d1", productId = "POS_PARFUM", tenantId = "NO_SUCH_TENANT"),
                )
            }
            fail("Expected transaction failure due to FK violation")
        } catch (_: SQLiteConstraintException) {
            // Expected
        }
        assertEquals(0, database.tenantDao().count())
        assertEquals(0, database.deviceDao().count())
    }

    @Test
    fun exportedSchemaV1_isReadableByMigrationTestHelperAndClosesCleanly() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val testDbName = "schema-v1-verify.db"
        val helper = MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase::class.java,
        )
        try {
            val createdDb = helper.createDatabase(testDbName, AppDatabase.DATABASE_VERSION)
            assertTrue(createdDb.isOpen)
            assertEquals(AppDatabase.DATABASE_VERSION, createdDb.version)
            createdDb.close()
            assertFalse(createdDb.isOpen)
        } finally {
            context.deleteDatabase(testDbName)
        }
    }

    @Test
    fun database_closesCleanlyWithoutLeavingOpenConnection() {
        assertTrue(database.isOpen)
        assertTrue(sqliteDb.isOpen)

        database.close()

        assertFalse(database.isOpen)
        assertFalse(sqliteDb.isOpen)
    }

    private suspend fun assertConstraintFailure(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected SQLiteConstraintException")
        } catch (_: SQLiteConstraintException) {
            // Expected
        }
    }

    private fun sampleProduct(id: String, productId: String) = ProductEntity(
        id = id,
        productId = productId,
        name = "Duplicate",
        applicationId = null,
        androidNamespace = null,
        currentContractVersion = "PENDING",
        adapterKey = "dup",
        integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
        status = ProductStatus.ACTIVE,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun sampleTenant(
        id: String = "t-test",
        tenantId: String = "TENANT-TEST",
        productId: String = "POS_PARFUM",
    ) = TenantEntity(
        id = id,
        tenantId = tenantId,
        productId = productId,
        customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
        displayName = "Tenant Uji",
        ownerName = null,
        contactPhone = null,
        email = null,
        businessReference = null,
        status = TenantStatus.ACTIVE,
        notes = null,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun sampleDevice(
        id: String = "d-test",
        deviceId: String = "DEV-TEST",
        productId: String = "POS_PARFUM",
        tenantId: String = "TENANT-TEST",
    ) = DeviceEntity(
        id = id,
        deviceId = deviceId,
        productId = productId,
        tenantId = tenantId,
        deviceLabel = "Perangkat Uji",
        appVersion = "1.0.0",
        contractVersion = "PENDING",
        status = DeviceStatus.PENDING,
        firstSeenAt = 1L,
        authorizedAt = null,
        revokedAt = null,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun sampleBindingHistory(deviceIdRef: String) = DeviceBindingHistoryEntity(
        id = "dbh-test",
        deviceIdRef = deviceIdRef,
        relatedDeviceIdRef = null,
        action = DeviceBindingAction.REGISTERED,
        previousStatus = null,
        newStatus = DeviceStatus.PENDING,
        reason = "Test",
        occurredAt = 1L,
        auditId = null,
    )

    private fun samplePlan(
        id: String = "pl-test",
        planId: String = "PLAN-TEST",
        productId: String = "POS_PARFUM",
    ) = PlanEntity(
        id = id,
        planId = planId,
        productId = productId,
        name = "Paket Uji",
        priceAmount = 100_000L,
        currency = "IDR",
        durationDays = 30,
        planType = PlanType.SUBSCRIPTION,
        status = PlanStatus.ACTIVE,
        graceDays = 7,
        maxDevices = 1,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun sampleEntitlement(
        id: String = "pe-test",
        planIdRef: String,
        key: String = "feature_a",
    ) = PlanEntitlementEntity(
        id = id,
        planIdRef = planIdRef,
        entitlementKey = key,
        entitlementValue = "true",
        createdAt = 1L,
    )

    private fun sampleSubscription(
        id: String = "sub-test",
        subscriptionId: String = "SUB-TEST",
        tenantId: String,
        planIdRef: String,
    ) = SubscriptionEntity(
        id = id,
        subscriptionId = subscriptionId,
        productId = "POS_PARFUM",
        tenantId = tenantId,
        planIdRef = planIdRef,
        status = SubscriptionStatus.PENDING,
        startedAt = 1L,
        validUntil = 2L,
        graceUntil = null,
        autoRenew = false,
        source = SubscriptionSource.DEMO,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun samplePayment(
        id: String = "pay-test",
        paymentId: String = "PAY-TEST",
        tenantId: String,
    ) = PaymentEntity(
        id = id,
        paymentId = paymentId,
        productId = "POS_PARFUM",
        tenantId = tenantId,
        amount = 100_000L,
        currency = "IDR",
        method = PaymentMethod.BANK_TRANSFER,
        referenceNumber = null,
        proofUri = null,
        paidAt = 1L,
        status = PaymentStatus.PENDING_VERIFICATION,
        verifiedAt = null,
        verificationNote = null,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun sampleAllocation(paymentIdRef: String) = PaymentAllocationEntity(
        id = "pa-test",
        paymentIdRef = paymentIdRef,
        targetType = PaymentAllocationTargetType.SUBSCRIPTION,
        targetId = "sub-test",
        allocatedAmount = 50_000L,
        createdAt = 1L,
    )

    private fun sampleLicense(
        id: String = "lic-test",
        licenseId: String = "LIC-TEST",
        tenantId: String,
        deviceIdRef: String,
        subscriptionIdRef: String? = null,
        planIdRef: String? = null,
    ) = LicenseRecordEntity(
        id = id,
        licenseId = licenseId,
        productId = "POS_PARFUM",
        tenantId = tenantId,
        deviceIdRef = deviceIdRef,
        subscriptionIdRef = subscriptionIdRef,
        planIdRef = planIdRef,
        licenseSequence = 1L,
        status = LicenseStatus.ISSUED,
        issuedAt = 1L,
        validFrom = 1L,
        validUntil = 2L,
        entitlementSnapshotJson = "{}",
        contractVersion = "PENDING",
        schemaVersion = 1,
        keyId = "KEY-001",
        payloadDigest = "digest",
        signature = "sig",
        createdAt = 1L,
    )

    private fun sampleIssuanceRequest(
        id: String = "ir-test",
        requestId: String = "REQ-TEST",
        tenantId: String,
    ) = IssuanceRequestEntity(
        id = id,
        requestId = requestId,
        productId = "POS_PARFUM",
        tenantId = tenantId,
        deviceId = "DEV-TEST",
        challengeDigest = "challenge-digest",
        requestDigest = "request-digest",
        contractVersion = "PENDING",
        receivedAt = 1L,
        expiresAt = 2L,
        status = IssuanceRequestStatus.RECEIVED,
        rejectionCode = null,
        licenseRecordId = null,
        responseDigest = null,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun sampleSigningKey(id: String, keyId: String) = SigningKeyEntity(
        id = id,
        keyId = keyId,
        keyRole = SigningKeyRole.ADMIN_SIGNING,
        algorithm = null,
        publicKeyPem = null,
        publicKeyFingerprint = null,
        keystoreAlias = null,
        status = SigningKeyStatus.PENDING,
        validFrom = null,
        validUntil = null,
        rootCertificate = null,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun sampleCreditLot(
        id: String = "lot-test",
        lotId: String = "LOT-TEST",
        tenantId: String,
    ) = CreditLotEntity(
        id = id,
        lotId = lotId,
        productId = "LAUNDRY_MANAGEMENT",
        tenantId = tenantId,
        grantedQuantity = 10,
        receivedAt = 1L,
        expiresAt = 2L,
        sourcePaymentIdRef = null,
        status = CreditLotStatus.ACTIVE,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun sampleCreditLedger(
        id: String = "cl-test",
        entryId: String = "ENT-TEST",
        lotIdRef: String,
        tenantId: String,
    ) = CreditLedgerEntity(
        id = id,
        entryId = entryId,
        lotIdRef = lotIdRef,
        tenantId = tenantId,
        entryType = CreditLedgerEntryType.GRANT,
        quantityDelta = 10,
        occurredAt = 1L,
        sourceReference = null,
        evidenceDigest = null,
        evidenceStatus = CreditEvidenceStatus.NOT_REQUIRED,
        note = null,
        createdAt = 1L,
    )

    private fun sampleAuditEvent(id: String, eventId: String) = AuditEventEntity(
        id = id,
        eventId = eventId,
        actorType = AuditActorType.SYSTEM,
        actorId = null,
        action = "SCHEMA_TEST",
        entityType = "system",
        entityId = null,
        outcome = AuditOutcome.SUCCESS,
        reason = null,
        metadataJson = "{}",
        occurredAt = 1L,
        previousEventDigest = null,
        eventDigest = "digest",
    )

    private fun sampleBackupRecord(id: String, backupId: String) = BackupRecordEntity(
        id = id,
        backupId = backupId,
        fileUri = null,
        schemaVersion = 1,
        appVersion = "0.1.0",
        createdAt = 1L,
        fileSize = null,
        cipherSuite = "PENDING",
        kdfId = "PENDING",
        saltBase64 = "c2FsdA==",
        integrityDigest = "digest",
        status = BackupStatus.CREATED,
        note = null,
    )

    private fun sampleAdminSecurityState(
        id: Int,
        activeSigningKeyId: String? = null,
    ) = AdminSecurityStateEntity(
        id = id,
        pinVerifier = null,
        pinSalt = null,
        failedAttempts = 0,
        lockoutUntil = null,
        activeSigningKeyId = activeSigningKeyId,
        administratorDeviceStatus = AdministratorDeviceStatus.LOCKED,
        lastSecurityCheckAt = null,
        createdAt = 1L,
        updatedAt = 1L,
    )
}
