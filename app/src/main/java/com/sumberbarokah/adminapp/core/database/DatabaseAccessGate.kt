package com.sumberbarokah.adminapp.core.database

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Status ketersediaan database yang diamati oleh seluruh `Flow` pada DAO proxy.
 *
 * `epoch` meningkat setiap kali database dibuka kembali (restore sukses atau rollback sukses)
 * agar `flatMapLatest` selalu berpindah ke instance terbaru meskipun ada kesamaan referensi/objek.
 */
sealed interface DatabaseGateState {
    data class Open(
        val database: AppDatabase,
        val epoch: Long,
    ) : DatabaseGateState

    data object Maintenance : DatabaseGateState

    data object LockedFailed : DatabaseGateState
}

/**
 * Penanda re-entrancy di `CoroutineContext` bahwa coroutine saat ini sudah memegang
 * satu izin operasi aktif (`activeOps`) pada [owner] dan terikat ke [database].
 *
 * Mencegah deadlock writer-preferring saat transaksi memanggil beberapa DAO proxy di dalamnya.
 */
internal class ActiveDatabaseBarrierContext(
    val owner: DatabaseLifecycleManager,
    val database: AppDatabase,
) : AbstractCoroutineContextElement(Key) {
    object Key : CoroutineContext.Key<ActiveDatabaseBarrierContext>
}

/**
 * Penanda internal khusus fase verifikasi & audit pasca-reopen pada `runMaintenanceRestore`.
 * Memungkinkan transaksi audit akhir mengakses instance kandidat yang sudah lulus verifikasi
 * SQLite sementara seluruh akses eksternal tetap ditolak oleh maintenance mode.
 */
internal class VerifiedRestoreDatabaseContext(
    val owner: DatabaseLifecycleManager,
    val database: AppDatabase,
) : AbstractCoroutineContextElement(Key) {
    object Key : CoroutineContext.Key<VerifiedRestoreDatabaseContext>
}

/**
 * State machine sinkronisasi akses database berbasis CAS + coroutine suspension (tanpa
 * `runBlocking` dan tanpa memblokir thread).
 *
 * Menjamin:
 * - Operasi DAO baru menunggu saat snapshot barrier draining/aktif.
 * - Operasi DAO baru langsung ditolak (`MaintenanceModeActiveException`) saat maintenance/fail-closed.
 * - Snapshot menunggu seluruh operasi aktif selesai (`activeOps == 0`) sebelum checkpoint & copy.
 * - Restore menunggu seluruh operasi aktif selesai (`activeOps == 0`) sebelum DB lama ditutup.
 * - `Flow` segera melepaskan subscription dari DB lama saat masuk maintenance mode dan berpindah ke
 *   instance baru saat kembali `Open`, atau fail-closed pada `LockedFailed`.
 */
internal class DatabaseAccessGate(initialDatabase: AppDatabase) {

    private enum class GateMode {
        OPEN,
        SNAPSHOT_DRAINING,
        SNAPSHOT_ACTIVE,
        MAINTENANCE_DRAINING,
        MAINTENANCE,
        LOCKED_FAILED,
    }

    private class SharedWaiter(
        val cont: CancellableContinuation<AppDatabase>,
        val claimed: AtomicBoolean = AtomicBoolean(false),
        val granted: AtomicBoolean = AtomicBoolean(false),
    )

    private class SnapshotWaiter(
        val cont: CancellableContinuation<Unit>,
        val claimed: AtomicBoolean = AtomicBoolean(false),
        val entered: AtomicBoolean = AtomicBoolean(false),
    )

    private data class InternalState(
        val mode: GateMode,
        val database: AppDatabase,
        val epoch: Long,
        val activeOps: Int,
        val maintenancePending: Boolean,
        val sharedWaiters: List<SharedWaiter>,
        val snapshotWaiter: SnapshotWaiter?,
        val maintenanceWaiter: CancellableContinuation<Unit>?,
    )

    private val stateRef = AtomicReference(
        InternalState(
            mode = GateMode.OPEN,
            database = initialDatabase,
            epoch = 0L,
            activeOps = 0,
            maintenancePending = false,
            sharedWaiters = emptyList(),
            snapshotWaiter = null,
            maintenanceWaiter = null,
        ),
    )

    private val _gateStateFlow = MutableStateFlow<DatabaseGateState>(
        DatabaseGateState.Open(database = initialDatabase, epoch = 0L),
    )
    val gateStateFlow: StateFlow<DatabaseGateState> = _gateStateFlow.asStateFlow()

