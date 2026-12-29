package com.sumberbarokah.adminapp.feature.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private const val MAX_RECENT_AUDIT_ITEMS = 5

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
    val isInitialLoading = state.isLoading && state.summary == null
    val isRefreshing = state.isLoading && state.summary != null

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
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
                            enabled = !state.isLoading,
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
        },
    ) { innerPadding ->
        when {
            isInitialLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp)
                        .testTag("dashboard_loading_state"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = stringResource(id = R.string.dashboard_loading_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, AdminError.copy(alpha = 0.4f)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier.widthIn(max = 460.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = AdminErrorContainer,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = stringResource(id = R.string.dashboard_error_title),
                                    tint = AdminError,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(28.dp),
                                )
                            }
                            Text(
                                text = stringResource(id = R.string.dashboard_error_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = state.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = onRefresh,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("dashboard_retry_button"),
                            ) {
                                Text(
                                    text = stringResource(id = R.string.dashboard_retry_button),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                val summary = state.summary ?: DashboardSummary()
                val isEmptySummary = remember(summary) { summary.isAllEmpty() }
                val licenseRows = buildLicenseRows(summary)
                val subscriptionRows = buildSubscriptionRows(summary)
                val paymentRows = buildPaymentRows(summary)
                val creditRows = buildCreditRows(summary)
                val recentEvents = remember(summary.recentAuditEvents) {
                    summary.recentAuditEvents.take(MAX_RECENT_AUDIT_ITEMS)
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (isRefreshing) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_refresh_indicator"),
                        ) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primaryContainer,
                            )
                            Text(
                                text = stringResource(id = R.string.dashboard_refreshing_message),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        val useTwoColumns = maxWidth >= 700.dp
                        val stackRegistryCards = maxWidth < 328.dp

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = if (useTwoColumns) 1120.dp else 720.dp)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            // 2. Informasi penyimpanan lokal
                            LocalStorageBanner(computedAtEpochMs = summary.computedAtEpochMs)

                            // State kosong jika belum ada data sama sekali di database lokal
                            if (isEmptySummary) {
                                EmptyDashboardBanner()
                            }

                            // 3. Ringkasan registrasi (Produk, Usaha Terdaftar, Perangkat)
                            Text(
                                text = stringResource(id = R.string.dashboard_section_overview),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            RegistrationSummarySection(
                                summary = summary,
                                stacked = stackRegistryCards,
                            )

                            // 4. Status Lisensi, 5. Langganan Aplikasi, 6. Pembayaran, 7. Kredit Mitra
                            if (useTwoColumns) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    StatusBreakdownCard(
                                        title = stringResource(id = R.string.dashboard_section_licenses),
                                        subtitle = stringResource(id = R.string.dashboard_total_label, summary.licensesByStatus.total),
                                        icon = Icons.Outlined.VerifiedUser,
                                        actionLabel = onOpenLicenses?.let { stringResource(id = R.string.dashboard_open_module) },
                                        onActionClick = onOpenLicenses,
                                        actionTestTag = "dashboard_open_licenses_button",
                                        testTag = "dashboard_licenses_card",
                                        rows = licenseRows,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                    )
                                    StatusBreakdownCard(
                                        title = stringResource(id = R.string.dashboard_section_subscriptions),
                                        subtitle = stringResource(id = R.string.dashboard_total_label, summary.subscriptionsByStatus.total),
                                        icon = Icons.Outlined.CreditCard,
                                        actionLabel = onOpenSubscriptions?.let { stringResource(id = R.string.dashboard_open_module) },
                                        onActionClick = onOpenSubscriptions,
                                        actionTestTag = "dashboard_open_subscriptions_button",
                                        testTag = "dashboard_subscriptions_card",
                                        rows = subscriptionRows,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    StatusBreakdownCard(
                                        title = stringResource(id = R.string.dashboard_section_payments),
                                        subtitle = stringResource(id = R.string.dashboard_total_label, summary.paymentsByStatus.total),
                                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                        actionLabel = onOpenPayments?.let { stringResource(id = R.string.dashboard_open_module) },
                                        onActionClick = onOpenPayments,
                                        actionTestTag = "dashboard_open_payments_button",
                                        testTag = "dashboard_payments_card",
                                        rows = paymentRows,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                    )
                                    StatusBreakdownCard(
                                        title = stringResource(id = R.string.dashboard_section_credits),
                                        subtitle = stringResource(id = R.string.dashboard_total_label, summary.creditLotsByStatus.total),
                                        description = stringResource(id = R.string.dashboard_credits_separation_note),
                                        icon = Icons.Outlined.Token,
                                        actionLabel = onOpenCredits?.let { stringResource(id = R.string.dashboard_open_module) },
                                        onActionClick = onOpenCredits,
                                        actionTestTag = "dashboard_open_credits_button",
                                        testTag = "dashboard_credits_card",
                                        rows = creditRows,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                    )
                                }
                            } else {
                                StatusBreakdownCard(
                                    title = stringResource(id = R.string.dashboard_section_licenses),
                                    subtitle = stringResource(id = R.string.dashboard_total_label, summary.licensesByStatus.total),
                                    icon = Icons.Outlined.VerifiedUser,
                                    actionLabel = onOpenLicenses?.let { stringResource(id = R.string.dashboard_open_module) },
                                    onActionClick = onOpenLicenses,
                                    actionTestTag = "dashboard_open_licenses_button",
                                    testTag = "dashboard_licenses_card",
                                    rows = licenseRows,
                                )
                                StatusBreakdownCard(
                                    title = stringResource(id = R.string.dashboard_section_subscriptions),
                                    subtitle = stringResource(id = R.string.dashboard_total_label, summary.subscriptionsByStatus.total),
                                    icon = Icons.Outlined.CreditCard,
                                    actionLabel = onOpenSubscriptions?.let { stringResource(id = R.string.dashboard_open_module) },
                                    onActionClick = onOpenSubscriptions,
                                    actionTestTag = "dashboard_open_subscriptions_button",
                                    testTag = "dashboard_subscriptions_card",
                                    rows = subscriptionRows,
                                )
                                StatusBreakdownCard(
                                    title = stringResource(id = R.string.dashboard_section_payments),
                                    subtitle = stringResource(id = R.string.dashboard_total_label, summary.paymentsByStatus.total),
                                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                    actionLabel = onOpenPayments?.let { stringResource(id = R.string.dashboard_open_module) },
                                    onActionClick = onOpenPayments,
                                    actionTestTag = "dashboard_open_payments_button",
                                    testTag = "dashboard_payments_card",
                                    rows = paymentRows,
                                )
                                StatusBreakdownCard(
                                    title = stringResource(id = R.string.dashboard_section_credits),
                                    subtitle = stringResource(id = R.string.dashboard_total_label, summary.creditLotsByStatus.total),
                                    description = stringResource(id = R.string.dashboard_credits_separation_note),
                                    icon = Icons.Outlined.Token,
                                    actionLabel = onOpenCredits?.let { stringResource(id = R.string.dashboard_open_module) },
                                    onActionClick = onOpenCredits,
                                    actionTestTag = "dashboard_open_credits_button",
                                    testTag = "dashboard_credits_card",
                                    rows = creditRows,
                                )
                            }

                            // 8. Riwayat Aktivitas Terbaru (maksimal 5 aktivitas aktual)
                            RecentActivityCard(
                                totalEvents = summary.totalAuditEvents,
                                events = recentEvents,
                                onOpenAudit = onOpenAudit,
                            )

                            // Akses cepat opsional agar seluruh tautan existing tetap tersedia
                            QuickAccessSection(
                                onOpenQrScanner = onOpenQrScanner,
                                onOpenProducts = onOpenProducts,
                                onOpenTenants = onOpenTenants,
                                onOpenDevices = onOpenDevices,
                            )

                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalStorageBanner(computedAtEpochMs: Long) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_offline_badge"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Storage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(id = R.string.dashboard_offline_local_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (computedAtEpochMs > 0L) {
                    Text(
                        text = stringResource(
                            id = R.string.dashboard_computed_at,
                            formatDashboardEpoch(computedAtEpochMs),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyDashboardBanner() {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_empty_state"),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = AdminInfo,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(id = R.string.dashboard_empty_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(id = R.string.dashboard_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RegistrationSummarySection(
    summary: DashboardSummary,
    stacked: Boolean,
) {
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryMetricCard(
                label = stringResource(id = R.string.dashboard_metric_products),
                value = summary.totalProducts.toString(),
                sublabel = stringResource(id = R.string.dashboard_metric_active_sub, summary.activeProducts),
                icon = Icons.Outlined.Inventory2,
                testTag = "dashboard_metric_products",
                modifier = Modifier.fillMaxWidth(),
            )
            SummaryMetricCard(
                label = stringResource(id = R.string.dashboard_metric_tenants),
                value = summary.totalTenants.toString(),
                sublabel = stringResource(id = R.string.dashboard_metric_active_sub, summary.activeTenants),
                icon = Icons.Outlined.Business,
                testTag = "dashboard_metric_tenants",
                modifier = Modifier.fillMaxWidth(),
            )
            SummaryMetricCard(
                label = stringResource(id = R.string.dashboard_metric_devices),
                value = summary.activeDevices.toString(),
                sublabel = stringResource(id = R.string.dashboard_metric_devices_total_sub, summary.totalDevices),
                icon = Icons.Outlined.Devices,
                testTag = "dashboard_metric_devices",
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SummaryMetricCard(
                label = stringResource(id = R.string.dashboard_metric_products),
                value = summary.totalProducts.toString(),
                sublabel = stringResource(id = R.string.dashboard_metric_active_sub, summary.activeProducts),
                icon = Icons.Outlined.Inventory2,
                testTag = "dashboard_metric_products",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            SummaryMetricCard(
                label = stringResource(id = R.string.dashboard_metric_tenants),
                value = summary.totalTenants.toString(),
                sublabel = stringResource(id = R.string.dashboard_metric_active_sub, summary.activeTenants),
                icon = Icons.Outlined.Business,
                testTag = "dashboard_metric_tenants",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            SummaryMetricCard(
                label = stringResource(id = R.string.dashboard_metric_devices),
                value = summary.activeDevices.toString(),
                sublabel = stringResource(id = R.string.dashboard_metric_devices_total_sub, summary.totalDevices),
                icon = Icons.Outlined.Devices,
                testTag = "dashboard_metric_devices",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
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
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.weight(1f, fill = true))
            Text(
                text = sublabel,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class StatusCountRow(
    val internalStatus: String,
    val count: Int,
    val containerColor: Color,
    val contentColor: Color,
    val icon: ImageVector,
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
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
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
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rows.forEach { row ->
                    val label = DashboardStatusLabels.statusLabel(row.internalStatus)
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = row.containerColor,
                        modifier = Modifier.testTag(row.testTag),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = row.icon,
                                contentDescription = null,
                                tint = row.contentColor,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = row.contentColor,
                                maxLines = 1,
                            )
                            Text(
                                text = row.count.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = row.contentColor,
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
private fun RecentActivityCard(
    totalEvents: Int,
    events: List<AuditEvent>,
    onOpenAudit: (() -> Unit)?,
) {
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(id = R.string.dashboard_section_recent_audit),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(id = R.string.dashboard_total_label, totalEvents),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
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
                        Text(
                            text = stringResource(id = R.string.dashboard_view_all_audit),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            if (events.isEmpty()) {
                Text(
                    text = stringResource(id = R.string.dashboard_recent_audit_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("dashboard_recent_audit_empty"),
                )
            } else {
                events.forEachIndexed { idx, event ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                    }
                    RecentAuditRow(event = event)
                }
            }
        }
    }
}

@Composable
private fun RecentAuditRow(event: AuditEvent) {
    val isSuccess = event.outcome == AuditOutcome.SUCCESS
    val fg = if (isSuccess) AdminSuccess else AdminError
    val bg = if (isSuccess) AdminSuccessContainer else AdminErrorContainer
    val icon = if (isSuccess) Icons.Filled.CheckCircle else Icons.Filled.Error
    val outcomeText = DashboardStatusLabels.outcomeLabel(event.outcome)
    val actionText = remember(event.action) { DashboardStatusLabels.actionLabel(event.action) }
    val entityText = remember(event.entityType) { DashboardStatusLabels.entityTypeLabel(event.entityType) }
    val actorText = remember(event.actorType, event.actorId) {
        DashboardStatusLabels.actorLabel(event.actorType, event.actorId)
    }
    val sanitizedReason = remember(event.reason) { SafeAuditMetadataFormatter.sanitizeText(event.reason) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_recent_audit_${event.eventId}"),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = outcomeText,
            tint = fg,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = actionText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append(entityText)
                    if (!event.entityId.isNullOrBlank()) {
                        append(" • ")
                        append(event.entityId)
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(id = R.string.dashboard_audit_actor, actorText),
                style = MaterialTheme.typography.bodySmall,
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
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = formatDashboardEpoch(event.occurredAt),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = MaterialTheme.shapes.small,
                color = bg,
            ) {
                Text(
                    text = outcomeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAccessSection(
    onOpenQrScanner: (() -> Unit)?,
    onOpenProducts: (() -> Unit)?,
    onOpenTenants: (() -> Unit)?,
    onOpenDevices: (() -> Unit)?,
) {
    val hasLinks = onOpenProducts != null ||
        onOpenTenants != null ||
        onOpenDevices != null ||
        onOpenQrScanner != null
    if (!hasLinks) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Text(stringResource(id = R.string.dashboard_nav_qr_scanner))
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
}

@Composable
private fun buildLicenseRows(summary: DashboardSummary): List<StatusCountRow> = listOf(
    StatusCountRow("ISSUED", summary.licensesByStatus.issued, AdminInfoContainer, AdminInfo, Icons.Filled.Info, "dashboard_license_issued"),
    StatusCountRow("ACTIVE", summary.licensesByStatus.active, AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle, "dashboard_license_active"),
    StatusCountRow("SUSPENDED", summary.licensesByStatus.suspended, AdminWarningContainer, AdminWarning, Icons.Filled.PauseCircle, "dashboard_license_suspended"),
    StatusCountRow("REVOKED", summary.licensesByStatus.revoked, AdminErrorContainer, AdminError, Icons.Filled.Block, "dashboard_license_revoked"),
    StatusCountRow("SUPERSEDED", summary.licensesByStatus.superseded, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Filled.SwapHoriz, "dashboard_license_superseded"),
)

@Composable
private fun buildSubscriptionRows(summary: DashboardSummary): List<StatusCountRow> = listOf(
    StatusCountRow("ACTIVE", summary.subscriptionsByStatus.active, AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle, "dashboard_sub_active"),
    StatusCountRow("GRACE", summary.subscriptionsByStatus.grace, AdminWarningContainer, AdminWarning, Icons.Filled.Schedule, "dashboard_sub_grace"),
    StatusCountRow("EXPIRED", summary.subscriptionsByStatus.expired, AdminErrorContainer, AdminError, Icons.Filled.Error, "dashboard_sub_expired"),
    StatusCountRow("TRIAL", summary.subscriptionsByStatus.trial, AdminInfoContainer, AdminInfo, Icons.Filled.Info, "dashboard_sub_trial"),
    StatusCountRow("PENDING", summary.subscriptionsByStatus.pending, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Filled.HourglassEmpty, "dashboard_sub_pending"),
    StatusCountRow("SUSPENDED", summary.subscriptionsByStatus.suspended, AdminWarningContainer, AdminWarning, Icons.Filled.PauseCircle, "dashboard_sub_suspended"),
    StatusCountRow("CANCELLED", summary.subscriptionsByStatus.cancelled, AdminErrorContainer, AdminError, Icons.Filled.Cancel, "dashboard_sub_cancelled"),
)

@Composable
private fun buildPaymentRows(summary: DashboardSummary): List<StatusCountRow> = listOf(
    StatusCountRow("RECORDED", summary.paymentsByStatus.recorded, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Filled.Info, "dashboard_pay_recorded"),
    StatusCountRow("PENDING_VERIFICATION", summary.paymentsByStatus.pendingVerification, AdminWarningContainer, AdminWarning, Icons.Filled.HourglassEmpty, "dashboard_pay_pending"),
    StatusCountRow("VERIFIED", summary.paymentsByStatus.verified, AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle, "dashboard_pay_verified"),
    StatusCountRow("REJECTED", summary.paymentsByStatus.rejected, AdminErrorContainer, AdminError, Icons.Filled.Cancel, "dashboard_pay_rejected"),
    StatusCountRow("VOIDED", summary.paymentsByStatus.voided, AdminErrorContainer, AdminError, Icons.Filled.Block, "dashboard_pay_voided"),
)

@Composable
private fun buildCreditRows(summary: DashboardSummary): List<StatusCountRow> = listOf(
    StatusCountRow("ACTIVE", summary.creditLotsByStatus.active, AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle, "dashboard_credit_active"),
    StatusCountRow("EXHAUSTED", summary.creditLotsByStatus.exhausted, AdminWarningContainer, AdminWarning, Icons.Filled.Warning, "dashboard_credit_exhausted"),
    StatusCountRow("EXPIRED", summary.creditLotsByStatus.expired, AdminErrorContainer, AdminError, Icons.Filled.Schedule, "dashboard_credit_expired"),
    StatusCountRow("REVOKED", summary.creditLotsByStatus.revoked, AdminErrorContainer, AdminError, Icons.Filled.Block, "dashboard_credit_revoked"),
)

private fun DashboardSummary.isAllEmpty(): Boolean =
    totalProducts == 0 &&
        totalTenants == 0 &&
        totalDevices == 0 &&
        licensesByStatus.total == 0 &&
        subscriptionsByStatus.total == 0 &&
        paymentsByStatus.total == 0 &&
        creditLotsByStatus.total == 0 &&
        totalAuditEvents == 0 &&
        recentAuditEvents.isEmpty()

private fun formatDashboardEpoch(epochMs: Long): String {
    if (epochMs <= 0L) return "-"
    return SimpleDateFormat("dd MMM HH:mm", Locale.forLanguageTag("id-ID")).format(Date(epochMs))
}
