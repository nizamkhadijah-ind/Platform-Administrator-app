package com.sumberbarokah.adminapp.domain.usecase.subscription

import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus

enum class SubscriptionActivationType {
    PAID,
    TRIAL,
    ADMIN_ADJUSTMENT,
    PENDING,
}

enum class RenewalMode {
    EXTENDED_FROM_VALID_UNTIL,
    RESTARTED_FROM_NOW,
}

data class SubscriptionPeriodCalculation(
    val startedAt: Long,
    val validUntil: Long,
    val graceUntil: Long?,
)

data class RenewalCalculation(
    val renewalMode: RenewalMode,
    val baseEpochMs: Long,
    val newValidUntil: Long,
    val newGraceUntil: Long?,
    val previousStatus: SubscriptionStatus,
    val newStatus: SubscriptionStatus,
)

/**
 * Kebijakan murni transisi status, perhitungan masa aktif absolut UTC,
 * perpanjangan, dan evaluasi grace/expiry (T08).
 *
 * TIDAK PERNAH meng-hardcode durasi demo 14 hari atau grace 30 hari milik POS.
 * Seluruh durasi dan grace dibaca langsung dari record `Plan` milik produk terkait.
 */
object SubscriptionLifecyclePolicy {

    const val MILLIS_PER_DAY: Long = 86_400_000L

    /**
     * Sentinel masa berlaku jauh di masa depan (2099-12-31T23:59:59Z) untuk paket LIFETIME
     * tanpa duration_days, karena kolom `subscriptions.valid_until` bersifat NOT NULL.
     */
    const val LIFETIME_SENTINEL_EPOCH_MS: Long = 4_102_444_799_000L

    private val ALLOWED_TRANSITIONS: Map<SubscriptionStatus, Set<SubscriptionStatus>> = mapOf(
        SubscriptionStatus.PENDING to setOf(
            SubscriptionStatus.TRIAL,
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.CANCELLED,
        ),
        SubscriptionStatus.TRIAL to setOf(
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.GRACE,
            SubscriptionStatus.EXPIRED,
            SubscriptionStatus.SUSPENDED,
            SubscriptionStatus.CANCELLED,
        ),
        SubscriptionStatus.ACTIVE to setOf(
            SubscriptionStatus.GRACE,
            SubscriptionStatus.EXPIRED,
            SubscriptionStatus.SUSPENDED,
            SubscriptionStatus.CANCELLED,
        ),
        SubscriptionStatus.GRACE to setOf(
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.EXPIRED,
            SubscriptionStatus.SUSPENDED,
            SubscriptionStatus.CANCELLED,
        ),
        SubscriptionStatus.EXPIRED to setOf(
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.SUSPENDED,
            SubscriptionStatus.CANCELLED,
        ),
        SubscriptionStatus.SUSPENDED to setOf(
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.EXPIRED,
            SubscriptionStatus.CANCELLED,
        ),
        SubscriptionStatus.CANCELLED to emptySet(),
    )

    fun allowedTransitions(from: SubscriptionStatus): Set<SubscriptionStatus> =
        ALLOWED_TRANSITIONS[from].orEmpty()

    fun isTransitionAllowed(from: SubscriptionStatus, to: SubscriptionStatus): Boolean =
        to in allowedTransitions(from)

