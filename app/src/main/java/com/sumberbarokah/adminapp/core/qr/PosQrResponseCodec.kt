package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.domain.model.DomainErrorCode

/**
 * Codec kanonis `POSQR-RES|v1|<base64url-payload>|<base64url-signature>` mengikuti implementasi
 * teraudit `QrPayloadSerializer` pada repository `nizamkhadijah-ind/Pos-parfum-refil`.
 *
 * Ketentuan ketat:
 * - Wire prefix wajib `POSQR-RES|v1|`.
 * - Payload biner memakai length-prefixed UTF-8 `<keyByteLen>:<key>=<valueByteLen>:<value>\n`.
 * - Encoding Base64URL ketat tanpa padding untuk payload maupun signature DER.
 * - Urutan 16 field wajib + 3 field katalog opsional tidak boleh ditukar atau diduplikasi.
 */
object PosQrResponseCodec {

    const val PREFIX_TOKEN = "POSQR-RES"
    const val SCHEMA_VERSION = "v1"
    const val WIRE_PREFIX = "$PREFIX_TOKEN|$SCHEMA_VERSION|"

    const val MAX_SIGNATURE_DER_BYTES = 160
    const val MIN_SIGNATURE_DER_BYTES = 8

    const val FIELD_SCHEMA_VERSION = "schema_version"
    const val FIELD_RESPONSE_ID = "response_id"
    const val FIELD_REQUEST_ID = "request_id"
    const val FIELD_CHALLENGE_ID = "challenge_id"
    const val FIELD_PRODUCT_ID = "product_id"
    const val FIELD_TENANT_ID = "tenant_id"
    const val FIELD_DEVICE_ID = "device_id"
    const val FIELD_LICENSE_ID = "license_id"
    const val FIELD_PLAN_CODE = "plan_code"
    const val FIELD_SUBSCRIPTION_STATUS = "subscription_status"
    const val FIELD_ENTITLEMENTS = "entitlements"
    const val FIELD_ISSUED_AT = "issued_at"
    const val FIELD_VALID_FROM = "valid_from"
    const val FIELD_VALID_UNTIL = "valid_until"
    const val FIELD_SEQUENCE_NUMBER = "sequence_number"
    const val FIELD_KEY_ID = "key_id"

    const val FIELD_CATALOG_VERSION = "catalog_version"
    const val FIELD_CATALOG_ASSET_SHA256 = "catalog_asset_sha256"
    const val FIELD_CATALOG_KEY_B64 = "catalog_key_b64"

    val MANDATORY_FIELD_ORDER: List<String> = listOf(
        FIELD_SCHEMA_VERSION,
        FIELD_RESPONSE_ID,
        FIELD_REQUEST_ID,
        FIELD_CHALLENGE_ID,
        FIELD_PRODUCT_ID,
        FIELD_TENANT_ID,
        FIELD_DEVICE_ID,
        FIELD_LICENSE_ID,
        FIELD_PLAN_CODE,
        FIELD_SUBSCRIPTION_STATUS,
        FIELD_ENTITLEMENTS,
        FIELD_ISSUED_AT,
        FIELD_VALID_FROM,
        FIELD_VALID_UNTIL,
        FIELD_SEQUENCE_NUMBER,
        FIELD_KEY_ID,
    )

    val OPTIONAL_CATALOG_FIELD_ORDER: List<String> = listOf(
        FIELD_CATALOG_VERSION,
        FIELD_CATALOG_ASSET_SHA256,
        FIELD_CATALOG_KEY_B64,
    )

    private val KEY_ID_REGEX = Regex("^[A-Za-z0-9._-]{4,64}$")

    fun normalizeEntitlements(items: Iterable<String>): List<String> =
        items.map { it.trim() }
            .filter { it.isNotEmpty() }
            .sorted()

    fun formatEntitlementsCsv(items: Iterable<String>): String =
        normalizeEntitlements(items).joinToString(",")

