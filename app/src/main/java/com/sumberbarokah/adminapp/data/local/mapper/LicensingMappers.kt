package com.sumberbarokah.adminapp.data.local.mapper

import com.sumberbarokah.adminapp.data.local.entity.IssuanceRequestEntity
import com.sumberbarokah.adminapp.data.local.entity.LicenseRecordEntity
import com.sumberbarokah.adminapp.data.local.entity.SigningKeyEntity
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.SigningKey

fun LicenseRecordEntity.toDomain(): LicenseRecord = LicenseRecord(
    id = id,
    licenseId = licenseId,
    productId = productId,
    tenantId = tenantId,
    deviceIdRef = deviceIdRef,
    subscriptionIdRef = subscriptionIdRef,
    planIdRef = planIdRef,
    licenseSequence = licenseSequence,
    status = status.toDomain(),
    issuedAt = issuedAt,
    validFrom = validFrom,
    validUntil = validUntil,
    entitlementSnapshotJson = entitlementSnapshotJson,
    contractVersion = contractVersion,
    schemaVersion = schemaVersion,
    keyId = keyId,
    payloadDigest = payloadDigest,
    signature = signature,
    createdAt = createdAt,
)

fun LicenseRecord.toEntity(): LicenseRecordEntity = LicenseRecordEntity(
    id = id,
    licenseId = licenseId,
    productId = productId,
    tenantId = tenantId,
    deviceIdRef = deviceIdRef,
    subscriptionIdRef = subscriptionIdRef,
    planIdRef = planIdRef,
    licenseSequence = licenseSequence,
    status = status.toEntity(),
    issuedAt = issuedAt,
    validFrom = validFrom,
    validUntil = validUntil,
    entitlementSnapshotJson = entitlementSnapshotJson,
    contractVersion = contractVersion,
    schemaVersion = schemaVersion,
    keyId = keyId,
    payloadDigest = payloadDigest,
    signature = signature,
    createdAt = createdAt,
)

fun IssuanceRequestEntity.toDomain(): IssuanceRequest = IssuanceRequest(
    id = id,
    requestId = requestId,
    productId = productId,
    tenantId = tenantId,
    deviceId = deviceId,
    challengeDigest = challengeDigest,
    requestDigest = requestDigest,
    contractVersion = contractVersion,
    receivedAt = receivedAt,
    expiresAt = expiresAt,
    status = status.toDomain(),
    rejectionCode = rejectionCode,
    licenseRecordId = licenseRecordId,
    responseDigest = responseDigest,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun IssuanceRequest.toEntity(): IssuanceRequestEntity = IssuanceRequestEntity(
    id = id,
    requestId = requestId,
    productId = productId,
    tenantId = tenantId,
    deviceId = deviceId,
    challengeDigest = challengeDigest,
    requestDigest = requestDigest,
    contractVersion = contractVersion,
    receivedAt = receivedAt,
    expiresAt = expiresAt,
    status = status.toEntity(),
    rejectionCode = rejectionCode,
    licenseRecordId = licenseRecordId,
    responseDigest = responseDigest,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun SigningKeyEntity.toDomain(): SigningKey = SigningKey(
    id = id,
    keyId = keyId,
    keyRole = keyRole.toDomain(),
    algorithm = algorithm,
    publicKeyPem = publicKeyPem,
    publicKeyFingerprint = publicKeyFingerprint,
    keystoreAlias = keystoreAlias,
    status = status.toDomain(),
    validFrom = validFrom,
    validUntil = validUntil,
    rootCertificate = rootCertificate,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun SigningKey.toEntity(): SigningKeyEntity = SigningKeyEntity(
    id = id,
    keyId = keyId,
    keyRole = keyRole.toEntity(),
    algorithm = algorithm,
    publicKeyPem = publicKeyPem,
    publicKeyFingerprint = publicKeyFingerprint,
    keystoreAlias = keystoreAlias,
    status = status.toEntity(),
    validFrom = validFrom,
    validUntil = validUntil,
    rootCertificate = rootCertificate,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
