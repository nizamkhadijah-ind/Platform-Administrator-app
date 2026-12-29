package com.sumberbarokah.adminapp.feature.licenses

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import com.sumberbarokah.adminapp.domain.model.IssuanceRequest
import com.sumberbarokah.adminapp.domain.model.IssuanceRequestStatus
import com.sumberbarokah.adminapp.domain.model.LicenseRecord
import com.sumberbarokah.adminapp.domain.model.LicenseStatus
import com.sumberbarokah.adminapp.domain.usecase.audit.SafeAuditMetadataFormatter
import com.sumberbarokah.adminapp.domain.usecase.license.LicenseModerationAction
import com.sumberbarokah.adminapp.core.ui.ModuleStatusSummaryStrip
import com.sumberbarokah.adminapp.core.ui.licenseStatusSummaryItems
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LicensesScreen(
    viewModel: LicensesViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LicensesScreenContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onLockApp = onLockApp,
        onRetryLoad = viewModel::retryLoad,
        onSearchChange = viewModel::updateSearchQuery,
        onStatusFilterChange = viewModel::updateStatusFilter,
        onProductFilterChange = viewModel::updateProductFilter,
        onClearFilters = viewModel::clearAllFilters,
        onSelectLicense = viewModel::selectLicense,
        onClearSelection = viewModel::clearSelection,
        onOpenAction = viewModel::openActionDialog,
        onActionReasonChange = viewModel::updateActionReason,
        onConfirmActionWithPin = viewModel::confirmActionWithPin,
        onDismissActionDialog = viewModel::dismissActionDialog,
        onClearFeedback = viewModel::clearFeedback,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreenContent(
    state: LicensesUiState,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    onRetryLoad: () -> Unit,
    onSearchChange: (String) -> Unit,
    onStatusFilterChange: (LicenseStatus?) -> Unit,
    onProductFilterChange: (String?) -> Unit,
    onClearFilters: () -> Unit,
    onSelectLicense: (String) -> Unit,
    onClearSelection: () -> Unit,
    onOpenAction: (LicenseRecord, LicenseModerationAction) -> Unit,
    onActionReasonChange: (String) -> Unit,
    onConfirmActionWithPin: (String) -> Unit,
    onDismissActionDialog: () -> Unit,
    onClearFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.feedbackMessage) {
        val message = state.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        onClearFeedback()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("licenses_screen"),
    ) {
        val isExpanded = maxWidth >= 840.dp
        val selectedLicense = state.selectedLicense

        BackHandler(enabled = !isExpanded && selectedLicense != null) {
            onClearSelection()
        }

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (!isExpanded && selectedLicense != null) {
                                stringResource(id = R.string.licenses_detail_title)
                            } else {
                                stringResource(id = R.string.licenses_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (!isExpanded && selectedLicense != null) {
                                    onClearSelection()
                                } else {
                                    onNavigateBack()
                                }
                            },
                            modifier = Modifier.testTag("licenses_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_licenses_back),
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onLockApp,
                            modifier = Modifier.testTag("licenses_lock_button"),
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
                            .testTag("licenses_loading_state"),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                state.loadError != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp)
                            .testTag("licenses_error_state"),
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
                                text = state.loadError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Button(
                                onClick = onRetryLoad,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("licenses_retry_button"),
                            ) {
                                Text(stringResource(id = R.string.licenses_retry_button))
                            }
                        }
                    }
                }
                isExpanded -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        LicensesListPane(
                            state = state,
                            onSearchChange = onSearchChange,
                            onStatusFilterChange = onStatusFilterChange,
                            onProductFilterChange = onProductFilterChange,
                            onClearFilters = onClearFilters,
                            onSelectLicense = onSelectLicense,
                            modifier = Modifier
                                .weight(0.45f)
                                .fillMaxHeight(),
                        )
                        HorizontalDivider(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(1.dp),
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.55f)
                                .fillMaxHeight(),
                        ) {
                            if (selectedLicense != null) {
                                LicenseDetailPane(
                                    license = selectedLicense,
                                    relatedIssuanceRequests = state.relatedIssuanceRequestsFor(selectedLicense),
                                    onSuspendClick = {
                                        onOpenAction(selectedLicense, LicenseModerationAction.SUSPEND)
                                    },
                                    onRevokeClick = {
                                        onOpenAction(selectedLicense, LicenseModerationAction.REVOKE)
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(id = R.string.licenses_select_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                selectedLicense != null -> {
                    LicenseDetailPane(
                        license = selectedLicense,
                        relatedIssuanceRequests = state.relatedIssuanceRequestsFor(selectedLicense),
                        onSuspendClick = {
                            onOpenAction(selectedLicense, LicenseModerationAction.SUSPEND)
                        },
                        onRevokeClick = {
                            onOpenAction(selectedLicense, LicenseModerationAction.REVOKE)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        LicensesListPane(
                            state = state,
                            onSearchChange = onSearchChange,
                            onStatusFilterChange = onStatusFilterChange,
                            onProductFilterChange = onProductFilterChange,
                            onClearFilters = onClearFilters,
                            onSelectLicense = onSelectLicense,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 640.dp),
                        )
                    }
                }
            }
        }
    }

    val dialogState = state.actionDialogState
    if (dialogState != null) {
        LicenseModerationConfirmDialog(
            dialogState = dialogState,
            isSubmitting = state.isSubmitting,
            onReasonChange = onActionReasonChange,
            onConfirm = onConfirmActionWithPin,
            onDismiss = onDismissActionDialog,
        )
    }
}

@Composable
private fun LicensesListPane(
    state: LicensesUiState,
    onSearchChange: (String) -> Unit,
    onStatusFilterChange: (LicenseStatus?) -> Unit,
    onProductFilterChange: (String?) -> Unit,
    onClearFilters: () -> Unit,
    onSelectLicense: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModuleStatusSummaryStrip(
                totalCount = state.allLicenses.size,
                items = licenseStatusSummaryItems(state.allLicenses.map { it.status }),
                testTag = "licenses_status_summary_card",
            )

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(stringResource(id = R.string.licenses_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchChange("") },
                            modifier = Modifier.testTag("licenses_search_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = stringResource(id = R.string.licenses_clear_search_cd),
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("licenses_search_input"),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.statusFilter == null,
                    onClick = { onStatusFilterChange(null) },
                    label = { Text(stringResource(id = R.string.licenses_filter_all)) },
                    modifier = Modifier.testTag("licenses_filter_status_all"),
                )
                LicenseStatus.entries.forEach { status ->
                    FilterChip(
                        selected = state.statusFilter == status,
                        onClick = {
                            onStatusFilterChange(if (state.statusFilter == status) null else status)
                        },
                        label = { Text(status.name) },
                        modifier = Modifier.testTag("licenses_filter_status_${status.name.lowercase()}"),
                    )
                }
            }

            if (state.availableProductIds.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.productFilter == null,
                        onClick = { onProductFilterChange(null) },
                        label = { Text(stringResource(id = R.string.licenses_filter_all_products)) },
                        modifier = Modifier.testTag("licenses_filter_product_all"),
                    )
                    state.availableProductIds.forEach { productId ->
                        FilterChip(
                            selected = state.productFilter == productId,
                            onClick = {
                                onProductFilterChange(if (state.productFilter == productId) null else productId)
                            },
                            label = { Text(productId) },
                            modifier = Modifier.testTag("licenses_filter_product_$productId"),
                        )
                    }
                }
            }
        }

        val items = state.filteredLicenses
        when {
            state.allLicenses.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .testTag("licenses_empty_state"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.licenses_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(id = R.string.licenses_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .testTag("licenses_filtered_empty_state"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.licenses_filtered_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (state.hasActiveFilters) {
                            OutlinedButton(
                                onClick = onClearFilters,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("licenses_clear_filters_button"),
                            ) {
                                Text(stringResource(id = R.string.licenses_clear_filters_button))
                            }
                        }
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("licenses_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { license ->
                        LicenseListCard(
                            license = license,
                            selected = license.id == state.selectedLicenseInternalId,
                            onClick = { onSelectLicense(license.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LicenseListCard(
    license: LicenseRecord,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val border = if (selected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    }
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = border,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("license_card_${license.licenseId}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = license.licenseId,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                LicenseStatusBadge(status = license.status)
            }

            Text(
                text = "${license.productId} • ${license.tenantId}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(id = R.string.licenses_seq_short, license.licenseSequence),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(id = R.string.licenses_expiry_short, formatEpoch(license.validUntil)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LicenseDetailPane(
    license: LicenseRecord,
    relatedIssuanceRequests: List<IssuanceRequest>,
    onSuspendClick: () -> Unit,
    onRevokeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entitlementEntries = remember(license.entitlementSnapshotJson) {
        SafeAuditMetadataFormatter.parseKeyValueEntries(license.entitlementSnapshotJson)
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("license_detail_pane"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = R.string.licenses_label_license_id),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = license.licenseId,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("license_detail_id"),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    LicenseStatusBadge(status = license.status)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                DetailFieldRow(stringResource(id = R.string.licenses_label_product), license.productId)
                DetailFieldRow(stringResource(id = R.string.licenses_label_tenant), license.tenantId)
                DetailFieldRow(stringResource(id = R.string.licenses_label_device_binding), license.deviceIdRef, monospace = true)
                DetailFieldRow(stringResource(id = R.string.licenses_label_sequence), license.licenseSequence.toString(), monospace = true)
                DetailFieldRow(stringResource(id = R.string.licenses_label_issued_at), formatEpoch(license.issuedAt))
                DetailFieldRow(stringResource(id = R.string.licenses_label_valid_from), formatEpoch(license.validFrom))
                DetailFieldRow(stringResource(id = R.string.licenses_label_valid_until), formatEpoch(license.validUntil))
                DetailFieldRow(stringResource(id = R.string.licenses_label_key_id), license.keyId, monospace = true)
                DetailFieldRow(
                    stringResource(id = R.string.licenses_label_contract_schema),
                    "${license.contractVersion} (schema v${license.schemaVersion})",
                )
                DetailFieldRow(
                    stringResource(id = R.string.licenses_label_payload_digest),
                    license.payloadDigest,
                    monospace = true,
                )
                if (!license.subscriptionIdRef.isNullOrBlank()) {
                    DetailFieldRow(stringResource(id = R.string.licenses_label_subscription_ref), license.subscriptionIdRef, monospace = true)
                }
                if (!license.planIdRef.isNullOrBlank()) {
                    DetailFieldRow(stringResource(id = R.string.licenses_label_plan_ref), license.planIdRef, monospace = true)
                }
            }
        }

        // Device != License policy reminder
        Surface(
            shape = MaterialTheme.shapes.small,
            color = AdminInfoContainer,
            border = BorderStroke(1.dp, AdminInfo.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("license_device_separation_note"),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = AdminInfo,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.licenses_device_separation_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // Moderation actions
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.licenses_actions_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(id = R.string.licenses_reauth_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (license.canSuspend() || license.canRevoke()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (license.canSuspend()) {
                            OutlinedButton(
                                onClick = onSuspendClick,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AdminWarning),
                                border = BorderStroke(1.dp, AdminWarning),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("license_suspend_button"),
                            ) {
                                Text(stringResource(id = R.string.licenses_suspend_button))
                            }
                        }
                        if (license.canRevoke()) {
                            Button(
                                onClick = onRevokeClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AdminError,
                                    contentColor = Color.White,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("license_revoke_button"),
                            ) {
                                Text(stringResource(id = R.string.licenses_revoke_button))
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(id = R.string.licenses_final_status_note, license.status.name),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("license_final_status_note"),
                    )
                }
            }
        }

        // Entitlement snapshot (read-only)
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("license_entitlement_card"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.licenses_entitlement_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (entitlementEntries.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.licenses_entitlement_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    entitlementEntries.forEach { (key, value) ->
                        DetailFieldRow(label = key, value = value, monospace = true)
                    }
                }
            }
        }

        // Read-only issuance history
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("license_issuance_history_card"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(id = R.string.licenses_issuance_history_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = stringResource(id = R.string.licenses_issuance_readonly_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (relatedIssuanceRequests.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.licenses_issuance_history_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    relatedIssuanceRequests.forEachIndexed { idx, req ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        }
                        IssuanceHistoryRow(req)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun IssuanceHistoryRow(request: IssuanceRequest) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("issuance_history_row_${request.requestId}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = request.requestId,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            val (bg, fg) = when (request.status) {
                IssuanceRequestStatus.ISSUED -> AdminSuccessContainer to AdminSuccess
                IssuanceRequestStatus.APPROVED -> AdminInfoContainer to AdminInfo
                IssuanceRequestStatus.RECEIVED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                IssuanceRequestStatus.EXPIRED -> AdminWarningContainer to AdminWarning
                IssuanceRequestStatus.REJECTED -> AdminErrorContainer to AdminError
            }
            Surface(shape = MaterialTheme.shapes.small, color = bg) {
                Text(
                    text = request.status.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = "${stringResource(id = R.string.licenses_issuance_received_prefix)} ${formatEpoch(request.receivedAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "${stringResource(id = R.string.licenses_issuance_contract_prefix)} ${request.contractVersion}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!request.rejectionCode.isNullOrBlank()) {
            Text(
                text = "${stringResource(id = R.string.licenses_issuance_rejection_prefix)} ${request.rejectionCode}",
                style = MaterialTheme.typography.bodySmall,
                color = AdminError,
            )
        }
    }
}

@Composable
private fun LicenseModerationConfirmDialog(
    dialogState: LicenseActionDialogState,
    isSubmitting: Boolean,
    onReasonChange: (String) -> Unit,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pinText by remember(dialogState.license.id, dialogState.action) { mutableStateOf("") }
    val isRevoke = dialogState.action == LicenseModerationAction.REVOKE
    val titleRes = if (isRevoke) R.string.licenses_dialog_revoke_title else R.string.licenses_dialog_suspend_title
    val warningRes = if (isRevoke) R.string.licenses_dialog_revoke_warning else R.string.licenses_dialog_suspend_warning
    val confirmRes = if (isRevoke) R.string.licenses_dialog_confirm_revoke else R.string.licenses_dialog_confirm_suspend

    AlertDialog(
        onDismissRequest = {
            if (!isSubmitting) {
                pinText = ""
                onDismiss()
            }
        },
        title = {
            Text(
                text = stringResource(id = titleRes),
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (isRevoke) AdminErrorContainer else AdminWarningContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(id = warningRes, dialogState.license.licenseId),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isRevoke) AdminError else AdminWarning,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                OutlinedTextField(
                    value = dialogState.reason,
                    onValueChange = onReasonChange,
                    label = { Text(stringResource(id = R.string.licenses_field_reason_required)) },
                    enabled = !isSubmitting,
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("license_action_reason_input"),
                )

                OutlinedTextField(
                    value = pinText,
                    onValueChange = { pinText = it },
                    label = { Text(stringResource(id = R.string.licenses_field_admin_pin)) },
                    enabled = !isSubmitting,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("license_action_pin_input"),
                )

                if (!dialogState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = dialogState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = AdminError,
                        modifier = Modifier.testTag("license_action_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val submitted = pinText
                    pinText = ""
                    onConfirm(submitted)
                },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRevoke) AdminError else AdminWarning,
                    contentColor = Color.White,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("license_action_confirm_button"),
            ) {
                Text(stringResource(id = confirmRes))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    pinText = ""
                    onDismiss()
                },
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("license_action_cancel_button"),
            ) {
                Text(stringResource(id = R.string.licenses_cancel_button))
            }
        },
    )
}

@Composable
private fun LicenseStatusBadge(status: LicenseStatus) {
    val (bg, fg, icon) = licenseStatusVisuals(status)
    Surface(shape = MaterialTheme.shapes.small, color = bg) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = status.name,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun licenseStatusVisuals(status: LicenseStatus): Triple<Color, Color, ImageVector> = when (status) {
    LicenseStatus.ACTIVE, LicenseStatus.ISSUED ->
        Triple(AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle)
    LicenseStatus.SUSPENDED ->
        Triple(AdminWarningContainer, AdminWarning, Icons.Filled.PauseCircle)
    LicenseStatus.REVOKED ->
        Triple(AdminErrorContainer, AdminError, Icons.Filled.Block)
    LicenseStatus.SUPERSEDED ->
        Triple(AdminInfoContainer, AdminInfo, Icons.Filled.History)
}

@Composable
private fun DetailFieldRow(
    label: String,
    value: String,
    monospace: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatEpoch(epochMs: Long): String {
    if (epochMs <= 0L) return "-"
    return SimpleDateFormat("dd MMM yyyy HH:mm", Locale.forLanguageTag("id-ID")).format(Date(epochMs))
}
