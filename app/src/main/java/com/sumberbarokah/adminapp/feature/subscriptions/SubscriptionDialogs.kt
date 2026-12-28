package com.sumberbarokah.adminapp.feature.subscriptions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.SubscriptionSource
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.usecase.subscription.RenewalMode
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionActivationType
import com.sumberbarokah.adminapp.feature.plans.CommercialFormatters

@Composable
fun ActivateSubscriptionDialog(
    state: ActivateSubscriptionFormState,
    tenants: List<Tenant>,
    plans: List<Plan>,
    isSubmitting: Boolean,
    onUpdate: ((ActivateSubscriptionFormState) -> ActivateSubscriptionFormState) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val eligibleTenants = tenants.filter { it.customerModel == CustomerModel.STANDARD_SUBSCRIPTION }
    val selectedTenant = eligibleTenants.firstOrNull { it.tenantId == state.selectedTenantId }
    val availablePlans = plans.filter {
        it.status == PlanStatus.ACTIVE && (selectedTenant == null || it.productId == selectedTenant.productId)
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(id = R.string.subscription_dialog_activate_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = AdminInfoContainer,
                    border = BorderStroke(1.dp, AdminInfo.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(id = R.string.subscription_activate_credit_excluded_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = AdminInfo,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                Text(
                    text = stringResource(id = R.string.subscription_field_tenant),
                    style = MaterialTheme.typography.labelMedium,
                )
                if (eligibleTenants.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.subscription_no_eligible_tenants),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        eligibleTenants.forEach { tenant ->
                            FilterChip(
                                selected = state.selectedTenantId == tenant.tenantId,
                                onClick = {
                                    val defaultPlan = plans.firstOrNull {
                                        it.productId == tenant.productId && it.status == PlanStatus.ACTIVE
                                    }
                                    onUpdate {
                                        it.copy(
                                            selectedTenantId = tenant.tenantId,
                                            selectedPlanIdRef = defaultPlan?.id.orEmpty(),
                                        )
                                    }
                                },
                                label = { Text("${tenant.displayName} (${tenant.productId})") },
                                modifier = Modifier.testTag("activate_tenant_chip_${tenant.tenantId}"),
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(id = R.string.subscription_field_plan),
                    style = MaterialTheme.typography.labelMedium,
                )
                if (availablePlans.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.subscription_no_active_plans),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        availablePlans.forEach { plan ->
                            FilterChip(
                                selected = state.selectedPlanIdRef == plan.id,
                                onClick = { onUpdate { it.copy(selectedPlanIdRef = plan.id) } },
                                label = { Text("${plan.planId} • ${CommercialFormatters.formatMoney(plan.priceAmount, plan.currency)}") },
                                modifier = Modifier.testTag("activate_plan_chip_${plan.planId}"),
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(id = R.string.subscription_field_activation_type),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubscriptionActivationType.entries.forEach { type ->
                        FilterChip(
                            selected = state.activationType == type,
                            onClick = { onUpdate { it.copy(activationType = type) } },
                            label = { Text(type.name) },
                            modifier = Modifier.testTag("activate_type_chip_${type.name}"),
                        )
                    }
                }

                if (state.activationType == SubscriptionActivationType.PAID) {
                    OutlinedTextField(
                        value = state.verifiedPaymentId,
                        onValueChange = { value -> onUpdate { it.copy(verifiedPaymentId = value) } },
                        label = { Text(stringResource(id = R.string.subscription_field_verified_payment_id)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("activate_payment_id_input"),
                    )
                }

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = { value -> onUpdate { it.copy(reason = value) } },
                    label = {
                        Text(
                            stringResource(
                                id = if (state.activationType == SubscriptionActivationType.ADMIN_ADJUSTMENT) {
                                    R.string.subscription_field_reason_required
                                } else {
                                    R.string.subscription_field_reason_optional
                                },
                            ),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("activate_reason_input"),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(id = R.string.subscription_field_auto_renew),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = state.autoRenew,
                        onCheckedChange = { checked -> onUpdate { it.copy(autoRenew = checked) } },
                        modifier = Modifier.testTag("activate_auto_renew_switch"),
                    )
                }

                state.preview?.let { preview ->
                    PreviewCard(
                        title = stringResource(id = R.string.subscription_preview_title),
                        lines = listOf(
                            stringResource(id = R.string.subscription_preview_start, CommercialFormatters.formatEpochLocal(preview.startedAt)),
                            stringResource(id = R.string.subscription_preview_valid_until, CommercialFormatters.formatEpochLocal(preview.validUntil)),
                            stringResource(
                                id = R.string.subscription_preview_grace_until,
                                preview.graceUntil?.let { CommercialFormatters.formatEpochLocal(it) }
                                    ?: stringResource(id = R.string.subscription_value_none),
                            ),
                        ),
                        tag = "activate_period_preview",
                    )
                }

                Text(
                    text = stringResource(id = R.string.subscription_operation_id_label, state.operationId),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                state.errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("activate_form_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting && eligibleTenants.isNotEmpty() && availablePlans.isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("activate_submit_button"),
            ) {
                Text(
                    stringResource(
                        id = if (isSubmitting) R.string.action_saving else R.string.subscription_action_activate,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}

@Composable
fun RenewSubscriptionDialog(
    state: RenewSubscriptionDialogState,
    plans: List<Plan>,
    isSubmitting: Boolean,
    onUpdate: ((RenewSubscriptionDialogState) -> RenewSubscriptionDialogState) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val availablePlans = plans.filter {
        it.status == PlanStatus.ACTIVE && it.productId == state.subscription.productId
    }
    val renewableSources = listOf(
        SubscriptionSource.ADMIN_ADJUSTMENT,
        SubscriptionSource.MANUAL_PAYMENT,
        SubscriptionSource.DEMO,
    )

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(id = R.string.subscription_dialog_renew_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = state.subscription.subscriptionId,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text(
                    text = stringResource(id = R.string.subscription_field_plan),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    availablePlans.forEach { plan ->
                        FilterChip(
                            selected = state.selectedPlanIdRef == plan.id,
                            onClick = { onUpdate { it.copy(selectedPlanIdRef = plan.id) } },
                            label = { Text(plan.planId) },
                            modifier = Modifier.testTag("renew_plan_chip_${plan.planId}"),
                        )
                    }
                }

                Text(
                    text = stringResource(id = R.string.subscription_field_source),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    renewableSources.forEach { source ->
                        FilterChip(
                            selected = state.source == source,
                            onClick = { onUpdate { it.copy(source = source) } },
                            label = { Text(source.name) },
                            modifier = Modifier.testTag("renew_source_chip_${source.name}"),
                        )
                    }
                }

                if (state.source == SubscriptionSource.MANUAL_PAYMENT) {
                    OutlinedTextField(
                        value = state.verifiedPaymentId,
                        onValueChange = { value -> onUpdate { it.copy(verifiedPaymentId = value) } },
                        label = { Text(stringResource(id = R.string.subscription_field_verified_payment_id)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("renew_payment_id_input"),
                    )
                }

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = { value -> onUpdate { it.copy(reason = value) } },
                    label = { Text(stringResource(id = R.string.subscription_field_reason_required)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("renew_reason_input"),
                )

                state.preview?.let { preview ->
                    val modeLabel = when (preview.renewalMode) {
                        RenewalMode.EXTENDED_FROM_VALID_UNTIL ->
                            stringResource(id = R.string.subscription_renew_mode_extended)
                        RenewalMode.RESTARTED_FROM_NOW ->
                            stringResource(id = R.string.subscription_renew_mode_restarted)
                    }
                    PreviewCard(
                        title = stringResource(id = R.string.subscription_preview_renewal_title),
                        lines = listOf(
                            modeLabel,
                            stringResource(id = R.string.subscription_preview_base, CommercialFormatters.formatEpochLocal(preview.baseEpochMs)),
                            stringResource(id = R.string.subscription_preview_valid_until, CommercialFormatters.formatEpochLocal(preview.newValidUntil)),
                            stringResource(
                                id = R.string.subscription_preview_grace_until,
                                preview.newGraceUntil?.let { CommercialFormatters.formatEpochLocal(it) }
                                    ?: stringResource(id = R.string.subscription_value_none),
                            ),
                        ),
                        tag = "renew_period_preview",
                    )
                }

                Text(
                    text = stringResource(id = R.string.subscription_operation_id_label, state.operationId),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                state.errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("renew_form_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting && availablePlans.isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("renew_submit_button"),
            ) {
                Text(
                    stringResource(
                        id = if (isSubmitting) R.string.action_saving else R.string.subscription_action_renew,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}

@Composable
fun ChangePlanDialog(
    state: ChangePlanDialogState,
    plans: List<Plan>,
    isSubmitting: Boolean,
    onUpdate: ((ChangePlanDialogState) -> ChangePlanDialogState) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val candidates = plans.filter {
        it.status == PlanStatus.ACTIVE &&
            it.productId == state.subscription.productId &&
            it.id != state.subscription.planIdRef
    }
    val selectedTarget = candidates.firstOrNull { it.id == state.selectedNewPlanIdRef }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(id = R.string.subscription_dialog_change_plan_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(
                        id = R.string.subscription_current_plan_label,
                        state.currentPlan?.let { "${it.name} (${it.planId})" } ?: state.subscription.planIdRef,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (candidates.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.subscription_no_other_active_plans),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        candidates.forEach { plan ->
                            FilterChip(
                                selected = state.selectedNewPlanIdRef == plan.id,
                                onClick = { onUpdate { it.copy(selectedNewPlanIdRef = plan.id) } },
                                label = { Text("${plan.planId} (${plan.name})") },
                                modifier = Modifier.testTag("change_plan_chip_${plan.planId}"),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(id = R.string.subscription_recalculate_from_start),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.recalculateFromStart,
                        onCheckedChange = { checked -> onUpdate { it.copy(recalculateFromStart = checked) } },
                        modifier = Modifier.testTag("change_plan_recalculate_switch"),
                    )
                }

                if (selectedTarget != null && state.previewValidUntil != null) {
                    PreviewCard(
                        title = stringResource(id = R.string.subscription_preview_title),
                        lines = listOf(
                            stringResource(
                                id = R.string.subscription_change_plan_compare,
                                state.currentPlan?.planId ?: "-",
                                selectedTarget.planId,
                            ),
                            stringResource(id = R.string.subscription_preview_valid_until, CommercialFormatters.formatEpochLocal(state.previewValidUntil)),
                            stringResource(
                                id = R.string.subscription_preview_grace_until,
                                state.previewGraceUntil?.let { CommercialFormatters.formatEpochLocal(it) }
                                    ?: stringResource(id = R.string.subscription_value_none),
                            ),
                        ),
                        tag = "change_plan_preview",
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = AdminInfoContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(id = R.string.plan_immutable_license_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = AdminInfo,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = { value -> onUpdate { it.copy(reason = value) } },
                    label = { Text(stringResource(id = R.string.subscription_field_reason_required)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("change_plan_reason_input"),
                )

                state.errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("change_plan_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting && candidates.isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("change_plan_submit_button"),
            ) {
                Text(
                    stringResource(
                        id = if (isSubmitting) R.string.action_saving else R.string.action_save_changes,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}

@Composable
fun TransitionStatusDialog(
    state: TransitionStatusDialogState,
    isSubmitting: Boolean,
    onReasonChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isCancelled = state.targetStatus == SubscriptionStatus.CANCELLED
    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(
                stringResource(
                    id = R.string.subscription_dialog_transition_title,
                    state.targetStatus.name,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(
                        id = R.string.subscription_dialog_transition_body,
                        state.subscription.subscriptionId,
                        state.subscription.status.name,
                        state.targetStatus.name,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )

                if (isCancelled) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = AdminWarningContainer,
                        border = BorderStroke(1.dp, AdminWarning.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(id = R.string.subscription_cancelled_terminal_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = AdminWarning,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    label = { Text(stringResource(id = R.string.subscription_field_reason_required)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transition_reason_input"),
                )

                state.errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("transition_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting,
                colors = if (isCancelled) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("transition_confirm_button"),
            ) {
                Text(
                    stringResource(
                        id = if (isSubmitting) R.string.action_saving else R.string.action_confirm,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun PreviewCard(
    title: String,
    lines: List<String>,
    tag: String,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            lines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
