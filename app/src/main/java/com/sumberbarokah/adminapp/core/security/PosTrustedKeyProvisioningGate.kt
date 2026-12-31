package com.sumberbarokah.adminapp.core.security

import android.content.Context
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Metadata publik yang diverifikasi untuk trusted public key Administrator yang ditanam pada
 * aplikasi POS Parfum (`Pos-parfum-refil`).
 *
 * Hanya menyimpan material PUBLIK (`X.509 SPKI` + fingerprint SHA-256) — tidak pernah menyimpan
 * private key atau secret.
 */
data class PosTrustedKeyAttestation(
    val keyId: String,
    val algorithm: String = PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM,
    val keyFormat: String = PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT,
    val publicKeySpkiB64: String,
    val fingerprintSha256: String,
    val verifiedAtEpochMs: Long,
    val verificationSource: String = PosTrustedKeyProvisioningContract.SOURCE_OPERATOR_VERIFIED,
)

object PosTrustedKeyProvisioningContract {
    const val REQUIRED_ALGORITHM = "SHA256withECDSA"
    const val REQUIRED_CURVE_LABEL = "ECDSA_P256"
    const val REQUIRED_KEY_FORMAT = "X.509 SPKI"
    const val POS_RELEASE_PINNED_KEY_ID = "adm-a88d1f1c78ca"
    const val POS_RELEASE_PINNED_FINGERPRINT_SHA256 =
        "19aadc59724bf21f7deb03c1ecc6594a0d0435244c2ef7be63bbce109cc01483"
    const val SOURCE_OPERATOR_VERIFIED = "OPERATOR_PIN_VERIFIED_POS_PUBLIC_KEY"

    fun normalizeSpkiBase64(pemOrBase64: String): String =
        pemOrBase64
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\\s+".toRegex(), "")

    fun buildSelfTestProbe(keyId: String, fingerprintSha256: String): ByteArray =
        "POS_TRUSTED_KEY_SELFTEST|v1|$keyId|$fingerprintSha256".toByteArray(StandardCharsets.UTF_8)

    fun posRebuildWarning(activeKeyId: String?): String {
        val current = activeKeyId ?: "-"
        return "Build POS RELEASE menanam public key Administrator tetap ($POS_RELEASE_PINNED_KEY_ID, $REQUIRED_ALGORITHM, $REQUIRED_KEY_FORMAT, SHA-256: ${POS_RELEASE_PINNED_FINGERPRINT_SHA256.uppercase()}). " +
            "Key aktif Administrator ($current) hanya kompatibel jika public key X.509 SPKI pada POS cocok persis. " +
            "Setiap perubahan/rotasi key Administrator mewajibkan pembaruan public key tertanam dan rebuild APK POS."
    }
}

interface PosTrustedKeyAttestationStore {
    fun load(): PosTrustedKeyAttestation?
    fun save(attestation: PosTrustedKeyAttestation)
    fun clear()
}

@Singleton
class SharedPreferencesPosTrustedKeyAttestationStore @Inject constructor(
    @ApplicationContext context: Context,
) : PosTrustedKeyAttestationStore {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): PosTrustedKeyAttestation? {
        val keyId = prefs.getString(KEY_ID, null)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val algorithm = prefs.getString(KEY_ALGORITHM, null)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val format = prefs.getString(KEY_FORMAT, null)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val spkiB64 = prefs.getString(KEY_SPKI_B64, null)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val fingerprint = prefs.getString(KEY_FINGERPRINT, null)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val verifiedAt = prefs.getLong(KEY_VERIFIED_AT, 0L)
        if (verifiedAt <= 0L) return null
        val source = prefs.getString(KEY_SOURCE, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: PosTrustedKeyProvisioningContract.SOURCE_OPERATOR_VERIFIED
        return PosTrustedKeyAttestation(
            keyId = keyId,
            algorithm = algorithm,
            keyFormat = format,
            publicKeySpkiB64 = spkiB64,
            fingerprintSha256 = fingerprint,
            verifiedAtEpochMs = verifiedAt,
            verificationSource = source,
        )
    }

    override fun save(attestation: PosTrustedKeyAttestation) {
        prefs.edit()
            .putString(KEY_ID, attestation.keyId.trim())
            .putString(KEY_ALGORITHM, attestation.algorithm.trim())
            .putString(KEY_FORMAT, attestation.keyFormat.trim())
            .putString(KEY_SPKI_B64, PosTrustedKeyProvisioningContract.normalizeSpkiBase64(attestation.publicKeySpkiB64))
            .putString(KEY_FINGERPRINT, attestation.fingerprintSha256.trim().lowercase())
            .putLong(KEY_VERIFIED_AT, attestation.verifiedAtEpochMs)
            .putString(KEY_SOURCE, attestation.verificationSource.trim())
            .commit()
    }

    override fun clear() {
        prefs.edit().clear().commit()
    }

    private companion object {
        const val PREFS_NAME = "pos_trusted_key_provisioning"
        const val KEY_ID = "key_id"
        const val KEY_ALGORITHM = "algorithm"
        const val KEY_FORMAT = "key_format"
        const val KEY_SPKI_B64 = "public_key_spki_b64"
        const val KEY_FINGERPRINT = "fingerprint_sha256"
        const val KEY_VERIFIED_AT = "verified_at_epoch_ms"
        const val KEY_SOURCE = "verification_source"
    }
}