    fun validateTransition(from: SubscriptionStatus, to: SubscriptionStatus): DomainResult<Unit> {
        if (from == to) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "Subscription sudah berada pada status ${from.name}.",
                    field = "status",
                ),
            )
        }
        if (!isTransitionAllowed(from, to)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "Transisi status dari ${from.name} ke ${to.name} tidak diizinkan.",
                    field = "status",
                ),
            )
        }
        return DomainResult.Success(Unit)
    }

    /**
     * Menghitung masa aktif awal berdasarkan konfigurasi paket produk terkait.
     */
    fun calculateInitialPeriod(
        plan: Plan,
        startEpochMs: Long,
    ): DomainResult<SubscriptionPeriodCalculation> {
        val validUntil = when (val res = calculateValidUntil(startEpochMs, plan)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val graceUntil = when (val res = calculateGraceUntil(validUntil, plan)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        return DomainResult.Success(
            SubscriptionPeriodCalculation(
                startedAt = startEpochMs,
                validUntil = validUntil,
                graceUntil = graceUntil,
            ),
        )
    }

    /**
     * Aturan perpanjangan absolut:
     * - Jika `nowEpochMs <= validUntil` (sebelum atau tepat pada valid_until): tambahkan dari `validUntil`.
     * - Jika `nowEpochMs > validUntil` (sudah lewat valid_until / EXPIRED / GRACE): mulai dari `nowEpochMs`.
     */
    fun calculateRenewal(
        subscription: Subscription,
        plan: Plan,
        nowEpochMs: Long,
    ): DomainResult<RenewalCalculation> {
        if (subscription.status == SubscriptionStatus.CANCELLED) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SUBSCRIPTION_INACTIVE,
                    message = "Subscription CANCELLED bersifat terminal dan tidak dapat diperpanjang.",
                    field = "status",
                ),
            )
        }
        if (subscription.status == SubscriptionStatus.SUSPENDED) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.SUBSCRIPTION_INACTIVE,
                    message = "Subscription SUSPENDED harus diaktifkan kembali sebelum diperpanjang.",
                    field = "status",
                ),
            )
        }
        if (plan.status != PlanStatus.ACTIVE) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.CONFLICT,
                    message = "Paket '${plan.planId}' sedang nonaktif dan tidak dapat digunakan untuk perpanjangan.",
                    field = "planId",
                ),
            )
        }
        if (plan.productId != subscription.productId) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.BINDING_MISMATCH,
                    message = "Paket '${plan.planId}' tidak cocok dengan produk subscription (${subscription.productId}).",
                    field = "productId",
                ),
            )
        }
        val (baseEpochMs, mode) = if (nowEpochMs <= subscription.validUntil) {
            subscription.validUntil to RenewalMode.EXTENDED_FROM_VALID_UNTIL
        } else {
            nowEpochMs to RenewalMode.RESTARTED_FROM_NOW
        }
        val newValidUntil = when (val res = calculateValidUntil(baseEpochMs, plan)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        val newGraceUntil = when (val res = calculateGraceUntil(newValidUntil, plan)) {
            is DomainResult.Success -> res.value
            is DomainResult.Failure -> return res
        }
        return DomainResult.Success(
            RenewalCalculation(
                renewalMode = mode,
                baseEpochMs = baseEpochMs,
                newValidUntil = newValidUntil,
                newGraceUntil = newGraceUntil,
                previousStatus = subscription.status,
                newStatus = SubscriptionStatus.ACTIVE,
            ),
        )
    }

    /**
     * Evaluasi transisi status berbasis waktu UTC secara idempotent.
     * Hanya mengevaluasi TRIAL, ACTIVE, dan GRACE.
     */
    fun evaluateTimeBasedStatus(
        subscription: Subscription,
        nowEpochMs: Long,
    ): SubscriptionStatus = when (subscription.status) {
        SubscriptionStatus.TRIAL, SubscriptionStatus.ACTIVE -> {
            if (nowEpochMs <= subscription.validUntil) {
                subscription.status
            } else if (subscription.graceUntil != null && nowEpochMs <= subscription.graceUntil) {
                SubscriptionStatus.GRACE
            } else {
                SubscriptionStatus.EXPIRED
            }
        }
        SubscriptionStatus.GRACE -> {
            val graceEnd = subscription.graceUntil ?: subscription.validUntil
            if (nowEpochMs > graceEnd) SubscriptionStatus.EXPIRED else SubscriptionStatus.GRACE
        }
        SubscriptionStatus.PENDING,
        SubscriptionStatus.EXPIRED,
        SubscriptionStatus.SUSPENDED,
        SubscriptionStatus.CANCELLED,
        -> subscription.status
    }

    fun isEligibleForIssuance(subscription: Subscription, nowEpochMs: Long): Boolean =
        when (evaluateTimeBasedStatus(subscription, nowEpochMs)) {
            SubscriptionStatus.TRIAL,
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.GRACE,
            -> true
            SubscriptionStatus.PENDING,
            SubscriptionStatus.EXPIRED,
            SubscriptionStatus.SUSPENDED,
            SubscriptionStatus.CANCELLED,
            -> false
        }

    fun calculateValidUntil(baseEpochMs: Long, plan: Plan): DomainResult<Long> {
        val durationDays = plan.durationDays
        if (durationDays == null) {
            return if (plan.planType == PlanType.LIFETIME) {
                DomainResult.Success(maxOf(baseEpochMs, LIFETIME_SENTINEL_EPOCH_MS))
            } else {
                DomainResult.Failure(
                    DomainError(
                        code = DomainErrorCode.VALIDATION_ERROR,
                        message = "Durasi hari wajib dikonfigurasi pada paket '${plan.planId}' (tipe ${plan.planType.name}).",
                        field = "durationDays",
                    ),
                )
            }
        }
        if (durationDays <= 0) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Durasi hari pada paket '${plan.planId}' harus lebih besar dari 0.",
                    field = "durationDays",
                ),
            )
        }
        return try {
            val durationMs = Math.multiplyExact(durationDays.toLong(), MILLIS_PER_DAY)
            val result = Math.addExact(baseEpochMs, durationMs)
            DomainResult.Success(result)
        } catch (_: ArithmeticException) {
            DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Perhitungan tanggal berlaku melampaui batas timestamp aman.",
                    field = "validUntil",
                ),
            )
        }
    }

    fun calculateGraceUntil(validUntilEpochMs: Long, plan: Plan): DomainResult<Long?> {
        if (plan.planType == PlanType.LIFETIME && plan.durationDays == null) {
            return DomainResult.Success(null)
        }
        if (plan.graceDays < 0) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Grace days tidak boleh negatif.",
                    field = "graceDays",
                ),
            )
        }
        if (plan.graceDays == 0) {
            return DomainResult.Success(null)
        }
        return try {
            val graceMs = Math.multiplyExact(plan.graceDays.toLong(), MILLIS_PER_DAY)
            val result = Math.addExact(validUntilEpochMs, graceMs)
            DomainResult.Success(result)
        } catch (_: ArithmeticException) {
            DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Perhitungan grace period melampaui batas timestamp aman.",
                    field = "graceUntil",
                ),
            )
        }
    }

    fun requireOperationId(raw: String): DomainResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 128) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "operationId wajib diisi (maksimal 128 karakter) untuk idempotensi.",
                    field = "operationId",
                ),
            )
        }
        return DomainResult.Success(trimmed)
    }

    fun requireReason(raw: String, actionLabel: String): DomainResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Alasan $actionLabel wajib diisi untuk audit.",
                    field = "reason",
                ),
            )
        }
        return DomainResult.Success(trimmed)
    }
}
