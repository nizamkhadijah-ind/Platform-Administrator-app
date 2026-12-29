package com.sumberbarokah.adminapp.domain.model

/**
 * Ringkasan agregasi read-only yang dihitung langsung dari database lokal Room.
 *
 * Ketentuan domain:
 * - Tidak memuat status sinkronisasi server (offline-first tanpa backend).
 * - Lisensi, langganan SaaS, pembayaran, dan kredit mitra dipisahkan secara eksplisit.
 * - Tidak mengelola atau mencampur poin loyalitas.
 */
data class DashboardSummary(
    val totalProducts: Int = 0,
    val activeProducts: Int = 0,
    val totalTenants: Int = 0,
    val activeTenants: Int = 0,
    val totalDevices: Int = 0,
    val activeDevices: Int = 0,
    val pendingDevices: Int = 0,
    val licensesByStatus: LicenseStatusCounts = LicenseStatusCounts(),
    val subscriptionsByStatus: SubscriptionStatusCounts = SubscriptionStatusCounts(),
    val paymentsByStatus: PaymentStatusCounts = PaymentStatusCounts(),
    val creditLotsByStatus: CreditLotStatusCounts = CreditLotStatusCounts(),
    val recentAuditEvents: List<AuditEvent> = emptyList(),
    val totalAuditEvents: Int = 0,
    val computedAtEpochMs: Long = 0L,
)

data class LicenseStatusCounts(
    val issued: Int = 0,
    val active: Int = 0,
    val suspended: Int = 0,
    val revoked: Int = 0,
    val superseded: Int = 0,
) {
    val total: Int get() = issued + active + suspended + revoked + superseded
}

data class SubscriptionStatusCounts(
    val pending: Int = 0,
    val trial: Int = 0,
    val active: Int = 0,
    val grace: Int = 0,
    val expired: Int = 0,
    val suspended: Int = 0,
    val cancelled: Int = 0,
) {
    val total: Int get() = pending + trial + active + grace + expired + suspended + cancelled
}

data class PaymentStatusCounts(
    val recorded: Int = 0,
    val pendingVerification: Int = 0,
    val verified: Int = 0,
    val rejected: Int = 0,
    val voided: Int = 0,
) {
    val total: Int get() = recorded + pendingVerification + verified + rejected + voided
}

data class CreditLotStatusCounts(
    val active: Int = 0,
    val exhausted: Int = 0,
    val expired: Int = 0,
    val revoked: Int = 0,
) {
    val total: Int get() = active + exhausted + expired + revoked
}
