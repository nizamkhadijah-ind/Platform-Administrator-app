package com.sumberbarokah.adminapp.core.security

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.SigningKey
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gerbang verifikasi apakah Administrator Signing Key aktif telah terdaftar/terverifikasi sebagai
 * trusted key pada aplikasi POS Parfum (`Pos-parfum-refil`).
 *
 * Produksi tetap fail-closed (`PendingPosTrustedKeyProvisioningGate`) sampai mekanisme
 * distribusi/pinning public key X.509 SPKI ke POS disetujui & terverifikasi.
 */
interface PosTrustedKeyProvisioningGate {
    fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit>
}

@Singleton
class PendingPosTrustedKeyProvisioningGate @Inject constructor() : PosTrustedKeyProvisioningGate {
    override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> =
        DomainResult.Failure(
            DomainError(
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Signing key aktif (${signingKey.keyId}) belum terdaftar sebagai trusted key pada POS Parfum. Selesaikan provisioning public key X.509 SPKI dan aktivasi adapter POS terlebih dahulu.",
                field = "keyId",
            ),
        )
}
