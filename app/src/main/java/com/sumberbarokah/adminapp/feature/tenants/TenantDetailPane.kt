package com.sumberbarokah.adminapp.feature.tenants

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.Subscriptions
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
import androidx.compose.ui.graphics.Color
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
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus
import com.sumberbarokah.adminapp.domain.usecase.tenant.TenantDetail
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TenantDetailPane(
    detail: TenantDetail?,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onEditMetadata: () -> Unit,
    onRequestStatusChange: (Tenant, TenantStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        isLoading && detail == null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("tenant_detail_loading"),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        errorMessage != null && detail == null -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp)
                    .testTag("tenant_detail_error"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = stringResource(id = R.string.cd_warning_icon),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tenant_detail_retry_button"),
                ) {
                    Text(text = stringResource(id = R.string.action_retry))
                }
            }
        }
        detail == null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp)
                    .testTag("tenant_detail_empty_selection"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(id = R.string.tenant_detail_select_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        else -> {
            val tenant = detail.tenant
            val counts = detail.relatedCounts
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .testTag("tenant_detail_content"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header card
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = tenant.displayName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("tenant_detail_display_name"),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TenantStatusBadge(
                                status = tenant.status,
                                modifier = Modifier.testTag("tenant_detail_status_badge"),
                            )
                            CustomerModelBadge(
                                customerModel = tenant.customerModel,
                                modifier = Modifier.testTag("tenant_detail_model_badge"),
                            )
                        }
                    }
                }

                // Identity separation card
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_identity_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.tenant_identity_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        TenantInfoRow(
                            label = stringResource(id = R.string.tenant_field_tenant_id_label),
                            value = tenant.tenantId,
                            helper = stringResource(id = R.string.tenant_field_tenant_id_helper),
                            monospace = true,
                            valueTag = "tenant_detail_tenant_id",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        TenantInfoRow(
                            label = stringResource(id = R.string.tenant_field_central_id_label),
                            value = tenant.id,
                            helper = stringResource(id = R.string.tenant_field_central_id_helper),
                            monospace = true,
                            valueTag = "tenant_detail_central_id",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        val productLabel = detail.product?.let { "${it.name} (${it.productId})" } ?: tenant.productId
                        TenantInfoRow(
                            label = stringResource(id = R.string.tenant_field_product_label),
                            value = productLabel,
                            helper = detail.product?.let { product ->
                                when (product.integrationStatus) {
                                    IntegrationStatus.ENABLED -> stringResource(id = R.string.product_integration_enabled)
                                    IntegrationStatus.DISABLED_PENDING_CONTRACT ->
                                        stringResource(id = R.string.product_integration_pending_contract)
                                    IntegrationStatus.DISABLED -> stringResource(id = R.string.product_integration_disabled)
                                }
                            },
                            monospace = false,
                            valueTag = "tenant_detail_product_id",
                        )
                    }
                }

                // Customer Model & Entitlement Boundary card
                CustomerModelRightsCard(
                    customerModel = tenant.customerModel,
                    hasLifecycleHistory = counts.hasLifecycleHistory,
                    lifecycleHistoryCount = counts.lifecycleHistoryCount,
                )

                // Business & contact metadata card
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.tenant_metadata_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val notSet = stringResource(id = R.string.tenant_value_not_set)
                        TenantInfoRow(
                            label = stringResource(id = R.string.tenant_field_owner_name),
                            value = tenant.ownerName?.takeIf { it.isNotBlank() } ?: notSet,
                            valueTag = "tenant_detail_owner_name",
                        )
                        TenantInfoRow(
                            label = stringResource(id = R.string.tenant_field_contact_phone),
                            value = tenant.contactPhone?.takeIf { it.isNotBlank() } ?: notSet,
                            valueTag = "tenant_detail_contact_phone",
                        )
                        TenantInfoRow(
                            label = stringResource(id = R.string.tenant_field_email),
                            value = tenant.email?.takeIf { it.isNotBlank() } ?: notSet,
                            valueTag = "tenant_detail_email",
                        )
                        TenantInfoRow(
                            label = stringResource(id = R.string.tenant_field_business_reference),
                            value = tenant.businessReference?.takeIf { it.isNotBlank() } ?: notSet,
                            valueTag = "tenant_detail_business_reference",
                        )
                        TenantInfoRow(
                            label = stringResource(id = R.string.tenant_field_notes),
                            value = tenant.notes?.takeIf { it.isNotBlank() } ?: notSet,
                            valueTag = "tenant_detail_notes",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            TenantInfoRow(
                                label = stringResource(id = R.string.tenant_field_created_at),
                                value = formatTimestamp(tenant.createdAt),
                                modifier = Modifier.weight(1f),
                            )
                            TenantInfoRow(
                                label = stringResource(id = R.string.tenant_field_updated_at),
                                value = formatTimestamp(tenant.updatedAt),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // Related counts card
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_relations_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.tenant_relations_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TenantCountBox(stringResource(id = R.string.tenant_count_devices), counts.devicesCount)
                            TenantCountBox(stringResource(id = R.string.tenant_count_subscriptions), counts.subscriptionsCount)
                            TenantCountBox(stringResource(id = R.string.tenant_count_payments), counts.paymentsCount)
                            TenantCountBox(stringResource(id = R.string.tenant_count_licenses), counts.licenseRecordsCount)
                            TenantCountBox(stringResource(id = R.string.tenant_count_requests), counts.issuanceRequestsCount)
                            TenantCountBox(stringResource(id = R.string.tenant_count_credit_lots), counts.creditLotsCount)
                            TenantCountBox(stringResource(id = R.string.tenant_count_credit_ledger), counts.creditLedgerCount)
                        }
                        Text(
                            text = if (counts.hasAnyHistory) {
                                stringResource(id = R.string.tenant_history_preserved_note, counts.totalCount)
                            } else {
                                stringResource(id = R.string.tenant_no_relations_note)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Actions section (no delete, no customerModel mutation)
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onEditMetadata,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("edit_tenant_metadata_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.tenant_action_edit_metadata),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }

                        if (tenant.status == TenantStatus.CLOSED) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tenant_closed_notice"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(id = R.string.tenant_closed_immutable_note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        } else {
                            if (tenant.status == TenantStatus.ACTIVE) {
                                OutlinedButton(
                                    onClick = { onRequestStatusChange(tenant, TenantStatus.SUSPENDED) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("suspend_tenant_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PauseCircleOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(id = R.string.tenant_action_suspend),
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                            } else if (tenant.status == TenantStatus.SUSPENDED) {
                                OutlinedButton(
                                    onClick = { onRequestStatusChange(tenant, TenantStatus.ACTIVE) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("activate_tenant_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(id = R.string.tenant_action_reactivate),
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = { onRequestStatusChange(tenant, TenantStatus.CLOSED) },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("close_tenant_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Block,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.tenant_action_close),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomerModelRightsCard(
    customerModel: CustomerModel,
    hasLifecycleHistory: Boolean,
    lifecycleHistoryCount: Int,
) {
    val containerColor: Color
    val contentColor: Color
    val icon = when (customerModel) {
        CustomerModel.STANDARD_SUBSCRIPTION -> {
            containerColor = AdminInfoContainer
            contentColor = AdminInfo
            Icons.Outlined.Subscriptions
        }
        CustomerModel.PERFUME_PARTNER_CREDIT -> {
            containerColor = AdminWarningContainer
            contentColor = AdminWarning
            Icons.Outlined.ConfirmationNumber
        }
        CustomerModel.NOT_APPLICABLE -> {
            containerColor = MaterialTheme.colorScheme.surfaceVariant
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            Icons.Outlined.Info
        }
    }

    val titleRes = when (customerModel) {
        CustomerModel.STANDARD_SUBSCRIPTION -> R.string.tenant_rights_subscription_title
        CustomerModel.PERFUME_PARTNER_CREDIT -> R.string.tenant_rights_credit_title
        CustomerModel.NOT_APPLICABLE -> R.string.tenant_rights_not_applicable_title
    }
    val bodyRes = when (customerModel) {
        CustomerModel.STANDARD_SUBSCRIPTION -> R.string.tenant_rights_subscription_body
        CustomerModel.PERFUME_PARTNER_CREDIT -> R.string.tenant_rights_credit_body
        CustomerModel.NOT_APPLICABLE -> R.string.tenant_rights_not_applicable_body
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tenant_customer_model_rights_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(id = titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor,
                )
            }
            Text(
                text = stringResource(id = bodyRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (hasLifecycleHistory) {
                    stringResource(id = R.string.tenant_model_locked_with_history, lifecycleHistoryCount)
                } else {
                    stringResource(id = R.string.tenant_model_change_policy_note)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TenantInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    helper: String? = null,
    monospace: Boolean = false,
    valueTag: String? = null,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = if (valueTag != null) Modifier.testTag(valueTag) else Modifier,
        )
        if (helper != null) {
            Text(
                text = helper,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TenantCountBox(
    label: String,
    count: Int,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatTimestamp(epochMs: Long): String {
    val formatter = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.forLanguageTag("id-ID"))
    return formatter.format(Date(epochMs))
}
