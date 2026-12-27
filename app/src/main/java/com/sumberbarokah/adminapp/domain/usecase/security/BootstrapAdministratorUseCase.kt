package com.sumberbarokah.adminapp.domain.usecase.security

import com.sumberbarokah.adminapp.core.security.SigningService
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.BootstrapResult
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.repository.AdminSecurityStateRepository
import com.sumberbarokah.adminapp.domain.repository.SigningKeyRepository
import com.sumberbarokah.adminapp.domain.service.AuditRecordRequest
import com.sumberbarokah.adminapp.domain.service.AuditService
import kotlinx.coroutines.CancellationException
import java.util.UUID

/**
 * Bootstrap administrator satu kali sesuai docs/05-API-CONTRACT.md §3.0.
 *
 * Jaminan keamanan & atomisitas:
 * - Menolak bootstrap kedua bila `admin_security_state` sudah diinisialisasi.
 * - Memvalidasi kebijakan PIN dan kecocokan konfirmasi sebelum menyentuh Keystore.
 * - Menyimpan salted PBKDF2-HMAC-SHA256 verifier (bukan PIN plaintext).
 * - Membuat key di Android Keystore tanpa mengekspor private key bytes.
 * - Menyimpan `signing_keys`, `admin_security_state`, dan audit event secara atomik;
 *   bila transaksi database gagal/dibatalkan, alias Keystore sementara dibersihkan agar
 *   tidak tersisa status setengah aktif.
 */
