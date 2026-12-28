package com.sumberbarokah.adminapp.feature.subscriptions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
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
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus

@Composable
fun SubscriptionStatusBadge(
    status: SubscriptionStatus,
    modifier: Modifier = Modifier,
) {
    val spec = when (status) {
        SubscriptionStatus.PENDING -> SubBadgeSpec(
            label = stringResource(id = R.string.subscription_status_pending),
            icon = Icons.Outlined.HourglassTop,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SubscriptionStatus.TRIAL -> SubBadgeSpec(
            label = stringResource(id = R.string.subscription_status_trial),
            icon = Icons.Outlined.Schedule,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        SubscriptionStatus.ACTIVE -> SubBadgeSpec(
            label = stringResource(id = R.string.subscription_status_active),
            icon = Icons.Filled.CheckCircle,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        SubscriptionStatus.GRACE -> SubBadgeSpec(
            label = stringResource(id = R.string.subscription_status_grace),
            icon = Icons.Outlined.WarningAmber,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        SubscriptionStatus.EXPIRED -> SubBadgeSpec(
            label = stringResource(id = R.string.subscription_status_expired),
            icon = Icons.Outlined.EventBusy,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
        SubscriptionStatus.SUSPENDED -> SubBadgeSpec(
            label = stringResource(id = R.string.subscription_status_suspended),
            icon = Icons.Outlined.PauseCircleOutline,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        SubscriptionStatus.CANCELLED -> SubBadgeSpec(
            label = stringResource(id = R.string.subscription_status_cancelled),
            icon = Icons.Outlined.Cancel,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
    }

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

private data class SubBadgeSpec(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)
