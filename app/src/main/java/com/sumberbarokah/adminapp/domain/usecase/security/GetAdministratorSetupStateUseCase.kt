package com.sumberbarokah.adminapp.domain.usecase.security

import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AdministratorSetupState
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Mengambil status bootstrap, PIN, key aktif, lockout, dan status recovery administrator.
 */
class GetAdministratorSetupStateUseCase(
    private val securityStateRepository: AdminSecurityStateRepository,
    private val signingKeyRepository: SigningKeyRepository,
) {
    suspend operator fun invoke(): DomainResult<AdministratorSetupState> {
        val state = when (val result = securityStateRepository.getSingleton()) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> return result
        }
        val activeKeyStatus = if (state?.activeSigningKeyId != null) {
            when (val keyResult = signingKeyRepository.getByKeyId(state.activeSigningKeyId)) {
                is DomainResult.Success -> keyResult.value?.status
                is DomainResult.Failure -> return keyResult
            }
        } else {
            null
        }
        return DomainResult.Success(mapSetupState(state, activeKeyStatus))
    }

    fun observe(): Flow<AdministratorSetupState> = combine(
        securityStateRepository.observeSingleton(),
        signingKeyRepository.observeAll(),
    ) { state, keys ->
        val activeKeyStatus = state?.activeSigningKeyId?.let { activeId ->
            keys.firstOrNull { it.keyId == activeId }?.status
        }
        mapSetupState(state, activeKeyStatus)
    }

    private fun mapSetupState(
        state: com.sumberbarokah.adminapp.domain.model.AdminSecurityState?,
        activeKeyStatus: com.sumberbarokah.adminapp.domain.model.SigningKeyStatus?,
    ): AdministratorSetupState {
        val pinConfigured = !state?.pinVerifier.isNullOrBlank() && !state?.pinSalt.isNullOrBlank()
        val recoveryRequired = state?.administratorDeviceStatus == AdministratorDeviceStatus.RECOVERY_REQUIRED
        val setupRequired = state == null || !pinConfigured || state.activeSigningKeyId.isNullOrBlank()
        return AdministratorSetupState(
            setupRequired = setupRequired && !recoveryRequired,
            pinConfigured = pinConfigured,
            activeSigningKeyId = state?.activeSigningKeyId,
            activeSigningKeyStatus = activeKeyStatus,
            administratorDeviceStatus = state?.administratorDeviceStatus,
            recoveryRequired = recoveryRequired,
            failedAttempts = state?.failedAttempts ?: 0,
            lockoutUntil = state?.lockoutUntil,
        )
    }
}

/**
 * Mengamati daftar metadata signing_keys (read-only; tanpa private key).
 */
class ObserveSigningKeysUseCase(
    private val signingKeyRepository: SigningKeyRepository,
) {
    operator fun invoke(): Flow<List<SigningKey>> = signingKeyRepository.observeAll()
}
