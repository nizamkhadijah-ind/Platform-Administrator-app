package com.sumberbarokah.adminapp.feature.credits

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Verified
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
import androidx.compose.ui.platform.testTag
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
import com.sumberbarokah.adminapp.domain.model.CreditEvidenceStatus
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus

@Composable
fun CreditLotStatusBadge(
    status: CreditLotStatus,
    modifier: Modifier = Modifier,
) {
    val spec = when (status) {
        CreditLotStatus.ACTIVE -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_status_active),
            icon = Icons.Filled.CheckCircle,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        CreditLotStatus.EXHAUSTED -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_status_exhausted),
            icon = Icons.Outlined.HourglassBottom,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        CreditLotStatus.EXPIRED -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_status_expired),
            icon = Icons.Outlined.EventBusy,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        CreditLotStatus.REVOKED -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_status_revoked),
            icon = Icons.Filled.Block,
            containerColor = AdminErrorContainer,
            contentColor = AdminError,
        )
    }
    CreditBadgeFrame(spec, modifier)
}

@Composable
fun CreditLedgerTypeBadge(
    entryType: CreditLedgerEntryType,
    modifier: Modifier = Modifier,
) {
    val spec = when (entryType) {
        CreditLedgerEntryType.GRANT -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_entry_grant),
            icon = Icons.Outlined.AddCircleOutline,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        CreditLedgerEntryType.CONSUME -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_entry_consume),
            icon = Icons.Outlined.RemoveCircleOutline,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        CreditLedgerEntryType.ADJUSTMENT -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_entry_adjustment),
            icon = Icons.Outlined.Tune,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        CreditLedgerEntryType.REVERSAL -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_entry_reversal),
            icon = Icons.Outlined.Replay,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        CreditLedgerEntryType.EXPIRE -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_entry_expire),
            icon = Icons.Outlined.EventBusy,
            containerColor = AdminErrorContainer,
            contentColor = AdminError,
        )
    }
    CreditBadgeFrame(spec, modifier)
}

@Composable
fun CreditEvidenceBadge(
    status: CreditEvidenceStatus,
    modifier: Modifier = Modifier,
) {
    val spec = when (status) {
        CreditEvidenceStatus.NOT_REQUIRED -> return
        CreditEvidenceStatus.VERIFIED -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_evidence_verified),
            icon = Icons.Outlined.Verified,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        CreditEvidenceStatus.PENDING -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_evidence_pending),
            icon = Icons.Outlined.Schedule,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        CreditEvidenceStatus.REJECTED -> CreditBadgeSpec(
            label = stringResource(id = R.string.credit_evidence_rejected),
            icon = Icons.Outlined.WarningAmber,
            containerColor = AdminErrorContainer,
            contentColor = AdminError,
        )
    }
    CreditBadgeFrame(spec, modifier)
}

@Composable
fun LaundryReconciliationBlockedBanner(modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = AdminWarningContainer,
        border = BorderStroke(1.dp, AdminWarning.copy(alpha = 0.3f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("laundry_reconciliation_disabled_banner"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = AdminWarning,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(id = R.string.credits_laundry_reconcile_disabled_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = AdminWarning,
                )
                Text(
                    text = stringResource(id = R.string.credits_laundry_reconcile_disabled_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = AdminWarning,
                )
            }
        }
    }
}

@Composable
private fun CreditBadgeFrame(
    spec: CreditBadgeSpec,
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

private data class CreditBadgeSpec(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)