    fun buildOrderedFields(payload: PosQrResponsePayload): List<Pair<String, String>> {
        require(payload.schemaVersion == SCHEMA_VERSION) { "schema_version wajib '$SCHEMA_VERSION'." }
        require(LaundryQrParser.isStrictUuid(payload.responseId)) { "response_id wajib UUID valid." }
        require(LaundryQrParser.isStrictUuid(payload.requestId)) { "request_id wajib UUID valid." }
        val challengeDecoded = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(payload.challengeId, 64)
        require(
            challengeDecoded is LengthPrefixedUtf8Codec.CodecResult.Success &&
                challengeDecoded.value.size == LaundryQrParser.CHALLENGE_BYTE_LENGTH,
        ) {
            "challenge_id wajib Base64URL tanpa padding 32 byte."
        }
        require(payload.wireProductId == PosLegacyQrParser.POS_WIRE_PRODUCT_ID) {
            "product_id wire POS wajib '${PosLegacyQrParser.POS_WIRE_PRODUCT_ID}'."
        }
        require(LaundryQrParser.isStrictUuid(payload.tenantId)) { "tenant_id wajib UUID valid." }
        require(
            payload.deviceId.isNotBlank() && payload.deviceId.none { it.isWhitespace() || it.isISOControl() },
        ) {
            "device_id tidak valid."
        }
        require(payload.licenseId.isNotBlank() && payload.licenseId.none { it.isWhitespace() || it.isISOControl() }) {
            "license_id wajib diisi."
        }
        require(payload.planCode.isNotBlank()) { "plan_code wajib diisi." }
        require(payload.subscriptionStatus.isNotBlank()) { "subscription_status wajib diisi." }
        require(payload.issuedAtEpochMs >= 0L) { "issued_at tidak valid." }
        require(payload.validFromEpochMs >= 0L) { "valid_from tidak valid." }
        require(payload.validUntilEpochMs >= payload.validFromEpochMs) {
            "valid_until tidak boleh lebih kecil dari valid_from."
        }
        require(payload.sequenceNumber > 0L) { "sequence_number harus lebih besar dari 0." }
        require(KEY_ID_REGEX.matches(payload.keyId)) { "key_id tidak valid." }

        val fields = mutableListOf(
            FIELD_SCHEMA_VERSION to payload.schemaVersion,
            FIELD_RESPONSE_ID to payload.responseId,
            FIELD_REQUEST_ID to payload.requestId,
            FIELD_CHALLENGE_ID to payload.challengeId,
            FIELD_PRODUCT_ID to payload.wireProductId,
            FIELD_TENANT_ID to payload.tenantId,
            FIELD_DEVICE_ID to payload.deviceId,
            FIELD_LICENSE_ID to payload.licenseId,
            FIELD_PLAN_CODE to payload.planCode.trim(),
            FIELD_SUBSCRIPTION_STATUS to payload.subscriptionStatus.trim(),
            FIELD_ENTITLEMENTS to payload.normalizedEntitlementsCsv,
            FIELD_ISSUED_AT to payload.issuedAtEpochMs.toString(),
            FIELD_VALID_FROM to payload.validFromEpochMs.toString(),
            FIELD_VALID_UNTIL to payload.validUntilEpochMs.toString(),
            FIELD_SEQUENCE_NUMBER to payload.sequenceNumber.toString(),
            FIELD_KEY_ID to payload.keyId,
        )

        payload.catalogVersion?.trim()?.takeIf { it.isNotEmpty() }?.let {
            fields += FIELD_CATALOG_VERSION to it
        }
        payload.catalogAssetSha256?.trim()?.takeIf { it.isNotEmpty() }?.let {
            fields += FIELD_CATALOG_ASSET_SHA256 to it
        }
        payload.catalogKeyB64?.trim()?.takeIf { it.isNotEmpty() }?.let {
            fields += FIELD_CATALOG_KEY_B64 to it
        }

        return fields
    }

    fun encodeCanonicalPayload(payload: PosQrResponsePayload): ByteArray =
        LengthPrefixedUtf8Codec.encodeOrderedFields(buildOrderedFields(payload))

    fun encodeWire(
        canonicalPayloadBytes: ByteArray,
        signatureDerBytes: ByteArray,
    ): String {
        require(canonicalPayloadBytes.isNotEmpty()) { "Canonical payload tidak boleh kosong." }
        require(signatureDerBytes.size in MIN_SIGNATURE_DER_BYTES..MAX_SIGNATURE_DER_BYTES) {
            "Ukuran signature DER tidak valid."
        }
        val payloadB64 = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(canonicalPayloadBytes)
        val sigB64 = LengthPrefixedUtf8Codec.encodeStrictUnpaddedBase64Url(signatureDerBytes)
        val wire = "$WIRE_PREFIX$payloadB64|$sigB64"
        require(wire.length <= LengthPrefixedUtf8Codec.MAX_WIRE_LENGTH_CHARS) {
            "Panjang wire POSQR-RES melebihi batas aman."
        }
        return wire
    }

