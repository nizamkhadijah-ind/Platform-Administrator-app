package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.data.local.dao.AuditEventDao
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.repository.AuditRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import com.sumberbarokah.adminapp.domain.service.DefaultAuditService
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditDigestCalculator
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryPage
import com.sumberbarokah.adminapp.domain.usecase.audit.QueryAuditEvents
import com.sumberbarokah.adminapp.domain.usecase.audit.RecordAuditEventUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

class AuditLedgerUnitTest {

    @Test
    fun record_savesAllFieldsWithUuidAndChainsPreviousEventDigest() = runBlocking {
        val repo = InMemoryAuditRepository()
        val tx = FakeTransactionRunner(repo)
        val clock = AtomicLong(1_700_000_000_000L)
        val service = DefaultAuditService(
            auditRepository = repo,
            transactionRunner = tx,
            clockEpochMs = { clock.getAndIncrement() },
        )
        val recordUseCase = RecordAuditEventUseCase(service)

        val first = recordUseCase(
            AuditRecordRequest(
                actorType = AuditActorType.ADMIN,
                actorId = "admin-1",
                action = "TENANT_CREATED",
                entityType = "tenant",
                entityId = "TENANT-001",
                outcome = AuditOutcome.SUCCESS,
                reason = "Registrasi tenant baru",
                metadataJson = """{"productId":"POS_PARFUM","customerModel":"STANDARD_SUBSCRIPTION"}""",
            ),
        )
        assertTrue(first is DomainResult.Success)
        val event1 = (first as DomainResult.Success).value
        assertEquals(UUID.fromString(event1.id).toString(), event1.id)
        assertEquals(UUID.fromString(event1.eventId).toString(), event1.eventId)
        assertNotEquals(event1.id, event1.eventId)
        assertEquals(AuditActorType.ADMIN, event1.actorType)
        assertEquals("admin-1", event1.actorId)
        assertEquals("TENANT_CREATED", event1.action)
        assertEquals("tenant", event1.entityType)
        assertEquals("TENANT-001", event1.entityId)
        assertEquals(AuditOutcome.SUCCESS, event1.outcome)
        assertEquals("Registrasi tenant baru", event1.reason)
        assertEquals(1_700_000_000_000L, event1.occurredAt)
        assertNull(event1.previousEventDigest)
        assertEquals(AuditDigestCalculator.computeDigest(event1), event1.eventDigest)

        val second = service.record(
            AuditRecordRequest(
                actorType = AuditActorType.SYSTEM,
                action = "LICENSE_DENIED",
                entityType = "product",
                entityId = "LAUNDRY_MANAGEMENT",
                outcome = AuditOutcome.FAILURE,
                reason = "Adapter belum aktif",
            ),
        )
        assertTrue(second is DomainResult.Success)
        val event2 = (second as DomainResult.Success).value
        assertEquals(event1.eventDigest, event2.previousEventDigest)
        assertEquals(AuditDigestCalculator.computeDigest(event2), event2.eventDigest)
        assertNotEquals(event1.eventDigest, event2.eventDigest)
        // Changing any field produces a different digest.
        assertNotEquals(event2.eventDigest, AuditDigestCalculator.computeDigest(event2.copy(reason = "Diubah")))
    }

    @Test
    fun concurrentWrites_preserveStrictlyLinearDigestChain() = runBlocking {
        val repo = InMemoryAuditRepository(artificialReadDelayMs = 2L)
        val tx = FakeTransactionRunner(repo)
        val service = DefaultAuditService(
            auditRepository = repo,
            transactionRunner = tx,
            clockEpochMs = { 1_700_000_000_000L },
        )

        val jobs = (1..16).map { index ->
            async(Dispatchers.Default) {
                service.record(
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        action = "CONCURRENT_ACTION_$index",
                        entityType = "system",
                        entityId = "item-$index",
                        outcome = AuditOutcome.SUCCESS,
                    ),
                )
            }
        }
        val results = jobs.awaitAll()
        assertTrue(results.all { it is DomainResult.Success })

