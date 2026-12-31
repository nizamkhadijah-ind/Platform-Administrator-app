package com.sumberbarokah.adminapp.feature.security

import com.sumberbarokah.adminapp.core.security.AdminSessionState
import com.sumberbarokah.adminapp.core.security.BiometricAvailability
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyAttestation
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyLifecycleAction

/**
 * Permintaan autentikasi ulang untuk operasi sensitif manajemen signing key.
 */
sealed interface PendingKeyAction {
    data object GenerateNewKey : PendingKeyAction
    data class ChangeLifecycle(
        val keyId: String,
        val action: SigningKeyLifecycleAction,
    ) : PendingKeyAction

    data class VerifyPosTrustedKey(
        val posKeyId: String,
        val posPublicKeyPemOrSpkiB64: String,
        val posFingerprintSha256: String,
    ) : PendingKeyAction

    data object ClearPosTrustedKey : PendingKeyAction
}

/**
 * State UI immutable untuk seluruh alur keamanan T04:
 * bootstrap pertama kali, App Lock, recovery info, ubah PIN, metadata signing key,
 * dan status verifikasi trusted public key POS.
 */
data class SecurityUiState(
    val sessionState: AdminSessionState = AdminSessionState.Loading,
    val showSecuritySettings: Boolean = false,
    val isSubmitting: Boolean = false,
    val biometricAvailability: BiometricAvailability = BiometricAvailability.UNAVAILABLE,
    val activeSigningKeyId: String? = null,
    val deviceStatus: AdministratorDeviceStatus? = null,
    val failedAttempts: Int = 0,
    val lockoutUntilEpochMs: Long? = null,
    val remainingLockoutSeconds: Long = 0L,
    val signingKeys: List<SigningKey> = emptyList(),
    val posTrustedKeyAttestation: PosTrustedKeyAttestation? = null,
    val isCheckingPosTrustedKey: Boolean = false,
    val posTrustedKeyLiveVerified: Boolean = false,
    val posTrustedKeyLiveError: String? = null,
    // Error dan pesan feedback dekat konteks tindakan (tidak pernah memuat secret/PIN).
    val errorMessage: String? = null,
    val errorField: String? = null,
    val successMessage: String? = null,
    val pinChangeErrorMessage: String? = null,
    val pinChangeErrorField: String? = null,
    val pinChangeSuccessMessage: String? = null,
    val keyActionErrorMessage: String? = null,
    val keyActionSuccessMessage: String? = null,
    val showRecoveryInfoDialog: Boolean = false,
    val exportedPublicKey: PublicKeyExport? = null,
    val pendingKeyAction: PendingKeyAction? = null,
    val reauthDialogError: String? = null,
)
