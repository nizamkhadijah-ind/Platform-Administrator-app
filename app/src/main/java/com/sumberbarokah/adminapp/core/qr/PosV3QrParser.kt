package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.domain.model.DomainErrorCode

/**
 * Parser transport QR Request POS v3 (`POSQR3:<Base45(ZLIB(canonicalRequestBytesV2))>`).
 *
 * Mendekode Base45 sesuai RFC 9285 (termasuk karakter spasi `' '` yang sah), mendekompensasi
 * stream ZLIB dengan batas ketat 4.096 byte, lalu meneruskan canonical payload bytes ke validator
 * v2 ([PosV2QrParser.parseCanonicalPayload]) tanpa melonggarkan satu pun pemeriksaan keamanan.
 */
class PosV3QrParser(
    private val posV2Parser: PosV2QrParser,
) {
    fun parse(rawWire: String): QrParseOutcome {
        if (!rawWire.startsWith(QrProtocol.POS_V3.wirePrefix)) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_FORMAT,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Prefix atau versi QR POS v3 tidak dikenal.",
            )
        }
        val base45Payload = rawWire.removePrefix(QrProtocol.POS_V3.wirePrefix)
        val compressedBytes = when (val decoded = Base45Codec.decodeStrict(base45Payload)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> decoded.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = decoded.reason,
            )
        }
        val canonicalPayloadBytes = when (
            val decompressed = ZlibTransportCodec.decompressStrict(
                compressed = compressedBytes,
                maxDecompressedBytes = ZlibTransportCodec.MAX_DECOMPRESSED_BYTES,
            )
        ) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> decompressed.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = decompressed.reason,
            )
        }
        return posV2Parser.parseCanonicalPayload(
            payload = canonicalPayloadBytes,
            protocol = QrProtocol.POS_V3,
        )
    }
}
