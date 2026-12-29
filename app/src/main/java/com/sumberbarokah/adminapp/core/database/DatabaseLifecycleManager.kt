package com.sumberbarokah.adminapp.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sumberbarokah.adminapp.core.backup.BackupCrypto
import com.sumberbarokah.adminapp.core.database.migration.AppDatabaseMigrations
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.intrinsics.startCoroutineUninterceptedOrReturn
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

/**
 * Elemen CoroutineContext yang mengizinkan transaksi verifikasi/audit akhir
 * di dalam maintenance mode restore setelah database baru dibuka ulang.
 */
object MaintenanceRestoreTransactionContext :
    AbstractCoroutineContextElement(MaintenanceRestoreTransactionContext.Key) {
    object Key : CoroutineContext.Key<MaintenanceRestoreTransactionContext>
}

/**
 * Hook opsional untuk menguji ketahanan rollback pada setiap fase kritis restore (TC-14A).
 */
interface RestoreFailureHook {
    fun onBeforeClose() {}
    fun onBeforeSwap() {}
    fun onBeforeReopen() {}
    fun onBeforeAudit() {}
    fun onBeforeRollback() {}

    companion object {
        val NONE: RestoreFailureHook = object : RestoreFailureHook {}
    }
}

/**
 * Hook opsional untuk memverifikasi urutan snapshot barrier pada pengujian konkurensi (T14).
 */
interface SnapshotHook {
    suspend fun onBarrierAcquired() {}
    suspend fun onBeforeCopy() {}

    companion object {
        val NONE: SnapshotHook = object : SnapshotHook {}
    }
}

/**
 * Koordinator siklus hidup `AppDatabase`, snapshot barrier WAL, maintenance mode,
 * dan penggantian database atomik dengan rollback copy (T14).
 */
