package com.sumberbarokah.adminapp.core.security

import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult

/**
 * Kontrak layanan signing dan lifecycle Administrator Signing Key sesuai
 * docs/05-API-CONTRACT.md §5 dan docs/07-TASK-ROADMAP.md (T04).
 *
 * Aturan keamanan wajib:
 * - Tidak pernah mengekspos atau mengekspor private key bytes / `PrivateKey`.
 * - Private key dikelola oleh Android Keystore (non-exportable).
 * - Jika signing tidak tersedia atau kontrak protokol belum disetujui, kembalikan
 *   `SIGNING_UNAVAILABLE` (fail-closed) tanpa menghasilkan signature/QR sukses.
 * - Verifikasi Root authorization bersifat fail-closed sampai protokol resmi disetujui.
 */
interface SigningService {

    /**
     * Mengembalikan metadata publik dari signing key yang saat ini aktif di Keystore,
     * atau `null` bila belum ada key aktif.
     */
    fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?>

    /**
     * Membuat key pair baru untuk Administrator Signing Key di Android Keystore.
     * Hanya mengembalikan metadata publik (keyId, alias, publicKeyPem, fingerprint).
     */
    fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult>

    /**
     * Mengekspor public key PEM dan SHA-256 fingerprint tanpa pernah menyentuh private key bytes.
     */
    fun exportPublicKey(keyId: String, keystoreAlias: String): DomainResult<PublicKeyExport>

    /**
     * Mengecek apakah alias key benar-benar tersedia di provider Keystore perangkat ini.
     */
    fun isKeyAvailable(keystoreAlias: String): Boolean

    /**
     * Menandatangani canonical payload. Fail-closed dengan `SIGNING_UNAVAILABLE` bila
     * key tidak tersedia atau protokol/algoritma produksi belum disetujui.
     */
    fun sign(
        keyId: String,
        keystoreAlias: String,
        canonicalPayload: ByteArray,
    ): DomainResult<SigningPayloadResult>

    /**
     * Menandatangani canonical payload UTF-8 POS (`POSQR-RES|v1|`) menggunakan key Android Keystore
     * aktif dengan ECDSA P-256 / `SHA256withECDSA` menghasilkan signature format DER Base64URL.
     */
    fun signPosCanonicalResponse(
        keyId: String,
        keystoreAlias: String,
        canonicalPayload: ByteArray,
    ): DomainResult<SigningPayloadResult> = DomainResult.Failure(
        com.sumberbarokah.adminapp.domain.model.DomainError(
            code = com.sumberbarokah.adminapp.domain.model.DomainErrorCode.SIGNING_UNAVAILABLE,
            message = "Signing canonical POS QR Response belum tersedia pada layanan ini.",
        ),
    )

    /**
     * Memverifikasi envelope otorisasi Root Key (interface-only; pending kontrak resmi).
     */
    fun verifyRootAuthorization(
        authorizationEnvelope: RootAuthorizationEnvelope,
    ): DomainResult<RootAuthorizationVerification>

    /**
     * Mengaktifkan Administrator Signing Key baru setelah Root authorization sah.
     * Fail-closed dengan `RECOVERY_NOT_AUTHORIZED` sampai protokol Root disetujui.
     */
    fun activateNewAdministratorKey(
        authorizationEnvelope: RootAuthorizationEnvelope,
    ): DomainResult<PublicKeyExport>

    /**
     * Mengecek apakah alias key ini disimpan di penyimpanan lokal terenkripsi yang dapat dicadangkan & dipulihkan.
     * Alias legacy Android Keystore non-exportable mengembalikan false.
     */
    fun isRecoverableKey(keystoreAlias: String?): Boolean = false

    /**
     * Mengembalikan timestamp (epoch ms) pencadangan terakhir untuk keyId tertentu, atau null bila belum dicadangkan.
     */
    fun getKeyBackupTimestamp(keyId: String): Long? = null

    /**
     * Menghapus key Keystore yang belum pernah ter-commit ke database (rollback cleanup saja).
     * Tidak boleh digunakan untuk menghapus key historis yang sudah tercatat di signing_keys.
     */
    fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit>
}