        val stored = repo.snapshotInInsertOrder()
        assertEquals(16, stored.size)
        var expectedPrev: String? = null
        for (event in stored) {
            assertEquals(expectedPrev, event.previousEventDigest)
            assertEquals(AuditDigestCalculator.computeDigest(event), event.eventDigest)
            expectedPrev = event.eventDigest
        }
    }

    @Test
    fun sensitiveMetadataAndMalformedJson_areRejectedWithoutLeakingSecrets() = runBlocking {
        val repo = InMemoryAuditRepository()
        val tx = FakeTransactionRunner(repo)
        val service = DefaultAuditService(repo, tx)

        val forbiddenPayloads = listOf(
            """{"pin":"123456"}""",
            """{"pin_verifier":"salted-hash-secret"}""",
            """{"pin_salt":"salt-value"}""",
            """{"backup_password":"super-secret-password"}""",
            """{"private_key":"abc123"}""",
            """{"derivedKey":"xyz789"}""",
            """{"access_token":"tok-secret-999"}""",
            """{"proof_uri":"content://provider/receipt/123"}""",
            """{"note":"-----BEGIN PRIVATE KEY-----MIIB-----END PRIVATE KEY-----"}""",
            """{"note":"Bearer abcdefgh123456"}""",
            """not-json-object""",
            """["array-not-object"]""",
            """{"nested":"${"a".repeat(17_000)}"}""",
        )

        for (payload in forbiddenPayloads) {
            val result = service.record(
                AuditRecordRequest(
                    actorType = AuditActorType.ADMIN,
                    action = "SENSITIVE_TEST",
                    entityType = "security",
                    outcome = AuditOutcome.FAILURE,
                    metadataJson = payload,
                ),
            )
            assertEquals("Expected rejection for payload: ${payload.take(40)}", DomainErrorCode.VALIDATION_ERROR, result.errorOrNull()?.code)
            val msg = result.errorOrNull()?.message.orEmpty()
            assertFalse(msg.contains("123456"))
            assertFalse(msg.contains("super-secret-password"))
            assertFalse(msg.contains("tok-secret-999"))
        }
        assertEquals(0, repo.snapshotInInsertOrder().size)
    }

    @Test
    fun executeWithAudit_rollsBackMutationWhenAuditAppendFails_andPropagatesStorageError() = runBlocking {
        val repo = InMemoryAuditRepository()
        val tx = FakeTransactionRunner(repo)
        val service = DefaultAuditService(repo, tx)

        // Simulate critical mutation state that participates in FakeTransactionRunner rollback.
        repo.failNextAppendWith = DomainError(
            code = DomainErrorCode.STORAGE_FAILURE,
            message = "Gagal menyimpan audit event.",
        )

        val result = service.executeWithAudit(
            mutation = {
                repo.addBusinessRecord("TENANT-TX-1")
                DomainResult.Success("TENANT-TX-1")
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
        assertEquals(DomainErrorCode.STORAGE_FAILURE, result.errorOrNull()?.code)
        assertEquals(0, repo.businessRecords.size)
        assertEquals(0, repo.snapshotInInsertOrder().size)

        // Storage failure during plain record() returns explicit Failure, never Success.
        repo.failNextAppendWith = DomainError(
            code = DomainErrorCode.STORAGE_FAILURE,
            message = "Disk penuh.",
        )
        val failedRecord = service.record(
            AuditRecordRequest(
                actorType = AuditActorType.SYSTEM,
                action = "BACKUP_CHECK",
                entityType = "backup",
                outcome = AuditOutcome.FAILURE,
            ),
        )
        assertEquals(DomainErrorCode.STORAGE_FAILURE, failedRecord.errorOrNull()?.code)
    }

    @Test
    fun queryAuditEvents_filtersAndPaginates_andNoEditDeleteMethodsExist() = runBlocking {
        val repo = InMemoryAuditRepository()
        val tx = FakeTransactionRunner(repo)
        val clock = AtomicLong(10_000L)
        val service = DefaultAuditService(repo, tx, clockEpochMs = { clock.getAndAdd(1_000L) })
        val queryUseCase = QueryAuditEvents(repo)

        service.record(
            AuditRecordRequest(AuditActorType.ADMIN, "a1", "TENANT_CREATED", "tenant", "T-1", AuditOutcome.SUCCESS, "Outlet baru"),
        )
        service.record(
            AuditRecordRequest(AuditActorType.ADMIN, "a1", "PAYMENT_REJECTED", "payment", "P-1", AuditOutcome.FAILURE, "Bukti buram"),
        )
        service.record(
            AuditRecordRequest(AuditActorType.SYSTEM, null, "TENANT_SUSPENDED", "tenant", "T-2", AuditOutcome.SUCCESS, "Tunggang jatuh tempo"),
        )

        val tenantPage = queryUseCase(AuditQueryFilter(entityType = "tenant", outcome = AuditOutcome.SUCCESS))
        assertTrue(tenantPage is DomainResult.Success)
        assertEquals(2, (tenantPage as DomainResult.Success).value.totalCount)

        val searchPage = queryUseCase(AuditQueryFilter(queryText = "buram"))
        assertEquals(1, (searchPage as DomainResult.Success).value.totalCount)
        assertEquals("PAYMENT_REJECTED", searchPage.value.items.first().action)

        val badPage = queryUseCase(AuditQueryFilter(page = -1))
        assertEquals(DomainErrorCode.VALIDATION_ERROR, badPage.errorOrNull()?.code)
        val badRange = queryUseCase(AuditQueryFilter(fromEpochMs = 5_000L, toEpochMs = 1_000L))
        assertEquals(DomainErrorCode.VALIDATION_ERROR, badRange.errorOrNull()?.code)

        // Ensure append-only contracts expose no edit/delete operations.
        val forbiddenPrefixes = listOf("update", "delete", "remove", "clear", "edit", "upsert", "replace")
        listOf(AuditRepository::class.java, AuditService::class.java, AuditEventDao::class.java).forEach { type ->
            val forbidden = type.declaredMethods.map { it.name }.filter { name ->
                forbiddenPrefixes.any { prefix -> name.startsWith(prefix, ignoreCase = true) }
            }
            assertTrue("Unexpected mutating/deleting methods on ${type.simpleName}: $forbidden", forbidden.isEmpty())
        }
    }

    private class FakeTransactionRunner(
        private val repo: InMemoryAuditRepository,
    ) : TransactionRunner {
        private val mutex = Mutex()

        private object ActiveTx : AbstractCoroutineContextElement(Key) {
            object Key : CoroutineContext.Key<ActiveTx>
        }

        override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
            if (coroutineContext[ActiveTx.Key] != null) return block()
            return mutex.withLock {
                val auditSnapshot = repo.events.toList()
                val businessSnapshot = repo.businessRecords.toList()
                val result = try {
                    kotlinx.coroutines.withContext(ActiveTx) { block() }
                } catch (_: Throwable) {
                    repo.restore(auditSnapshot, businessSnapshot)
                    return@withLock DomainResult.Failure(
                        DomainError(DomainErrorCode.STORAGE_FAILURE, "Transaksi dibatalkan karena kesalahan penyimpanan."),
                    )
                }
                if (result is DomainResult.Failure) {
                    repo.restore(auditSnapshot, businessSnapshot)
                }
                result
            }
        }
    }

    private class InMemoryAuditRepository(
        private val artificialReadDelayMs: Long = 0L,
    ) : AuditRepository {
        val events = mutableListOf<AuditEvent>()
        val businessRecords = mutableListOf<String>()
        var failNextAppendWith: DomainError? = null
        private val flow = MutableStateFlow<List<AuditEvent>>(emptyList())

        fun addBusinessRecord(id: String) {
            businessRecords.add(id)
        }

        fun restore(auditSnapshot: List<AuditEvent>, businessSnapshot: List<String>) {
            events.clear()
            events.addAll(auditSnapshot)
            businessRecords.clear()
            businessRecords.addAll(businessSnapshot)
            flow.value = events.reversed()
        }

        fun snapshotInInsertOrder(): List<AuditEvent> = events.toList()

        override suspend fun append(event: AuditEvent): DomainResult<Unit> {
            failNextAppendWith?.let { error ->
                failNextAppendWith = null
                return DomainResult.Failure(error)
            }
            events.add(event)
            flow.value = events.reversed()
            return DomainResult.Success(Unit)
        }

        override suspend fun getByEventId(eventId: String): DomainResult<AuditEvent?> =
            DomainResult.Success(events.firstOrNull { it.eventId == eventId })

        override suspend fun getLatestEvent(): DomainResult<AuditEvent?> {
            if (artificialReadDelayMs > 0L) delay(artificialReadDelayMs)
            return DomainResult.Success(events.lastOrNull())
        }

        override suspend fun query(filter: AuditQueryFilter): DomainResult<AuditQueryPage> {
            val filtered = events.reversed().filter { e ->
                (filter.entityType == null || e.entityType == filter.entityType) &&
                    (filter.entityId == null || e.entityId == filter.entityId) &&
                    (filter.action == null || e.action == filter.action) &&
                    (filter.outcome == null || e.outcome == filter.outcome) &&
                    (filter.fromEpochMs == null || e.occurredAt >= filter.fromEpochMs) &&
                    (filter.toEpochMs == null || e.occurredAt <= filter.toEpochMs) &&
                    (filter.queryText.isNullOrBlank() ||
                        e.action.contains(filter.queryText, ignoreCase = true) ||
                        e.entityType.contains(filter.queryText, ignoreCase = true) ||
                        e.entityId.orEmpty().contains(filter.queryText, ignoreCase = true) ||
                        e.reason.orEmpty().contains(filter.queryText, ignoreCase = true))
            }
            val start = (filter.page * filter.pageSize).coerceAtMost(filtered.size)
            val end = (start + filter.pageSize).coerceAtMost(filtered.size)
            return DomainResult.Success(
                AuditQueryPage(
                    items = filtered.subList(start, end),
                    totalCount = filtered.size,
                    page = filter.page,
                    pageSize = filter.pageSize,
                ),
            )
        }

        override fun observeAll(): Flow<List<AuditEvent>> = flow

        override suspend fun count(): DomainResult<Int> = DomainResult.Success(events.size)
    }
}
