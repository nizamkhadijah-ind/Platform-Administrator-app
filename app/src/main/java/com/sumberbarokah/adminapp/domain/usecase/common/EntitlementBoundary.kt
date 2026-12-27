package com.sumberbarokah.adminapp.domain.usecase.common

import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.DomainError
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.DomainResult
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds

/**
 * Pemisahan eksplisit domain hak platform sesuai docs/03-DATABASE-SCHEMA.md (§4).
 *
 * - LICENSE: otorisasi instalasi/perangkat (license_records)
 * - SUBSCRIPTION: masa aktif SaaS untuk model STANDARD_SUBSCRIPTION (subscriptions)
 * - CREDIT: lot & ledger transaksi untuk model PERFUME_PARTNER_CREDIT (credit_lots + credit_ledger)
 * - LOYALTY_POINTS: di luar ledger lisensi/kredit Admin App; tidak boleh dicampur dengan CREDIT.
 */
enum class RightDomain {
    LICENSE,
    SUBSCRIPTION,
    CREDIT,
    LOYALTY_POINTS,
}

object EntitlementBoundary {

    fun allowedCustomerModels(productId: String): Set<CustomerModel> = when (productId) {
        PlatformProductIds.POS_PARFUM -> setOf(CustomerModel.STANDARD_SUBSCRIPTION)
        PlatformProductIds.LAUNDRY_MANAGEMENT -> setOf(
            CustomerModel.STANDARD_SUBSCRIPTION,
            CustomerModel.PERFUME_PARTNER_CREDIT,
        )
        else -> setOf(CustomerModel.STANDARD_SUBSCRIPTION, CustomerModel.NOT_APPLICABLE)
    }

    fun isCustomerModelAllowed(productId: String, customerModel: CustomerModel): Boolean =
        customerModel in allowedCustomerModels(productId)

    fun allowedRightDomains(customerModel: CustomerModel): Set<RightDomain> = when (customerModel) {
        CustomerModel.STANDARD_SUBSCRIPTION -> setOf(
            RightDomain.LICENSE,
            RightDomain.SUBSCRIPTION,
        )
        CustomerModel.PERFUME_PARTNER_CREDIT -> setOf(
            RightDomain.LICENSE,
            RightDomain.CREDIT,
        )
        CustomerModel.NOT_APPLICABLE -> setOf(RightDomain.LICENSE)
    }

    fun canUseSubscription(customerModel: CustomerModel): Boolean =
        RightDomain.SUBSCRIPTION in allowedRightDomains(customerModel)

    fun canUseCredit(customerModel: CustomerModel): Boolean =
        RightDomain.CREDIT in allowedRightDomains(customerModel)

    fun isManagedByAdminApp(domain: RightDomain): Boolean =
        domain != RightDomain.LOYALTY_POINTS

    fun validateRightDomainUsage(
        customerModel: CustomerModel,
        targetDomain: RightDomain,
    ): DomainResult<Unit> {
        if (!isManagedByAdminApp(targetDomain)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Poin loyalitas tidak dikelola dalam ledger lisensi, subscription, atau kredit Admin App.",
                    field = "rightDomain",
                ),
            )
        }
        if (targetDomain !in allowedRightDomains(customerModel)) {
            return DomainResult.Failure(
                DomainError(
                    code = DomainErrorCode.VALIDATION_ERROR,
                    message = "Model pelanggan $customerModel tidak diizinkan menggunakan domain hak $targetDomain.",
                    field = "customerModel",
                ),
            )
        }
        return DomainResult.Success(Unit)
    }
}
