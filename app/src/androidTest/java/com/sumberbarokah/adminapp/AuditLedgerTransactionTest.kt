package com.sumberbarokah.adminapp

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.core.database.migration.AppDatabaseMigrations
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import com.sumberbarokah.adminapp.data.repository.AuditRepositoryImpl
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditDigestCalculator
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.QueryAuditEvents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class AuditLedgerTransactionTest {

    private lateinit var database: AppDatabase
    private lateinit var auditRepository: AuditRepositoryImpl
    private lateinit var transactionRunner: RoomTransactionRunner
    private lateinit var auditService: DefaultAuditService

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addMigrations(*AppDatabaseMigrations.ALL_MIGRATIONS)
            .addCallback(AppDatabaseCallback())
            .build()
        auditRepository = AuditRepositoryImpl(database.auditEventDao())
        transactionRunner = RoomTransactionRunner(database)
        auditService = DefaultAuditService(
            auditRepository = auditRepository,
            transactionRunner = transactionRunner,
            clockEpochMs = { 1_700_000_000_000L },
        )
    }

    @After
    fun tearDown() {
        if (::database.isInitialized && database.isOpen) {
            database.close()
        }
    }

    @Test
    fun record_persistsAllFieldsAndChainsDigestsEvenWithIdenticalTimestamps() = runTest {
        val r1 = auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.ADMIN,
                actorId = "admin-root-local",
                action = "PRODUCT_VIEWED",
                entityType = "product",
                entityId = "POS_PARFUM",
                outcome = AuditOutcome.SUCCESS,
                reason = "Pemeriksaan awal",
                metadataJson = """{"integrationStatus":"DISABLED_PENDING_CONTRACT"}""",
            ),
        )
        val r2 = auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.SYSTEM,
                action = "ADAPTER_BLOCKED",
                entityType = "product",
                entityId = "LAUNDRY_MANAGEMENT",
                outcome = AuditOutcome.FAILURE,
                reason = "Kontrak belum tersedia",
            ),
        )

        val e1 = (r1 as DomainResult.Success).value
        val e2 = (r2 as DomainResult.Success).value

        val loaded1 = auditRepository.getByEventId(e1.eventId).getOrNull()
        val loaded2 = auditRepository.getByEventId(e2.eventId).getOrNull()
        assertNotNull(loaded1)
        assertNotNull(loaded2)
        assertEquals(e1, loaded1)
        assertEquals(e2, loaded2)
        assertNull(loaded1!!.previousEventDigest)
        assertEquals(loaded1.eventDigest, loaded2!!.previousEventDigest)
        assertEquals(AuditDigestCalculator.computeDigest(loaded1), loaded1.eventDigest)
        assertEquals(AuditDigestCalculator.computeDigest(loaded2), loaded2.eventDigest)
    }

    @Test
    fun executeWithAudit_rollsBackRealRoomMutationWhenAuditInsertFails() = runTest {
        // Insert an initial event to establish a known duplicate event_id.
        val fixedIds = listOf("dup-id-1", "dup-event-1", "dup-id-2", "dup-event-1")
        val idCounter = AtomicInteger(0)
        val serviceWithDuplicateId = DefaultAuditService(
            auditRepository = auditRepository,
            transactionRunner = transactionRunner,
            clockEpochMs = { 1_700_000_000_000L },
            idGenerator = { fixedIds[idCounter.getAndIncrement()] },
        )

        val seedAudit = serviceWithDuplicateId.record(
            AuditRecordRequest(
                actorType = AuditActorType.SYSTEM,
                action = "SEED_EVENT",
                entityType = "system",
                outcome = AuditOutcome.SUCCESS,
            ),
        )
        assertTrue(seedAudit is DomainResult.Success)
        assertEquals(0, database.tenantDao().count())
        assertEquals(1, database.auditEventDao().count())

        // Attempt a critical mutation alongside an audit event that violates UNIQUE(event_id).
        val txResult = serviceWithDuplicateId.executeWithAudit(
            mutation = {
                database.tenantDao().insert(
                    TenantEntity(
                        id = "tenant-uuid-rollback",
                        tenantId = "TENANT-ROLLBACK",
                        productId = "POS_PARFUM",
                        customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
                        displayName = "Harus Rollback",
                        ownerName = null,
                        contactPhone = null,
                        email = null,
                        businessReference = null,
                        status = TenantStatus.ACTIVE,
                        notes = null,
                        createdAt = 1_700_000_000_000L,
                        updatedAt = 1_700_000_000_000L,
                    ),
                )
                DomainResult.Success("TENANT-ROLLBACK")
            },
            auditRequestBuilder = { tenantId ->
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    action = "TENANT_CREATED",
                    entityType = "tenant",
                    entityId = tenantId,
                    outcome = AuditOutcome.SUCCESS,
                )
            },
        )

        assertEquals(DomainErrorCode.CONFLICT, txResult.errorOrNull()?.code)
        // Crucial assertion: tenant insert MUST be rolled back atomically!
        assertEquals(0, database.tenantDao().count())
        assertEquals(1, database.auditEventDao().count())
    }

    @Test
    fun concurrentRoomWrites_keepLinearDigestChain() = runTest {
        val jobs = (1..12).map { index ->
            async(Dispatchers.IO) {
                auditService.record(
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        action = "CONCURRENT_DB_$index",
                        entityType = "system",
                        entityId = "id-$index",
                        outcome = AuditOutcome.SUCCESS,
                    ),
                )
            }
        }
        val results = jobs.awaitAll()
        assertTrue(results.all { it is DomainResult.Success })
        assertEquals(12, database.auditEventDao().count())

        // QueryAuditEvents returns descending order; reverse to verify ascending chain.
        val queryPage = QueryAuditEvents(auditRepository)(AuditQueryFilter(pageSize = 50))
        assertTrue(queryPage is DomainResult.Success)
        val chronological = (queryPage as DomainResult.Success).value.items.reversed()
        assertEquals(12, chronological.size)

        var expectedPrevious: String? = null
        for (event in chronological) {
            assertEquals(expectedPrevious, event.previousEventDigest)
            assertEquals(AuditDigestCalculator.computeDigest(event), event.eventDigest)
            expectedPrevious = event.eventDigest
        }
    }

    @Test
    fun sensitiveMetadataIsRejected_andClosedDatabaseReturnsStorageFailure() = runTest {
        val sensitive = auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.ADMIN,
                action = "SECRET_ATTEMPT",
                entityType = "security",
                outcome = AuditOutcome.FAILURE,
                metadataJson = """{"pin":"654321"}""",
            ),
        )
        assertEquals(DomainErrorCode.VALIDATION_ERROR, sensitive.errorOrNull()?.code)
        assertEquals(0, database.auditEventDao().count())

        database.close()
        val afterClose = auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.SYSTEM,
                action = "AFTER_CLOSE",
                entityType = "system",
                outcome = AuditOutcome.FAILURE,
            ),
        )
        assertEquals(DomainErrorCode.STORAGE_FAILURE, afterClose.errorOrNull()?.code)
    }
}
