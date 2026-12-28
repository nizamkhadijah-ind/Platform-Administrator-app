package com.sumberbarokah.adminapp.feature.payments

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Token
import androidx.compose.material.icons.outlined.Wallet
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
import com.sumberbarokah.adminapp.core.ui.theme.AdminError
import com.sumberbarokah.adminapp.core.ui.theme.AdminErrorContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus

@Composable
fun PaymentStatusBadge(
    status: PaymentStatus,
    modifier: Modifier = Modifier,
) {
    val spec = when (status) {
        PaymentStatus.RECORDED -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_status_recorded),
            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        PaymentStatus.PENDING_VERIFICATION -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_status_pending),
            icon = Icons.Outlined.HourglassTop,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        PaymentStatus.VERIFIED -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_status_verified),
            icon = Icons.Filled.CheckCircle,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        PaymentStatus.REJECTED -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_status_rejected),
            icon = Icons.Filled.Cancel,
            containerColor = AdminErrorContainer,
            contentColor = AdminError,
        )
        PaymentStatus.VOIDED -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_status_voided),
            icon = Icons.Outlined.Block,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    PaymentBadgeFrame(spec, modifier)
}

@Composable
fun PaymentMethodBadge(
    method: PaymentMethod,
    modifier: Modifier = Modifier,
) {
    val spec = when (method) {
        PaymentMethod.CASH -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_method_cash),
            icon = Icons.Outlined.Payments,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PaymentMethod.BANK_TRANSFER -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_method_bank_transfer),
            icon = Icons.Outlined.AccountBalance,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        PaymentMethod.OTHER -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_method_other),
            icon = Icons.Outlined.Wallet,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    PaymentBadgeFrame(spec, modifier)
}

@Composable
fun AllocationTargetBadge(
    targetType: PaymentAllocationTargetType,
    modifier: Modifier = Modifier,
) {
    val spec = when (targetType) {
        PaymentAllocationTargetType.SUBSCRIPTION -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_target_subscription),
            icon = Icons.Outlined.Subscriptions,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        PaymentAllocationTargetType.CREDIT_LOT -> PaymentBadgeSpec(
            label = stringResource(id = R.string.payment_target_credit_lot),
            icon = Icons.Outlined.Token,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
    }
    PaymentBadgeFrame(spec, modifier)
}

@Composable
private fun PaymentBadgeFrame(
    spec: PaymentBadgeSpec,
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

private data class PaymentBadgeSpec(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)
