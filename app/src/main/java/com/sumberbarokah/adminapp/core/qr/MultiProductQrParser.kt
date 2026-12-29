package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.domain.model.DomainErrorCode

/**
 * Dispatcher parser multi-produk berdasarkan prefix wire protokol (`POSQR-REQ|v1|` vs `SBQR-REQ|v1|`).
 * Menolak payload kosong, oversized, karakter kontrol/spasi, serta prefix/versi tidak dikenal
 * sebelum pemrosesan payload dijalankan.
 */
class MultiProductQrParser(
    private val laundryParser: LaundryQrParser,
    private val posLegacyParser: PosLegacyQrParser,
    private val posV2Parser: PosV2QrParser? = null,
) {

    fun parse(rawQrString: String): QrParseOutcome {
        if (rawQrString.isEmpty()) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_FORMAT,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Data QR kosong.",
            )
        }
        if (rawQrString.length > LengthPrefixedUtf8Codec.MAX_WIRE_LENGTH_CHARS) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.INVALID_REQUEST,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Ukuran string QR melebihi batas aman (${LengthPrefixedUtf8Codec.MAX_WIRE_LENGTH_CHARS} karakter).",
            )
        }
        if (rawQrString.any { it.isWhitespace() || it.isISOControl() }) {
            return QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_FORMAT,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "String QR memuat spasi atau karakter kontrol yang tidak diizinkan.",
            )
        }

        return when {
            rawQrString.startsWith(QrProtocol.LAUNDRY_V1.wirePrefix) -> laundryParser.parse(rawQrString)
            rawQrString.startsWith(QrProtocol.POS_V2.wirePrefix) ->
                posV2Parser?.parse(rawQrString) ?: QrParseOutcome.Invalid(
                    status = QrValidationStatus.UNKNOWN_FORMAT,
                    errorCode = DomainErrorCode.VALIDATION_ERROR,
                    message = "Parser QR POS v2 belum tersedia.",
                )
            rawQrString.startsWith(QrProtocol.POS_LEGACY_V1.wirePrefix) -> posLegacyParser.parse(rawQrString)
            rawQrString.startsWith("${QrProtocol.LAUNDRY_V1.prefixToken}|") ||
                rawQrString.startsWith("${QrProtocol.POS_LEGACY_V1.prefixToken}|") ||
                rawQrString.startsWith("${QrProtocol.POS_V2.prefixToken}|") -> QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_FORMAT,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Versi protokol QR tidak didukung atau tidak dikenal.",
            )
            else -> QrParseOutcome.Invalid(
                status = QrValidationStatus.UNKNOWN_FORMAT,
                errorCode = DomainErrorCode.VALIDATION_ERROR,
                message = "Format atau prefix QR Request tidak dikenal.",
            )
        }
    }
}