    private val _isMaintenanceMode = MutableStateFlow(false)
    val isMaintenanceMode: StateFlow<Boolean> = _isMaintenanceMode.asStateFlow()

    fun activeOperationCount(): Int = stateRef.get().activeOps

    fun isMaintenanceOrLocked(): Boolean {
        val state = stateRef.get()
        return state.maintenancePending ||
            state.mode == GateMode.MAINTENANCE_DRAINING ||
            state.mode == GateMode.MAINTENANCE ||
            state.mode == GateMode.LOCKED_FAILED
    }

    fun isSnapshotActiveOrDraining(): Boolean {
        val mode = stateRef.get().mode
        return mode == GateMode.SNAPSHOT_DRAINING || mode == GateMode.SNAPSHOT_ACTIVE
    }

    fun isLockedFailed(): Boolean = stateRef.get().mode == GateMode.LOCKED_FAILED

    fun lastKnownDatabase(): AppDatabase = stateRef.get().database

    fun requireOpenDatabase(): AppDatabase {
        val state = stateRef.get()
        if (state.mode == GateMode.OPEN && !state.maintenancePending) {
            return state.database
        }
        if (isMaintenanceOrLocked()) {
            throw DatabaseLifecycleManager.MaintenanceModeActiveException()
        }
        throw DatabaseLifecycleManager.DatabaseBarrierActiveException()
    }

    /**
     * Memperoleh izin akses bersama untuk operasi `suspend` atau transaksi.
     * Menunggu (suspends) jika snapshot sedang berlangsung, atau langsung melempar
     * `MaintenanceModeActiveException` jika maintenance/fail-closed aktif.
     */
    suspend fun acquireShared(): AppDatabase {
        while (true) {
            val cur = stateRef.get()
            if (isBlockedForNewOps(cur)) {
                throw DatabaseLifecycleManager.MaintenanceModeActiveException()
            }
            if (cur.mode == GateMode.OPEN && cur.sharedWaiters.isEmpty()) {
                if (stateRef.compareAndSet(cur, cur.copy(activeOps = cur.activeOps + 1))) {
                    return cur.database
                }
                continue
            }
            break
        }

        val holder = AtomicReference<SharedWaiter?>()
        return try {
            suspendCancellableCoroutine { cont ->
                val waiter = SharedWaiter(cont)
                holder.set(waiter)
                while (true) {
                    val cur = stateRef.get()
                    if (isBlockedForNewOps(cur)) {
                        cont.resumeWithException(DatabaseLifecycleManager.MaintenanceModeActiveException())
                        return@suspendCancellableCoroutine
                    }
                    if (cur.mode == GateMode.OPEN && cur.sharedWaiters.isEmpty()) {
                        if (stateRef.compareAndSet(cur, cur.copy(activeOps = cur.activeOps + 1))) {
                            waiter.granted.set(true)
                            cont.resume(cur.database)
                            return@suspendCancellableCoroutine
                        }
                        continue
                    }
                    val next = cur.copy(sharedWaiters = cur.sharedWaiters + waiter)
                    if (stateRef.compareAndSet(cur, next)) {
                        cont.invokeOnCancellation {
                            removeSharedWaiter(waiter)
                        }
                        return@suspendCancellableCoroutine
                    }
                }
            }
        } catch (ce: CancellationException) {
            val waiter = holder.get()
            if (waiter != null && waiter.granted.compareAndSet(true, false)) {
                releaseShared()
            }
            throw ce
        }
    }

    /**
     * Memperoleh izin akses bersama secara non-blocking untuk fungsi DAO sinkron (bila ada).
     * Tidak pernah memblokir thread atau menggunakan `runBlocking`.
     */
    fun tryAcquireSharedSync(): AppDatabase {
        while (true) {
            val cur = stateRef.get()
            if (isBlockedForNewOps(cur)) {
                throw DatabaseLifecycleManager.MaintenanceModeActiveException()
            }
            if (cur.mode != GateMode.OPEN || cur.sharedWaiters.isNotEmpty()) {
                throw DatabaseLifecycleManager.DatabaseBarrierActiveException()
            }
            if (stateRef.compareAndSet(cur, cur.copy(activeOps = cur.activeOps + 1))) {
                return cur.database
            }
        }
    }

