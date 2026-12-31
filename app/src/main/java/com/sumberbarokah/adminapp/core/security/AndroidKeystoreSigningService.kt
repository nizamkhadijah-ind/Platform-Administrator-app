package com.sumberbarokah.adminapp.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.KeyCreationResult
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationEnvelope
import com.sumberbarokah.adminapp.domain.model.RootAuthorizationVerification
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.SigningPayloadResult
import kotlinx.coroutines.CancellationException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementasi `SigningService` berbasis Android Keystore.
 *
 * Prinsip keamanan wajib (docs/05-API-CONTRACT.md §5, docs/06-AI-CODING-RULES.md §5, T04):
 * - Private key dibuat dan tetap tersimpan di `AndroidKeyStore` (non-exportable).
 * - Tidak pernah membaca, mengkodekan, menyimpan ke Room, atau mengekspor private key bytes.
 * - Tidak menyediakan debug/fake signing key pada build mana pun di source main.
 * - `sign()` tetap fail-closed (`SIGNING_UNAVAILABLE`) sampai algoritma signature, canonical
 *   serialization, dan kontrak POS resmi disetujui dan diverifikasi.
 * - `verifyRootAuthorization()` dan `activateNewAdministratorKey()` tetap fail-closed
 *   (`RECOVERY_NOT_AUTHORIZED`) sampai protokol Root resmi disetujui.
 */
