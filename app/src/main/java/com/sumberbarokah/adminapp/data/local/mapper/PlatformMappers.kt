package com.sumberbarokah.adminapp.data.local.mapper

import com.sumberbarokah.adminapp.data.local.entity.DeviceBindingHistoryEntity
import com.sumberbarokah.adminapp.data.local.entity.DeviceEntity
import com.sumberbarokah.adminapp.data.local.entity.ProductEntity
import com.sumberbarokah.adminapp.data.local.entity.TenantEntity
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Tenant

fun ProductEntity.toDomain(): Product = Product(
    id = id,
    productId = productId,
    name = name,
    applicationId = applicationId,
    androidNamespace = androidNamespace,
    currentContractVersion = currentContractVersion,
    adapterKey = adapterKey,
    integrationStatus = integrationStatus.toDomain(),
    status = status.toDomain(),
    metadataJson = metadataJson,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun Product.toEntity(): ProductEntity = ProductEntity(
    id = id,
    productId = productId,
    name = name,
    applicationId = applicationId,
    androidNamespace = androidNamespace,
    currentContractVersion = currentContractVersion,
    adapterKey = adapterKey,
    integrationStatus = integrationStatus.toEntity(),
    status = status.toEntity(),
    metadataJson = metadataJson,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun TenantEntity.toDomain(): Tenant = Tenant(
    id = id,
    tenantId = tenantId,
    productId = productId,
    customerModel = customerModel.toDomain(),
    displayName = displayName,
    ownerName = ownerName,
    contactPhone = contactPhone,
    email = email,
    businessReference = businessReference,
    status = status.toDomain(),
    notes = notes,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun Tenant.toEntity(): TenantEntity = TenantEntity(
    id = id,
    tenantId = tenantId,
    productId = productId,
    customerModel = customerModel.toEntity(),
    displayName = displayName,
    ownerName = ownerName,
    contactPhone = contactPhone,
    email = email,
    businessReference = businessReference,
    status = status.toEntity(),
    notes = notes,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun DeviceEntity.toDomain(): Device = Device(
    id = id,
    deviceId = deviceId,
    productId = productId,
    tenantId = tenantId,
    deviceLabel = deviceLabel,
    appVersion = appVersion,
    contractVersion = contractVersion,
    status = status.toDomain(),
    firstSeenAt = firstSeenAt,
    authorizedAt = authorizedAt,
    revokedAt = revokedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    signingPublicKeySpkiB64 = signingPublicKeySpkiB64,
)

fun Device.toEntity(): DeviceEntity = DeviceEntity(
    id = id,
    deviceId = deviceId,
    productId = productId,
    tenantId = tenantId,
    deviceLabel = deviceLabel,
    appVersion = appVersion,
    contractVersion = contractVersion,
    status = status.toEntity(),
    firstSeenAt = firstSeenAt,
    authorizedAt = authorizedAt,
    revokedAt = revokedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    signingPublicKeySpkiB64 = signingPublicKeySpkiB64,
)

fun DeviceBindingHistoryEntity.toDomain(): DeviceBindingHistory = DeviceBindingHistory(
    id = id,
    deviceIdRef = deviceIdRef,
    relatedDeviceIdRef = relatedDeviceIdRef,
    action = action.toDomain(),
    previousStatus = previousStatus?.toDomain(),
    newStatus = newStatus.toDomain(),
    reason = reason,
    occurredAt = occurredAt,
    auditId = auditId,
)

fun DeviceBindingHistory.toEntity(): DeviceBindingHistoryEntity = DeviceBindingHistoryEntity(
    id = id,
    deviceIdRef = deviceIdRef,
    relatedDeviceIdRef = relatedDeviceIdRef,
    action = action.toEntity(),
    previousStatus = previousStatus?.toEntity(),
    newStatus = newStatus.toEntity(),
    reason = reason,
    occurredAt = occurredAt,
    auditId = auditId,
)