    /**
     * Melepaskan satu izin operasi aktif dan membangunkan snapshot/maintenance waiter bila
     * seluruh operasi aktif sudah mencapai 0.
     */
    fun releaseShared() {
        var snapToResume: SnapshotWaiter? = null
        var snapFailWithMaintenance = false
        var maintToResume: CancellableContinuation<Unit>? = null
        var wakeDb: AppDatabase? = null

        while (true) {
            val cur = stateRef.get()
            val nextActive = (cur.activeOps - 1).coerceAtLeast(0)
            snapToResume = null
            snapFailWithMaintenance = false
            maintToResume = null
            wakeDb = cur.database

            val next = if (nextActive == 0) {
                when (cur.mode) {
                    GateMode.SNAPSHOT_DRAINING -> {
                        if (cur.maintenancePending) {
                            snapToResume = cur.snapshotWaiter
                            snapFailWithMaintenance = true
                            maintToResume = cur.maintenanceWaiter
                            cur.copy(
                                mode = GateMode.MAINTENANCE,
                                activeOps = 0,
                                maintenancePending = false,
                                snapshotWaiter = null,
                                maintenanceWaiter = null,
                            )
                        } else {
                            snapToResume = cur.snapshotWaiter
                            cur.copy(
                                mode = GateMode.SNAPSHOT_ACTIVE,
                                activeOps = 0,
                                snapshotWaiter = null,
                            )
                        }
                    }
                    GateMode.MAINTENANCE_DRAINING -> {
                        maintToResume = cur.maintenanceWaiter
                        cur.copy(
                            mode = GateMode.MAINTENANCE,
                            activeOps = 0,
                            maintenancePending = false,
                            maintenanceWaiter = null,
                        )
                    }
                    else -> cur.copy(activeOps = nextActive)
                }
            } else {
                cur.copy(activeOps = nextActive)
            }

            if (stateRef.compareAndSet(cur, next)) {
                break
            }
        }

        if (snapToResume != null) {
            if (snapFailWithMaintenance) {
                snapToResume.resumeFailureSafely(DatabaseLifecycleManager.MaintenanceModeActiveException())
            } else {
                if (snapToResume.resumeEnteredSafely()) {
                    // Snapshot waiter owns the slot and will release via endSnapshotExclusive().
                } else {
                    // Snapshot dibatalkan tepat saat activeOps mencapai 0.
                    endSnapshotExclusive(wakeDb ?: lastKnownDatabase())
                }
            }
        }
        maintToResume?.resumeSafely(Unit)
    }

    /**
     * Memasuki snapshot barrier:
     * 1. Menahan operasi baru (masuk `SNAPSHOT_DRAINING`).
     * 2. Menunggu seluruh operasi aktif selesai (`activeOps == 0`).
     * 3. Berpindah ke `SNAPSHOT_ACTIVE`.
     */
    suspend fun beginSnapshotExclusive() {
        while (true) {
            val cur = stateRef.get()
            if (isBlockedForNewOps(cur)) {
                throw DatabaseLifecycleManager.MaintenanceModeActiveException()
            }
            when (cur.mode) {
                GateMode.OPEN -> {
                    if (cur.activeOps == 0) {
                        if (stateRef.compareAndSet(cur, cur.copy(mode = GateMode.SNAPSHOT_ACTIVE))) {
                            return
                        }
                    } else {
                        if (stateRef.compareAndSet(cur, cur.copy(mode = GateMode.SNAPSHOT_DRAINING))) {
                            break
                        }
                    }
                }
                GateMode.SNAPSHOT_DRAINING,
                GateMode.SNAPSHOT_ACTIVE,
                -> throw DatabaseLifecycleManager.DatabaseBarrierActiveException("Snapshot barrier lain sedang aktif.")
                GateMode.MAINTENANCE_DRAINING,
                GateMode.MAINTENANCE,
                GateMode.LOCKED_FAILED,
                -> throw DatabaseLifecycleManager.MaintenanceModeActiveException()
            }
        }

        val holder = AtomicReference<SnapshotWaiter?>()
        try {
            suspendCancellableCoroutine<Unit> { cont ->
                val waiter = SnapshotWaiter(cont)
                holder.set(waiter)
                while (true) {
                    val cur = stateRef.get()
                    if (isBlockedForNewOps(cur)) {
                        if (cur.mode == GateMode.SNAPSHOT_DRAINING && cur.activeOps == 0) {
                            val next = cur.copy(
                                mode = GateMode.MAINTENANCE,
                                maintenancePending = false,
                                snapshotWaiter = null,
                            )
                            if (stateRef.compareAndSet(cur, next)) {
                                next.maintenanceWaiter?.resumeSafely(Unit)
                                cont.resumeWithException(DatabaseLifecycleManager.MaintenanceModeActiveException())
                                return@suspendCancellableCoroutine
                            }
                            continue
                        }
                        cont.resumeWithException(DatabaseLifecycleManager.MaintenanceModeActiveException())
                        return@suspendCancellableCoroutine
                    }
                    if (cur.mode == GateMode.SNAPSHOT_DRAINING && cur.activeOps == 0) {
                        if (stateRef.compareAndSet(cur, cur.copy(mode = GateMode.SNAPSHOT_ACTIVE, snapshotWaiter = null))) {
                            waiter.entered.set(true)
                            cont.resume(Unit)
                            return@suspendCancellableCoroutine
                        }
                        continue
                    }
                    if (cur.mode == GateMode.SNAPSHOT_ACTIVE) {
                        waiter.entered.set(true)
                        cont.resume(Unit)
                        return@suspendCancellableCoroutine
                    }
                    if (stateRef.compareAndSet(cur, cur.copy(snapshotWaiter = waiter))) {
                        cont.invokeOnCancellation {
                            cancelSnapshotWaiter(waiter)
                        }
                        return@suspendCancellableCoroutine
                    }
                }
            }
        } catch (ce: CancellationException) {
            val waiter = holder.get()
            if (waiter != null && waiter.entered.compareAndSet(true, false)) {
                endSnapshotExclusive(lastKnownDatabase())
            }
            throw ce
        }
    }

