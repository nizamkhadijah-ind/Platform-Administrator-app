package com.sumberbarokah.adminapp.data.repository

import com.sumberbarokah.adminapp.data.local.dao.AuditEventDao
import com.sumberbarokah.adminapp.data.local.dao.CreditLotDao
import com.sumberbarokah.adminapp.data.local.dao.DeviceDao
import com.sumberbarokah.adminapp.data.local.dao.LicenseRecordDao
import com.sumberbarokah.adminapp.data.local.dao.PaymentDao
import com.sumberbarokah.adminapp.data.local.dao.ProductDao
import com.sumberbarokah.adminapp.data.local.dao.SubscriptionDao
import com.sumberbarokah.adminapp.data.local.dao.TenantDao
import com.sumberbarokah.adminapp.data.local.entity.CreditLotStatus as EntityCreditLotStatus
import com.sumberbarokah.adminapp.data.local.entity.DeviceStatus as EntityDeviceStatus
import com.sumberbarokah.adminapp.data.local.entity.LicenseStatus as EntityLicenseStatus
import com.sumberbarokah.adminapp.data.local.entity.PaymentStatus as EntityPaymentStatus
import com.sumberbarokah.adminapp.data.local.entity.ProductStatus as EntityProductStatus
import com.sumberbarokah.adminapp.data.local.entity.SubscriptionStatus as EntitySubscriptionStatus
import com.sumberbarokah.adminapp.data.local.entity.TenantStatus as EntityTenantStatus
import com.sumberbarokah.adminapp.domain.model.CreditLotStatusCounts
import com.sumberbarokah.adminapp.domain.model.DashboardSummary
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.LicenseStatusCounts
import com.sumberbarokah.adminapp.domain.model.PaymentStatusCounts
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatusCounts
import com.sumberbarokah.adminapp.domain.repository.DashboardRepository
import com.sumberbarokah.adminapp.domain.usecase.audit.AuditQueryFilter
import com.sumberbarokah.adminapp.domain.usecase.audit.QueryAuditEvents
import javax.inject.Inject

/**
 * Implementasi agregasi read-only Dashboard langsung dari query SQLite/Room lokal.
 * Menggunakan QueryAuditEvents (T03) untuk memuat aktivitas audit terbaru tanpa service audit kedua.
 */
class DashboardRepositoryImpl @Inject constructor(
    private val productDao: ProductDao,
    private val tenantDao: TenantDao,
    private val deviceDao: DeviceDao,
    private val licenseRecordDao: LicenseRecordDao,
    private val subscriptionDao: SubscriptionDao,
    private val paymentDao: PaymentDao,
    private val creditLotDao: CreditLotDao,
    private val auditEventDao: AuditEventDao,
    private val queryAuditEvents: QueryAuditEvents,
) : DashboardRepository {

    override suspend fun getSummary(recentAuditLimit: Int): DomainResult<DashboardSummary> {
        val safeLimit = recentAuditLimit.coerceIn(1, 20)
        val recentAuditResult = queryAuditEvents(
            AuditQueryFilter(page = 0, pageSize = safeLimit),
        )
        val recentAudit = when (recentAuditResult) {
            is DomainResult.Success -> recentAuditResult.value.items
            is DomainResult.Failure -> return recentAuditResult
        }

        return runStorageOperation("menghitung ringkasan dashboard lokal") {
            val totalProducts = productDao.count()
            val activeProducts = productDao.countByStatus(EntityProductStatus.ACTIVE)

            val totalTenants = tenantDao.count()
            val activeTenants = tenantDao.countByStatus(EntityTenantStatus.ACTIVE)

            val totalDevices = deviceDao.count()
            val activeDevices = deviceDao.countByStatus(EntityDeviceStatus.ACTIVE)
            val pendingDevices = deviceDao.countByStatus(EntityDeviceStatus.PENDING)

            val licenseMap = licenseRecordDao.countGroupedByStatus().associate { it.status to it.count }
            val licenseCounts = LicenseStatusCounts(
                issued = licenseMap[EntityLicenseStatus.ISSUED] ?: 0,
                active = licenseMap[EntityLicenseStatus.ACTIVE] ?: 0,
                suspended = licenseMap[EntityLicenseStatus.SUSPENDED] ?: 0,
                revoked = licenseMap[EntityLicenseStatus.REVOKED] ?: 0,
                superseded = licenseMap[EntityLicenseStatus.SUPERSEDED] ?: 0,
            )

            val subMap = subscriptionDao.countGroupedByStatus().associate { it.status to it.count }
            val subCounts = SubscriptionStatusCounts(
                pending = subMap[EntitySubscriptionStatus.PENDING] ?: 0,
                trial = subMap[EntitySubscriptionStatus.TRIAL] ?: 0,
                active = subMap[EntitySubscriptionStatus.ACTIVE] ?: 0,
                grace = subMap[EntitySubscriptionStatus.GRACE] ?: 0,
                expired = subMap[EntitySubscriptionStatus.EXPIRED] ?: 0,
                suspended = subMap[EntitySubscriptionStatus.SUSPENDED] ?: 0,
                cancelled = subMap[EntitySubscriptionStatus.CANCELLED] ?: 0,
            )

            val payMap = paymentDao.countGroupedByStatus().associate { it.status to it.count }
            val payCounts = PaymentStatusCounts(
                recorded = payMap[EntityPaymentStatus.RECORDED] ?: 0,
                pendingVerification = payMap[EntityPaymentStatus.PENDING_VERIFICATION] ?: 0,
                verified = payMap[EntityPaymentStatus.VERIFIED] ?: 0,
                rejected = payMap[EntityPaymentStatus.REJECTED] ?: 0,
                voided = payMap[EntityPaymentStatus.VOIDED] ?: 0,
            )

            val lotMap = creditLotDao.countGroupedByStatus().associate { it.status to it.count }
            val creditCounts = CreditLotStatusCounts(
                active = lotMap[EntityCreditLotStatus.ACTIVE] ?: 0,
                exhausted = lotMap[EntityCreditLotStatus.EXHAUSTED] ?: 0,
                expired = lotMap[EntityCreditLotStatus.EXPIRED] ?: 0,
                revoked = lotMap[EntityCreditLotStatus.REVOKED] ?: 0,
            )

            val totalAudit = auditEventDao.count()

            DashboardSummary(
                totalProducts = totalProducts,
                activeProducts = activeProducts,
                totalTenants = totalTenants,
                activeTenants = activeTenants,
                totalDevices = totalDevices,
                activeDevices = activeDevices,
                pendingDevices = pendingDevices,
                licensesByStatus = licenseCounts,
                subscriptionsByStatus = subCounts,
                paymentsByStatus = payCounts,
                creditLotsByStatus = creditCounts,
                recentAuditEvents = recentAudit,
                totalAuditEvents = totalAudit,
                computedAtEpochMs = System.currentTimeMillis(),
            )
        }
    }
}
