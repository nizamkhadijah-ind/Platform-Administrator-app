package com.sumberbarokah.adminapp.domain.model

/**
 * Status kesiapan bootstrap dan keamanan lokal administrator sesuai docs/05-API-CONTRACT.md §3.0.
 */
data class AdministratorSetupState(
    val setupRequired: Boolean,
    val pinConfigured: Boolean,
    val activeSigningKeyId: String?,
    val activeSigningKeyStatus: SigningKeyStatus?,
    val administratorDeviceStatus: AdministratorDeviceStatus?,
    val recoveryRequired: Boolean,
    val failedAttempts: Int = 0,
    val lockoutUntil: Long? = null,
)

/**
 * Bukti autentikasi ulang sementara di memori untuk mutasi keamanan sensitif.
 * Tidak pernah disimpan ke Room, DataStore, atau metadata audit.
 */
class ReauthenticationProof(
    val verifiedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
) {
    fun isValidAt(nowEpochMs: Long): Boolean =
        nowEpochMs >= verifiedAtEpochMs && nowEpochMs <= expiresAtEpochMs

    override fun toString(): String = "ReauthenticationProof([REDACTED])"
}

/**
 * Hasil verifikasi PIN administrator pada App Lock.
 */
sealed interface PinVerificationResult {
    data class Unlocked(
        val verifiedAtEpochMs: Long,
        val reauthenticationProof: ReauthenticationProof,
    ) : PinVerificationResult

    data class WrongPin(
        val failedAttempts: Int,
        val attemptsBeforeLockout: Int,
    ) : PinVerificationResult

    data class LockedOut(
        val failedAttempts: Int,
        val lockoutUntilEpochMs: Long,
        val remainingLockoutMs: Long,
    ) : PinVerificationResult

    data object RecoveryRequired : PinVerificationResult
    data object NotConfigured : PinVerificationResult
}

/**
 * Hasil pembuatan Administrator Signing Key di Android Keystore.
 * Tidak pernah memuat private key bytes.
 */
data class KeyCreationResult(
    val keyId: String,
    val keystoreAlias: String,
    val publicKeyPem: String,
    val publicKeyFingerprint: String,
    val algorithm: String?,
    val validFrom: Long,
)

/**
 * Informasi publik signing key yang aman diekspor ke Product App atau ditampilkan di UI.
 * Tidak pernah memuat private key bytes.
 */
data class PublicKeyExport(
    val keyId: String,
    val publicKeyPem: String,
    val publicKeyFingerprint: String,
    val algorithm: String?,
    val status: SigningKeyStatus,
    val rootCertificate: String?,
)

/**
 * Envelope otorisasi Root Key (interface-only; format final masih menunggu kontrak resmi).
 */
data class RootAuthorizationEnvelope(
    val rawEnvelope: String,
    val targetKeyId: String,
    val protocolVersion: String? = null,
) {
    override fun toString(): String =
        "RootAuthorizationEnvelope(targetKeyId=$targetKeyId, protocolVersion=$protocolVersion, rawEnvelope=[REDACTED])"
}

/**
 * Hasil verifikasi otorisasi Root Key (fail-closed sampai protokol resmi disetujui).
 */
data class RootAuthorizationVerification(
    val authorized: Boolean,
    val issuerFingerprint: String? = null,
    val errorCode: DomainErrorCode? = null,
    val reason: String? = null,
)

/**
 * Hasil signing payload (hanya dikembalikan apabila kontrak produksi resmi sudah aktif dan key siap).
 */
data class SigningPayloadResult(
    val keyId: String,
    val signatureBase64: String,
    val algorithm: String,
    val digestAlgorithm: String,
)

/**
 * Aksi lifecycle metadata signing key pada tabel signing_keys.
 */
enum class SigningKeyLifecycleAction {
    ACTIVATE,
    RETIRE,
    REVOKE,
}

/**
 * Hasil bootstrap administrator satu kali sesuai docs/05-API-CONTRACT.md §3.0.
 */
data class BootstrapResult(
    val setupCompleted: Boolean,
    val signingKeyId: String,
    val publicKeyFingerprint: String,
    val auditEventId: String,
)

/**
 * Hasil perubahan PIN administrator.
 */
data class ChangePinResult(
    val changed: Boolean,
    val auditEventId: String,
)