    /**
     * Melepaskan snapshot barrier. Jika maintenance mode diminta selama snapshot berlangsung,
     * langsung berpindah ke `MAINTENANCE` tanpa membuka kembali akses normal.
     */
    fun endSnapshotExclusive(database: AppDatabase) {
        var waitersToGrant: List<SharedWaiter> = emptyList()
        var waitersToReject: List<SharedWaiter> = emptyList()
        var maintToResume: CancellableContinuation<Unit>? = null

        while (true) {
            val cur = stateRef.get()
            if (cur.mode != GateMode.SNAPSHOT_ACTIVE && cur.mode != GateMode.SNAPSHOT_DRAINING) {
                return
            }
            waitersToGrant = emptyList()
            waitersToReject = emptyList()
            maintToResume = null

            if (cur.maintenancePending) {
                val nextMode = if (cur.activeOps == 0) GateMode.MAINTENANCE else GateMode.MAINTENANCE_DRAINING
                val mw = if (cur.activeOps == 0) cur.maintenanceWaiter else null
                val next = cur.copy(
                    mode = nextMode,
                    database = database,
                    maintenancePending = false,
                    sharedWaiters = emptyList(),
                    snapshotWaiter = null,
                    maintenanceWaiter = if (cur.activeOps == 0) null else cur.maintenanceWaiter,
                )
                if (stateRef.compareAndSet(cur, next)) {
                    waitersToReject = cur.sharedWaiters
                    maintToResume = mw
                    break
                }
            } else {
                val next = cur.copy(
                    mode = GateMode.OPEN,
                    database = database,
                    activeOps = cur.activeOps + cur.sharedWaiters.size,
                    sharedWaiters = emptyList(),
                    snapshotWaiter = null,
                )
                if (stateRef.compareAndSet(cur, next)) {
                    waitersToGrant = cur.sharedWaiters
                    break
                }
            }
        }

        rejectWaiters(waitersToReject)
        grantWaiters(waitersToGrant, database)
        maintToResume?.resumeSafely(Unit)
    }

    /**
     * Mengaktifkan maintenance mode sebelum restore dimulai.
     * Menolak operasi baru serta memutus subscription `Flow` ke database lama seketika.
     */
    fun requestMaintenance(): Boolean {
        val waitersToReject: List<SharedWaiter>
        while (true) {
            val cur = stateRef.get()
            if (isBlockedForNewOps(cur)) {
                return false
            }
            val next = when (cur.mode) {
                GateMode.OPEN -> cur.copy(
                    mode = if (cur.activeOps == 0) GateMode.MAINTENANCE else GateMode.MAINTENANCE_DRAINING,
                    maintenancePending = false,
                    sharedWaiters = emptyList(),
                )
                GateMode.SNAPSHOT_DRAINING,
                GateMode.SNAPSHOT_ACTIVE,
                -> cur.copy(
                    maintenancePending = true,
                    sharedWaiters = emptyList(),
                )
                GateMode.MAINTENANCE_DRAINING,
                GateMode.MAINTENANCE,
                GateMode.LOCKED_FAILED,
                -> return false
            }
            if (stateRef.compareAndSet(cur, next)) {
                waitersToReject = cur.sharedWaiters
                break
            }
        }

        _isMaintenanceMode.value = true
        _gateStateFlow.value = DatabaseGateState.Maintenance
        rejectWaiters(waitersToReject)
        return true
    }

