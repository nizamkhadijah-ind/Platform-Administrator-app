package com.sumberbarokah.adminapp

import com.sumberbarokah.adminapp.domain.model.CreditEvidenceStatus
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotBalance
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.usecase.common.CreditPolicy
import com.sumberbarokah.adminapp.domain.usecase.common.EntitlementBoundary
import com.sumberbarokah.adminapp.domain.usecase.common.RightDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class CreditRulesAndFefoUnitTest {

    private val laundryProduct = Product(
        id = "p-laundry",
        productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
        name = "Laundry Management / Zamira Wash",
        applicationId = "com.sumberbarokah.zamira",
        androidNamespace = "com.nizamkhadijah.laundrymanagement",
        currentContractVersion = "PENDING_CONTRACT",
        adapterKey = "laundry_management",
        integrationStatus = IntegrationStatus.DISABLED_PENDING_CONTRACT,
        status = ProductStatus.ACTIVE,
        createdAt = 1_000L,
        updatedAt = 1_000L,
    )

    private val standardTenant = sampleTenant("t-std", CustomerModel.STANDARD_SUBSCRIPTION)
    private val partnerTenant = sampleTenant("t-partner", CustomerModel.PERFUME_PARTNER_CREDIT)

    @Test
    fun entitlementBoundary_separatesLicenseSubscriptionCreditAndLoyaltyPoints() {
        assertTrue(EntitlementBoundary.canUseSubscription(CustomerModel.STANDARD_SUBSCRIPTION))
        assertFalse(EntitlementBoundary.canUseCredit(CustomerModel.STANDARD_SUBSCRIPTION))

        assertTrue(EntitlementBoundary.canUseCredit(CustomerModel.PERFUME_PARTNER_CREDIT))
        assertFalse(EntitlementBoundary.canUseSubscription(CustomerModel.PERFUME_PARTNER_CREDIT))

        assertFalse(EntitlementBoundary.isManagedByAdminApp(RightDomain.LOYALTY_POINTS))
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            EntitlementBoundary.validateRightDomainUsage(
                CustomerModel.PERFUME_PARTNER_CREDIT,
                RightDomain.LOYALTY_POINTS,
            ).errorOrNull()?.code,
        )
    }

    @Test
    fun standardSubscription_cannotCreateCreditLotOrConsumeCredit() {
        val lot = sampleLot("lot-1", standardTenant.tenantId, granted = 10, receivedAt = 1_000L, expiresAt = 5_000L)
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            CreditPolicy.validateLotForCreate(lot, laundryProduct, standardTenant).errorOrNull()?.code,
        )

        val consumption = CreditPolicy.planFefoConsumption(
            tenant = standardTenant,
            lotsWithBalance = listOf(CreditLotBalance(lot, remainingBalance = 10)),
            quantityToConsume = 1,
            nowEpochMs = 2_000L,
        )
        assertEquals(DomainErrorCode.VALIDATION_ERROR, consumption.errorOrNull()?.code)

        val consumeEntry = sampleEntry(
            id = "e-1",
            lotIdRef = lot.id,
            tenantId = standardTenant.tenantId,
            type = CreditLedgerEntryType.CONSUME,
            delta = -1,
        )
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            CreditPolicy.validateLedgerEntry(consumeEntry, lot, standardTenant, currentLotBalance = 10, nowEpochMs = 2_000L).errorOrNull()?.code,
        )
    }

    @Test
    fun partnerCreditExpiry_usesCalendar12MonthsIncludingLeapYearAndEndOfMonth() {
        val leapDay = LocalDate.of(2024, 2, 29).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val leapExpiry = CreditPolicy.calculatePartnerCreditExpiryEpochMs(leapDay)
        val leapExpiryDate = Instant.ofEpochMilli(leapExpiry).atZone(ZoneOffset.UTC).toLocalDate()
        assertEquals(LocalDate.of(2025, 2, 28), leapExpiryDate)

        val monthEnd = LocalDate.of(2025, 1, 31).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val monthEndExpiry = CreditPolicy.calculatePartnerCreditExpiryEpochMs(monthEnd)
        val monthEndExpiryDate = Instant.ofEpochMilli(monthEndExpiry).atZone(ZoneOffset.UTC).toLocalDate()
        assertEquals(LocalDate.of(2026, 1, 31), monthEndExpiryDate)
    }

    @Test
    fun fefo_selectsEarliestExpiryThenReceivedAtThenId_andSkipsExpiredAndInactiveLots() {
        val now = 10_000L
        val expiredActive = sampleLot("lot-expired", partnerTenant.tenantId, 20, receivedAt = 1_000L, expiresAt = now)
        val revoked = sampleLot("lot-revoked", partnerTenant.tenantId, 20, receivedAt = 1_000L, expiresAt = 20_000L, status = CreditLotStatus.REVOKED)
        val lateExpiry = sampleLot("lot-late", partnerTenant.tenantId, 10, receivedAt = 500L, expiresAt = 30_000L)
        val tieSecond = sampleLot("lot-tie-b", partnerTenant.tenantId, 5, receivedAt = 2_000L, expiresAt = 20_000L)
        val tieFirst = sampleLot("lot-tie-a", partnerTenant.tenantId, 5, receivedAt = 2_000L, expiresAt = 20_000L)
        val earlierReceived = sampleLot("lot-early-rec", partnerTenant.tenantId, 4, receivedAt = 1_500L, expiresAt = 20_000L)
        val otherTenantLot = sampleLot("lot-other", "OTHER_TENANT", 100, receivedAt = 1_000L, expiresAt = 15_000L)

        val lots = listOf(
            CreditLotBalance(expiredActive, 20),
            CreditLotBalance(revoked, 20),
            CreditLotBalance(lateExpiry, 10),
            CreditLotBalance(tieSecond, 5),
            CreditLotBalance(tieFirst, 5),
            CreditLotBalance(earlierReceived, 4),
            CreditLotBalance(otherTenantLot, 100),
        )

        val ordered = CreditPolicy.selectFefoLots(lots, partnerTenant.tenantId, now)
        assertEquals(
            listOf("lot-early-rec", "lot-tie-a", "lot-tie-b", "lot-late"),
            ordered.map { it.lot.id },
        )

        val planResult = CreditPolicy.planFefoConsumption(
            tenant = partnerTenant,
            lotsWithBalance = lots,
            quantityToConsume = 11,
            nowEpochMs = now,
        )
        assertTrue(planResult is DomainResult.Success)
        val plan = (planResult as DomainResult.Success).value
        assertEquals(11, plan.totalRequested)
        assertEquals(13, plan.totalRemainingAfter)
        assertEquals(3, plan.items.size)
        assertEquals("lot-early-rec" to 4, plan.items[0].lotIdRef to plan.items[0].quantityToConsume)
        assertEquals(0, plan.items[0].remainingAfter)
        assertEquals("lot-tie-a" to 5, plan.items[1].lotIdRef to plan.items[1].quantityToConsume)
        assertEquals(0, plan.items[1].remainingAfter)
        assertEquals("lot-tie-b" to 2, plan.items[2].lotIdRef to plan.items[2].quantityToConsume)
        assertEquals(3, plan.items[2].remainingAfter)
    }

    @Test
    fun creditBalance_neverBecomesNegative_andIgnoresUnverifiedEvidenceAndDoesNotDoubleCountGrant() {
        val lot = sampleLot("lot-1", partnerTenant.tenantId, granted = 10, receivedAt = 1_000L, expiresAt = 20_000L)
        val entries = listOf(
            sampleEntry("e-grant", lot.id, partnerTenant.tenantId, CreditLedgerEntryType.GRANT, 10, CreditEvidenceStatus.NOT_REQUIRED),
            sampleEntry("e-consume", lot.id, partnerTenant.tenantId, CreditLedgerEntryType.CONSUME, -3, CreditEvidenceStatus.VERIFIED),
            sampleEntry("e-pending", lot.id, partnerTenant.tenantId, CreditLedgerEntryType.CONSUME, -5, CreditEvidenceStatus.PENDING),
            sampleEntry("e-rejected", lot.id, partnerTenant.tenantId, CreditLedgerEntryType.CONSUME, -4, CreditEvidenceStatus.REJECTED),
            sampleEntry("e-rev", lot.id, partnerTenant.tenantId, CreditLedgerEntryType.REVERSAL, 1, CreditEvidenceStatus.NOT_REQUIRED),
        )
        // 10 (granted, not double-counted) - 3 (verified consume) + 1 (reversal) = 8
        assertEquals(8, CreditPolicy.calculateLotBalance(lot, entries).getOrNull())

        val overConsumeEntries = entries + sampleEntry(
            "e-over",
            lot.id,
            partnerTenant.tenantId,
            CreditLedgerEntryType.CONSUME,
            -9,
            CreditEvidenceStatus.VERIFIED,
        )
        assertEquals(
            DomainErrorCode.CREDIT_INSUFFICIENT,
            CreditPolicy.calculateLotBalance(lot, overConsumeEntries).errorOrNull()?.code,
        )

        val zeroDelta = sampleEntry("e-zero", lot.id, partnerTenant.tenantId, CreditLedgerEntryType.ADJUSTMENT, 0)
        assertEquals(
            DomainErrorCode.VALIDATION_ERROR,
            CreditPolicy.calculateLotBalance(lot, listOf(zeroDelta)).errorOrNull()?.code,
        )

        val planInsufficient = CreditPolicy.planFefoConsumption(
            tenant = partnerTenant,
            lotsWithBalance = listOf(CreditLotBalance(lot, 8)),
            quantityToConsume = 9,
            nowEpochMs = 5_000L,
        )
        assertEquals(DomainErrorCode.CREDIT_INSUFFICIENT, planInsufficient.errorOrNull()?.code)
    }

    @Test
    fun expiredLotConsumption_andLaundryReconciliation_areBlocked() {
        val expiredLot = sampleLot("lot-exp", partnerTenant.tenantId, granted = 10, receivedAt = 1_000L, expiresAt = 5_000L)
        val consumeEntry = sampleEntry(
            "e-exp",
            expiredLot.id,
            partnerTenant.tenantId,
            CreditLedgerEntryType.CONSUME,
            -1,
            CreditEvidenceStatus.VERIFIED,
        )
        assertEquals(
            DomainErrorCode.REQUEST_EXPIRED,
            CreditPolicy.validateLedgerEntry(consumeEntry, expiredLot, partnerTenant, currentLotBalance = 10, nowEpochMs = 5_000L).errorOrNull()?.code,
        )

        assertEquals(
            DomainErrorCode.ADAPTER_UNAVAILABLE,
            CreditPolicy.validateLaundryReconciliationAllowed().errorOrNull()?.code,
        )

        val activeLot = sampleLot("lot-act", partnerTenant.tenantId, granted = 10, receivedAt = 1_000L, expiresAt = 25_000L)
        assertEquals(
            DomainErrorCode.ADAPTER_UNAVAILABLE,
            CreditPolicy.planFefoConsumption(
                tenant = partnerTenant,
                lotsWithBalance = listOf(CreditLotBalance(activeLot, 10)),
                quantityToConsume = 1,
                nowEpochMs = 5_000L,
                isReconciliationFromLaundry = true,
            ).errorOrNull()?.code,
        )
    }

    private fun sampleTenant(tenantId: String, model: CustomerModel) = Tenant(
        id = "id-$tenantId",
        tenantId = tenantId,
        productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
        customerModel = model,
        displayName = "Tenant $tenantId",
        ownerName = null,
        contactPhone = null,
        email = null,
        businessReference = null,
        status = TenantStatus.ACTIVE,
        notes = null,
        createdAt = 1_000L,
        updatedAt = 1_000L,
    )

    private fun sampleLot(
        id: String,
        tenantId: String,
        granted: Int,
        receivedAt: Long,
        expiresAt: Long,
        status: CreditLotStatus = CreditLotStatus.ACTIVE,
    ) = CreditLot(
        id = id,
        lotId = "BIZ-$id",
        productId = PlatformProductIds.LAUNDRY_MANAGEMENT,
        tenantId = tenantId,
        grantedQuantity = granted,
        receivedAt = receivedAt,
        expiresAt = expiresAt,
        sourcePaymentIdRef = null,
        status = status,
        createdAt = receivedAt,
        updatedAt = receivedAt,
    )

    private fun sampleEntry(
        id: String,
        lotIdRef: String,
        tenantId: String,
        type: CreditLedgerEntryType,
        delta: Int,
        evidenceStatus: CreditEvidenceStatus = CreditEvidenceStatus.NOT_REQUIRED,
    ) = CreditLedgerEntry(
        id = id,
        entryId = "ENT-$id",
        lotIdRef = lotIdRef,
        tenantId = tenantId,
        entryType = type,
        quantityDelta = delta,
        occurredAt = 2_000L,
        sourceReference = null,
        evidenceDigest = null,
        evidenceStatus = evidenceStatus,
        note = null,
        createdAt = 2_000L,
    )
}
