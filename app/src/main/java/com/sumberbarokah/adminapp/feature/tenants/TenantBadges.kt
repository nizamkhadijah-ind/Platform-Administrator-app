package com.sumberbarokah.adminapp.feature.tenants

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.Subscriptions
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
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.TenantStatus

@Composable
fun TenantStatusBadge(
    status: TenantStatus,
    modifier: Modifier = Modifier,
) {
    val spec = when (status) {
        TenantStatus.ACTIVE -> TenantBadgeSpec(
            label = stringResource(id = R.string.tenant_status_active),
            icon = Icons.Filled.CheckCircle,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        TenantStatus.SUSPENDED -> TenantBadgeSpec(
            label = stringResource(id = R.string.tenant_status_suspended),
            icon = Icons.Outlined.PauseCircleOutline,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        TenantStatus.CLOSED -> TenantBadgeSpec(
            label = stringResource(id = R.string.tenant_status_closed),
            icon = Icons.Outlined.Block,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    TenantBadgeFrame(spec, modifier)
}

@Composable
fun CustomerModelBadge(
    customerModel: CustomerModel,
    modifier: Modifier = Modifier,
) {
    val spec = when (customerModel) {
        CustomerModel.STANDARD_SUBSCRIPTION -> TenantBadgeSpec(
            label = stringResource(id = R.string.tenant_model_standard_subscription),
            icon = Icons.Outlined.Subscriptions,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        CustomerModel.PERFUME_PARTNER_CREDIT -> TenantBadgeSpec(
            label = stringResource(id = R.string.tenant_model_partner_credit),
            icon = Icons.Outlined.ConfirmationNumber,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        CustomerModel.NOT_APPLICABLE -> TenantBadgeSpec(
            label = stringResource(id = R.string.tenant_model_not_applicable),
            icon = Icons.Outlined.Key,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    TenantBadgeFrame(spec, modifier)
}

@Composable
private fun TenantBadgeFrame(
    spec: TenantBadgeSpec,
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

private data class TenantBadgeSpec(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)
