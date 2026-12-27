package com.sumberbarokah.adminapp.data.local.mapper

import com.sumberbarokah.adminapp.data.local.entity.AdminSecurityStateEntity
import com.sumberbarokah.adminapp.data.local.entity.AuditEventEntity
import com.sumberbarokah.adminapp.data.local.entity.BackupRecordEntity
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.BackupRecord

fun AuditEventEntity.toDomain(): AuditEvent = AuditEvent(
    id = id,
    eventId = eventId,
    actorType = actorType.toDomain(),
    actorId = actorId,
    action = action,
    entityType = entityType,
    entityId = entityId,
    outcome = outcome.toDomain(),
    reason = reason,
    metadataJson = metadataJson,
    occurredAt = occurredAt,
    previousEventDigest = previousEventDigest,
    eventDigest = eventDigest,
)

fun AuditEvent.toEntity(): AuditEventEntity = AuditEventEntity(
    id = id,
    eventId = eventId,
    actorType = actorType.toEntity(),
    actorId = actorId,
    action = action,
    entityType = entityType,
    entityId = entityId,
    outcome = outcome.toEntity(),
    reason = reason,
    metadataJson = metadataJson,
    occurredAt = occurredAt,
    previousEventDigest = previousEventDigest,
    eventDigest = eventDigest,
)

fun BackupRecordEntity.toDomain(): BackupRecord = BackupRecord(
    id = id,
    backupId = backupId,
    fileUri = fileUri,
    schemaVersion = schemaVersion,
    appVersion = appVersion,
    createdAt = createdAt,
    fileSize = fileSize,
    cipherSuite = cipherSuite,
    kdfId = kdfId,
    saltBase64 = saltBase64,
    integrityDigest = integrityDigest,
    status = status.toDomain(),
    note = note,
)

fun BackupRecord.toEntity(): BackupRecordEntity = BackupRecordEntity(
    id = id,
    backupId = backupId,
    fileUri = fileUri,
    schemaVersion = schemaVersion,
    appVersion = appVersion,
    createdAt = createdAt,
    fileSize = fileSize,
    cipherSuite = cipherSuite,
    kdfId = kdfId,
    saltBase64 = saltBase64,
    integrityDigest = integrityDigest,
    status = status.toEntity(),
    note = note,
)

fun AdminSecurityStateEntity.toDomain(): AdminSecurityState = AdminSecurityState(
    id = id,
    pinVerifier = pinVerifier,
    pinSalt = pinSalt,
    failedAttempts = failedAttempts,
    lockoutUntil = lockoutUntil,
    activeSigningKeyId = activeSigningKeyId,
    administratorDeviceStatus = administratorDeviceStatus.toDomain(),
    lastSecurityCheckAt = lastSecurityCheckAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun AdminSecurityState.toEntity(): AdminSecurityStateEntity = AdminSecurityStateEntity(
    id = id,
    pinVerifier = pinVerifier,
    pinSalt = pinSalt,
    failedAttempts = failedAttempts,
    lockoutUntil = lockoutUntil,
    activeSigningKeyId = activeSigningKeyId,
    administratorDeviceStatus = administratorDeviceStatus.toEntity(),
    lastSecurityCheckAt = lastSecurityCheckAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
