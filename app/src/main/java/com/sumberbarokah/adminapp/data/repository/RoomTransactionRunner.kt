package com.sumberbarokah.adminapp.data.repository

import androidx.room.withTransaction
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.core.database.DatabaseLifecycleManager
import com.sumberbarokah.adminapp.core.database.MaintenanceRestoreTransactionContext
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.service.TransactionRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/**
 * Implementasi transaksi Room nyata yang mendukung:
 * - Rollback atomik saat blok mengembalikan `DomainResult.Failure` maupun melempar exception.
 * - Serialisasi penulisan terluar melalui `Mutex` agar rantai digest audit tidak bercabang.
 * - Re-entrancy aman melalui elemen `CoroutineContext` ketika dipanggil di dalam transaksi aktif.
 * - Koordinasi snapshot barrier dan maintenance mode via `DatabaseLifecycleManager`.
 */
class RoomTransactionRunner internal constructor(
    private val databaseProvider: () -> AppDatabase,
    private val lifecycleManager: DatabaseLifecycleManager?,
) : TransactionRunner {

    @Inject
    constructor(
        databaseManager: DatabaseLifecycleManager,
    ) : this(
        databaseProvider = { databaseManager.currentDatabase() },
        lifecycleManager = databaseManager,
    )

    constructor(database: AppDatabase) : this(
        databaseProvider = { database },
        lifecycleManager = null,
    )

    private val transactionMutex = Mutex()

    override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
        if (coroutineContext[ActiveTransactionContext.Key] != null) {
            return block()
        }

        val isRestoreContext = coroutineContext[MaintenanceRestoreTransactionContext.Key] != null
        val manager = lifecycleManager
        if (!isRestoreContext && manager != null && manager.isMaintenanceMode.value) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "Operasi ditolak karena database sedang dalam mode maintenance restore.",
                ),
            )
        }

        return transactionMutex.withLock {
            try {
                val executeBlock: suspend (AppDatabase) -> DomainResult<T> = { db ->
                    db.withTransaction {
                        withContext(ActiveTransactionContext) {
                            when (val outcome = block()) {
                                is DomainResult.Success -> outcome
                                is DomainResult.Failure -> throw DomainRollbackSignal(outcome.error)
                            }
                        }
                    }
                }

                val manager = lifecycleManager
                if (manager != null) {
                    manager.runWithTransactionBarrier(isMaintenanceAllowed = isRestoreContext) { db ->
                        executeBlock(db)
                    }
                } else {
                    executeBlock(databaseProvider())
                }
            } catch (signal: DomainRollbackSignal) {
                DomainResult.Failure(signal.error)
            } catch (_: DatabaseLifecycleManager.MaintenanceModeActiveException) {
                DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.CONFLICT,
                        message = "Operasi ditolak karena database sedang dalam mode maintenance restore.",
                    ),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (throwable: Throwable) {
                runStorageOperation<T>("menjalankan transaksi database") {
                    throw throwable
                }
            }
        }
    }

    private object ActiveTransactionContext : AbstractCoroutineContextElement(Key) {
        object Key : CoroutineContext.Key<ActiveTransactionContext>
    }

    private class DomainRollbackSignal(val error: DomainError) : RuntimeException(null, null, false, false)
}