@Singleton
class AndroidKeystoreSigningService internal constructor(
    private val rootAuthorizationVerifier: RootAuthorizationVerifier,
    private val recoverableKeyStore: RecoverableSigningKeyStore?,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) : SigningService {

    @Inject
    constructor(
        rootAuthorizationVerifier: RootAuthorizationVerifier,
        recoverableKeyStore: RecoverableSigningKeyStore,
    ) : this(rootAuthorizationVerifier, recoverableKeyStore, Unit)

    constructor(
        rootAuthorizationVerifier: RootAuthorizationVerifier,
    ) : this(rootAuthorizationVerifier, null, Unit)

    override fun getActiveKeyMetadata(): DomainResult<PublicKeyExport?> {
        return try {
            val recoverableMeta = recoverableKeyStore?.getLatestPublicKeyMetadata()
            if (recoverableMeta != null) {
                return DomainResult.Success(recoverableMeta)
            }
            val keyStore = loadAndroidKeyStore()
            val aliases = keyStore.aliases()
            var latestAlias: String? = null
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                if (isLegacySigningAlias(alias) && keyStore.getCertificate(alias) != null) {
                    latestAlias = alias
                }
            }
            if (latestAlias == null) {
                DomainResult.Success(null)
            } else {
                val keyId = latestAlias.removePrefix(MANAGED_ALIAS_PREFIX)
                exportPublicKeyFromKeyStore(keyStore, keyId, latestAlias, SigningKeyStatus.ACTIVE)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SIGNING_UNAVAILABLE,
                    message = "Android Keystore tidak dapat diakses saat membaca metadata kunci.",
                ),
            )
        }
    }

    override fun generateAdminSigningKey(keyId: String): DomainResult<KeyCreationResult> {
        // Mode baru: hasilkan key EC P-256 recoverable dengan identitas deterministik adm-<12hex>.
        // Alias legacy admin_signing_* di Android Keystore tidak pernah disentuh atau dihapus.
        val store = recoverableKeyStore
        if (store != null) {
            return store.generateAndStore()
        }

        val sanitizedKeyId = keyId.trim()
        if (!KEY_ID_REGEX.matches(sanitizedKeyId)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "key_id tidak valid untuk pembuatan Administrator Signing Key.",
                    field = "keyId",
                ),
            )
        }

        val alias = aliasFor(sanitizedKeyId)
        return try {
            val keyStore = loadAndroidKeyStore()
            if (keyStore.containsAlias(alias)) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.CONFLICT,
                        message = "Alias signing key sudah ada di Android Keystore.",
                        field = "keyId",
                    ),
                )
            }

            val specBuilder = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec(LOCAL_KEYSTORE_CURVE))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)

            val generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC,
                ANDROID_KEYSTORE_PROVIDER,
            )
            generator.initialize(specBuilder.build())
            val keyPair = generator.generateKeyPair()
            val publicKey = keyPair.public

            val publicKeyPem = encodePublicKeyPem(publicKey)
            val fingerprint = computePublicKeyFingerprint(publicKey)

            DomainResult.Success(
                KeyCreationResult(
                    keyId = sanitizedKeyId,
                    keystoreAlias = alias,
                    publicKeyPem = publicKeyPem,
                    publicKeyFingerprint = fingerprint,
                    algorithm = null,
                    validFrom = System.currentTimeMillis(),
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SIGNING_UNAVAILABLE,
                    message = "Gagal membuat Administrator Signing Key pada Android Keystore.",
                ),
            )
        }
    }

    override fun exportPublicKey(
        keyId: String,
        keystoreAlias: String,
    ): DomainResult<PublicKeyExport> {
        if (AdminKeyIdentity.isRecoverableAlias(keystoreAlias)) {
            val store = recoverableKeyStore
                ?: return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.SIGNING_UNAVAILABLE,
                        message = "Penyimpanan kunci recoverable belum tersedia.",
                    ),
                )
            return store.exportPublicKey(keyId.trim(), SigningKeyStatus.PENDING)
        }
        if (!isLegacySigningAlias(keystoreAlias)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alias keystore tidak berada dalam lingkup kunci administrator.",
                    field = "keystoreAlias",
                ),
            )
        }
        return try {
            val keyStore = loadAndroidKeyStore()
            exportPublicKeyFromKeyStore(keyStore, keyId.trim(), keystoreAlias, SigningKeyStatus.PENDING)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SIGNING_UNAVAILABLE,
                    message = "Public key tidak dapat dibaca dari Android Keystore.",
                ),
            )
        }
    }

    override fun isKeyAvailable(keystoreAlias: String): Boolean {
        if (AdminKeyIdentity.isRecoverableAlias(keystoreAlias)) {
            return recoverableKeyStore?.isAliasAvailable(keystoreAlias) == true
        }
        if (!isLegacySigningAlias(keystoreAlias)) return false
        return try {
            val keyStore = loadAndroidKeyStore()
            keyStore.containsAlias(keystoreAlias) && keyStore.getCertificate(keystoreAlias) != null
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    override fun isRecoverableKey(keystoreAlias: String?): Boolean =
        AdminKeyIdentity.isRecoverableAlias(keystoreAlias) &&
            recoverableKeyStore?.isAliasAvailable(keystoreAlias.orEmpty()) == true

    override fun getKeyBackupTimestamp(keyId: String): Long? =
        recoverableKeyStore?.getLastBackupAt(keyId)

    override fun sign(
        keyId: String,
        keystoreAlias: String,
        canonicalPayload: ByteArray,
    ): DomainResult<SigningPayloadResult> {
        // Fail-closed: protokol signature, digest, dan canonicalization produksi masih pending kontrak.
        // Jangan pernah mengembalikan signature palsu, dummy, atau QR unsigned.
        if (canonicalPayload.isEmpty() || !isKeyAvailable(keystoreAlias)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SIGNING_UNAVAILABLE,
                    message = "Signing key tidak tersedia pada perangkat ini.",
                ),
            )
        }
        return DomainResult.Failure(
            DomainError(
                code = DomainErrorCode.SIGNING_UNAVAILABLE,
                message = "Signing produksi belum aktif karena kontrak algoritma signature dan canonicalization masih menunggu persetujuan resmi.",
            ),
        )
    }

    override fun signPosCanonicalResponse(
        keyId: String,
        keystoreAlias: String,
        canonicalPayload: ByteArray,
    ): DomainResult<SigningPayloadResult> {
        val sanitizedKeyId = keyId.trim()
        if (!KEY_ID_REGEX.matches(sanitizedKeyId) || canonicalPayload.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Parameter signing POS QR Response tidak valid.",
                ),
            )
        }
        if (AdminKeyIdentity.isRecoverableAlias(keystoreAlias)) {
            if (keystoreAlias != AdminKeyIdentity.recoverableAliasFor(sanitizedKeyId)) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.SIGNING_UNAVAILABLE,
                        message = "Alias signing key POS recoverable tidak cocok dengan key_id aktif.",
                    ),
                )
            }
            val store = recoverableKeyStore
                ?: return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.SIGNING_UNAVAILABLE,
                        message = "Penyimpanan kunci recoverable tidak tersedia.",
                    ),
                )
            return store.signCanonicalPayload(sanitizedKeyId, canonicalPayload)
        }
        if (keystoreAlias != aliasFor(sanitizedKeyId) || !isLegacySigningAlias(keystoreAlias)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SIGNING_UNAVAILABLE,
                    message = "Alias signing key POS tidak cocok dengan key_id aktif.",
                ),
            )
        }
        return try {
            val keyStore = loadAndroidKeyStore()
            val entry = keyStore.getEntry(keystoreAlias, null) as? KeyStore.PrivateKeyEntry
                ?: return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.SIGNING_UNAVAILABLE,
                        message = "PrivateKeyEntry untuk alias $keystoreAlias tidak tersedia di Android Keystore.",
                    ),
                )
            val signer = Signature.getInstance(POS_SIGNATURE_ALGORITHM)
            signer.initSign(entry.privateKey)
            signer.update(canonicalPayload)
            val derSignature = signer.sign()
            if (derSignature.isEmpty()) {
                return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.SIGNING_UNAVAILABLE,
                        message = "Hasil signature ECDSA P-256 kosong.",
                    ),
                )
            }
            val sigBase64Url = Base64.getUrlEncoder().withoutPadding().encodeToString(derSignature)
            DomainResult.Success(
                SigningPayloadResult(
                    keyId = sanitizedKeyId,
                    signatureBase64 = sigBase64Url,
                    algorithm = POS_ALGORITHM_NAME,
                    digestAlgorithm = POS_SIGNATURE_ALGORITHM,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SIGNING_UNAVAILABLE,
                    message = "Signing ECDSA P-256 melalui Android Keystore gagal.",
                ),
            )
        }
    }

    override fun verifyRootAuthorization(
        authorizationEnvelope: RootAuthorizationEnvelope,
    ): DomainResult<RootAuthorizationVerification> =
        rootAuthorizationVerifier.verify(authorizationEnvelope)

    override fun activateNewAdministratorKey(
        authorizationEnvelope: RootAuthorizationEnvelope,
    ): DomainResult<PublicKeyExport> =
        when (val verification = rootAuthorizationVerifier.verify(authorizationEnvelope)) {
            is DomainResult.Failure -> verification
            is DomainResult.Success -> DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.RECOVERY_NOT_AUTHORIZED,
                    message = "Aktivasi otoritas baru melalui Root authorization belum diaktifkan pada build ini.",
                ),
            )
        }

    override fun deleteUncommittedKey(keystoreAlias: String): DomainResult<Unit> {
        if (AdminKeyIdentity.isRecoverableAlias(keystoreAlias)) {
            val store = recoverableKeyStore
                ?: return DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.STORAGE_FAILURE,
                        message = "Penyimpanan kunci recoverable belum tersedia.",
                    ),
                )
            return store.deleteUncommittedAlias(keystoreAlias)
        }
        if (!isLegacySigningAlias(keystoreAlias)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alias keystore di luar lingkup manajemen administrator.",
                ),
            )
        }
        return try {
            val keyStore = loadAndroidKeyStore()
            if (keyStore.containsAlias(keystoreAlias)) {
                keyStore.deleteEntry(keystoreAlias)
            }
            DomainResult.Success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.STORAGE_FAILURE,
                    message = "Gagal membersihkan alias key sementara dari Android Keystore.",
                ),
            )
        }
    }

    private fun loadAndroidKeyStore(): KeyStore =
        KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }

    private fun exportPublicKeyFromKeyStore(
        keyStore: KeyStore,
        keyId: String,
        alias: String,
        status: SigningKeyStatus,
    ): DomainResult<PublicKeyExport> {
        val certificate = keyStore.getCertificate(alias)
            ?: return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SIGNING_UNAVAILABLE,
                    message = "Public key untuk alias tersebut tidak ditemukan di Android Keystore.",
                ),
            )
        val publicKey = certificate.publicKey
        return DomainResult.Success(
            PublicKeyExport(
                keyId = keyId,
                publicKeyPem = encodePublicKeyPem(publicKey),
                publicKeyFingerprint = computePublicKeyFingerprint(publicKey),
                algorithm = null,
                status = status,
                rootCertificate = null,
            ),
        )
    }

    companion object {
        const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val MANAGED_ALIAS_PREFIX = "admin_signing_"
        private const val LOCAL_KEYSTORE_CURVE = "secp256r1"
        private const val POS_SIGNATURE_ALGORITHM = "SHA256withECDSA"
        private const val POS_ALGORITHM_NAME = "ECDSA_P256"
        private val KEY_ID_REGEX = Regex("^[A-Za-z0-9._-]{4,64}$")

        fun aliasFor(keyId: String): String = "$MANAGED_ALIAS_PREFIX$keyId"

        internal fun isLegacySigningAlias(alias: String): Boolean =
            alias.startsWith(MANAGED_ALIAS_PREFIX) &&
                alias != AndroidKeystoreKeyWrappingCipher.WRAPPING_KEY_ALIAS

        internal fun encodePublicKeyPem(publicKey: PublicKey): String {
            val base64 = Base64.getEncoder().encodeToString(publicKey.encoded)
            val lines = base64.chunked(64).joinToString("\n")
            return "-----BEGIN PUBLIC KEY-----\n$lines\n-----END PUBLIC KEY-----"
        }

        internal fun computePublicKeyFingerprint(publicKey: PublicKey): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(publicKey.encoded)
            return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
        }
    }
}