@Singleton
class DatabaseLifecycleManager internal constructor(
    val databaseFile: File,
    private val rollbackBaseDir: File,
    private val databaseFactory: () -> AppDatabase,
) {

    @Inject
    constructor(context: Context) : this(
        databaseFile = context.getDatabasePath(AppDatabase.DATABASE_NAME),
        rollbackBaseDir = File(context.filesDir, "backup_rollback"),
        databaseFactory = {
            Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                AppDatabase.DATABASE_NAME,
            )
                .addMigrations(*AppDatabaseMigrations.ALL_MIGRATIONS)
                .addCallback(AppDatabaseCallback())
                .build()
        },
    )

    private val exclusiveMutex = Mutex()

    @Volatile
    private var activeDatabase: AppDatabase = databaseFactory()

    private val gate = DatabaseAccessGate(activeDatabase)

    val isMaintenanceMode: StateFlow<Boolean>
        get() = gate.isMaintenanceMode

    @PublishedApi
    internal val gateStateFlow: StateFlow<DatabaseGateState>
        get() = gate.gateStateFlow

    private val _databaseFlow = MutableStateFlow(activeDatabase)
    val databaseFlow: StateFlow<AppDatabase> = _databaseFlow.asStateFlow()

    /**
     * Mengembalikan instance database terakhir untuk keperluan internal/teardown.
     * Untuk akses terproteksi dari DI gunakan [requireOpenDatabase] atau DAO proxy.
     */
    fun currentDatabase(): AppDatabase = activeDatabase

    /**
     * Mengembalikan instance database aktif hanya ketika gate dalam kondisi terbuka (`Open`).
     * Melempar [MaintenanceModeActiveException] saat maintenance/fail-closed atau
     * [DatabaseBarrierActiveException] saat snapshot barrier aktif.
     */
    fun requireOpenDatabase(): AppDatabase = gate.requireOpenDatabase()

    internal fun activeOperationCount(): Int = gate.activeOperationCount()

    internal fun isLockedFailed(): Boolean = gate.isLockedFailed()

    /**
     * Memastikan akses transaksi normal diblokir selama maintenance mode dan
     * tersinkronisasi penuh dengan snapshot barrier.
     */
    suspend fun <T> runWithTransactionBarrier(
        isMaintenanceAllowed: Boolean,
        block: suspend (AppDatabase) -> T,
    ): T {
        val verifiedRestore = coroutineContext[VerifiedRestoreDatabaseContext.Key]
        if (isMaintenanceAllowed && verifiedRestore != null && verifiedRestore.owner === this) {
            return withContext(ActiveDatabaseBarrierContext(this, verifiedRestore.database)) {
                block(verifiedRestore.database)
            }
        }

        val existingBarrier = coroutineContext[ActiveDatabaseBarrierContext.Key]
        if (existingBarrier != null && existingBarrier.owner === this) {
            return block(existingBarrier.database)
        }

        return runWithOperationGate(block)
    }

    @PublishedApi
    internal suspend fun <T> runWithOperationGate(
        block: suspend (AppDatabase) -> T,
    ): T {
        val db = gate.acquireShared()
        return try {
            withContext(ActiveDatabaseBarrierContext(this, db)) {
                block(db)
            }
        } finally {
            gate.releaseShared()
        }
    }

    @PublishedApi
    internal fun tryAcquireSyncGate(): AppDatabase = gate.tryAcquireSharedSync()

    @PublishedApi
    internal fun releaseSyncGate() = gate.releaseShared()

    /**
     * Snapshot barrier untuk CreateBackup:
     * 1. Menolak/menahan operasi baru yang tidak diizinkan.
     * 2. Menunggu seluruh operasi database aktif selesai (`activeOps == 0`).
     * 3. Menjalankan `PRAGMA wal_checkpoint(TRUNCATE)`.
     * 4. Memastikan checkpoint tidak busy dan seluruh frame ter-checkpoint.
     * 5. Menyalin database utama secara konsisten.
     * 6. Melepaskan barrier setelah snapshot selesai.
     */
    suspend fun captureConsistentSnapshot(
        snapshotTargetFile: File,
        snapshotHook: SnapshotHook = SnapshotHook.NONE,
    ): DomainResult<Int> {
        if (gate.isMaintenanceOrLocked()) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CONFLICT,
                    "Tidak dapat membuat backup saat mode maintenance restore sedang aktif.",
                ),
            )
        }
        return exclusiveMutex.withLock {
            if (gate.isMaintenanceOrLocked()) {
                return@withLock DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Tidak dapat membuat backup saat mode maintenance restore sedang aktif.",
                    ),
                )
            }
            var copiedSuccessfully = false
            var snapshotEntered = false
            try {
                gate.beginSnapshotExclusive()
                snapshotEntered = true

                if (gate.isMaintenanceOrLocked()) {
                    throw MaintenanceModeActiveException()
                }
                snapshotHook.onBarrierAcquired()

                val db = gate.lastKnownDatabase()
                val sqliteDb = db.openHelper.writableDatabase
                val checkpointOk = checkpointWalTruncate(sqliteDb)
                if (!checkpointOk) {
                    return@withLock DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.STORAGE_FAILURE,
                            "Checkpoint WAL gagal karena masih ada transaksi atau pembaca aktif.",
                        ),
                    )
                }

                if (!databaseFile.exists() || databaseFile.length() <= 0L) {
                    return@withLock DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.STORAGE_FAILURE,
                            "File database utama tidak ditemukan untuk snapshot backup.",
                        ),
                    )
                }

                snapshotHook.onBeforeCopy()
                snapshotTargetFile.parentFile?.mkdirs()
                copyFileSynced(databaseFile, snapshotTargetFile)
                if (snapshotTargetFile.length() != databaseFile.length()) {
                    return@withLock DomainResult.Failure(
                        DomainError(
                            DomainErrorCode.STORAGE_FAILURE,
                            "Ukuran file snapshot tidak cocok dengan database utama.",
                        ),
                    )
                }
                copiedSuccessfully = true
                DomainResult.Success(AppDatabase.DATABASE_VERSION)
            } catch (_: MaintenanceModeActiveException) {
                DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Tidak dapat membuat backup saat mode maintenance restore sedang aktif.",
                    ),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.STORAGE_FAILURE,
                        "Gagal mengambil snapshot SQLite yang konsisten untuk backup.",
                    ),
                )
            } finally {
                if (!copiedSuccessfully) {
                    BackupCrypto.secureDeleteTempFile(snapshotTargetFile)
                }
                if (snapshotEntered) {
                    gate.endSnapshotExclusive(gate.lastKnownDatabase())
                }
            }
        }
    }

    /**
     * Maintenance mode + drain active ops + close + rollback copy + atomic swap + reopen + verify + audit.
     * Menjamin database aktif dipulihkan dari rollback copy jika salah satu tahap gagal,
     * dan tetap terkunci (fail-closed) jika rollback gagal.
     */
    suspend fun <R> runMaintenanceRestore(
        stagedDbFile: File,
        expectedSchemaVersion: Int,
        failureHook: RestoreFailureHook = RestoreFailureHook.NONE,
        onPostReopenVerifiedAndAudit: suspend () -> DomainResult<R>,
    ): DomainResult<R> {
        if (!stagedDbFile.exists() || !stagedDbFile.isFile || stagedDbFile.length() <= 0L) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.BACKUP_INVALID, "File staging backup tidak valid atau kosong."),
            )
        }
        if (!gate.requestMaintenance()) {
            return DomainResult.Failure(
                DomainError(DomainErrorCode.CONFLICT, "Proses restore lain sedang berjalan atau database sedang terkunci."),
            )
        }

        return withContext(NonCancellable) {
            exclusiveMutex.withLock {
                gate.awaitMaintenanceExclusive()

                val rollbackDir = File(rollbackBaseDir, UUID.randomUUID().toString())
                var rollbackPrepared = false
                var candidateDb: AppDatabase? = null

                try {
                    // 1. Tutup handle Room/SQLite aktif
                    failureHook.onBeforeClose()
                    val previousDb = currentDatabase()
                    previousDb.close()

                    // 2. Simpan rollback copy database aktif (.db, -wal, -shm bila ada)
                    rollbackDir.mkdirs()
                    val walFile = File("${databaseFile.path}-wal")
                    val shmFile = File("${databaseFile.path}-shm")

                    val rollbackMain = File(rollbackDir, databaseFile.name)
                    val rollbackWal = File(rollbackDir, "${databaseFile.name}-wal")
                    val rollbackShm = File(rollbackDir, "${databaseFile.name}-shm")

                    val hadMain = databaseFile.exists()
                    val hadWal = walFile.exists()
                    val hadShm = shmFile.exists()

                    if (hadMain) {
                        copyFileSynced(databaseFile, rollbackMain)
                        if (rollbackMain.length() != databaseFile.length()) {
                            throw IllegalStateException("Ukuran rollback copy utama tidak cocok.")
                        }
                    }
                    if (hadWal) {
                        copyFileSynced(walFile, rollbackWal)
                    }
                    if (hadShm) {
                        copyFileSynced(shmFile, rollbackShm)
                    }
                    rollbackPrepared = true

                    // 3. Penggantian atomik database aktif & hapus -wal/-shm lama agar tidak replay
                    failureHook.onBeforeSwap()
                    databaseFile.parentFile?.mkdirs()
                    walFile.delete()
                    shmFile.delete()

                    val tempSwapFile = File(databaseFile.parentFile, "${databaseFile.name}.restore_tmp")
                    try {
                        copyFileSynced(stagedDbFile, tempSwapFile)
                        atomicMoveReplace(tempSwapFile, databaseFile)
                    } finally {
                        tempSwapFile.delete()
                    }
                    if (databaseFile.length() != stagedDbFile.length()) {
                        throw IllegalStateException("Ukuran database hasil swap tidak cocok.")
                    }

                    // 4. Buka ulang database secara terisolasi dan verifikasi integrity + FK + schema
                    failureHook.onBeforeReopen()
                    val reopened = databaseFactory()
                    candidateDb = reopened

                    val writable = reopened.openHelper.writableDatabase
                    verifyRestoredSqlite(writable, expectedSchemaVersion)

                    // 5. Jalankan pencatatan record & audit hasil restore pada DB kandidat terverifikasi
                    failureHook.onBeforeAudit()
                    val postOutcome = withContext(
                        MaintenanceRestoreTransactionContext +
                            VerifiedRestoreDatabaseContext(this@DatabaseLifecycleManager, reopened),
                    ) {
                        onPostReopenVerifiedAndAudit()
                    }
                    when (postOutcome) {
                        is DomainResult.Failure -> {
                            throw RestorePostAuditException(postOutcome.error)
                        }
                        is DomainResult.Success -> {
                            activeDatabase = reopened
                            _databaseFlow.value = reopened
                            candidateDb = null
                            deleteDirectoryRecursively(rollbackDir)
                            gate.completeMaintenanceToOpen(reopened)
                            postOutcome
                        }
                    }
                } catch (throwable: Throwable) {
                    runCatching { candidateDb?.close() }
                    val restoredError = when (throwable) {
                        is RestorePostAuditException -> throwable.error
                        else -> DomainError(
                            code = DomainErrorCode.STORAGE_FAILURE,
                            message = throwable.message?.takeIf { it.isNotBlank() }
                                ?: "Restore gagal dan database dipulihkan ke kondisi sebelumnya.",
                        )
                    }

                    if (!rollbackPrepared) {
                        // Belum masuk fase swap; pastikan DB terbuka kembali bersih lalu keluar maintenance mode.
                        var reopenedFallback: AppDatabase? = null
                        val fallbackDbOk = runCatching {
                            val reopened = databaseFactory()
                            reopenedFallback = reopened
                            reopened.openHelper.writableDatabase.let { verifyIntegrityOnly(it) }
                            true
                        }.getOrDefault(false)
                        if (fallbackDbOk && reopenedFallback != null) {
                            val healthyDb = reopenedFallback!!
                            activeDatabase = healthyDb
                            _databaseFlow.value = healthyDb
                            deleteDirectoryRecursively(rollbackDir)
                            gate.completeMaintenanceToOpen(healthyDb)
                        } else {
                            runCatching { reopenedFallback?.close() }
                            gate.lockFailed()
                        }
                        return@withLock DomainResult.Failure(restoredError)
                    }

                    val rollbackSucceeded = attemptRollback(
                        rollbackDir = rollbackDir,
                        walFile = File("${databaseFile.path}-wal"),
                        shmFile = File("${databaseFile.path}-shm"),
                        failureHook = failureHook,
                    )
                    if (rollbackSucceeded) {
                        deleteDirectoryRecursively(rollbackDir)
                        gate.completeMaintenanceToOpen(activeDatabase)
                        DomainResult.Failure(restoredError)
                    } else {
                        // Rollback gagal: pertahankan rollback copy dan kunci akses secara permanen (fail-closed).
                        gate.lockFailed()
                        DomainResult.Failure(
                            DomainError(
                                code = DomainErrorCode.STORAGE_FAILURE,
                                message = "Restore gagal dan pemulihan rollback memerlukan intervensi penyimpanan.",
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun attemptRollback(
        rollbackDir: File,
        walFile: File,
        shmFile: File,
        failureHook: RestoreFailureHook,
    ): Boolean {
        var reopenedDb: AppDatabase? = null
        return try {
            failureHook.onBeforeRollback()
            val rollbackMain = File(rollbackDir, databaseFile.name)
            val rollbackWal = File(rollbackDir, "${databaseFile.name}-wal")
            val rollbackShm = File(rollbackDir, "${databaseFile.name}-shm")

            walFile.delete()
            shmFile.delete()
            if (rollbackMain.exists()) {
                val tmp = File(databaseFile.parentFile, "${databaseFile.name}.rollback_tmp")
                try {
                    copyFileSynced(rollbackMain, tmp)
                    atomicMoveReplace(tmp, databaseFile)
                } finally {
                    tmp.delete()
                }
            } else {
                databaseFile.delete()
            }
            if (rollbackWal.exists()) {
                copyFileSynced(rollbackWal, walFile)
            }
            if (rollbackShm.exists()) {
                copyFileSynced(rollbackShm, shmFile)
            }

            val restoredDb = databaseFactory()
            reopenedDb = restoredDb
            val sqlite = restoredDb.openHelper.writableDatabase
            verifyIntegrityOnly(sqlite)
            activeDatabase = restoredDb
            _databaseFlow.value = restoredDb
            true
        } catch (_: Throwable) {
            runCatching { reopenedDb?.close() }
            false
        }
    }

    private fun verifyRestoredSqlite(
        db: SupportSQLiteDatabase,
        expectedSchemaVersion: Int,
    ) {
        verifyIntegrityOnly(db)

        db.query("PRAGMA foreign_key_check").use { cursor ->
            if (cursor.moveToFirst()) {
                throw IllegalStateException("Pelanggaran foreign key terdeteksi pada database hasil restore.")
            }
        }

        db.query("PRAGMA user_version").use { cursor ->
            if (!cursor.moveToFirst() || cursor.getInt(0) != expectedSchemaVersion) {
                throw IllegalStateException("Versi skema SQLite hasil restore tidak cocok.")
            }
        }

        db.query("SELECT COUNT(*) FROM products").use { cursor ->
            if (!cursor.moveToFirst()) {
                throw IllegalStateException("Tabel products tidak dapat dibaca setelah restore.")
            }
        }
        db.query("SELECT COUNT(*) FROM admin_security_state").use { cursor ->
            if (!cursor.moveToFirst()) {
                throw IllegalStateException("Tabel admin_security_state tidak dapat dibaca setelah restore.")
            }
        }
    }

    private fun verifyIntegrityOnly(db: SupportSQLiteDatabase) {
        db.query("PRAGMA integrity_check").use { cursor ->
            if (!cursor.moveToFirst()) {
                throw IllegalStateException("PRAGMA integrity_check tidak mengembalikan hasil.")
            }
            val result = cursor.getString(0)
            if (!result.equals("ok", ignoreCase = true)) {
                throw IllegalStateException("PRAGMA integrity_check gagal: $result")
            }
        }
    }

    private fun checkpointWalTruncate(db: SupportSQLiteDatabase): Boolean {
        db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
            if (!cursor.moveToFirst()) return false
            val busy = cursor.getInt(0)
            if (busy != 0) return false
            if (cursor.columnCount >= 3) {
                val logFrames = cursor.getInt(1)
                val checkpointedFrames = cursor.getInt(2)
                if (logFrames >= 0 && checkpointedFrames != logFrames) {
                    return false
                }
            }
            return true
        }
    }

    private fun copyFileSynced(source: File, destination: File) {
        destination.parentFile?.mkdirs()
        val buffer = ByteArray(64 * 1024)
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(destination, false).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            }
        } finally {
            buffer.fill(0)
        }
    }

    private fun atomicMoveReplace(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Throwable) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private fun deleteDirectoryRecursively(dir: File) {
        if (!dir.exists()) return
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                deleteDirectoryRecursively(child)
            } else {
                BackupCrypto.secureDeleteTempFile(child)
            }
        }
        dir.delete()
    }

    inline fun <reified T : Any> daoProxy(
        crossinline selector: (AppDatabase) -> T,
    ): T = createDaoProxy(T::class.java) { db -> selector(db) }

    @OptIn(ExperimentalCoroutinesApi::class)
    @PublishedApi
    internal fun <T : Any> createDaoProxy(
        iface: Class<T>,
        selector: (AppDatabase) -> T,
    ): T {
        @Suppress("UNCHECKED_CAST")
        return Proxy.newProxyInstance(
            iface.classLoader,
            arrayOf(iface),
        ) { proxy, method, args ->
            if (method.declaringClass == Any::class.java) {
                return@newProxyInstance when (method.name) {
                    "toString" -> "ReloadableDaoProxy(${iface.simpleName})"
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.firstOrNull()
                    else -> null
                }
            }

            if (Flow::class.java.isAssignableFrom(method.returnType)) {
                return@newProxyInstance gateStateFlow.flatMapLatest { state ->
                    when (state) {
                        is DatabaseGateState.Open -> {
                            val targetDao = selector(state.database)
                            @Suppress("UNCHECKED_CAST")
                            invokeDaoMethod(targetDao, method, args) as Flow<Any?>
                        }
                        DatabaseGateState.Maintenance -> emptyFlow()
                        DatabaseGateState.LockedFailed -> flow {
                            throw MaintenanceModeActiveException(
                                "Database terkunci karena pemulihan rollback gagal.",
                            )
                        }
                    }
                }
            }

            if (isSuspendDaoCall(method, args)) {
                @Suppress("UNCHECKED_CAST")
                val callerCont = args!![args.lastIndex] as Continuation<Any?>
                val callerContext = callerCont.context

                // Re-entrancy aman saat sudah berada dalam barrier transaksi/operasi pada manager ini.
                val activeBarrier = callerContext[ActiveDatabaseBarrierContext.Key]
                if (activeBarrier != null && activeBarrier.owner === this) {
                    val targetDao = selector(activeBarrier.database)
                    return@newProxyInstance invokeDaoMethod(targetDao, method, args)
                }

                // Izinkan fase audit pasca-reopen mengakses DB kandidat yang sudah terverifikasi.
                val verifiedRestore = callerContext[VerifiedRestoreDatabaseContext.Key]
                if (verifiedRestore != null && verifiedRestore.owner === this) {
                    val targetDao = selector(verifiedRestore.database)
                    return@newProxyInstance invokeDaoMethod(targetDao, method, args)
                }

                val gatedBlock: suspend () -> Any? = {
                    runWithOperationGate { db ->
                        val targetDao = selector(db)
                        invokeSuspendDaoTarget(targetDao, method, args)
                    }
                }
                return@newProxyInstance gatedBlock.startCoroutineUninterceptedOrReturn(callerCont)
            }

            // Jalur non-blocking untuk fungsi DAO sinkron bila suatu saat ditambahkan.
            val db = tryAcquireSyncGate()
            return@newProxyInstance try {
                val targetDao = selector(db)
                invokeDaoMethod(targetDao, method, args)
            } finally {
                releaseSyncGate()
            }
        } as T
    }

    private fun isSuspendDaoCall(method: Method, args: Array<Any?>?): Boolean {
        if (args == null || args.isEmpty()) return false
        val paramTypes = method.parameterTypes
        if (paramTypes.isEmpty()) return false
        return Continuation::class.java.isAssignableFrom(paramTypes[paramTypes.lastIndex]) &&
            args[args.lastIndex] is Continuation<*>
    }

    private suspend fun invokeSuspendDaoTarget(
        target: Any,
        method: Method,
        originalArgs: Array<Any?>,
    ): Any? = suspendCoroutineUninterceptedOrReturn { cont ->
        val callArgs = originalArgs.copyOf()
        callArgs[callArgs.lastIndex] = cont
        invokeDaoMethod(target, method, callArgs)
    }

    fun invokeDaoMethod(target: Any, method: Method, args: Array<Any?>?): Any? = try {
        if (args == null) {
            method.invoke(target)
        } else {
            method.invoke(target, *args)
        }
    } catch (ite: InvocationTargetException) {
        throw (ite.targetException ?: ite)
    }

    class MaintenanceModeActiveException(
        message: String = "Database sedang berada dalam maintenance mode restore.",
    ) : IllegalStateException(message)

    class DatabaseBarrierActiveException(
        message: String = "Database sedang dibekukan sementara oleh snapshot atau maintenance barrier.",
    ) : IllegalStateException(message)

    private class RestorePostAuditException(val error: DomainError) :
        RuntimeException(error.message, null, false, false)
}
