package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.data.local.mapper.EnumMapper
import com.sumberbarokah.adminapp.data.local.mapper.toDomain
import com.sumberbarokah.adminapp.data.local.mapper.toEntity
import com.sumberbarokah.adminapp.data.repository.runStorageOperation
import com.sumberbarokah.adminapp.domain.model.AdminSecurityState
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.AuditActorType
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.BackupRecord
import com.sumberbarokah.adminapp.domain.model.BackupStatus
import com.sumberbarokah.adminapp.domain.model.CreditEvidenceStatus
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingAction
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.IssuanceRequestStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanEntitlement
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyRole
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EntityDomainMapperUnitTest {

    @Test
    fun all17Models_roundTripBidirectionallyPreservingNullableAndTypedFields() {
        val product = Product(
            id = "u-1", productId = PlatformProductIds.LAUNDRY_MANAGEMENT, name = "Laundry",
            applicationId = null, androidNamespace = null, currentContractVersion = "PENDING",
            adapterKey = "laundry_management", integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
            status = ProductStatus.ACTIVE, metadataJson = "{\"k\":\"v\"}", createdAt = 1L, updatedAt = 2L,
        )
        assertEquals(product, product.toEntity().toDomain())

        val tenant = Tenant(
            id = "u-2", tenantId = "T-1", productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            customerModel = CustomerModel.PERFUME_PARTNER_CREDIT, displayName = "Mitra",
            ownerName = null, contactPhone = null, email = null, businessReference = null,
            status = TenantStatus.ACTIVE, notes = null, createdAt = 3L, updatedAt = 4L,
        )
        assertEquals(tenant, tenant.toEntity().toDomain())

        val device = Device(
            id = "u-3", deviceId = "dev-uuid", productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            tenantId = "T-1", deviceLabel = null, appVersion = null, contractVersion = null,
            status = DeviceStatus.PENDING, firstSeenAt = null, authorizedAt = null, revokedAt = null,
            createdAt = 5L, updatedAt = 6L,
        )
        assertEquals(device, device.toEntity().toDomain())

        val history = DeviceBindingHistory(
            id = "u-4", deviceIdRef = "u-3", relatedDeviceIdRef = null,
            action = DeviceBindingAction.REGISTERED, previousStatus = null,
            newStatus = DeviceStatus.PENDING, reason = "Init", occurredAt = 7L, auditId = null,
        )
        assertEquals(history, history.toEntity().toDomain())

        val plan = Plan(
            id = "u-5", planId = "PLAN-1", productId = PlatformProductIds.POS_PARFUM, name = "Basic",
            priceAmount = 150_000L, currency = "IDR", durationDays = null, planType = PlanType.LIFETIME,
            status = PlanStatus.ACTIVE, graceDays = 0, maxDevices = null, createdAt = 8L, updatedAt = 9L,
        )
        assertEquals(plan, plan.toEntity().toDomain())

        val entitlement = PlanEntitlement(
            id = "u-6", planIdRef = "u-5", entitlementKey = "offline_mode",
            entitlementValue = "true", createdAt = 10L,
        )
        assertEquals(entitlement, entitlement.toEntity().toDomain())

        val subscription = Subscription(
            id = "u-7", subscriptionId = "SUB-1", productId = PlatformProductIds.POS_PARFUM,
            tenantId = "T-1", planIdRef = "u-5", status = SubscriptionStatus.ACTIVE,
            startedAt = 11L, validUntil = 12L, graceUntil = null, autoRenew = true,
            source = SubscriptionSource.MANUAL_PAYMENT, createdAt = 11L, updatedAt = 12L,
        )
        assertEquals(subscription, subscription.toEntity().toDomain())

        val payment = Payment(
            id = "u-8", paymentId = "PAY-1", productId = PlatformProductIds.POS_PARFUM,
            tenantId = "T-1", amount = 250_000L, currency = "IDR", method = PaymentMethod.CASH,
            referenceNumber = null, proofUri = null, paidAt = null, status = PaymentStatus.RECORDED,
            verifiedAt = null, verificationNote = null, createdAt = 13L, updatedAt = 14L,
        )
        assertEquals(payment, payment.toEntity().toDomain())

        val allocation = PaymentAllocation(
            id = "u-9", paymentIdRef = "u-8", targetType = PaymentAllocationTargetType.CREDIT_LOT,
            targetId = "u-13", allocatedAmount = 100_000L, createdAt = 15L,
        )
        assertEquals(allocation, allocation.toEntity().toDomain())

        val license = LicenseRecord(
            id = "u-10", licenseId = "LIC-1", productId = PlatformProductIds.POS_PARFUM,
            tenantId = "T-1", deviceIdRef = "u-3", subscriptionIdRef = null, planIdRef = null,
            licenseSequence = 1L, status = LicenseStatus.ISSUED, issuedAt = 16L, validFrom = 16L,
            validUntil = 17L, entitlementSnapshotJson = "{}", contractVersion = "1.0",
            schemaVersion = 1, keyId = "KEY-1", payloadDigest = "pd", signature = "sig", createdAt = 16L,
        )
        assertEquals(license, license.toEntity().toDomain())

        val request = IssuanceRequest(
            id = "u-11", requestId = "REQ-1", productId = PlatformProductIds.POS_PARFUM,
            tenantId = "T-1", deviceId = "dev-uuid", challengeDigest = "cd", requestDigest = "rd",
            contractVersion = "1.0", receivedAt = 18L, expiresAt = 19L,
            status = IssuanceRequestStatus.RECEIVED, rejectionCode = null,
            licenseRecordId = null, responseDigest = null, createdAt = 18L, updatedAt = 19L,
        )
        assertEquals(request, request.toEntity().toDomain())

        val signingKey = SigningKey(
            id = "u-12", keyId = "KEY-1", keyRole = SigningKeyRole.ADMIN_SIGNING,
            algorithm = null, publicKeyPem = null, publicKeyFingerprint = null,
            keystoreAlias = null, status = SigningKeyStatus.PENDING, validFrom = null,
            validUntil = null, rootCertificate = null, createdAt = 20L, updatedAt = 21L,
        )
        assertEquals(signingKey, signingKey.toEntity().toDomain())

        val lot = CreditLot(
            id = "u-13", lotId = "LOT-1", productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
            tenantId = "T-1", grantedQuantity = 25, receivedAt = 22L, expiresAt = 23L,
            sourcePaymentIdRef = null, status = CreditLotStatus.ACTIVE, createdAt = 22L, updatedAt = 23L,
        )
        assertEquals(lot, lot.toEntity().toDomain())

        val ledger = CreditLedgerEntry(
            id = "u-14", entryId = "ENT-1", lotIdRef = "u-13", tenantId = "T-1",
            entryType = CreditLedgerEntryType.CONSUME, quantityDelta = -2, occurredAt = 24L,
            sourceReference = null, evidenceDigest = null, evidenceStatus = CreditEvidenceStatus.VERIFIED,
            note = null, createdAt = 24L,
        )
        assertEquals(ledger, ledger.toEntity().toDomain())

        val audit = AuditEvent(
            id = "u-15", eventId = "EVT-1", actorType = AuditActorType.ADMIN, actorId = null,
            action = "TEST", entityType = "tenant", entityId = null, outcome = AuditOutcome.SUCCESS,
            reason = null, metadataJson = "{}", occurredAt = 25L, previousEventDigest = null,
            eventDigest = "ed",
        )
        assertEquals(audit, audit.toEntity().toDomain())

        val backup = BackupRecord(
            id = "u-16", backupId = "BKP-1", fileUri = null, schemaVersion = 1, appVersion = "0.1.0",
            createdAt = 26L, fileSize = null, cipherSuite = "PENDING", kdfId = "PENDING",
            saltBase64 = "c2FsdA==", integrityDigest = "id", status = BackupStatus.CREATED, note = null,
        )
        assertEquals(backup, backup.toEntity().toDomain())

        val securityState = AdminSecurityState(
            id = AdminSecurityState.SINGLETON_ID, pinVerifier = null, pinSalt = null,
            failedAttempts = 0, lockoutUntil = null, activeSigningKeyId = null,
            administratorDeviceStatus = AdministratorDeviceStatus.LOCKED,
            lastSecurityCheckAt = null, createdAt = 27L, updatedAt = 28L,
        )
        assertEquals(securityState, securityState.toEntity().toDomain())

        // Domain models are strictly decoupled from Room entity classes.
        assertNotEquals(product::class.java, product.toEntity()::class.java)
        assertNotEquals(lot::class.java, lot.toEntity()::class.java)
        assertNotEquals(subscription::class.java, subscription.toEntity()::class.java)
    }

    @Test
    fun enumMapper_handlesNullAndUnknownValuesSafelyWithoutDefaulting() {
        assertEquals(CustomerModel.PERFUME_PARTNER_CREDIT, EnumMapper.parseOrNull<CustomerModel>("PERFUME_PARTNER_CREDIT"))
        assertNull(EnumMapper.parseOrNull<CustomerModel>(null))
        assertNull(EnumMapper.parseOrNull<CustomerModel>(""))
        assertNull(EnumMapper.parseOrNull<CustomerModel>("UNKNOWN_MODEL"))

        val failure = EnumMapper.parseSafely<IntegrationStatus>("LEGACY_UNKNOWN", "integrationStatus")
        assertEquals(DomainErrorCode.VALIDATION_ERROR, failure.errorOrNull()?.code)
        assertEquals("integrationStatus", failure.errorOrNull()?.field)

        val storageFailure = runBlocking {
            runStorageOperation<Unit>("uji penyimpanan") {
                throw IllegalStateException("sensitive internal detail")
            }
        }
        assertEquals(DomainErrorCode.STORAGE_FAILURE, storageFailure.errorOrNull()?.code)
        assertFalse(storageFailure.errorOrNull()?.message.orEmpty().contains("sensitive"))
    }
}