    /**
     * Menunggu seluruh operasi aktif selesai hingga gate benar-benar berada pada status
     * eksklusif `MAINTENANCE` (`activeOps == 0`).
     */
    suspend fun awaitMaintenanceExclusive() {
        while (true) {
            val cur = stateRef.get()
            if (cur.mode == GateMode.MAINTENANCE && cur.activeOps == 0) {
                return
            }
            if (cur.mode == GateMode.LOCKED_FAILED) {
                throw DatabaseLifecycleManager.MaintenanceModeActiveException()
            }
            if (cur.mode == GateMode.MAINTENANCE_DRAINING && cur.activeOps == 0) {
                if (stateRef.compareAndSet(cur, cur.copy(mode = GateMode.MAINTENANCE, maintenanceWaiter = null))) {
                    return
                }
                continue
            }
            if (cur.mode == GateMode.SNAPSHOT_ACTIVE && cur.activeOps == 0 && cur.maintenancePending) {
                if (stateRef.compareAndSet(
                        cur,
                        cur.copy(mode = GateMode.MAINTENANCE, maintenancePending = false, maintenanceWaiter = null),
                    )
                ) {
                    return
                }
                continue
            }
            break
        }

        suspendCancellableCoroutine { cont ->
            while (true) {
                val cur = stateRef.get()
                if (cur.mode == GateMode.MAINTENANCE && cur.activeOps == 0) {
                    cont.resume(Unit)
                    return@suspendCancellableCoroutine
                }
                if (cur.mode == GateMode.LOCKED_FAILED) {
                    cont.resumeWithException(DatabaseLifecycleManager.MaintenanceModeActiveException())
                    return@suspendCancellableCoroutine
                }
                if (cur.mode == GateMode.MAINTENANCE_DRAINING && cur.activeOps == 0) {
                    if (stateRef.compareAndSet(cur, cur.copy(mode = GateMode.MAINTENANCE, maintenanceWaiter = null))) {
                        cont.resume(Unit)
                        return@suspendCancellableCoroutine
                    }
                    continue
                }
                if (stateRef.compareAndSet(cur, cur.copy(maintenanceWaiter = cont))) {
                    return@suspendCancellableCoroutine
                }
            }
        }
    }

    /**
     * Membuka kembali akses database ke instance baru yang sudah terverifikasi (restore atau
     * rollback sukses). Urutan update memastikan begitu `isMaintenanceMode` menjadi `false`,
     * seluruh `gateStateFlow` dan `requireOpenDatabase()` sudah menunjuk ke [newDatabase].
     */
    fun completeMaintenanceToOpen(newDatabase: AppDatabase) {
        var nextEpoch = 0L
        var waitersToGrant: List<SharedWaiter> = emptyList()
        while (true) {
            val cur = stateRef.get()
            nextEpoch = cur.epoch + 1L
            val next = cur.copy(
                mode = GateMode.OPEN,
                database = newDatabase,
                epoch = nextEpoch,
                maintenancePending = false,
                sharedWaiters = emptyList(),
                snapshotWaiter = null,
                maintenanceWaiter = null,
            )
            if (stateRef.compareAndSet(cur, next)) {
                waitersToGrant = cur.sharedWaiters
                break
            }
        }
        _gateStateFlow.value = DatabaseGateState.Open(database = newDatabase, epoch = nextEpoch)
        _isMaintenanceMode.value = false
        grantWaiters(waitersToGrant, newDatabase)
    }

