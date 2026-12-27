package com.sumberbarokah.adminapp.core.security

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import javax.inject.Inject

/**
 * Kontrak interface-only untuk verifikasi otorisasi Root Key offline.
 * Format sertifikat, algoritma signature, dan protokol recovery resmi masih berstatus PENDING
 * sehingga belum ada verifier produksi yang diizinkan menerima otorisasi otomatis.
 */
interface RootAuthorizationVerifier {
    fun verify(envelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification>
}

/**
 * Implementasi fail-closed default: menolak seluruh envelope otorisasi kosong, tidak valid,
 * atau belum terverifikasi protokol resminya dengan kode `RECOVERY_NOT_AUTHORIZED`.
 */
class PendingContractRootAuthorizationVerifier @Inject constructor() : RootAuthorizationVerifier {

    override fun verify(envelope: RootAuthorizationEnvelope): DomainResult<RootAuthorizationVerification> {
        if (envelope.targetKeyId.isBlank()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "target_key_id wajib diisi untuk verifikasi otorisasi Root.",
                    field = "targetKeyId",
                ),
            )
        }
        if (envelope.rawEnvelope.isBlank()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.RECOVERY_NOT_AUTHORIZED,
                    message = "Envelope otorisasi Root kosong atau tidak valid.",
                    field = "rawEnvelope",
                ),
            )
        }
        return DomainResult.Failure(
            DomainError(
                code = DomainErrorCode.RECOVERY_NOT_AUTHORIZED,
                message = "Protokol verifikasi Root authorization belum diaktifkan karena masih menunggu kontrak resmi.",
            ),
        )
    }
}
