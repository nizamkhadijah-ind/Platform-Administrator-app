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
import kotlinx.coroutines.flow.flatMapLatest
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
import kotlin.coroutines.CoroutineContext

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

    companion object {
        val NONE: RestoreFailureHook = object : RestoreFailureHook {}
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

    private val instanceLock = Any()
    private val barrierMutex = Mutex()

    private val _isMaintenanceMode = MutableStateFlow(false)
    val isMaintenanceMode: StateFlow<Boolean> = _isMaintenanceMode.asStateFlow()

    @Volatile
    private var activeDatabase: AppDatabase = databaseFactory()

    private val _databaseFlow = MutableStateFlow(activeDatabase)
    val databaseFlow: StateFlow<AppDatabase> = _databaseFlow.asStateFlow()

    fun currentDatabase(): AppDatabase = synchronized(instanceLock) { activeDatabase }

    /**
     * Memastikan akses transaksi normal diblokir selama maintenance mode dan
     * tersinkronisasi dengan snapshot barrier.
     */
    suspend fun <T> runWithTransactionBarrier(
        isMaintenanceAllowed: Boolean,
        block: suspend (AppDatabase) -> T,
    ): T {
        if (isMaintenanceAllowed) {
            return block(currentDatabase())
        }
        if (_isMaintenanceMode.value) {
            throw MaintenanceModeActiveException()
        }
        return barrierMutex.withLock {
            if (_isMaintenanceMode.value) {
                throw MaintenanceModeActiveException()
            }
            block(currentDatabase())
        }
    }

    /**
     * Snapshot barrier untuk CreateBackup:
     * Menunggu transaksi aktif selesai, menjalankan `PRAGMA wal_checkpoint(TRUNCATE)`
     * agar transaksi committed di WAL masuk ke file database utama, lalu menyalin snapshot konsisten.
     */
    suspend fun captureConsistentSnapshot(
        snapshotTargetFile: File,
    ): DomainResult<Int> {
        if (_isMaintenanceMode.value) {
            return DomainResult.Failure(
                DomainError(
                    DomainErrorCode.CONFLICT,
                    "Tidak dapat membuat backup saat mode maintenance restore sedang aktif.",
                ),
            )
        }
        return barrierMutex.withLock {
            if (_isMaintenanceMode.value) {
                return@withLock DomainResult.Failure(
                    DomainError(
                        DomainErrorCode.CONFLICT,
                        "Tidak dapat membuat backup saat mode maintenance restore sedang aktif.",
                    ),
                )
            }
            var copiedSuccessfully = false
            try {
                val db = currentDatabase()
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
            }
        }
    }

    /**
     * Maintenance mode + close + rollback copy + atomic swap + reopen + verify + audit.
     * Menjamin database aktif dipulihkan dari rollback copy jika salah satu tahap gagal,
     * dan tidak pernah keluar dari maintenance mode dengan database tidak terverifikasi.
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
        synchronized(instanceLock) {
            if (_isMaintenanceMode.value) {
                return DomainResult.Failure(
                    DomainError(DomainErrorCode.CONFLICT, "Proses restore lain sedang berjalan."),
                )
            }
            _isMaintenanceMode.value = true
        }

        return withContext(NonCancellable) {
            barrierMutex.withLock {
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

                    // 4. Buka ulang database dan verifikasi integrity + FK + schema
                    failureHook.onBeforeReopen()
                    val reopened = databaseFactory()
                    candidateDb = reopened
                    synchronized(instanceLock) {
                        activeDatabase = reopened
                    }

                    val writable = reopened.openHelper.writableDatabase
                    verifyRestoredSqlite(writable, expectedSchemaVersion)

                    // 5. Jalankan pencatatan record & audit hasil restore pada DB baru yang terverifikasi
                    failureHook.onBeforeAudit()
                    val postOutcome = withContext(MaintenanceRestoreTransactionContext) {
                        onPostReopenVerifiedAndAudit()
                    }
                    when (postOutcome) {
                        is DomainResult.Failure -> {
                            throw RestorePostAuditException(postOutcome.error)
                        }
                        is DomainResult.Success -> {
                            _databaseFlow.value = reopened
                            candidateDb = null
                            deleteDirectoryRecursively(rollbackDir)
                            _isMaintenanceMode.value = false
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
                        val fallbackDb = runCatching {
                            val reopened = databaseFactory()
                            reopened.openHelper.writableDatabase.let { verifyIntegrityOnly(it) }
                            synchronized(instanceLock) { activeDatabase = reopened }
                            _databaseFlow.value = reopened
                            true
                        }.getOrDefault(false)
                        if (fallbackDb) {
                            deleteDirectoryRecursively(rollbackDir)
                            _isMaintenanceMode.value = false
                        }
                        return@withLock DomainResult.Failure(restoredError)
                    }

                    val rollbackSucceeded = attemptRollback(
                        rollbackDir = rollbackDir,
                        walFile = File("${databaseFile.path}-wal"),
                        shmFile = File("${databaseFile.path}-shm"),
                    )
                    if (rollbackSucceeded) {
                        deleteDirectoryRecursively(rollbackDir)
                        _isMaintenanceMode.value = false
                        DomainResult.Failure(restoredError)
                    } else {
                        // Rollback gagal: pertahankan rollback copy dan tetap di maintenance mode (fail-closed).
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
    ): Boolean = try {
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
        val sqlite = restoredDb.openHelper.writableDatabase
        verifyIntegrityOnly(sqlite)
        synchronized(instanceLock) {
            activeDatabase = restoredDb
        }
        _databaseFlow.value = restoredDb
        true
    } catch (_: Throwable) {
        false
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
            return busy == 0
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

    @OptIn(ExperimentalCoroutinesApi::class)
    inline fun <reified T : Any> daoProxy(
        crossinline selector: (AppDatabase) -> T,
    ): T {
        val iface = T::class.java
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
                return@newProxyInstance databaseFlow.flatMapLatest { db ->
                    val targetDao = selector(db)
                    @Suppress("UNCHECKED_CAST")
                    invokeDaoMethod(targetDao, method, args) as Flow<Any?>
                }
            }

            val targetDao = selector(currentDatabase())
            invokeDaoMethod(targetDao, method, args)
        } as T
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

    class MaintenanceModeActiveException :
        IllegalStateException("Database sedang berada dalam maintenance mode restore.")

    private class RestorePostAuditException(val error: DomainError) :
        RuntimeException(error.message, null, false, false)
}
