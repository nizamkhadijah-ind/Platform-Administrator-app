package com.sumberbarokah.adminapp.feature.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Token
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminError
import com.sumberbarokah.adminapp.core.ui.theme.AdminErrorContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.AuditEvent
import com.sumberbarokah.adminapp.domain.model.AuditOutcome
import com.sumberbarokah.adminapp.domain.model.DashboardSummary
import com.sumberbarokah.adminapp.domain.usecase.audit.SafeAuditMetadataFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    onOpenSecuritySettings: (() -> Unit)? = null,
    onOpenLicenses: (() -> Unit)? = null,
    onOpenAudit: (() -> Unit)? = null,
    onOpenProducts: (() -> Unit)? = null,
    onOpenTenants: (() -> Unit)? = null,
    onOpenDevices: (() -> Unit)? = null,
    onOpenSubscriptions: (() -> Unit)? = null,
    onOpenPayments: (() -> Unit)? = null,
    onOpenCredits: (() -> Unit)? = null,
    onOpenQrScanner: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DashboardScreenContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onLockApp = onLockApp,
        onRefresh = viewModel::refresh,
        modifier = modifier,
        showBackButton = showBackButton,
        onOpenSecuritySettings = onOpenSecuritySettings,
        onOpenLicenses = onOpenLicenses,
        onOpenAudit = onOpenAudit,
        onOpenProducts = onOpenProducts,
        onOpenTenants = onOpenTenants,
        onOpenDevices = onOpenDevices,
        onOpenSubscriptions = onOpenSubscriptions,
        onOpenPayments = onOpenPayments,
        onOpenCredits = onOpenCredits,
        onOpenQrScanner = onOpenQrScanner,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DashboardScreenContent(
    state: DashboardUiState,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    onOpenSecuritySettings: (() -> Unit)? = null,
    onOpenLicenses: (() -> Unit)? = null,
    onOpenAudit: (() -> Unit)? = null,
    onOpenProducts: (() -> Unit)? = null,
    onOpenTenants: (() -> Unit)? = null,
    onOpenDevices: (() -> Unit)? = null,
    onOpenSubscriptions: (() -> Unit)? = null,
    onOpenPayments: (() -> Unit)? = null,
    onOpenCredits: (() -> Unit)? = null,
    onOpenQrScanner: (() -> Unit)? = null,
) {

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.dashboard_title),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("dashboard_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_dashboard_back),
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("dashboard_refresh_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(id = R.string.cd_dashboard_refresh),
                        )
                    }
                    if (onOpenSecuritySettings != null) {
                        IconButton(
                            onClick = onOpenSecuritySettings,
                            modifier = Modifier.testTag("dashboard_security_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = stringResource(id = R.string.cd_open_security_settings),
                            )
                        }
                    }
                    IconButton(
                        onClick = onLockApp,
                        modifier = Modifier.testTag("dashboard_lock_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(id = R.string.cd_lock_app_now),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .testTag("dashboard_loading_state"),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            state.errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp)
                        .testTag("dashboard_error_state"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = AdminError,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Button(
                            onClick = onRefresh,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_retry_button"),
                        ) {
                            Text(stringResource(id = R.string.dashboard_retry_button))
                        }
                    }
                }
            }
            else -> {
                val summary = state.summary ?: DashboardSummary()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 760.dp)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // Offline-first local badge (no server sync claims!)
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_offline_badge"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Storage,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column {
                                    Text(
                                        text = stringResource(id = R.string.dashboard_offline_local_title),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    if (summary.computedAtEpochMs > 0L) {
                                        Text(
                                            text = stringResource(
                                                id = R.string.dashboard_computed_at,
                                                formatDashboardEpoch(summary.computedAtEpochMs),
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                        )
                                    }
                                }
                            }
                        }

                        // Core registry KPIs
                        Text(
                            text = stringResource(id = R.string.dashboard_section_overview),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SummaryMetricCard(
                                label = stringResource(id = R.string.dashboard_metric_products),
                                value = summary.totalProducts.toString(),
                                sublabel = stringResource(id = R.string.dashboard_metric_active_sub, summary.activeProducts),
                                icon = Icons.Outlined.Inventory2,
                                testTag = "dashboard_metric_products",
                                modifier = Modifier.weight(1f),
                            )
                            SummaryMetricCard(
                                label = stringResource(id = R.string.dashboard_metric_tenants),
                                value = summary.totalTenants.toString(),
                                sublabel = stringResource(id = R.string.dashboard_metric_active_sub, summary.activeTenants),
                                icon = Icons.Outlined.Business,
                                testTag = "dashboard_metric_tenants",
                                modifier = Modifier.weight(1f),
                            )
                            SummaryMetricCard(
                                label = stringResource(id = R.string.dashboard_metric_devices),
                                value = summary.activeDevices.toString(),
                                sublabel = stringResource(id = R.string.dashboard_metric_devices_total_sub, summary.totalDevices),
                                icon = Icons.Outlined.Devices,
                                testTag = "dashboard_metric_devices",
                                modifier = Modifier.weight(1f),
                            )
                        }

                        // Licenses (separate domain section)
                        StatusBreakdownCard(
                            title = stringResource(id = R.string.dashboard_section_licenses),
                            subtitle = stringResource(id = R.string.dashboard_total_label, summary.licensesByStatus.total),
                            icon = Icons.Outlined.VerifiedUser,
                            actionLabel = onOpenLicenses?.let { stringResource(id = R.string.dashboard_open_module) },
                            onActionClick = onOpenLicenses,
                            actionTestTag = "dashboard_open_licenses_button",
                            testTag = "dashboard_licenses_card",
                            rows = listOf(
                                StatusCountRow("ISSUED", summary.licensesByStatus.issued, AdminInfoContainer, AdminInfo, "dashboard_license_issued"),
                                StatusCountRow("ACTIVE", summary.licensesByStatus.active, AdminSuccessContainer, AdminSuccess, "dashboard_license_active"),
                                StatusCountRow("SUSPENDED", summary.licensesByStatus.suspended, AdminWarningContainer, AdminWarning, "dashboard_license_suspended"),
                                StatusCountRow("REVOKED", summary.licensesByStatus.revoked, AdminErrorContainer, AdminError, "dashboard_license_revoked"),
                                StatusCountRow("SUPERSEDED", summary.licensesByStatus.superseded, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, "dashboard_license_superseded"),
                            ),
                        )

                        // Subscriptions (separate domain section)
                        StatusBreakdownCard(
                            title = stringResource(id = R.string.dashboard_section_subscriptions),
                            subtitle = stringResource(id = R.string.dashboard_total_label, summary.subscriptionsByStatus.total),
                            icon = Icons.Outlined.CreditCard,
                            actionLabel = onOpenSubscriptions?.let { stringResource(id = R.string.dashboard_open_module) },
                            onActionClick = onOpenSubscriptions,
                            actionTestTag = "dashboard_open_subscriptions_button",
                            testTag = "dashboard_subscriptions_card",
                            rows = listOf(
                                StatusCountRow("ACTIVE", summary.subscriptionsByStatus.active, AdminSuccessContainer, AdminSuccess, "dashboard_sub_active"),
                                StatusCountRow("GRACE", summary.subscriptionsByStatus.grace, AdminWarningContainer, AdminWarning, "dashboard_sub_grace"),
                                StatusCountRow("EXPIRED", summary.subscriptionsByStatus.expired, AdminErrorContainer, AdminError, "dashboard_sub_expired"),
                                StatusCountRow("TRIAL", summary.subscriptionsByStatus.trial, AdminInfoContainer, AdminInfo, "dashboard_sub_trial"),
                                StatusCountRow("PENDING", summary.subscriptionsByStatus.pending, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, "dashboard_sub_pending"),
                                StatusCountRow("SUSPENDED", summary.subscriptionsByStatus.suspended, AdminWarningContainer, AdminWarning, "dashboard_sub_suspended"),
                                StatusCountRow("CANCELLED", summary.subscriptionsByStatus.cancelled, AdminErrorContainer, AdminError, "dashboard_sub_cancelled"),
                            ),
                        )

                        // Manual Payments (separate domain section)
                        StatusBreakdownCard(
                            title = stringResource(id = R.string.dashboard_section_payments),
                            subtitle = stringResource(id = R.string.dashboard_total_label, summary.paymentsByStatus.total),
                            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                            actionLabel = onOpenPayments?.let { stringResource(id = R.string.dashboard_open_module) },
                            onActionClick = onOpenPayments,
                            actionTestTag = "dashboard_open_payments_button",
                            testTag = "dashboard_payments_card",
                            rows = listOf(
                                StatusCountRow("RECORDED", summary.paymentsByStatus.recorded, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, "dashboard_pay_recorded"),
                                StatusCountRow("PENDING_VERIFICATION", summary.paymentsByStatus.pendingVerification, AdminWarningContainer, AdminWarning, "dashboard_pay_pending"),
                                StatusCountRow("VERIFIED", summary.paymentsByStatus.verified, AdminSuccessContainer, AdminSuccess, "dashboard_pay_verified"),
                                StatusCountRow("REJECTED", summary.paymentsByStatus.rejected, AdminErrorContainer, AdminError, "dashboard_pay_rejected"),
                                StatusCountRow("VOIDED", summary.paymentsByStatus.voided, AdminErrorContainer, AdminError, "dashboard_pay_voided"),
                            ),
                        )

                        // Partner Credit Lots (strictly separated from subscriptions/licenses/loyalty)
                        StatusBreakdownCard(
                            title = stringResource(id = R.string.dashboard_section_credits),
                            subtitle = stringResource(id = R.string.dashboard_credits_separation_note),
                            icon = Icons.Outlined.Token,
                            actionLabel = onOpenCredits?.let { stringResource(id = R.string.dashboard_open_module) },
                            onActionClick = onOpenCredits,
                            actionTestTag = "dashboard_open_credits_button",
                            testTag = "dashboard_credits_card",
                            rows = listOf(
                                StatusCountRow("ACTIVE", summary.creditLotsByStatus.active, AdminSuccessContainer, AdminSuccess, "dashboard_credit_active"),
                                StatusCountRow("EXHAUSTED", summary.creditLotsByStatus.exhausted, AdminWarningContainer, AdminWarning, "dashboard_credit_exhausted"),
                                StatusCountRow("EXPIRED", summary.creditLotsByStatus.expired, AdminErrorContainer, AdminError, "dashboard_credit_expired"),
                                StatusCountRow("REVOKED", summary.creditLotsByStatus.revoked, AdminErrorContainer, AdminError, "dashboard_credit_revoked"),
                            ),
                        )

                        // Recent Audit Activity (read-only)
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_recent_audit_card"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column {
                                            Text(
                                                text = stringResource(id = R.string.dashboard_section_recent_audit),
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Text(
                                                text = stringResource(id = R.string.dashboard_total_label, summary.totalAuditEvents),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    if (onOpenAudit != null) {
                                        TextButton(
                                            onClick = onOpenAudit,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("dashboard_open_audit_button"),
                                        ) {
                                            Text(stringResource(id = R.string.dashboard_view_all_audit))
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                                if (summary.recentAuditEvents.isEmpty()) {
                                    Text(
                                        text = stringResource(id = R.string.dashboard_recent_audit_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("dashboard_recent_audit_empty"),
                                    )
                                } else {
                                    summary.recentAuditEvents.forEachIndexed { idx, event ->
                                        if (idx > 0) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                                        }
                                        RecentAuditRow(event = event)
                                    }
                                }
                            }
                        }

                        // Quick read-only navigation links
                        val hasLinks = onOpenProducts != null ||
                            onOpenTenants != null ||
                            onOpenDevices != null ||
                            onOpenQrScanner != null
                        if (hasLinks) {
                            Text(
                                text = stringResource(id = R.string.dashboard_quick_nav_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (onOpenQrScanner != null) {
                                    OutlinedButton(
                                        onClick = onOpenQrScanner,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("dashboard_nav_qr_scanner"),
                                    ) {
                                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(id = R.string.qr_scanner_entry_button))
                                    }
                                }
                                if (onOpenProducts != null) {
                                    OutlinedButton(
                                        onClick = onOpenProducts,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("dashboard_nav_products"),
                                    ) {
                                        Text(stringResource(id = R.string.dashboard_metric_products))
                                    }
                                }
                                if (onOpenTenants != null) {
                                    OutlinedButton(
                                        onClick = onOpenTenants,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("dashboard_nav_tenants"),
                                    ) {
                                        Text(stringResource(id = R.string.dashboard_metric_tenants))
                                    }
                                }
                                if (onOpenDevices != null) {
                                    OutlinedButton(
                                        onClick = onOpenDevices,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("dashboard_nav_devices"),
                                    ) {
                                        Text(stringResource(id = R.string.dashboard_metric_devices))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricCard(
    label: String,
    value: String,
    sublabel: String,
    icon: ImageVector,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier.testTag(testTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sublabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class StatusCountRow(
    val label: String,
    val count: Int,
    val containerColor: Color,
    val contentColor: Color,
    val testTag: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusBreakdownCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    actionLabel: String?,
    onActionClick: (() -> Unit)?,
    actionTestTag: String,
    testTag: String,
    rows: List<StatusCountRow>,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (actionLabel != null && onActionClick != null) {
                    TextButton(
                        onClick = onActionClick,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(actionTestTag),
                    ) {
                        Text(actionLabel)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rows.forEach { row ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = row.containerColor,
                        modifier = Modifier.testTag(row.testTag),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = row.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = row.contentColor,
                            )
                            Text(
                                text = row.count.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = row.contentColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentAuditRow(event: AuditEvent) {
    val isSuccess = event.outcome == AuditOutcome.SUCCESS
    val fg = if (isSuccess) AdminSuccess else AdminError
    val icon = if (isSuccess) Icons.Filled.CheckCircle else Icons.Filled.Error
    val sanitizedReason = remember(event.reason) { SafeAuditMetadataFormatter.sanitizeText(event.reason) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_recent_audit_${event.eventId}"),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = event.outcome.name,
            tint = fg,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = event.action,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${event.entityType}${if (!event.entityId.isNullOrBlank()) " • ${event.entityId}" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!sanitizedReason.isNullOrBlank()) {
                Text(
                    text = sanitizedReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = formatDashboardEpoch(event.occurredAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatDashboardEpoch(epochMs: Long): String {
    if (epochMs <= 0L) return "-"
    return SimpleDateFormat("dd MMM HH:mm", Locale.forLanguageTag("id-ID")).format(Date(epochMs))
}
