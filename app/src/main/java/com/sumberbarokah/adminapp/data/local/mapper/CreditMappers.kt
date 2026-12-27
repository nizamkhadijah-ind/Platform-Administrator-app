package com.sumberbarokah.adminapp.data.local.mapper

import com.sumberbarokah.adminapp.data.local.entity.CreditLedgerEntity
import com.sumberbarokah.adminapp.data.local.entity.CreditLotEntity
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLot

fun CreditLotEntity.toDomain(): CreditLot = CreditLot(
    id = id,
    lotId = lotId,
    productId = productId,
    tenantId = tenantId,
    grantedQuantity = grantedQuantity,
    receivedAt = receivedAt,
    expiresAt = expiresAt,
    sourcePaymentIdRef = sourcePaymentIdRef,
    status = status.toDomain(),
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun CreditLot.toEntity(): CreditLotEntity = CreditLotEntity(
    id = id,
    lotId = lotId,
    productId = productId,
    tenantId = tenantId,
    grantedQuantity = grantedQuantity,
    receivedAt = receivedAt,
    expiresAt = expiresAt,
    sourcePaymentIdRef = sourcePaymentIdRef,
    status = status.toEntity(),
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun CreditLedgerEntity.toDomain(): CreditLedgerEntry = CreditLedgerEntry(
    id = id,
    entryId = entryId,
    lotIdRef = lotIdRef,
    tenantId = tenantId,
    entryType = entryType.toDomain(),
    quantityDelta = quantityDelta,
    occurredAt = occurredAt,
    sourceReference = sourceReference,
    evidenceDigest = evidenceDigest,
    evidenceStatus = evidenceStatus.toDomain(),
    note = note,
    createdAt = createdAt,
)

fun CreditLedgerEntry.toEntity(): CreditLedgerEntity = CreditLedgerEntity(
    id = id,
    entryId = entryId,
    lotIdRef = lotIdRef,
    tenantId = tenantId,
    entryType = entryType.toEntity(),
    quantityDelta = quantityDelta,
    occurredAt = occurredAt,
    sourceReference = sourceReference,
    evidenceDigest = evidenceDigest,
    evidenceStatus = evidenceStatus.toEntity(),
    note = note,
    createdAt = createdAt,
)