class BootstrapAdministratorUseCase(
    private val securityStateRepository: AdminSecurityStateRepository,
    private val signingKeyRepository: SigningKeyRepository,
    private val signingService: SigningService,
    private val auditService: AuditService,
    private val pinSecurityPolicy: PinSecurityPolicy,
    private val clockEpochMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        pin: CharArray,
        pinConfirmation: CharArray,
        requestedKeyId: String? = null,
    ): DomainResult<BootstrapResult> {
        val pinCopy = pin.copyOf()
        val confirmCopy = pinConfirmation.copyOf()
        var createdKeyAlias: String? = null

        return try {
            // 1. Cek awal apakah bootstrap sudah selesai.
            when (val existing = securityStateRepository.getSingleton()) {
                is DomainResult.Failure -> return existing
                is DomainResult.Success -> if (existing.value != null) {
                    return DomainResult.Failure(
                        DomainError(
                            code = DomainErrorCode.CONFLICT,
                            message = "Bootstrap administrator sudah selesai dan tidak dapat diulang.",
                        ),
                    )
                }
            }

            // 2. Validasi PIN & konfirmasi sebelum membuat key.
            val validation = pinSecurityPolicy.validateNewPin(pinCopy, confirmCopy)
            if (validation is DomainResult.Failure) {
                return validation
            }

            // 3. Derivasi salted verifier sebelum membuat key.
            val saltedVerifier = pinSecurityPolicy.createVerifier(pinCopy)

            // 4. Buat Administrator Signing Key di Android Keystore.
            val keyId = requestedKeyId?.trim()?.takeIf { it.isNotEmpty() }
                ?: "adm-${idGenerator().replace("-", "").take(12)}"
            val createdKey = when (val keyResult = signingService.generateAdminSigningKey(keyId)) {
                is DomainResult.Success -> {
                    createdKeyAlias = keyResult.value.keystoreAlias
                    keyResult.value
                }
                is DomainResult.Failure -> {
                    auditService.record(
                        AuditRecordRequest(
                            actorType = AuditActorType.SYSTEM,
                            actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                            action = SecurityAuditActions.ADMIN_BOOTSTRAP_FAILED,
                            entityType = SecurityAuditActions.ENTITY_ADMIN_SECURITY,
                            entityId = "1",
                            outcome = AuditOutcome.FAILURE,
                            reason = "Gagal membuat Administrator Signing Key pada Android Keystore.",
                            metadataJson = SecurityAuditActions.jsonObject(
                                "errorCode" to keyResult.error.code.name,
                                "keyId" to keyId,
                            ),
                        ),
                    )
                    return keyResult
                }
            }

            // 5. Commit metadata key, status keamanan administrator, dan audit dalam satu transaksi.
            val txResult = auditService.executeWithAudit(
                mutation = {
                    when (val recheck = securityStateRepository.getSingleton()) {
                        is DomainResult.Failure -> return@executeWithAudit recheck
                        is DomainResult.Success -> if (recheck.value != null) {
                            return@executeWithAudit DomainResult.Failure(
                                DomainError(
                                    code = DomainErrorCode.CONFLICT,
                                    message = "Bootstrap administrator sudah selesai dan tidak dapat diulang.",
                                ),
                            )
                        }
                    }

                    val now = clockEpochMs()
                    val signingKey = SigningKey(
                        id = idGenerator(),
                        keyId = createdKey.keyId,
                        keyRole = SigningKeyRole.ADMIN_SIGNING,
                        algorithm = createdKey.algorithm,
                        publicKeyPem = createdKey.publicKeyPem,
                        publicKeyFingerprint = createdKey.publicKeyFingerprint,
                        keystoreAlias = createdKey.keystoreAlias,
                        status = SigningKeyStatus.ACTIVE,
                        validFrom = createdKey.validFrom,
                        validUntil = null,
                        rootCertificate = null,
                        createdAt = now,
                        updatedAt = now,
                    )
                    val keySaveResult = signingKeyRepository.saveMetadata(signingKey)
                    if (keySaveResult is DomainResult.Failure) {
                        return@executeWithAudit keySaveResult
                    }

                    val securityState = AdminSecurityState(
                        id = AdminSecurityState.SINGLETON_ID,
                        pinVerifier = saltedVerifier.verifier,
                        pinSalt = saltedVerifier.saltBase64,
                        failedAttempts = 0,
                        lockoutUntil = null,
                        activeSigningKeyId = createdKey.keyId,
                        administratorDeviceStatus = AdministratorDeviceStatus.ACTIVE,
                        lastSecurityCheckAt = now,
                        createdAt = now,
                        updatedAt = now,
                    )
                    val stateSaveResult = securityStateRepository.initialize(securityState)
                    if (stateSaveResult is DomainResult.Failure) {
                        return@executeWithAudit stateSaveResult
                    }

                    DomainResult.Success(signingKey)
                },
                auditRequestBuilder = { savedKey ->
                    AuditRecordRequest(
                        actorType = AuditActorType.ADMIN,
                        actorId = SecurityAuditActions.ADMIN_ACTOR_ID,
                        action = SecurityAuditActions.ADMIN_BOOTSTRAP_COMPLETED,
                        entityType = SecurityAuditActions.ENTITY_ADMIN_SECURITY,
                        entityId = "1",
                        outcome = AuditOutcome.SUCCESS,
                        reason = "Inisialisasi administrator satu kali selesai.",
                        metadataJson = SecurityAuditActions.jsonObject(
                            "activeSigningKeyId" to savedKey.keyId,
                            "publicKeyFingerprint" to savedKey.publicKeyFingerprint,
                            "deviceStatus" to AdministratorDeviceStatus.ACTIVE.name,
                            "contractAlgorithmPending" to (savedKey.algorithm == null),
                        ),
                    )
                },
            )

            when (txResult) {
                is DomainResult.Success -> {
                    // Key berhasil ter-commit bersama DB dan audit — jangan bersihkan alias.
                    createdKeyAlias = null
                    DomainResult.Success(
                        BootstrapResult(
                            setupCompleted = true,
                            signingKeyId = txResult.value.value.keyId,
                            publicKeyFingerprint = txResult.value.value.publicKeyFingerprint.orEmpty(),
                            auditEventId = txResult.value.auditEvent.eventId,
                        ),
                    )
                }
                is DomainResult.Failure -> {
                    createdKeyAlias?.let { signingService.deleteUncommittedKey(it) }
                    createdKeyAlias = null
                    txResult
                }
            }
        } catch (ce: CancellationException) {
            createdKeyAlias?.let { signingService.deleteUncommittedKey(it) }
            throw ce
        } finally {
            PinSecurityPolicy.zeroize(pinCopy)
            PinSecurityPolicy.zeroize(confirmCopy)
        }
    }
}
