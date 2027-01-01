package com.sumberbarokah.adminapp.core.qr.adapter

import com.sumberbarokah.adminapp.core.qr.Base45Codec
import com.sumberbarokah.adminapp.core.qr.PosCatalogKeyEnvelopeCodec
import com.sumberbarokah.adminapp.core.qr.PosQrResponseCodec
import com.sumberbarokah.adminapp.core.qr.PosV2QrParser
import com.sumberbarokah.adminapp.core.qr.QrProtocol
import com.sumberbarokah.adminapp.core.qr.ZlibTransportCodec
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningContract
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.usecase.product.PosReleaseContractStatus
import com.sumberbarokah.adminapp.domain.usecase.product.PosReleaseContractVerifier

/**
 * Verifier kontrak RELEASE POS Parfum v2 yang eksplisit dan fail-closed.
 *
 * Memverifikasi secara nyata sebelum `POS_PARFUM` boleh diaktifkan (`IntegrationStatus.ENABLED`):
 * 1. Identitas produk wajib `POS_PARFUM` (tidak pernah meloloskan `LAUNDRY_MANAGEMENT` atau produk lain).
 * 2. Adapter `pos_parfum` terdaftar, aktif (`ENABLED`), dan mendukung protokol `POS_V2`.
 * 3. `current_contract_version` produk cocok dengan versi kontrak terverifikasi (`POSQR-V2` / `v2`).
 * 4. Invarian protokol kawat & kriptografi cocok dengan kontrak POS RELEASE:
 *    - Request `POSQR-REQ|v2|` (18 field berurutan, domain pairing `POS-PARFUM-PAIRING-V2\n`,
 *      17 field ditandatangani ECDSA P-256 `SHA256withECDSA`).
 *    - Response `POSQR-RES|v2|` (16 field lisensi wajib + 8 field envelope katalog terenkripsi,
 *      tanpa field plaintext `catalog_key_b64`).
 * 5. Signing key aktif Administrator cocok persis dengan identitas key RELEASE POS
 *    (`adm-5633038704d0`, `SHA256withECDSA`, `X.509 SPKI`, dan fingerprint SHA-256 pinned).
 */
