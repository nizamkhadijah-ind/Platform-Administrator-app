package com.sumberbarokah.adminapp.data.repository

import androidx.room.withTransaction
import com.sumberbarokah.adminapp.core.database.AppDatabase
import com.sumberbarokah.adminapp.domain.model.DomainError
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
 * - Serialisasi penulisan terluar melalui `Mutex` agar rantai digest audit tidak bercabang
 *   saat beberapa coroutine menulis bersamaan.
 * - Re-entrancy aman melalui elemen `CoroutineContext` ketika dipanggil di dalam transaksi aktif.
 */
class RoomTransactionRunner @Inject constructor(
    private val database: AppDatabase,
) : TransactionRunner {

    private val transactionMutex = Mutex()

    override suspend fun <T> runInTransaction(block: suspend () -> DomainResult<T>): DomainResult<T> {
        // Jika sudah berada di dalam transaksi aktif, jalankan langsung agar ikut commit/rollback yang sama.
        if (coroutineContext[ActiveTransactionContext.Key] != null) {
            return block()
        }

        return transactionMutex.withLock {
            try {
                val result = database.withTransaction {
                    withContext(ActiveTransactionContext) {
                        when (val outcome = block()) {
                            is DomainResult.Success -> outcome
                            is DomainResult.Failure -> throw DomainRollbackSignal(outcome.error)
                        }
                    }
                }
                result
            } catch (signal: DomainRollbackSignal) {
                DomainResult.Failure(signal.error)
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
