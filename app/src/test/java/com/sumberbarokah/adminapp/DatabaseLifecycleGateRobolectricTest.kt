package com.sumberbarokah.adminapp

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.AppDatabaseCallback
import com.sumberbarokah.adminapp.core.database.DatabaseLifecycleManager
import com.sumberbarokah.adminapp.core.database.DatabaseModule
import com.sumberbarokah.adminapp.core.database.RestoreFailureHook
import com.sumberbarokah.adminapp.core.database.SnapshotHook
import com.sumberbarokah.adminapp.core.database.migration.AppDatabaseMigrations
import com.sumberbarokah.adminapp.data.local.dao.AuditEventDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.entity.AuditActorType
import com.sumberbarokah.adminapp.data.local.entity.AuditEventEntity
import com.sumberbarokah.adminapp.data.local.entity.AuditOutcome
import com.sumberbarokah.adminapp.data.local.entity.CustomerModel
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus
import com.sumberbarokah.adminapp.data.repository.RoomTransactionRunner
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pengujian konkurensi, snapshot barrier, maintenance mode, Flow switching,
 * rollback, dan fail-closed gate untuk T14 `DatabaseLifecycleManager`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseLifecycleGateRobolectricTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var rollbackDir: File
    private lateinit var lifecycleManager: DatabaseLifecycleManager
    private lateinit var txRunner: RoomTransactionRunner
    private lateinit var tenantDao: TenantDao
    private lateinit var auditDao: AuditEventDao

    private var clockMs = 1_750_000_000_000L

    interface SyncTestDao {
        fun ping(value: String): String
        fun boom(): String
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbFile = File(tempFolder.root, "db/platform_admin.db")
        rollbackDir = File(tempFolder.root, "rollback")
        lifecycleManager = DatabaseLifecycleManager(
            databaseFile = dbFile,
            rollbackBaseDir = rollbackDir,
            databaseFactory = {
                Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .addMigrations(*AppDatabaseMigrations.ALL_MIGRATIONS)
                    .addCallback(AppDatabaseCallback())
                    .build()
            },
        )
        txRunner = RoomTransactionRunner(lifecycleManager)
        tenantDao = lifecycleManager.daoProxy { it.tenantDao() }
        auditDao = lifecycleManager.daoProxy { it.auditEventDao() }
    }

    @After
    fun tearDown() {
        runCatching { lifecycleManager.currentDatabase().close() }
    }

    private fun tenantEntity(id: String, tenantId: String, name: String) = TenantEntity(
        id = id,
        tenantId = tenantId,
        productId = "POS_PARFUM",
        customerModel = CustomerModel.STANDARD_SUBSCRIPTION,
        displayName = name,
        ownerName = "Pemilik Uji",
        contactPhone = null,
        email = null,
        businessReference = null,
        status = TenantStatus.ACTIVE,
        notes = null,
        createdAt = clockMs++,
        updatedAt = clockMs++,
    )

    private fun auditEntity(eventId: String) = AuditEventEntity(
        id = "id-$eventId",
        eventId = eventId,
        actorType = AuditActorType.ADMIN,
        actorId = "admin-test",
        action = "TEST_ACTION",
        entityType = "TENANT",
        entityId = "t-1",
        outcome = AuditOutcome.SUCCESS,
        reason = "Pengujian gate T14",
        metadataJson = "{}",
        occurredAt = clockMs++,
        previousEventDigest = null,
        eventDigest = "digest-$eventId",
    )

    private suspend fun snapshotTo(target: File): File {
        val snapRes = lifecycleManager.captureConsistentSnapshot(target)
        assertTrue("Snapshot harus berhasil: ${snapRes.errorOrNull()}", snapRes is DomainResult.Success)
        return target
    }

    private suspend fun awaitCondition(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(10L)
            }
        }
    }

    @Test
    fun `A - snapshot waits for active write and blocks new writes until snapshot completes`() = runBlocking {
        tenantDao.insert(tenantEntity("t-base", "pos-base", "Toko Base"))

        val writeEntered = CompletableDeferred<Unit>()
        val allowWriteFinish = CompletableDeferred<Unit>()
        val snapshotEnteredBarrier = CompletableDeferred<Unit>()
        val allowSnapshotCopy = CompletableDeferred<Unit>()
        val snapshotFinished = CompletableDeferred<Unit>()
        val secondWriteCompleted = AtomicBoolean(false)
        val events = CopyOnWriteArrayList<String>()

        val activeWriteJob = launch(Dispatchers.Default) {
            txRunner.runInTransaction {
                tenantDao.insert(tenantEntity("t-1", "pos-1", "Toko Aktif"))
                events.add("write1_inserted")
                writeEntered.complete(Unit)
                allowWriteFinish.await()
                events.add("write1_finishing")
                DomainResult.Success(Unit)
            }
        }
        writeEntered.await()

        val snapshotFile = File(tempFolder.root, "snap_a.db")
        val snapshotJob = async(Dispatchers.IO) {
            val result = lifecycleManager.captureConsistentSnapshot(
                snapshotTargetFile = snapshotFile,
                snapshotHook = object : SnapshotHook {
                    override suspend fun onBarrierAcquired() {
                        events.add("snapshot_barrier_acquired")
                        snapshotEnteredBarrier.complete(Unit)
                        allowSnapshotCopy.await()
                    }

                    override suspend fun onBeforeCopy() {
                        events.add("snapshot_copying")
                    }
                },
            )
            events.add("snapshot_done")
            snapshotFinished.complete(Unit)
            result
        }

        // Beri waktu agar snapshot mencoba masuk barrier selagi write1 masih aktif.
        delay(80L)
        assertFalse("Snapshot tidak boleh masuk barrier sebelum write1 selesai", snapshotEnteredBarrier.isCompleted)

        // Mulai mutasi baru melalui DAO proxy langsung (di luar RoomTransactionRunner) saat snapshot menunggu.
        val lateWriteJob = launch(Dispatchers.Default) {
            tenantDao.insert(tenantEntity("t-2", "pos-2", "Toko Telat"))
            secondWriteCompleted.set(true)
            events.add("write2_done")
        }
        delay(80L)
        assertFalse("Mutasi baru tidak boleh menyusup saat snapshot menunggu", secondWriteCompleted.get())

        // Selesaikan write1; snapshot harus masuk barrier tetapi write2 tetap tertahan selama snapshot berlangsung.
        allowWriteFinish.complete(Unit)
        snapshotEnteredBarrier.await()
        assertEquals(0, lifecycleManager.activeOperationCount())
        delay(80L)
        assertFalse("Mutasi baru tidak boleh menyusup selama snapshot berlangsung", secondWriteCompleted.get())

        // Lanjutkan copy snapshot dan pastikan selesai sebelum write2 diizinkan masuk.
        allowSnapshotCopy.complete(Unit)
        val snapRes = snapshotJob.await()
        assertTrue(snapRes is DomainResult.Success)
        activeWriteJob.join()
        lateWriteJob.join()

        assertTrue(secondWriteCompleted.get())
        assertEquals(0, lifecycleManager.activeOperationCount())

        val idxWrite1Finish = events.indexOf("write1_finishing")
        val idxSnapAcquire = events.indexOf("snapshot_barrier_acquired")
        val idxSnapDone = events.indexOf("snapshot_done")
        val idxWrite2Done = events.indexOf("write2_done")
        assertTrue("write1 harus selesai sebelum snapshot masuk barrier: $events", idxWrite1Finish < idxSnapAcquire)
        assertTrue("snapshot harus selesai sebelum write2 berjalan: $events", idxSnapDone < idxWrite2Done)

        // Verifikasi isi snapshot: berisi t-base dan t-1, tetapi TIDAK berisi t-2!
        val verifyDb = Room.databaseBuilder(context, AppDatabase::class.java, snapshotFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        try {
            assertNotNull(verifyDb.tenantDao().getByTenantId("pos-base"))
            assertNotNull(verifyDb.tenantDao().getByTenantId("pos-1"))
            assertNull(verifyDb.tenantDao().getByTenantId("pos-2"))
        } finally {
            verifyDb.close()
        }
        // Database aktif sekarang memiliki t-2.
        assertNotNull(tenantDao.getByTenantId("pos-2"))
    }

    @Test
    fun `A2 - nested DAO calls inside active transaction remain re-entrant while snapshot waits`() = runBlocking {
        val pausedMidTx = CompletableDeferred<Unit>()
        val resumeMidTx = CompletableDeferred<Unit>()

        val txJob = async(Dispatchers.Default) {
            txRunner.runInTransaction {
                tenantDao.insert(tenantEntity("t-re-1", "pos-re-1", "Toko Reentrant"))
                pausedMidTx.complete(Unit)
                resumeMidTx.await()
                // Panggilan DAO proxy kedua di dalam transaksi yang sama tidak boleh deadlock saat snapshot menunggu.
                auditDao.insert(auditEntity("evt-re-1"))
                assertNotNull(tenantDao.getByTenantId("pos-re-1"))
                DomainResult.Success(Unit)
            }
        }
        pausedMidTx.await()

        val snapFile = File(tempFolder.root, "snap_reentrant.db")
        val snapJob = async(Dispatchers.IO) {
            lifecycleManager.captureConsistentSnapshot(snapFile)
        }
        delay(80L)
        resumeMidTx.complete(Unit)

        assertTrue(txJob.await() is DomainResult.Success)
        assertTrue(snapJob.await() is DomainResult.Success)
        assertEquals(0, lifecycleManager.activeOperationCount())
        assertEquals(1, auditDao.count())
    }

    @Test
    fun `B - maintenance mode drains active ops and blocks suspend Flow sync transaction and DB provider`() = runBlocking {
        tenantDao.insert(tenantEntity("t-old", "pos-old", "Toko Awal"))
        val backupFile = snapshotTo(File(tempFolder.root, "backup_b.db"))
        val oldDb = lifecycleManager.currentDatabase()

        val activeOpStarted = CompletableDeferred<Unit>()
        val allowActiveOpFinish = CompletableDeferred<Unit>()
        val activeOpFinishedBeforeClose = AtomicBoolean(false)

        val inFlightJob = launch(Dispatchers.Default) {
            txRunner.runInTransaction {
                activeOpStarted.complete(Unit)
                allowActiveOpFinish.await()
                DomainResult.Success(Unit)
            }
        }
        activeOpStarted.await()

        val closeStarted = CompletableDeferred<Unit>()
        val allowCloseContinue = CompletableDeferred<Unit>()

        val syncTarget = object : SyncTestDao {
            override fun ping(value: String): String = "pong:$value"
            override fun boom(): String = throw IllegalStateException("boom")
        }
        val syncProxy = lifecycleManager.daoProxy<SyncTestDao> { syncTarget }
        assertEquals("pong:ok", syncProxy.ping("ok"))

        val restoreJob = async(Dispatchers.IO) {
            lifecycleManager.runMaintenanceRestore(
                stagedDbFile = backupFile,
                expectedSchemaVersion = AppDatabase.DATABASE_VERSION,
                failureHook = object : RestoreFailureHook {
                    override fun onBeforeClose() {
                        activeOpFinishedBeforeClose.set(lifecycleManager.activeOperationCount() == 0)
                        closeStarted.complete(Unit)
                        while (!allowCloseContinue.isCompleted) {
                            Thread.yield()
                        }
                    }
                },
            ) {
                DomainResult.Success("restored")
            }
        }

        awaitCondition { lifecycleManager.isMaintenanceMode.value }

        // Saat restore masih draining, seluruh akses baru sudah ditolak.
        assertThrowsMaintenance { tenantDao.insert(tenantEntity("t-blocked-1", "pos-blocked-1", "Blokir")) }
        assertThrowsMaintenance { tenantDao.getByTenantId("pos-old") }
        assertThrowsMaintenanceSync { syncProxy.ping("blocked") }
        assertThrowsMaintenanceSync { DatabaseModule.provideAppDatabase(lifecycleManager) }
        assertEquals(
            DomainErrorCode.CONFLICT,
            txRunner.runInTransaction { DomainResult.Success(Unit) }.errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.CONFLICT,
            lifecycleManager.captureConsistentSnapshot(File(tempFolder.root, "snap_blocked.db")).errorOrNull()?.code,
        )

        // Restore kedua konkuren harus ditolak.
        val secondRestore = lifecycleManager.runMaintenanceRestore(
            stagedDbFile = backupFile,
            expectedSchemaVersion = AppDatabase.DATABASE_VERSION,
        ) { DomainResult.Success("nope") }
        assertEquals(DomainErrorCode.CONFLICT, secondRestore.errorOrNull()?.code)

        // Kolektor Flow baru selama maintenance tidak boleh membaca database lama.
        var flowTimedOut = false
        try {
            withTimeout(150L) {
                tenantDao.observeAll().first()
            }
        } catch (_: TimeoutCancellationException) {
            flowTimedOut = true
        }
        assertTrue("Flow baru harus tertahan selama maintenance mode aktif", flowTimedOut)

        // Izinkan operasi aktif selesai agar restore lanjut ke fase close.
        allowActiveOpFinish.complete(Unit)
        inFlightJob.join()
        closeStarted.await()
        assertTrue("Operasi aktif wajib selesai sebelum DB lama ditutup", activeOpFinishedBeforeClose.get())
        assertEquals(0, lifecycleManager.activeOperationCount())

        allowCloseContinue.complete(Unit)
        val restoreOutcome = restoreJob.await()
        assertTrue("Restore harus sukses: ${restoreOutcome.errorOrNull()}", restoreOutcome is DomainResult.Success)
        assertFalse(lifecycleManager.isMaintenanceMode.value)
        assertFalse("Database lama wajib sudah ditutup", oldDb.isOpen)
        assertNotSame(oldDb, lifecycleManager.currentDatabase())
        assertNull(tenantDao.getByTenantId("pos-blocked-1"))
        assertNotNull(tenantDao.getByTenantId("pos-old"))
    }

    @Test
    fun `C and F - restore replaces database instance and switches active Flow without hitting closed DB`() = runBlocking {
        tenantDao.insert(tenantEntity("t-a", "pos-a", "Toko A"))
        val backupOnlyA = snapshotTo(File(tempFolder.root, "backup_only_a.db"))

        tenantDao.insert(tenantEntity("t-b", "pos-b", "Toko B"))
        val oldDb = lifecycleManager.currentDatabase()

        val observedTenantSets = CopyOnWriteArrayList<List<String>>()
        val collectorJob = launch(Dispatchers.IO) {
            tenantDao.observeAll().collect { list ->
                observedTenantSets.add(list.map { it.tenantId }.sorted())
            }
        }

        awaitCondition {
            observedTenantSets.any { it == listOf("pos-a", "pos-b") }
        }

        val restoreOutcome = lifecycleManager.runMaintenanceRestore(
            stagedDbFile = backupOnlyA,
            expectedSchemaVersion = AppDatabase.DATABASE_VERSION,
        ) {
            DomainResult.Success("ok")
        }
        assertTrue(restoreOutcome is DomainResult.Success)

        val newDb = lifecycleManager.currentDatabase()
        assertNotSame(oldDb, newDb)
        assertFalse("Database lama harus tertutup", oldDb.isOpen)
        assertSame(newDb, DatabaseModule.provideAppDatabase(lifecycleManager))
        assertEquals(listOf("pos-a"), tenantDao.observeAll().first().map { it.tenantId })

        // Kolektor Flow lama otomatis berpindah ke database baru dan memancarkan [pos-a].
        awaitCondition {
            observedTenantSets.lastOrNull() == listOf("pos-a")
        }

        // Mutasi baru setelah restore memancarkan pembaruan pada kolektor Flow yang sama.
        tenantDao.insert(tenantEntity("t-c", "pos-c", "Toko C"))
        awaitCondition {
            observedTenantSets.lastOrNull() == listOf("pos-a", "pos-c")
        }
        assertFalse(oldDb.isOpen)

        collectorJob.cancel()
    }

    @Test
    fun `D - rollback succeeds before swap and after swap and restores full DAO and Flow access`() = runBlocking {
        tenantDao.insert(tenantEntity("t-init", "pos-init", "Toko Init"))
        val backupFile = snapshotTo(File(tempFolder.root, "backup_d.db"))
        tenantDao.insert(tenantEntity("t-keep", "pos-keep", "Toko Keep"))

        // 1. Gagal sebelum swap (onBeforeSwap)
        val beforeSwapFail = lifecycleManager.runMaintenanceRestore(
            stagedDbFile = backupFile,
            expectedSchemaVersion = AppDatabase.DATABASE_VERSION,
            failureHook = object : RestoreFailureHook {
                override fun onBeforeSwap() = throw IllegalStateException("fail-before-swap")
            },
        ) { DomainResult.Success(Unit) }

        assertTrue(beforeSwapFail.isFailure)
        assertFalse(lifecycleManager.isMaintenanceMode.value)
        assertFalse(lifecycleManager.isLockedFailed())
        assertNotNull(tenantDao.getByTenantId("pos-keep"))
        assertEquals(listOf("pos-init", "pos-keep"), tenantDao.observeAll().first().map { it.tenantId }.sorted())
        assertEquals(0, rollbackDir.listFiles()?.size ?: 0)

        // 2. Gagal setelah swap (onBeforeAudit mengembalikan exception)
        val afterSwapFail = lifecycleManager.runMaintenanceRestore(
            stagedDbFile = backupFile,
            expectedSchemaVersion = AppDatabase.DATABASE_VERSION,
            failureHook = object : RestoreFailureHook {
                override fun onBeforeAudit() = throw IllegalStateException("fail-after-swap")
            },
        ) { DomainResult.Success(Unit) }

        assertTrue(afterSwapFail.isFailure)
        assertFalse(lifecycleManager.isMaintenanceMode.value)
        assertFalse(lifecycleManager.isLockedFailed())
        assertNotNull(tenantDao.getByTenantId("pos-keep"))
        assertEquals(listOf("pos-init", "pos-keep"), tenantDao.observeAll().first().map { it.tenantId }.sorted())
        assertEquals(0, rollbackDir.listFiles()?.size ?: 0)

        // 3. Gagal setelah swap (post-audit mengembalikan DomainResult.Failure)
        val postAuditFail = lifecycleManager.runMaintenanceRestore(
            stagedDbFile = backupFile,
            expectedSchemaVersion = AppDatabase.DATABASE_VERSION,
        ) {
            DomainResult.Failure(DomainError(DomainErrorCode.STORAGE_FAILURE, "Simulasi audit gagal"))
        }

        assertTrue(postAuditFail.isFailure)
        assertFalse(lifecycleManager.isMaintenanceMode.value)
        assertFalse(lifecycleManager.isLockedFailed())
        assertNotNull(tenantDao.getByTenantId("pos-keep"))
        assertTrue(txRunner.runInTransaction { DomainResult.Success(tenantDao.count()) } is DomainResult.Success)
        assertEquals(0, rollbackDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `E - failed rollback stays fail-closed keeping maintenance mode and locking all access`() = runBlocking {
        tenantDao.insert(tenantEntity("t-e1", "pos-e1", "Toko E1"))
        val backupFile = snapshotTo(File(tempFolder.root, "backup_e.db"))
        tenantDao.insert(tenantEntity("t-e2", "pos-e2", "Toko E2"))

        val syncProxy = lifecycleManager.daoProxy<SyncTestDao> {
            object : SyncTestDao {
                override fun ping(value: String): String = value
                override fun boom(): String = error("boom")
            }
        }

        val failedRollbackOutcome = lifecycleManager.runMaintenanceRestore(
            stagedDbFile = backupFile,
            expectedSchemaVersion = AppDatabase.DATABASE_VERSION,
            failureHook = object : RestoreFailureHook {
                override fun onBeforeAudit() = throw IllegalStateException("fail-after-swap")
                override fun onBeforeRollback() = throw IllegalStateException("rollback-disk-error")
            },
        ) { DomainResult.Success(Unit) }

        assertTrue(failedRollbackOutcome.isFailure)
        assertEquals(DomainErrorCode.STORAGE_FAILURE, failedRollbackOutcome.errorOrNull()?.code)
        assertTrue("Maintenance mode wajib tetap aktif saat rollback gagal", lifecycleManager.isMaintenanceMode.value)
        assertTrue("Gate wajib berada dalam kondisi LockedFailed", lifecycleManager.isLockedFailed())
        assertTrue(
            "Salinan rollback wajib dipertahankan untuk pemulihan manual",
            (rollbackDir.listFiles()?.size ?: 0) > 0,
        )

        // Seluruh jalur akses database wajib ditolak fail-closed.
        assertThrowsMaintenance { tenantDao.insert(tenantEntity("t-no", "pos-no", "Ditolak")) }
        assertThrowsMaintenance { tenantDao.getByTenantId("pos-e1") }
        assertThrowsMaintenance { tenantDao.observeAll().first() }
        assertThrowsMaintenanceSync { syncProxy.ping("no") }
        assertThrowsMaintenanceSync { DatabaseModule.provideAppDatabase(lifecycleManager) }
        assertEquals(
            DomainErrorCode.CONFLICT,
            txRunner.runInTransaction { DomainResult.Success(Unit) }.errorOrNull()?.code,
        )
        assertEquals(
            DomainErrorCode.CONFLICT,
            lifecycleManager.captureConsistentSnapshot(File(tempFolder.root, "snap_locked.db")).errorOrNull()?.code,
        )
        val retryRestore = lifecycleManager.runMaintenanceRestore(
            stagedDbFile = backupFile,
            expectedSchemaVersion = AppDatabase.DATABASE_VERSION,
        ) { DomainResult.Success(Unit) }
        assertEquals(DomainErrorCode.CONFLICT, retryRestore.errorOrNull()?.code)
    }

    @Test
    fun `G - sync DAO proxy is non-blocking during snapshot and releases gate on exception`() = runBlocking {
        val calls = AtomicInteger(0)
        val syncProxy = lifecycleManager.daoProxy<SyncTestDao> {
            object : SyncTestDao {
                override fun ping(value: String): String {
                    calls.incrementAndGet()
                    return "ok:$value"
                }

                override fun boom(): String {
                    calls.incrementAndGet()
                    throw IllegalStateException("sync-failure")
                }
            }
        }

        // Exception pada sync DAO tidak boleh membocorkan activeOps.
        try {
            syncProxy.boom()
            fail("Harusnya melempar IllegalStateException")
        } catch (ex: IllegalStateException) {
            assertEquals("sync-failure", ex.message)
        }
        assertEquals(0, lifecycleManager.activeOperationCount())

        // Selama snapshot aktif, fungsi sync langsung ditolak non-blocking (bukan runBlocking).
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val snapJob = async(Dispatchers.IO) {
            lifecycleManager.captureConsistentSnapshot(
                snapshotTargetFile = File(tempFolder.root, "snap_sync.db"),
                snapshotHook = object : SnapshotHook {
                    override suspend fun onBarrierAcquired() {
                        entered.complete(Unit)
                        release.await()
                    }
                },
            )
        }
        entered.await()

        var rejectedByBarrier = false
        try {
            syncProxy.ping("during-snapshot")
        } catch (_: DatabaseLifecycleManager.DatabaseBarrierActiveException) {
            rejectedByBarrier = true
        }
        assertTrue("Sync DAO wajib ditolak non-blocking saat snapshot barrier aktif", rejectedByBarrier)

        release.complete(Unit)
        assertTrue(snapJob.await() is DomainResult.Success)
        assertEquals("ok:after", syncProxy.ping("after"))
        assertEquals(0, lifecycleManager.activeOperationCount())
    }

    private suspend fun assertThrowsMaintenance(block: suspend () -> Any?) {
        try {
            block()
            fail("Harusnya melempar MaintenanceModeActiveException")
        } catch (_: DatabaseLifecycleManager.MaintenanceModeActiveException) {
            // expected
        }
    }

    private fun assertThrowsMaintenanceSync(block: () -> Any?) {
        try {
            block()
            fail("Harusnya melempar MaintenanceModeActiveException")
        } catch (_: DatabaseLifecycleManager.MaintenanceModeActiveException) {
            // expected
        }
    }
}
