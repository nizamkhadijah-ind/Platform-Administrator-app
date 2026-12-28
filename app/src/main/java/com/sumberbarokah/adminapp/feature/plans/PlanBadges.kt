package com.sumberbarokah.adminapp.feature.plans

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Tune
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
import com.sumberbarokah.adminapp.domain.model.PlanStatus
import com.sumberbarokah.adminapp.domain.model.PlanType
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PlanStatusBadge(
    status: PlanStatus,
    modifier: Modifier = Modifier,
) {
    val spec = when (status) {
        PlanStatus.ACTIVE -> PlanBadgeSpec(
            label = stringResource(id = R.string.plan_status_active),
            icon = Icons.Filled.CheckCircle,
            containerColor = AdminSuccessContainer,
            contentColor = AdminSuccess,
        )
        PlanStatus.INACTIVE -> PlanBadgeSpec(
            label = stringResource(id = R.string.plan_status_inactive),
            icon = Icons.Outlined.PauseCircleOutline,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    PlanBadgeFrame(spec, modifier)
}

@Composable
fun PlanTypeBadge(
    planType: PlanType,
    modifier: Modifier = Modifier,
) {
    val spec = when (planType) {
        PlanType.SUBSCRIPTION -> PlanBadgeSpec(
            label = stringResource(id = R.string.plan_type_subscription),
            icon = Icons.Outlined.Subscriptions,
            containerColor = AdminInfoContainer,
            contentColor = AdminInfo,
        )
        PlanType.DEMO -> PlanBadgeSpec(
            label = stringResource(id = R.string.plan_type_demo),
            icon = Icons.Outlined.Schedule,
            containerColor = AdminWarningContainer,
            contentColor = AdminWarning,
        )
        PlanType.LIFETIME -> PlanBadgeSpec(
            label = stringResource(id = R.string.plan_type_lifetime),
            icon = Icons.Outlined.AllInclusive,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        PlanType.CUSTOM -> PlanBadgeSpec(
            label = stringResource(id = R.string.plan_type_custom),
            icon = Icons.Outlined.Tune,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    PlanBadgeFrame(spec, modifier)
}

@Composable
private fun PlanBadgeFrame(
    spec: PlanBadgeSpec,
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

private data class PlanBadgeSpec(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)

internal object CommercialFormatters {
    private val indonesianLocale = Locale.forLanguageTag("id-ID")
    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", indonesianLocale)

    fun formatMoney(amount: Long, currency: String): String {
        val numberFormat = NumberFormat.getIntegerInstance(indonesianLocale)
        val formatted = numberFormat.format(amount)
        return if (currency.equals("IDR", ignoreCase = true)) {
            "Rp $formatted"
        } else {
            "$currency $formatted"
        }
    }

    fun formatEpochLocal(epochMs: Long): String {
        if (epochMs >= 4_102_444_799_000L) {
            return "Tanpa batas (LIFETIME)"
        }
        val local = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
        return dateTimeFormatter.format(local)
    }

    fun formatEpochUtc(epochMs: Long): String {
        if (epochMs >= 4_102_444_799_000L) {
            return "2099-12-31T23:59:59Z"
        }
        return Instant.ofEpochMilli(epochMs).toString()
    }
}
