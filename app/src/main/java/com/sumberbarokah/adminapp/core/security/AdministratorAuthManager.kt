package com.sumberbarokah.adminapp.core.security

import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AdministratorSetupState
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * State sesi App Lock sementara di memori.
 * Tidak pernah menyimpan PIN, verifier, salt, atau private key.
 */
sealed interface AdminSessionState {
    data object Loading : AdminSessionState
    data object SetupRequired : AdminSessionState
    data class Locked(
        val failedAttempts: Int = 0,
        val lockoutUntilEpochMs: Long? = null,
    ) : AdminSessionState
    data class Unlocked(
        val unlockedAtEpochMs: Long,
    ) : AdminSessionState
    data object RecoveryRequired : AdminSessionState
    data class Error(val message: String) : AdminSessionState
}

/**
 * Mengelola state App Lock in-memory dan masa berlaku ReauthenticationProof sementara.
 * Sesi selalu terkunci saat aplikasi baru dibuka atau masuk ke background (`onAppBackgrounded`).
 * Biometrik opsional hanya dapat membuka convenience gate saat sudah bootstrap & berstatus ACTIVE;
 * biometrik tidak pernah memberi ReauthenticationProof recovery atau reset PIN.
 */
@Singleton
class AdministratorAuthManager @Inject constructor() {

    private val _sessionState = MutableStateFlow<AdminSessionState>(AdminSessionState.Loading)
    val sessionState: StateFlow<AdminSessionState> = _sessionState.asStateFlow()

    @Volatile
    private var cachedReauthProof: ReauthenticationProof? = null

    @Volatile
    private var lastSetupState: AdministratorSetupState? = null

    fun applySetupState(setupState: AdministratorSetupState, nowEpochMs: Long = System.currentTimeMillis()) {
        lastSetupState = setupState
        val current = _sessionState.value
        _sessionState.value = when {
            setupState.recoveryRequired ||
                setupState.administratorDeviceStatus == AdministratorDeviceStatus.RECOVERY_REQUIRED -> {
                clearReauthProof()
                AdminSessionState.RecoveryRequired
            }
            setupState.setupRequired -> {
                clearReauthProof()
                AdminSessionState.SetupRequired
            }
            current is AdminSessionState.Unlocked &&
                setupState.administratorDeviceStatus == AdministratorDeviceStatus.ACTIVE &&
                (setupState.lockoutUntil == null || nowEpochMs >= setupState.lockoutUntil) -> {
                current
            }
            else -> {
                clearReauthProof()
                AdminSessionState.Locked(
                    failedAttempts = setupState.failedAttempts,
                    lockoutUntilEpochMs = setupState.lockoutUntil?.takeIf { it > nowEpochMs },
                )
            }
        }
    }

    fun reportError(message: String) {
        clearReauthProof()
        _sessionState.value = AdminSessionState.Error(message)
    }

    fun markUnlockedByPin(proof: ReauthenticationProof) {
        cachedReauthProof = proof
        _sessionState.value = AdminSessionState.Unlocked(unlockedAtEpochMs = proof.verifiedAtEpochMs)
    }

    /**
     * Convenience gate biometrik opsional:
     * hanya diizinkan bila bootstrap selesai, status perangkat ACTIVE, dan tidak sedang lockout.
     * Tidak menyimpan atau membuat ReauthenticationProof untuk recovery maupun perubahan keamanan kritis.
     */
    fun markUnlockedByBiometric(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        val state = lastSetupState ?: return false
        if (state.setupRequired || state.recoveryRequired) return false
        if (state.administratorDeviceStatus != AdministratorDeviceStatus.ACTIVE) return false
        if (state.lockoutUntil != null && nowEpochMs < state.lockoutUntil) return false

        clearReauthProof()
        _sessionState.value = AdminSessionState.Unlocked(unlockedAtEpochMs = nowEpochMs)
        return true
    }

    fun updateLockState(failedAttempts: Int, lockoutUntilEpochMs: Long?) {
        clearReauthProof()
        _sessionState.value = AdminSessionState.Locked(
            failedAttempts = failedAttempts,
            lockoutUntilEpochMs = lockoutUntilEpochMs,
        )
    }

    fun markRecoveryRequired() {
        clearReauthProof()
        _sessionState.value = AdminSessionState.RecoveryRequired
    }

    fun lock() {
        clearReauthProof()
        val state = lastSetupState
        _sessionState.value = when {
            state == null -> AdminSessionState.Loading
            state.recoveryRequired -> AdminSessionState.RecoveryRequired
            state.setupRequired -> AdminSessionState.SetupRequired
            else -> AdminSessionState.Locked(
                failedAttempts = state.failedAttempts,
                lockoutUntilEpochMs = state.lockoutUntil,
            )
        }
    }

    fun onAppBackgrounded() {
        if (_sessionState.value is AdminSessionState.Unlocked) {
            lock()
        } else {
            clearReauthProof()
        }
    }

    fun storeReauthProof(proof: ReauthenticationProof) {
        cachedReauthProof = proof
    }

    fun consumeValidReauthProof(nowEpochMs: Long = System.currentTimeMillis()): ReauthenticationProof? {
        val proof = cachedReauthProof ?: return null
        return if (proof.isValidAt(nowEpochMs)) {
            proof
        } else {
            cachedReauthProof = null
            null
        }
    }

    fun clearReauthProof() {
        cachedReauthProof = null
    }
}
