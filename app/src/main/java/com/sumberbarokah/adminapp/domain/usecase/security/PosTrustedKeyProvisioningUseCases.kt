package com.sumberbarokah.adminapp.domain.usecase.security

import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyAttestation
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyAttestationStore
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningContract
import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.ReauthenticationProof
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import java.util.Base64

/**
 * Mencatat dan memverifikasi public key Administrator (`X.509 SPKI`, `SHA256withECDSA`) yang
 * tertanam pada aplikasi POS Parfum (`Pos-parfum-refil`).
 *
 * Admin App tidak dapat menginspeksi binary APK POS secara otomatis, sehingga operator
 * mengonfirmasi key_id, public key X.509 SPKI, dan SHA-256 fingerprint yang tertanam di POS.
 * Use case ini wajib:
 * 1. Memerlukan reauthentication proof PIN yang masih berlaku.
 * 2. Memverifikasi kecocokan key_id & fingerprint dengan signing key aktif Administrator.
 * 3. Menjalankan uji self-test `signPosCanonicalResponse` + `PosQrSignatureVerifier`.
 * 4. Menyimpan attestation publik (tanpa private key) dan mencatat audit persisten.
 */
class RecordPosTrustedKeyAttestationUseCase(
    private val signingKeyRepository: SigningKeyRepository,
    private val signingService: SigningService,
    private val attestationStore: PosTrustedKeyAttestationStore,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        reauthProof: ReauthenticationProof?,
        posEmbeddedKeyId: String,
        posEmbeddedPublicKeyPemOrSpkiB64: String,
        posEmbeddedFingerprintSha256: String,
    ): DomainResult<PosTrustedKeyAttestation> {
        val now = clockEpochMs()
        if (reauthProof == null || !reauthProof.isValidAt(now)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Autentikasi ulang PIN diperlukan untuk memverifikasi trusted key POS.",
                ),
            )
        }

        val normalizedKeyId = posEmbeddedKeyId.trim()
        val normalizedSpkiB64 = PosTrustedKeyProvisioningContract.normalizeSpkiBase64(posEmbeddedPublicKeyPemOrSpkiB64)
        val normalizedFingerprint = posEmbeddedFingerprintSha256.trim().lowercase()

        if (normalizedKeyId.isEmpty()) {
            return failWithAudit(
                keyId = "-",
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "key_id yang tertanam di POS wajib diisi.",
                field = "posKeyId",
            )
        }
        if (!SHA256_HEX_REGEX.matches(normalizedFingerprint)) {
            return failWithAudit(
                keyId = normalizedKeyId,
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "Fingerprint SHA-256 harus berupa 64 karakter heksadesimal lowercase.",
                field = "posFingerprint",
            )
        }
        val publicKey = PosQrSignatureVerifier.decodeX509SpkiPublicKey(normalizedSpkiB64)
            ?: return failWithAudit(
                keyId = normalizedKeyId,
                code = DomainErrorCode.VALIDATION_ERROR,
                message = "Public key POS bukan format X.509 SPKI EC P-256 yang valid.",
                field = "posPublicKey",
            )

        val computedFingerprint = PosQrSignatureVerifier.sha256Hex(publicKey.encoded)
        if (computedFingerprint != normalizedFingerprint) {
            return failWithAudit(
                keyId = normalizedKeyId,
                code = DomainErrorCode.BINDING_MISMATCH,
                message = "Fingerprint SHA-256 tidak cocok dengan public key X.509 SPKI yang dimasukkan.",
                field = "posFingerprint",
            )
        }

        val activeKeys = when (val res = signingKeyRepository.getByStatus(SigningKeyStatus.ACTIVE)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val activeKey = activeKeys.firstOrNull { it.keyRole == com.sumberbarokah.adminapp.domain.model.SigningKeyRole.ADMIN_SIGNING }
            ?: return failWithAudit(
                keyId = normalizedKeyId,
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Tidak ada signing key Administrator berstatus ACTIVE.",
                field = "keyId",
            )

        if (activeKey.status != SigningKeyStatus.ACTIVE) {
            return failWithAudit(
                keyId = normalizedKeyId,
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Signing key aktif tidak valid (${activeKey.status.name}).",
                field = "keyId",
            )
        }
        if (activeKey.keyId != normalizedKeyId) {
            return failWithAudit(
                keyId = normalizedKeyId,
                code = DomainErrorCode.BINDING_MISMATCH,
                message = "key_id POS ($normalizedKeyId) berbeda dari key aktif Administrator (${activeKey.keyId}). " +
                    "Perbarui public key yang ditanam pada aplikasi POS dan rebuild APK POS terlebih dahulu.",
                field = "posKeyId",
            )
        }
        val activeFingerprint = activeKey.publicKeyFingerprint?.trim()?.lowercase()
        if (!activeFingerprint.isNullOrEmpty() && activeFingerprint != computedFingerprint) {
            return failWithAudit(
                keyId = normalizedKeyId,
                code = DomainErrorCode.BINDING_MISMATCH,
                message = "Fingerprint public key POS tidak cocok dengan signing key aktif Administrator (${activeKey.keyId}). " +
                    "Perbarui public key POS dan rebuild APK POS.",
                field = "posFingerprint",
            )
        }
        val keystoreAlias = activeKey.keystoreAlias?.takeIf { it.isNotBlank() }
            ?: return failWithAudit(
                keyId = normalizedKeyId,
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Signing key aktif (${activeKey.keyId}) tidak memiliki alias Android Keystore.",
                field = "keyId",
            )
        if (!signingService.isKeyAvailable(keystoreAlias)) {
            return failWithAudit(
                keyId = normalizedKeyId,
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Private key aktif (${activeKey.keyId}) tidak tersedia di Android Keystore perangkat ini.",
                field = "keyId",
            )
        }

        val probeBytes = PosTrustedKeyProvisioningContract.buildSelfTestProbe(
            keyId = activeKey.keyId,
            fingerprintSha256 = computedFingerprint,
        )
        val signedProbe = when (
            val res = signingService.signPosCanonicalResponse(
                keyId = activeKey.keyId,
                keystoreAlias = keystoreAlias,
                canonicalPayload = probeBytes,
            )
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return failWithAudit(
                keyId = activeKey.keyId,
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Self-test signing gagal: ${res.error.message}",
                field = "keyId",
            )
        }

        val derBytes = try {
            Base64.getUrlDecoder().decode(signedProbe.signatureBase64)
        } catch (_: IllegalArgumentException) {
            return failWithAudit(
                keyId = activeKey.keyId,
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Signature self-test tidak berformat DER Base64URL yang valid.",
                field = "keyId",
            )
        }
        if (!PosQrSignatureVerifier.verifyCanonicalPayload(probeBytes, derBytes, publicKey)) {
            return failWithAudit(
                keyId = activeKey.keyId,
                code = DomainErrorCode.BINDING_MISMATCH,
                message = "Self-test signature ECDSA P-256 tidak terverifikasi terhadap public key POS yang dimasukkan.",
                field = "posPublicKey",
            )
        }

        val attestation = PosTrustedKeyAttestation(
            keyId = activeKey.keyId,
            algorithm = PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM,
            keyFormat = PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT,
            publicKeySpkiB64 = normalizedSpkiB64,
            fingerprintSha256 = computedFingerprint,
            verifiedAtEpochMs = now,
            verificationSource = PosTrustedKeyProvisioningContract.SOURCE_OPERATOR_VERIFIED,
        )
        attestationStore.save(attestation)

        auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.ADMIN,
                actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                action = AUDIT_ACTION_POS_TRUSTED_KEY_VERIFIED,
                entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                entityId = attestation.keyId,
                outcome = AuditOutcome.SUCCESS,
                reason = "Operator memverifikasi kecocokan public key X.509 SPKI POS dengan key aktif Administrator (self-test lulus).",
                metadataJson = SecurityAuditActions.jsonObject(
                    "keyId" to attestation.keyId,
                    "algorithm" to attestation.algorithm,
                    "keyFormat" to attestation.keyFormat,
                    "fingerprintSha256" to attestation.fingerprintSha256,
                    "source" to attestation.verificationSource,
                ),
            ),
        )

        return DomainResult.Success(attestation)
    }

    private suspend fun failWithAudit(
        keyId: String,
        code: DomainErrorCode,
        message: String,
        field: String,
    ): DomainResult.Failure {
        auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.ADMIN,
                actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                action = AUDIT_ACTION_POS_TRUSTED_KEY_VERIFICATION_FAILED,
                entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                entityId = keyId,
                outcome = AuditOutcome.FAILURE,
                reason = message,
                metadataJson = SecurityAuditActions.jsonObject(
                    "keyId" to keyId,
                    "errorCode" to code.name,
                ),
            ),
        )
        return DomainResult.Failure(DomainError(code = code, message = message, field = field))
    }

    companion object {
        const val AUDIT_ACTION_POS_TRUSTED_KEY_VERIFIED = "POS_TRUSTED_KEY_VERIFIED"
        const val AUDIT_ACTION_POS_TRUSTED_KEY_VERIFICATION_FAILED = "POS_TRUSTED_KEY_VERIFICATION_FAILED"
        const val AUDIT_ACTION_POS_TRUSTED_KEY_CLEARED = "POS_TRUSTED_KEY_CLEARED"
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    }
}

