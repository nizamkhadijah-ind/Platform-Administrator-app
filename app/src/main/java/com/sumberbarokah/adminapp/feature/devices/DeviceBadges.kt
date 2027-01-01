package com.sumberbarokah.adminapp.feature.devices

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.DeviceBindingAction
import com.sumberbarokah.adminapp.domain.model.DeviceStatus

@Composable
fun DeviceStatusBadge(
    status: DeviceStatus,
    modifier: Modifier = Modifier,
) {
    val spec = when (status) {
        DeviceStatus.PENDING -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_status_pending),
            icon = Icons.Outlined.Schedule,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        DeviceStatus.ACTIVE -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_status_active),
            icon = Icons.Filled.CheckCircle,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        DeviceStatus.SUSPENDED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_status_suspended),
            icon = Icons.Outlined.PauseCircleOutline,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        DeviceStatus.REVOKED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_status_revoked),
            icon = Icons.Outlined.Block,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
        DeviceStatus.REJECTED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_status_rejected),
            icon = Icons.Outlined.Cancel,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    DeviceBadgeFrame(spec, modifier)
}

@Composable
fun DeviceBindingActionBadge(
    action: DeviceBindingAction,
    modifier: Modifier = Modifier,
) {
    val spec = when (action) {
        DeviceBindingAction.REGISTERED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_action_badge_registered),
            icon = Icons.Outlined.Schedule,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        DeviceBindingAction.AUTHORIZED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_action_badge_authorized),
            icon = Icons.Filled.CheckCircle,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        DeviceBindingAction.SUSPENDED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_action_badge_suspended),
            icon = Icons.Outlined.PauseCircleOutline,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        DeviceBindingAction.REVOKED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_action_badge_revoked),
            icon = Icons.Outlined.Block,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
        DeviceBindingAction.TRANSFERRED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_action_badge_transferred),
            icon = Icons.Outlined.SwapHoriz,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        DeviceBindingAction.REACTIVATED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_action_badge_reactivated),
            icon = Icons.Outlined.RestartAlt,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        DeviceBindingAction.REJECTED -> DeviceBadgeSpec(
            label = stringResource(id = R.string.device_action_badge_rejected),
            icon = Icons.Outlined.Cancel,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    DeviceBadgeFrame(spec, modifier)
}

@Composable
private fun DeviceBadgeFrame(
    spec: DeviceBadgeSpec,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = spec.containerColor,
        border = BorderStroke(1.dp, spec.contentColor.copy(alpha = 0.25f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = spec.contentColor,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelSmall,
                color = spec.contentColor,
            )
        }
    }
}

private data class DeviceBadgeSpec(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)
