package com.sumberbarokah.adminapp.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.text.font.FontWeight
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
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus

data class ModuleStatusSummaryItem(
    val label: String,
    val count: Int,
    val containerColor: Color,
    val contentColor: Color,
    val icon: ImageVector,
    val testTag: String,
)

/**
 * Ringkasan status ringkas yang ditempatkan di halaman modul masing-masing
 * (Manajemen Lisensi, Kelola Langganan, Pembayaran & Alokasi, Kredit Mitra).
 */
@Composable
fun ModuleStatusSummaryStrip(
    totalCount: Int,
    items: List<ModuleStatusSummaryItem>,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(id = R.string.dashboard_total_label, totalCount),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = item.containerColor,
                        modifier = Modifier.testTag(item.testTag),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = item.contentColor,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = item.contentColor,
                                maxLines = 1,
                            )
                            Text(
                                text = item.count.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = item.contentColor,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun licenseStatusSummaryItems(statuses: List<LicenseStatus>): List<ModuleStatusSummaryItem> = listOf(
    ModuleStatusSummaryItem("Diterbitkan", statuses.count { it == LicenseStatus.ISSUED }, AdminInfoContainer, AdminInfo, Icons.Filled.Info, "license_summary_issued"),
    ModuleStatusSummaryItem("Aktif", statuses.count { it == LicenseStatus.ACTIVE }, AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle, "license_summary_active"),
    ModuleStatusSummaryItem("Ditangguhkan", statuses.count { it == LicenseStatus.SUSPENDED }, AdminWarningContainer, AdminWarning, Icons.Filled.PauseCircle, "license_summary_suspended"),
    ModuleStatusSummaryItem("Dicabut", statuses.count { it == LicenseStatus.REVOKED }, AdminErrorContainer, AdminError, Icons.Filled.Block, "license_summary_revoked"),
    ModuleStatusSummaryItem("Digantikan", statuses.count { it == LicenseStatus.SUPERSEDED }, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Filled.SwapHoriz, "license_summary_superseded"),
)

@Composable
fun subscriptionStatusSummaryItems(statuses: List<SubscriptionStatus>): List<ModuleStatusSummaryItem> = listOf(
    ModuleStatusSummaryItem("Aktif", statuses.count { it == SubscriptionStatus.ACTIVE }, AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle, "sub_summary_active"),
    ModuleStatusSummaryItem("Masa Tenggang", statuses.count { it == SubscriptionStatus.GRACE }, AdminWarningContainer, AdminWarning, Icons.Filled.Schedule, "sub_summary_grace"),
    ModuleStatusSummaryItem("Kedaluwarsa", statuses.count { it == SubscriptionStatus.EXPIRED }, AdminErrorContainer, AdminError, Icons.Filled.Error, "sub_summary_expired"),
    ModuleStatusSummaryItem("Uji Coba", statuses.count { it == SubscriptionStatus.TRIAL }, AdminInfoContainer, AdminInfo, Icons.Filled.Info, "sub_summary_trial"),
    ModuleStatusSummaryItem("Menunggu", statuses.count { it == SubscriptionStatus.PENDING }, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Filled.HourglassEmpty, "sub_summary_pending"),
    ModuleStatusSummaryItem("Ditangguhkan", statuses.count { it == SubscriptionStatus.SUSPENDED }, AdminWarningContainer, AdminWarning, Icons.Filled.PauseCircle, "sub_summary_suspended"),
    ModuleStatusSummaryItem("Dibatalkan", statuses.count { it == SubscriptionStatus.CANCELLED }, AdminErrorContainer, AdminError, Icons.Filled.Cancel, "sub_summary_cancelled"),
)

@Composable
fun paymentStatusSummaryItems(statuses: List<PaymentStatus>): List<ModuleStatusSummaryItem> = listOf(
    ModuleStatusSummaryItem("Tercatat", statuses.count { it == PaymentStatus.RECORDED }, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Filled.Info, "pay_summary_recorded"),
    ModuleStatusSummaryItem("Menunggu Verifikasi", statuses.count { it == PaymentStatus.PENDING_VERIFICATION }, AdminWarningContainer, AdminWarning, Icons.Filled.HourglassEmpty, "pay_summary_pending"),
    ModuleStatusSummaryItem("Terverifikasi", statuses.count { it == PaymentStatus.VERIFIED }, AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle, "pay_summary_verified"),
    ModuleStatusSummaryItem("Ditolak", statuses.count { it == PaymentStatus.REJECTED }, AdminErrorContainer, AdminError, Icons.Filled.Cancel, "pay_summary_rejected"),
    ModuleStatusSummaryItem("Dibatalkan", statuses.count { it == PaymentStatus.VOIDED }, AdminErrorContainer, AdminError, Icons.Filled.Block, "pay_summary_voided"),
)

@Composable
fun creditStatusSummaryItems(statuses: List<CreditLotStatus>): List<ModuleStatusSummaryItem> = listOf(
    ModuleStatusSummaryItem("Aktif", statuses.count { it == CreditLotStatus.ACTIVE }, AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle, "credit_summary_active"),
    ModuleStatusSummaryItem("Habis", statuses.count { it == CreditLotStatus.EXHAUSTED }, AdminWarningContainer, AdminWarning, Icons.Filled.Warning, "credit_summary_exhausted"),
    ModuleStatusSummaryItem("Kedaluwarsa", statuses.count { it == CreditLotStatus.EXPIRED }, AdminErrorContainer, AdminError, Icons.Filled.Schedule, "credit_summary_expired"),
    ModuleStatusSummaryItem("Dicabut", statuses.count { it == CreditLotStatus.REVOKED }, AdminErrorContainer, AdminError, Icons.Filled.Block, "credit_summary_revoked"),
)