/**
 * Gerbang verifikasi apakah Administrator Signing Key aktif telah terdaftar/terverifikasi sebagai
 * trusted key pada aplikasi POS Parfum (`Pos-parfum-refil`).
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
                message = "Signing key aktif (${signingKey.keyId}) belum terdaftar sebagai trusted key pada POS Parfum. " +
                    PosTrustedKeyProvisioningContract.posRebuildWarning(signingKey.keyId),
                field = "keyId",
            ),
        )
}

/**
 * Gerbang fail-closed berbasis attestation persisten:
 * - Default (belum ada attestation tersimpan): selalu menolak dengan `SIGNING_UNAVAILABLE`.
 * - Hanya mengizinkan signing bila `key_id`, algoritma (`SHA256withECDSA`), format (`X.509 SPKI`),
 *   SHA-256 fingerprint, ketersediaan private key di Android Keystore, dan self-test signature
 *   menggunakan `signPosCanonicalResponse` seluruhnya cocok.
 */
@Singleton
class VerifiedPosTrustedKeyProvisioningGate @Inject constructor(
    private val attestationStore: PosTrustedKeyAttestationStore,
    private val signingService: SigningService,
) : PosTrustedKeyProvisioningGate {

    override fun verifyTrustedForPos(signingKey: SigningKey): DomainResult<Unit> {
        if (signingKey.status != SigningKeyStatus.ACTIVE) {
            return unavailable(
                "Signing key ${signingKey.keyId} tidak berstatus ACTIVE (${signingKey.status.name}).",
            )
        }
        val attestation = attestationStore.load()
            ?: return unavailable(
                "Trusted public key POS belum diverifikasi dan disimpan. " +
                    PosTrustedKeyProvisioningContract.posRebuildWarning(signingKey.keyId),
            )

        if (attestation.algorithm != PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM) {
            return unavailable(
                "Algoritma trusted key POS (${attestation.algorithm}) tidak sesuai kontrak ${PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM}.",
            )
        }
        if (attestation.keyFormat != PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT) {
            return unavailable(
                "Format trusted key POS (${attestation.keyFormat}) tidak sesuai kontrak ${PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT}.",
            )
        }
        if (attestation.keyId != signingKey.keyId) {
            return unavailable(
                "key_id trusted key POS (${attestation.keyId}) tidak cocok dengan signing key aktif Administrator (${signingKey.keyId}). " +
                    "Jika key dirotasi, perbarui public key yang ditanam di POS dan rebuild APK POS lalu verifikasi ulang.",
            )
        }

        val publicKey = PosQrSignatureVerifier.decodeX509SpkiPublicKey(attestation.publicKeySpkiB64)
            ?: return unavailable(
                "Public key X.509 SPKI pada catatan verifikasi POS tidak valid (bukan EC P-256).",
            )

        val actualFingerprint = PosQrSignatureVerifier.sha256Hex(publicKey.encoded)
        if (!actualFingerprint.equals(attestation.fingerprintSha256, ignoreCase = true)) {
            return unavailable(
                "Fingerprint SHA-256 public key POS tidak cocok dengan catatan verifikasi (fail-closed).",
            )
        }
        val storedAdminFingerprint = signingKey.publicKeyFingerprint?.trim()?.lowercase()
        if (!storedAdminFingerprint.isNullOrEmpty() && actualFingerprint != storedAdminFingerprint) {
            return unavailable(
                "Fingerprint SHA-256 trusted key POS tidak cocok dengan fingerprint signing key aktif Administrator (${signingKey.keyId}). " +
                    "Perbarui public key yang ditanam di POS dan rebuild APK POS.",
            )
        }

        val keystoreAlias = signingKey.keystoreAlias?.takeIf { it.isNotBlank() }
            ?: return unavailable(
                "Signing key aktif (${signingKey.keyId}) tidak memiliki alias Android Keystore.",
            )
        if (!signingService.isKeyAvailable(keystoreAlias)) {
            return unavailable(
                "Private key untuk alias $keystoreAlias tidak tersedia pada Android Keystore perangkat ini.",
            )
        }

        val probeBytes = PosTrustedKeyProvisioningContract.buildSelfTestProbe(
            keyId = signingKey.keyId,
            fingerprintSha256 = actualFingerprint,
        )
        val signProbe = when (
            val res = signingService.signPosCanonicalResponse(
                keyId = signingKey.keyId,
                keystoreAlias = keystoreAlias,
                canonicalPayload = probeBytes,
            )
        ) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return unavailable(
                "Uji penandatanganan self-test dengan key aktif ${signingKey.keyId} gagal: ${res.error.message}",
            )
        }

        val derBytes = try {
            Base64.getUrlDecoder().decode(signProbe.signatureBase64)
        } catch (_: IllegalArgumentException) {
            return unavailable("Format signature self-test ECDSA DER Base64URL tidak valid.")
        }

        val verified = PosQrSignatureVerifier.verifyCanonicalPayload(
            canonicalPayloadBytes = probeBytes,
            signatureDerBytes = derBytes,
            publicKey = publicKey,
        )
        if (!verified) {
            return unavailable(
                "Self-test signature ECDSA P-256 gagal diverifikasi terhadap trusted public key POS (${attestation.keyId}). " +
                    "Periksa kembali public key yang ditanam pada aplikasi POS.",
            )
        }

        return DomainResult.Success(Unit)
    }

    private fun unavailable(message: String): DomainResult.Failure =
        DomainResult.Failure(
            DomainError(
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = message,
                field = "keyId",
            ),
        )
}
