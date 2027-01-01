package com.sumberbarokah.adminapp.feature.devices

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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.RestartAlt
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceBindingHistory
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceDetail
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceDetailPane(
    detail: DeviceDetail?,
    isLoading: Boolean,
    errorMessage: String?,
    isSubmitting: Boolean,
    onRetry: () -> Unit,
    onRequestAction: (Device, DeviceReauthActionType) -> Unit,
    onOpenTransfer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        isLoading && detail == null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("device_detail_loading"),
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
                    .testTag("device_detail_error"),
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
                        .testTag("device_detail_retry_button"),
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
                    .testTag("device_detail_empty_selection"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(id = R.string.device_detail_select_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        else -> {
            val device = detail.device
            val displayTitle = device.deviceLabel ?: device.deviceId

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .testTag("device_detail_content"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header identitas perangkat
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
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Devices,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .padding(8.dp)
                                            .size(22.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = displayTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("device_detail_title"),
                                    )
                                    Text(
                                        text = detail.tenant?.displayName ?: device.tenantId,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            DeviceStatusBadge(
                                status = device.status,
                                modifier = Modifier.testTag("device_detail_status_badge"),
                            )
                        }

                        if (isLoading) {
                            Text(
                                text = stringResource(id = R.string.device_detail_refreshing),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (device.status == DeviceStatus.REVOKED) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = AdminInfoContainer,
                                border = BorderStroke(1.dp, AdminInfo.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("device_revoked_status_banner"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Info,
                                        contentDescription = null,
                                        tint = AdminInfo,
                                        modifier = Modifier
                                            .padding(top = 1.dp)
                                            .size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(id = R.string.device_revoked_status_note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AdminInfo,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        if (device.status == DeviceStatus.REJECTED) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.errorContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("device_rejected_banner"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Cancel,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier
                                            .padding(top = 1.dp)
                                            .size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(id = R.string.device_rejected_banner_note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                // Kartu aksi operasional (ditempatkan tepat di bawah header agar mudah diakses pada layar HP sempit)
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_actions_section"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.device_actions_section_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(id = R.string.device_actions_reauth_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        when (device.status) {
                            DeviceStatus.REVOKED -> {
                                Button(
                                    onClick = { onRequestAction(device, DeviceReauthActionType.RECOVER) },
                                    enabled = detail.canRecover && !isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("device_action_recover_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.RestartAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(id = R.string.device_action_recover),
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }

                                if (!detail.canRecover) {
                                    val blockerText = detail.recoveryBlockerMessage
                                        ?: stringResource(id = R.string.device_recovery_blocked_fallback)
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = AdminWarningContainer,
                                        border = BorderStroke(1.dp, AdminWarning.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("device_recovery_blocker_note"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.WarningAmber,
                                                contentDescription = null,
                                                tint = AdminWarning,
                                                modifier = Modifier
                                                    .padding(top = 1.dp)
                                                    .size(16.dp),
                                            )
                                            Text(
                                                text = blockerText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AdminWarning,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }

                            DeviceStatus.REJECTED -> {
                                Button(
                                    onClick = { onRequestAction(device, DeviceReauthActionType.DELETE) },
                                    enabled = detail.canDelete && !isSubmitting,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("device_action_delete_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(id = R.string.device_action_delete),
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }

                                if (!detail.canDelete) {
                                    val blockerText = detail.deleteBlockerMessage
                                        ?: stringResource(id = R.string.device_delete_blocked_fallback)
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = AdminWarningContainer,
                                        border = BorderStroke(1.dp, AdminWarning.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("device_delete_blocker_note"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.WarningAmber,
                                                contentDescription = null,
                                                tint = AdminWarning,
                                                modifier = Modifier
                                                    .padding(top = 1.dp)
                                                    .size(16.dp),
                                            )
                                            Text(
                                                text = blockerText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AdminWarning,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }

                            else -> {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (detail.canAuthorize) {
                                        Button(
                                            onClick = { onRequestAction(device, DeviceReauthActionType.AUTHORIZE) },
                                            enabled = !isSubmitting,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("device_action_authorize_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = stringResource(id = R.string.device_action_authorize),
                                                modifier = Modifier.padding(start = 6.dp),
                                            )
                                        }
                                    }
                                    if (detail.canSuspend) {
                                        OutlinedButton(
                                            onClick = { onRequestAction(device, DeviceReauthActionType.SUSPEND) },
                                            enabled = !isSubmitting,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("device_action_suspend_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.PauseCircleOutline,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = stringResource(id = R.string.device_action_suspend),
                                                modifier = Modifier.padding(start = 6.dp),
                                            )
                                        }
                                    }
                                    if (detail.canReject) {
                                        OutlinedButton(
                                            onClick = { onRequestAction(device, DeviceReauthActionType.REJECT) },
                                            enabled = !isSubmitting,
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error,
                                            ),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("device_action_reject_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Cancel,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = stringResource(id = R.string.device_action_reject),
                                                modifier = Modifier.padding(start = 6.dp),
                                            )
                                        }
                                    }
                                    if (detail.canTransfer) {
                                        OutlinedButton(
                                            onClick = onOpenTransfer,
                                            enabled = !isSubmitting,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("device_action_transfer_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.SwapHoriz,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = stringResource(id = R.string.device_action_transfer),
                                                modifier = Modifier.padding(start = 6.dp),
                                            )
                                        }
                                    }
                                    if (detail.canRevoke) {
                                        Button(
                                            onClick = { onRequestAction(device, DeviceReauthActionType.REVOKE) },
                                            enabled = !isSubmitting,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = MaterialTheme.colorScheme.onError,
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("device_action_revoke_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Block,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = stringResource(id = R.string.device_action_revoke),
                                                modifier = Modifier.padding(start = 6.dp),
                                            )
                                        }
                                    }
                                }

                                if (!detail.canTransfer) {
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("device_transfer_unavailable_note"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Info,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .padding(top = 1.dp)
                                                    .size(16.dp),
                                            )
                                            Text(
                                                text = if (detail.eligibleTransferTargets.isEmpty()) {
                                                    stringResource(id = R.string.device_transfer_no_eligible_targets)
                                                } else {
                                                    stringResource(id = R.string.device_transfer_blocked_by_policy)
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Kartu kuota & entitlement
                DeviceQuotaCard(detail = detail)

                // Kartu binding (product_id, tenant_id, device_id, internal id)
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
                            text = stringResource(id = R.string.device_binding_section_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        DeviceDetailRow(
                            label = stringResource(id = R.string.device_field_product_id),
                            value = detail.product?.let { "${it.name} (${it.productId})" } ?: device.productId,
                            valueTag = "device_detail_product_id",
                        )
                        DeviceDetailRow(
                            label = stringResource(id = R.string.device_field_tenant_id),
                            value = device.tenantId,
                            monospace = true,
                            valueTag = "device_detail_tenant_id",
                        )
                        DeviceDetailRow(
                            label = stringResource(id = R.string.device_field_device_id),
                            value = device.deviceId,
                            monospace = true,
                            valueTag = "device_detail_device_id",
                        )
                        DeviceDetailRow(
                            label = stringResource(id = R.string.device_field_internal_id),
                            value = device.id,
                            monospace = true,
                            valueTag = "device_detail_internal_id",
                        )
                        DeviceDetailRow(
                            label = stringResource(id = R.string.device_field_app_version),
                            value = device.appVersion ?: stringResource(id = R.string.tenant_value_not_set),
                        )
                        DeviceDetailRow(
                            label = stringResource(id = R.string.device_field_contract_version),
                            value = device.contractVersion ?: stringResource(id = R.string.tenant_value_not_set),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        DeviceDetailRow(
                            label = stringResource(id = R.string.device_field_first_seen),
                            value = formatDeviceEpoch(device.firstSeenAt),
                        )
                        DeviceDetailRow(
                            label = stringResource(id = R.string.device_field_authorized_at),
                            value = formatDeviceEpoch(device.authorizedAt),
                        )
                        DeviceDetailRow(
                            label = stringResource(id = R.string.device_field_revoked_at),
                            value = formatDeviceEpoch(device.revokedAt),
                        )
                    }
                }

                // Histori binding timeline
                DeviceBindingHistorySection(
                    history = detail.bindingHistory,
                    currentDeviceInternalId = device.id,
                )
            }
        }
    }
}

@Composable
private fun DeviceQuotaCard(detail: DeviceDetail) {
    val maxLimit = detail.maxDevicesLimit
    val hasError = detail.quotaStatusMessage != null
    val containerColor = when {
        hasError -> AdminWarningContainer
        maxLimit != null -> AdminSuccessContainer
        else -> AdminInfoContainer
    }
    val contentColor = when {
        hasError -> AdminWarning
        maxLimit != null -> AdminSuccess
        else -> AdminInfo
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("device_quota_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(id = R.string.device_quota_section_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = MaterialTheme.shapes.small,
                color = containerColor,
                border = BorderStroke(1.dp, contentColor.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (maxLimit != null) {
                            stringResource(
                                id = R.string.device_quota_usage_value,
                                detail.activeDevicesForTenant,
                                maxLimit,
                            )
                        } else {
                            stringResource(
                                id = R.string.device_quota_usage_unknown,
                                detail.activeDevicesForTenant,
                            )
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = contentColor,
                        modifier = Modifier.testTag("device_quota_value"),
                    )
                    Text(
                        text = detail.quotaStatusMessage
                            ?: stringResource(id = R.string.device_quota_ok_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor,
                        modifier = Modifier.testTag("device_quota_message"),
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceBindingHistorySection(
    history: List<DeviceBindingHistory>,
    currentDeviceInternalId: String,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("device_history_section"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.device_history_section_title, history.size),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (history.isEmpty()) {
                Text(
                    text = stringResource(id = R.string.device_history_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                history.forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                    DeviceBindingHistoryItem(
                        entry = entry,
                        isIncomingRelated = entry.deviceIdRef != currentDeviceInternalId,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceBindingHistoryItem(
    entry: DeviceBindingHistory,
    isIncomingRelated: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("device_history_item_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeviceBindingActionBadge(action = entry.action)
            Text(
                text = formatDeviceEpoch(entry.occurredAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = entry.previousStatus?.name ?: stringResource(id = R.string.device_history_initial_status),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = entry.newStatus.name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (isIncomingRelated) {
                Text(
                    text = stringResource(id = R.string.device_history_related_ref_tag),
                    style = MaterialTheme.typography.labelSmall,
                    color = AdminInfo,
                )
            }
        }

        Text(
            text = entry.reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )

        entry.relatedDeviceIdRef?.let { relatedId ->
            Text(
                text = stringResource(id = R.string.device_history_related_id, relatedId),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        entry.auditId?.let { auditId ->
            Text(
                text = stringResource(id = R.string.device_history_audit_id, auditId),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeviceDetailRow(
    label: String,
    value: String,
    monospace: Boolean = false,
    valueTag: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (monospace) FontFamily.Monospace else null,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = if (valueTag != null) Modifier.testTag(valueTag) else Modifier,
        )
    }
}

@Composable
private fun formatDeviceEpoch(epochMs: Long?): String {
    if (epochMs == null || epochMs <= 0L) {
        return stringResource(id = R.string.device_timestamp_empty)
    }
    val formatter = remember {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
    }
    return formatter.format(Date(epochMs))
}
