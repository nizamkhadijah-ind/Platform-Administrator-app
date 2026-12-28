package com.sumberbarokah.adminapp.feature.subscriptions

import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewalCalculation
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionActivationType
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionDetail
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionPeriodCalculation
import java.util.UUID

data class ActivateSubscriptionFormState(
    val operationId: String = UUID.randomUUID().toString(),
    val selectedTenantId: String = "",
    val selectedPlanIdRef: String = "",
    val activationType: SubscriptionActivationType = SubscriptionActivationType.TRIAL,
    val verifiedPaymentId: String = "",
    val reason: String = "",
    val autoRenew: Boolean = false,
    val preview: SubscriptionPeriodCalculation? = null,
    val errorMessage: String? = null,
)

data class RenewSubscriptionDialogState(
    val operationId: String = UUID.randomUUID().toString(),
    val subscription: Subscription,
    val selectedPlanIdRef: String,
    val source: SubscriptionSource = SubscriptionSource.ADMIN_ADJUSTMENT,
    val verifiedPaymentId: String = "",
    val reason: String = "",
    val preview: RenewalCalculation? = null,
    val errorMessage: String? = null,
)

data class ChangePlanDialogState(
    val subscription: Subscription,
    val currentPlan: Plan?,
    val selectedNewPlanIdRef: String = "",
    val recalculateFromStart: Boolean = false,
    val reason: String = "",
    val previewValidUntil: Long? = null,
    val previewGraceUntil: Long? = null,
    val errorMessage: String? = null,
)

data class TransitionStatusDialogState(
    val subscription: Subscription,
    val targetStatus: SubscriptionStatus,
    val reason: String = "",
    val errorMessage: String? = null,
)

data class SubscriptionsUiState(
    val isLoading: Boolean = true,
    val allSubscriptions: List<Subscription> = emptyList(),
    val filteredSubscriptions: List<Subscription> = emptyList(),
    val products: List<Product> = emptyList(),
    val tenants: List<Tenant> = emptyList(),
    val plans: List<Plan> = emptyList(),
    val searchQuery: String = "",
    val selectedProductFilter: String? = null,
    val selectedStatusFilter: SubscriptionStatus? = null,
    val selectedSubscriptionId: String? = null,
    val selectedDetail: SubscriptionDetail? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val listError: String? = null,
    val isSubmitting: Boolean = false,
    val isEvaluating: Boolean = false,
    val feedbackMessage: String? = null,
    val activateFormState: ActivateSubscriptionFormState? = null,
    val renewDialogState: RenewSubscriptionDialogState? = null,
    val changePlanDialogState: ChangePlanDialogState? = null,
    val transitionDialogState: TransitionStatusDialogState? = null,
) {
    val hasActiveFilter: Boolean
        get() = searchQuery.isNotBlank() || selectedProductFilter != null || selectedStatusFilter != null
}
