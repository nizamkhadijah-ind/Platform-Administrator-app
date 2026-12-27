package com.sumberbarokah.adminapp.feature.products

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.Verified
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
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.ProductStatus

@Composable
fun ProductStatusBadge(
    status: ProductStatus,
    modifier: Modifier = Modifier,
) {
    val (label, icon, container, content) = when (status) {
        ProductStatus.ACTIVE -> BadgeSpec(
            label = stringResource(id = R.string.product_status_active),
            icon = Icons.Filled.CheckCircle,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        ProductStatus.INACTIVE -> BadgeSpec(
            label = stringResource(id = R.string.product_status_inactive),
            icon = Icons.Outlined.PauseCircleOutline,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    StatusChipFrame(label, icon, container, content, modifier)
}

@Composable
fun IntegrationStatusBadge(
    status: IntegrationStatus,
    modifier: Modifier = Modifier,
) {
    val (label, icon, container, content) = when (status) {
        IntegrationStatus.ENABLED -> BadgeSpec(
            label = stringResource(id = R.string.product_integration_enabled),
            icon = Icons.Outlined.Verified,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        IntegrationStatus.DISABLED_PENDING_CONTRACT -> BadgeSpec(
            label = stringResource(id = R.string.product_integration_pending_contract),
            icon = Icons.Outlined.HourglassTop,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        IntegrationStatus.DISABLED -> BadgeSpec(
            label = stringResource(id = R.string.product_integration_disabled),
            icon = Icons.Outlined.Block,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    StatusChipFrame(label, icon, container, content, modifier)
}

@Composable
private fun StatusChipFrame(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.25f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
            )
        }
    }
}

private data class BadgeSpec(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)