    /**
     * Mengunci database secara permanen (fail-closed) ketika rollback gagal.
     */
    fun lockFailed() {
        val waitersToReject: List<SharedWaiter>
        val maintToFail: CancellableContinuation<Unit>?
        val snapToFail: SnapshotWaiter?
        while (true) {
            val cur = stateRef.get()
            val next = cur.copy(
                mode = GateMode.LOCKED_FAILED,
                maintenancePending = false,
                sharedWaiters = emptyList(),
                snapshotWaiter = null,
                maintenanceWaiter = null,
            )
            if (stateRef.compareAndSet(cur, next)) {
                waitersToReject = cur.sharedWaiters
                maintToFail = cur.maintenanceWaiter
                snapToFail = cur.snapshotWaiter
                break
            }
        }
        _isMaintenanceMode.value = true
        _gateStateFlow.value = DatabaseGateState.LockedFailed
        rejectWaiters(waitersToReject)
        snapToFail?.resumeFailureSafely(DatabaseLifecycleManager.MaintenanceModeActiveException())
        maintToFail?.resumeSafelyWithException(DatabaseLifecycleManager.MaintenanceModeActiveException())
    }

    private fun isBlockedForNewOps(state: InternalState): Boolean =
        state.maintenancePending ||
            state.mode == GateMode.MAINTENANCE_DRAINING ||
            state.mode == GateMode.MAINTENANCE ||
            state.mode == GateMode.LOCKED_FAILED

    private fun removeSharedWaiter(waiter: SharedWaiter) {
        while (true) {
            val cur = stateRef.get()
            if (cur.sharedWaiters.none { it === waiter }) return
            val filtered = cur.sharedWaiters.filterNot { it === waiter }
            if (stateRef.compareAndSet(cur, cur.copy(sharedWaiters = filtered))) return
        }
    }

    private fun cancelSnapshotWaiter(waiter: SnapshotWaiter) {
        var waitersToGrant: List<SharedWaiter> = emptyList()
        var wakeDb: AppDatabase? = null
        var maintToResume: CancellableContinuation<Unit>? = null

        while (true) {
            val cur = stateRef.get()
            if (cur.snapshotWaiter !== waiter) return
            waitersToGrant = emptyList()
            wakeDb = null
            maintToResume = null

            val next = if (cur.maintenancePending) {
                val nextMode = if (cur.activeOps == 0) GateMode.MAINTENANCE else GateMode.MAINTENANCE_DRAINING
                maintToResume = if (cur.activeOps == 0) cur.maintenanceWaiter else null
                cur.copy(
                    mode = nextMode,
                    maintenancePending = false,
                    snapshotWaiter = null,
                    maintenanceWaiter = if (cur.activeOps == 0) null else cur.maintenanceWaiter,
                )
            } else {
                waitersToGrant = cur.sharedWaiters
                wakeDb = cur.database
                cur.copy(
                    mode = GateMode.OPEN,
                    activeOps = cur.activeOps + cur.sharedWaiters.size,
                    sharedWaiters = emptyList(),
                    snapshotWaiter = null,
                )
            }
            if (stateRef.compareAndSet(cur, next)) break
        }

        maintToResume?.resumeSafely(Unit)
        if (wakeDb != null) {
            grantWaiters(waitersToGrant, wakeDb)
        }
    }

    private fun grantWaiters(waiters: List<SharedWaiter>, database: AppDatabase) {
        for (waiter in waiters) {
            if (waiter.claimed.compareAndSet(false, true) && waiter.cont.isActive) {
                waiter.granted.set(true)
                try {
                    waiter.cont.resume(database)
                } catch (_: Throwable) {
                    if (waiter.granted.compareAndSet(true, false)) {
                        releaseShared()
                    }
                }
            } else {
                releaseShared()
            }
        }
    }

    private fun rejectWaiters(waiters: List<SharedWaiter>) {
        for (waiter in waiters) {
            if (waiter.claimed.compareAndSet(false, true) && waiter.cont.isActive) {
                waiter.cont.resumeSafelyWithException(DatabaseLifecycleManager.MaintenanceModeActiveException())
            }
        }
    }

    private fun SnapshotWaiter.resumeEnteredSafely(): Boolean {
        if (!claimed.compareAndSet(false, true) || !cont.isActive) return false
        entered.set(true)
        return try {
            cont.resume(Unit)
            true
        } catch (_: Throwable) {
            entered.compareAndSet(true, false)
            false
        }
    }

    private fun SnapshotWaiter.resumeFailureSafely(error: Throwable) {
        if (claimed.compareAndSet(false, true) && cont.isActive) {
            cont.resumeSafelyWithException(error)
        }
    }

    private fun <T> CancellableContinuation<T>.resumeSafely(value: T) {
        if (isActive) {
            runCatching { resume(value) }
        }
    }

    private fun <T> CancellableContinuation<T>.resumeSafelyWithException(error: Throwable) {
        if (isActive) {
            runCatching { resumeWithException(error) }
        }
    }
}