    fun encodeWireFromBase64UrlSignature(
        canonicalPayloadBytes: ByteArray,
        signatureBase64Url: String,
    ): String {
        val sigBytes = when (
            val res = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(
                rawPayload = signatureBase64Url,
                maxDecodedBytes = MAX_SIGNATURE_DER_BYTES,
            )
        ) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> res.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> throw IllegalArgumentException(res.reason)
        }
        return encodeWire(canonicalPayloadBytes, sigBytes)
    }

    fun decodeWire(rawWire: String): PosQrResponseDecodeOutcome {
        if (rawWire.length > LengthPrefixedUtf8Codec.MAX_WIRE_LENGTH_CHARS) {
            return invalid("Panjang wire QR Response POS melebihi batas aman.")
        }
        if (!rawWire.startsWith(WIRE_PREFIX)) {
            return invalid("Prefix atau versi wire QR Response POS harus '$WIRE_PREFIX'.")
        }

        val remainder = rawWire.substring(WIRE_PREFIX.length)
        val pipeIndex = remainder.indexOf('|')
        if (pipeIndex <= 0 || pipeIndex == remainder.lastIndex) {
            return invalid("Format wire QR Response POS harus memuat 4 segmen dipisah '|'.")
        }
        if (remainder.indexOf('|', pipeIndex + 1) != -1) {
            return invalid("Wire QR Response POS memuat separator '|' berlebih.")
        }

        val payloadB64 = remainder.substring(0, pipeIndex)
        val signatureB64 = remainder.substring(pipeIndex + 1)

        val payloadBytes = when (val b64 = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(payloadB64)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> b64.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return invalid(b64.reason)
        }

        val signatureBytes = when (
            val sigB64 = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(
                rawPayload = signatureB64,
                maxDecodedBytes = MAX_SIGNATURE_DER_BYTES,
            )
        ) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> sigB64.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return invalid("Signature Base64URL tidak valid: ${sigB64.reason}")
        }
        if (signatureBytes.size < MIN_SIGNATURE_DER_BYTES) {
            return invalid("Panjang signature ECDSA DER terlalu pendek.")
        }

        val rawFields = when (val decoded = LengthPrefixedUtf8Codec.decodeOrderedFields(payloadBytes)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> decoded.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return invalid(decoded.reason)
        }

        val seenKeys = HashSet<String>(rawFields.size)
        for (field in rawFields) {
            if (!seenKeys.add(field.key)) {
                return invalid("Field duplikat pada payload response POS: ${field.key}.")
            }
        }

        if (rawFields.size < MANDATORY_FIELD_ORDER.size) {
            return invalid("Jumlah field wajib payload response POS tidak lengkap.")
        }

        for (index in MANDATORY_FIELD_ORDER.indices) {
            if (rawFields[index].key != MANDATORY_FIELD_ORDER[index]) {
                return invalid(
                    "Urutan field response POS tidak valid pada indeks $index: diharapkan '${MANDATORY_FIELD_ORDER[index]}', ditemukan '${rawFields[index].key}'.",
                )
            }
        }

        var optionalCursor = -1
        for (index in MANDATORY_FIELD_ORDER.size until rawFields.size) {
            val field = rawFields[index]
            val optIndex = OPTIONAL_CATALOG_FIELD_ORDER.indexOf(field.key)
            if (optIndex == -1) {
                return invalid("Field tambahan tidak dikenal pada response POS: '${field.key}'.")
            }
            if (optIndex <= optionalCursor) {
                return invalid("Urutan field katalog opsional tidak valid pada '${field.key}'.")
            }
            if (field.value.isBlank()) {
                return invalid("Field katalog opsional '${field.key}' tidak boleh kosong jika disertakan.")
            }
            optionalCursor = optIndex
        }

        val values = rawFields.associate { it.key to it.value }
        val schemaVersion = values.getValue(FIELD_SCHEMA_VERSION)
        val responseId = values.getValue(FIELD_RESPONSE_ID)
        val requestId = values.getValue(FIELD_REQUEST_ID)
        val challengeId = values.getValue(FIELD_CHALLENGE_ID)
        val wireProductId = values.getValue(FIELD_PRODUCT_ID)
        val tenantId = values.getValue(FIELD_TENANT_ID)
        val deviceId = values.getValue(FIELD_DEVICE_ID)
        val licenseId = values.getValue(FIELD_LICENSE_ID)
        val planCode = values.getValue(FIELD_PLAN_CODE)
        val subscriptionStatus = values.getValue(FIELD_SUBSCRIPTION_STATUS)
        val entitlementsRaw = values.getValue(FIELD_ENTITLEMENTS)
        val issuedAtStr = values.getValue(FIELD_ISSUED_AT)
        val validFromStr = values.getValue(FIELD_VALID_FROM)
        val validUntilStr = values.getValue(FIELD_VALID_UNTIL)
        val sequenceStr = values.getValue(FIELD_SEQUENCE_NUMBER)
        val keyId = values.getValue(FIELD_KEY_ID)

        if (schemaVersion != SCHEMA_VERSION) {
            return invalid("schema_version response POS tidak didukung: $schemaVersion.")
        }
        if (!LaundryQrParser.isStrictUuid(responseId) || !LaundryQrParser.isStrictUuid(requestId)) {
            return invalid("response_id dan request_id harus berupa UUID valid.")
        }
        val challengeBytes = when (val cRes = LengthPrefixedUtf8Codec.decodeStrictUnpaddedBase64Url(challengeId, 64)) {
            is LengthPrefixedUtf8Codec.CodecResult.Success -> cRes.value
            is LengthPrefixedUtf8Codec.CodecResult.Failure -> return invalid("challenge_id pada response POS tidak valid.")
        }
        if (challengeBytes.size != LaundryQrParser.CHALLENGE_BYTE_LENGTH) {
            return invalid("challenge_id pada response POS harus 32 byte.")
        }
        if (wireProductId != PosLegacyQrParser.POS_WIRE_PRODUCT_ID) {
            return PosQrResponseDecodeOutcome.Invalid(
                errorCode = DomainErrorCode.BINDING_MISMATCH,
                message = "product_id response POS harus '${PosLegacyQrParser.POS_WIRE_PRODUCT_ID}', ditemukan '$wireProductId'.",
            )
        }
        if (!LaundryQrParser.isStrictUuid(tenantId)) {
            return invalid("tenant_id pada response POS harus berupa UUID valid.")
        }
        if (deviceId.isBlank() || deviceId.any { it.isWhitespace() || it.isISOControl() }) {
            return invalid("device_id pada response POS tidak valid.")
        }
        if (licenseId.isBlank() || licenseId.any { it.isWhitespace() || it.isISOControl() }) {
            return invalid("license_id pada response POS tidak valid.")
        }
        if (planCode.isBlank() || subscriptionStatus.isBlank()) {
            return invalid("plan_code dan subscription_status wajib diisi.")
        }
        if (entitlementsRaw.any { it.isISOControl() }) {
            return invalid("entitlements memuat karakter kontrol terlarang.")
        }

        val parsedEntitlements = if (entitlementsRaw.isEmpty()) {
            emptyList()
        } else {
            val parts = entitlementsRaw.split(",")
            if (parts.any { it.isBlank() || it != it.trim() }) {
                return invalid("entitlements tidak boleh memuat item kosong atau spasi tepi.")
            }
            val normalized = normalizeEntitlements(parts)
            if (parts != normalized) {
                return invalid("entitlements harus terurut alfabetis sesuai bentuk kanonis POS.")
            }
            normalized
        }

        val issuedAt = LaundryQrParser.parseStrictNonNegativeEpochMs(issuedAtStr)
            ?: return invalid("issued_at tidak valid.")
        val validFrom = LaundryQrParser.parseStrictNonNegativeEpochMs(validFromStr)
            ?: return invalid("valid_from tidak valid.")
        val validUntil = LaundryQrParser.parseStrictNonNegativeEpochMs(validUntilStr)
            ?: return invalid("valid_until tidak valid.")
        if (validUntil < validFrom) {
            return invalid("valid_until tidak boleh lebih awal dari valid_from.")
        }
        val sequenceNumber = LaundryQrParser.parseStrictNonNegativeLong(sequenceStr)
            ?.takeIf { it > 0L }
            ?: return invalid("sequence_number harus berupa integer positif.")

        if (!KEY_ID_REGEX.matches(keyId)) {
            return invalid("key_id tidak valid.")
        }

        return PosQrResponseDecodeOutcome.Valid(
            DecodedPosQrResponse(
                payload = PosQrResponsePayload(
                    schemaVersion = schemaVersion,
                    responseId = responseId,
                    requestId = requestId,
                    challengeId = challengeId,
                    wireProductId = wireProductId,
                    tenantId = tenantId,
                    deviceId = deviceId,
                    licenseId = licenseId,
                    planCode = planCode,
                    subscriptionStatus = subscriptionStatus,
                    entitlements = parsedEntitlements,
                    issuedAtEpochMs = issuedAt,
                    validFromEpochMs = validFrom,
                    validUntilEpochMs = validUntil,
                    sequenceNumber = sequenceNumber,
                    keyId = keyId,
                    catalogVersion = values[FIELD_CATALOG_VERSION],
                    catalogAssetSha256 = values[FIELD_CATALOG_ASSET_SHA256],
                    catalogKeyB64 = values[FIELD_CATALOG_KEY_B64],
                ),
                canonicalPayloadBytes = payloadBytes,
                signatureDerBytes = signatureBytes,
                signatureBase64Url = signatureB64,
            ),
        )
    }

    private fun invalid(message: String): PosQrResponseDecodeOutcome.Invalid =
        PosQrResponseDecodeOutcome.Invalid(
            errorCode = DomainErrorCode.VALIDATION_ERROR,
            message = message,
        )
}
