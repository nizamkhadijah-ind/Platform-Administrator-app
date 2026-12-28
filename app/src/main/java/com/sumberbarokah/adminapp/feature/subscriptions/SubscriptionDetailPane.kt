package com.sumberbarokah.adminapp.feature.subscriptions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.usecase.subscription.SubscriptionDetail
import com.sumberbarokah.adminapp.feature.plans.CommercialFormatters
import com.sumberbarokah.adminapp.feature.plans.PlanTypeBadge

@Composable
fun SubscriptionDetailPane(
    detail: SubscriptionDetail?,
    isLoading: Boolean,
    errorMessage: String?,
    isSubmitting: Boolean,
    onRetry: () -> Unit,
    onOpenRenew: (Subscription) -> Unit,
    onOpenChangePlan: (Subscription, Plan?) -> Unit,
    onRequestTransition: (Subscription, SubscriptionStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        isLoading && detail == null -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
            }
        }
        errorMessage != null && detail == null -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = stringResource(id = R.string.cd_warning_icon),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .heightIn(min = 48.dp)
                        .testTag("subscription_detail_retry_button"),
                ) {
                    Text(stringResource(id = R.string.action_retry))
                }
            }
        }
        detail == null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(id = R.string.subscription_detail_select_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        else -> {
            SubscriptionDetailContent(
                detail = detail,
                isSubmitting = isSubmitting,
                onOpenRenew = onOpenRenew,
                onOpenChangePlan = onOpenChangePlan,
                onRequestTransition = onRequestTransition,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun SubscriptionDetailContent(
    detail: SubscriptionDetail,
    isSubmitting: Boolean,
    onOpenRenew: (Subscription) -> Unit,
    onOpenChangePlan: (Subscription, Plan?) -> Unit,
    onRequestTransition: (Subscription, SubscriptionStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val subscription = detail.subscription
    val isCancelled = subscription.status == SubscriptionStatus.CANCELLED
    val tenant = detail.tenant
    val plan = detail.plan

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp)
            .testTag("subscription_detail_content"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header Identity Card
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = subscription.subscriptionId,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.weight(1f),
                    )
                    SubscriptionStatusBadge(status = subscription.status)
                }

                if (plan != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlanTypeBadge(planType = plan.planType)
                        Text(
                            text = "${plan.name} (${plan.planId})",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                DetailKeyValueRow(
                    label = stringResource(id = R.string.subscription_field_tenant),
                    value = tenant?.let { "${it.displayName} (${it.tenantId})" } ?: subscription.tenantId,
                    monospace = tenant == null,
                )
                DetailKeyValueRow(
                    label = stringResource(id = R.string.subscription_field_product),
                    value = detail.product?.let { "${it.name} (${it.productId})" } ?: subscription.productId,
                )
                DetailKeyValueRow(
                    label = stringResource(id = R.string.subscription_field_customer_model),
                    value = tenant?.customerModel?.name ?: stringResource(id = R.string.tenant_value_not_set),
                    monospace = true,
                )
                DetailKeyValueRow(
                    label = stringResource(id = R.string.subscription_field_source),
                    value = subscription.source.name,
                    monospace = true,
                )
                DetailKeyValueRow(
                    label = stringResource(id = R.string.subscription_field_auto_renew),
                    value = if (subscription.autoRenew) {
                        stringResource(id = R.string.subscription_value_yes)
                    } else {
                        stringResource(id = R.string.subscription_value_no)
                    },
                )
            }
        }

        // Absolute Timestamps Card
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.subscription_period_section_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                TimestampRow(
                    label = stringResource(id = R.string.subscription_field_started_at),
                    epochMs = subscription.startedAt,
                )
                TimestampRow(
                    label = stringResource(id = R.string.subscription_field_valid_until),
                    epochMs = subscription.validUntil,
                )
                if (subscription.graceUntil != null) {
                    TimestampRow(
                        label = stringResource(id = R.string.subscription_field_grace_until),
                        epochMs = subscription.graceUntil,
                    )
                } else {
                    DetailKeyValueRow(
                        label = stringResource(id = R.string.subscription_field_grace_until),
                        value = stringResource(id = R.string.subscription_value_none),
                    )
                }
                if (plan != null) {
                    val priceText = CommercialFormatters.formatMoney(plan.priceAmount, plan.currency)
                    val durationText = plan.durationDays?.let {
                        stringResource(id = R.string.plan_days_value, it)
                    } ?: stringResource(id = R.string.plan_duration_unlimited)
                    val graceText = stringResource(id = R.string.plan_days_value, plan.graceDays)
                    DetailKeyValueRow(
                        label = stringResource(id = R.string.subscription_field_plan_policy),
                        value = "$priceText • $durationText • Grace $graceText",
                    )
                }
                TimestampRow(
                    label = stringResource(id = R.string.plan_field_updated_at),
                    epochMs = subscription.updatedAt,
                )
            }
        }

        // Customer Model Separation Notice
        val isCreditModel = tenant?.customerModel == CustomerModel.PERFUME_PARTNER_CREDIT
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (isCreditModel) AdminWarningContainer else AdminInfoContainer,
            border = BorderStroke(1.dp, (if (isCreditModel) AdminWarning else AdminInfo).copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = if (isCreditModel) AdminWarning else AdminInfo,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(
                        id = if (isCreditModel) {
                            R.string.subscription_model_credit_blocked_notice
                        } else {
                            R.string.subscription_model_boundary_notice
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isCreditModel) AdminWarning else AdminInfo,
                )
            }
        }

        // Current Plan Entitlements (Read-Only)
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.subscription_entitlements_section_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (detail.currentPlanEntitlements.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.plan_entitlements_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    detail.currentPlanEntitlements.forEachIndexed { index, ent ->
                        if (index > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = ent.entitlementKey,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = ent.entitlementValue,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(id = R.string.plan_immutable_license_notice),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Actions Card
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.subscription_actions_section_title),
                    style = MaterialTheme.typography.titleSmall,
                )

                if (isCancelled) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(id = R.string.subscription_cancelled_terminal_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onOpenRenew(subscription) },
                            enabled = !isSubmitting && !isCreditModel,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("subscription_renew_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Autorenew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.subscription_action_renew),
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                        OutlinedButton(
                            onClick = { onOpenChangePlan(subscription, plan) },
                            enabled = !isSubmitting && !isCreditModel,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("subscription_change_plan_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.subscription_action_change_plan),
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }

                    if (detail.allowedNextStatuses.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = stringResource(id = R.string.subscription_transitions_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SubscriptionStatus.entries
                                .filter { it in detail.allowedNextStatuses }
                                .forEach { nextStatus ->
                                    val isDestructive = nextStatus == SubscriptionStatus.CANCELLED
                                    OutlinedButton(
                                        onClick = { onRequestTransition(subscription, nextStatus) },
                                        enabled = !isSubmitting && !isCreditModel,
                                        colors = if (isDestructive) {
                                            ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error,
                                            )
                                        } else {
                                            ButtonDefaults.outlinedButtonColors()
                                        },
                                        border = if (isDestructive) {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                                        } else {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("subscription_transition_${nextStatus.name}"),
                                    ) {
                                        Text(nextStatus.name)
                                    }
                                }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailKeyValueRow(
    label: String,
    value: String,
    monospace: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TimestampRow(
    label: String,
    epochMs: Long,
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = CommercialFormatters.formatEpochLocal(epochMs),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = CommercialFormatters.formatEpochUtc(epochMs),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