class ClearPosTrustedKeyAttestationUseCase(
    private val attestationStore: PosTrustedKeyAttestationStore,
    private val auditService: AuditService,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        reauthProof: ReauthenticationProof?,
        reason: String,
    ): DomainResult<Unit> {
        val now = clockEpochMs()
        if (reauthProof == null || !reauthProof.isValidAt(now)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Autentikasi ulang PIN diperlukan untuk mencabut catatan trusted key POS.",
                ),
            )
        }
        val previous = attestationStore.load()
        attestationStore.clear()
        auditService.record(
            AuditRecordRequest(
                actorType = AuditActorType.ADMIN,
                actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                action = RecordPosTrustedKeyAttestationUseCase.AUDIT_ACTION_POS_TRUSTED_KEY_CLEARED,
                entityType = SecurityAuditActions.ENTITY_SIGNING_KEY,
                entityId = previous?.keyId ?: "-",
                outcome = AuditOutcome.SUCCESS,
                reason = reason.trim().ifEmpty { "Catatan verifikasi trusted key POS dicabut oleh operator." },
                metadataJson = SecurityAuditActions.jsonObject(
                    "previousKeyId" to (previous?.keyId ?: ""),
                    "previousFingerprint" to (previous?.fingerprintSha256 ?: ""),
                ),
            ),
        )
        return DomainResult.Success(Unit)
    }
}