class PosV2ReleaseContractVerifier(
    private val posParfumAdapter: ProductAdapter,
    private val expectedPinnedKeyId: String = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID,
    private val expectedPinnedFingerprintSha256: String = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_FINGERPRINT_SHA256,
) : PosReleaseContractVerifier {

    override fun verify(product: Product): PosReleaseContractStatus =
        verify(product = product, activeSigningKey = null)

    override fun verify(
        product: Product,
        activeSigningKey: SigningKey?,
    ): PosReleaseContractStatus {
        if (product.productId != PlatformProductIds.POS_PARFUM) {
            return rejected(
                "Verifier kontrak POS RELEASE hanya berlaku untuk ${PlatformProductIds.POS_PARFUM}, bukan ${product.productId}.",
            )
        }
        if (product.adapterKey != PosParfumAdapter.ADAPTER_KEY) {
            return rejected(
                "adapter_key produk (${product.adapterKey}) tidak cocok dengan '${PosParfumAdapter.ADAPTER_KEY}'.",
            )
        }
        if (posParfumAdapter.productId != PlatformProductIds.POS_PARFUM ||
            posParfumAdapter.adapterKey != PosParfumAdapter.ADAPTER_KEY ||
            posParfumAdapter.integrationStatus != IntegrationStatus.ENABLED ||
            QrProtocol.POS_V2 !in posParfumAdapter.supportedProtocols ||
            QrProtocol.POS_V3 !in posParfumAdapter.supportedProtocols
        ) {
            return rejected(
                "Adapter ${PosParfumAdapter.ADAPTER_KEY} belum aktif atau belum mendukung protokol ${QrProtocol.POS_V2.name} dan ${QrProtocol.POS_V3.name}.",
            )
        }

        val contractVersion = product.currentContractVersion.trim()
        if (contractVersion !in SUPPORTED_CONTRACT_VERSIONS) {
            return rejected(
                "Versi kontrak produk ('$contractVersion') belum sesuai kontrak terverifikasi. " +
                    "Ubah Versi Kontrak menjadi '$CANONICAL_CONTRACT_VERSION' sebelum mengaktifkan POS_PARFUM.",
            )
        }

        val invariantError = checkWireContractInvariants()
        if (invariantError != null) {
            return rejected(invariantError)
        }

        if (activeSigningKey == null) {
            return rejected(
                "Signing key aktif Administrator belum tersedia untuk dicocokkan dengan key RELEASE POS ($expectedPinnedKeyId).",
            )
        }
        if (activeSigningKey.status != SigningKeyStatus.ACTIVE ||
            activeSigningKey.keyRole != SigningKeyRole.ADMIN_SIGNING
        ) {
            return rejected(
                "Signing key ${activeSigningKey.keyId} tidak berstatus ACTIVE ADMIN_SIGNING.",
            )
        }
        if (activeSigningKey.keyId != expectedPinnedKeyId) {
            return rejected(
                "key_id aktif (${activeSigningKey.keyId}) tidak cocok dengan key RELEASE POS yang diverifikasi ($expectedPinnedKeyId). " +
                    "Perbarui public key yang ditanam di Pos-parfum-refil dan rebuild APK POS bila menggunakan key baru.",
            )
        }

        val actualFingerprint = activeSigningKey.publicKeyFingerprint?.trim()?.lowercase()
        val expectedFingerprint = expectedPinnedFingerprintSha256.trim().lowercase()
        if (actualFingerprint.isNullOrEmpty() || actualFingerprint != expectedFingerprint) {
            return rejected(
                "Fingerprint SHA-256 signing key aktif tidak cocok dengan pin RELEASE POS " +
                    "(${expectedFingerprint.uppercase()}).",
            )
        }

        return PosReleaseContractStatus(
            verified = true,
            contractVersion = CANONICAL_CONTRACT_VERSION,
            blockerReason = null,
        )
    }

    private fun checkWireContractInvariants(): String? = when {
        QrProtocol.POS_V2.wirePrefix != EXPECTED_REQ_V2_PREFIX ->
            "Prefix wire request POS v2 tidak cocok dengan kontrak ($EXPECTED_REQ_V2_PREFIX)."
        QrProtocol.POS_V3.wirePrefix != EXPECTED_REQ_V3_PREFIX ->
            "Prefix wire request POS v3 tidak cocok dengan kontrak ($EXPECTED_REQ_V3_PREFIX)."
        Base45Codec.ALPHABET != EXPECTED_BASE45_ALPHABET ->
            "Alfabet Base45 RFC 9285 POS v3 tidak cocok dengan kontrak."
        ZlibTransportCodec.MAX_DECOMPRESSED_BYTES != EXPECTED_ZLIB_MAX_DECOMPRESSED_BYTES ->
            "Batas ukuran dekompresi ZLIB POS v3 wajib $EXPECTED_ZLIB_MAX_DECOMPRESSED_BYTES byte."
        PosV2QrParser.EXPECTED_FIELD_ORDER.size != EXPECTED_REQ_V2_FIELD_COUNT ->
            "Jumlah field canonical request POS v2 wajib $EXPECTED_REQ_V2_FIELD_COUNT."
        PosV2QrParser.SIGNED_FIELD_COUNT != EXPECTED_REQ_V2_SIGNED_FIELD_COUNT ->
            "Jumlah field bertanda tangan request POS v2 wajib $EXPECTED_REQ_V2_SIGNED_FIELD_COUNT."
        PosV2QrParser.PAIRING_DOMAIN != EXPECTED_PAIRING_DOMAIN ->
            "Domain pairing code POS v2 tidak cocok dengan kontrak."
        PosCatalogKeyEnvelopeCodec.WIRE_PREFIX_V2 != EXPECTED_RES_V2_PREFIX ->
            "Prefix wire response POS v2 tidak cocok dengan kontrak ($EXPECTED_RES_V2_PREFIX)."
        PosQrResponseCodec.MANDATORY_FIELD_ORDER.size != EXPECTED_RES_BASE_FIELD_COUNT ->
            "Jumlah field wajib response POS wajib $EXPECTED_RES_BASE_FIELD_COUNT."
        PosCatalogKeyEnvelopeCodec.V2_FIELD_ORDER.size != EXPECTED_RES_V2_FIELD_COUNT ->
            "Jumlah field canonical response POS v2 wajib $EXPECTED_RES_V2_FIELD_COUNT (16 lisensi + 8 envelope)."
        PosQrResponseCodec.FIELD_CATALOG_KEY_B64 in PosCatalogKeyEnvelopeCodec.V2_FIELD_ORDER ->
            "Field plaintext catalog_key_b64 dilarang pada kontrak response POS v2."
        PosCatalogKeyEnvelopeCodec.HKDF_INFO_PREFIX != EXPECTED_HKDF_INFO_PREFIX ->
            "HKDF info prefix response POS v2 tidak cocok dengan kontrak."
        PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM != EXPECTED_SIGNATURE_ALGORITHM ->
            "Algoritma signature POS wajib $EXPECTED_SIGNATURE_ALGORITHM."
        PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT != EXPECTED_KEY_FORMAT ->
            "Format public key POS wajib $EXPECTED_KEY_FORMAT."
        else -> null
    }

    private fun rejected(reason: String): PosReleaseContractStatus =
        PosReleaseContractStatus(
            verified = false,
            contractVersion = null,
            blockerReason = reason,
        )

    companion object {
        const val CANONICAL_CONTRACT_VERSION = "POSQR-V2"
        val SUPPORTED_CONTRACT_VERSIONS: Set<String> = setOf("POSQR-V2", "v2")

        private const val EXPECTED_REQ_V2_PREFIX = "POSQR-REQ|v2|"
        private const val EXPECTED_REQ_V3_PREFIX = "POSQR3:"
        private const val EXPECTED_BASE45_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
        private const val EXPECTED_ZLIB_MAX_DECOMPRESSED_BYTES = 4_096
        private const val EXPECTED_REQ_V2_FIELD_COUNT = 18
        private const val EXPECTED_REQ_V2_SIGNED_FIELD_COUNT = 17
        private const val EXPECTED_PAIRING_DOMAIN = "POS-PARFUM-PAIRING-V2\n"
        private const val EXPECTED_RES_V2_PREFIX = "POSQR-RES|v2|"
        private const val EXPECTED_RES_BASE_FIELD_COUNT = 16
        private const val EXPECTED_RES_V2_FIELD_COUNT = 24
        private const val EXPECTED_HKDF_INFO_PREFIX = "POS-CATALOG-KEY-WRAP-V2\n"
        private const val EXPECTED_SIGNATURE_ALGORITHM = "SHA256withECDSA"
        private const val EXPECTED_KEY_FORMAT = "X.509 SPKI"
    }
}
