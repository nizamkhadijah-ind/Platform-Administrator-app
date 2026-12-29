package com.sumberbarokah.adminapp.feature.credits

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Token
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.core.ui.ModuleStatusSummaryStrip
import com.sumberbarokah.adminapp.core.ui.creditStatusSummaryItems
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.feature.plans.CommercialFormatters

@Composable
fun CreditsScreen(
    viewModel: CreditsViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    CreditsScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onLockApp = onLockApp,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onTenantFilterSelected = viewModel::onTenantFilterSelected,
        onStatusFilterSelected = viewModel::onStatusFilterSelected,
        onClearFilters = viewModel::clearFilters,
        onSelectLot = viewModel::selectLot,
        onClearSelection = viewModel::clearSelection,
        onOpenGrant = viewModel::openGrantDialog,
        onDismissGrant = viewModel::dismissGrantDialog,
        onUpdateGrant = viewModel::updateGrantDialog,
        onSubmitGrant = viewModel::submitGrant,
        onOpenConsume = viewModel::openConsumeDialog,
        onDismissConsume = viewModel::dismissConsumeDialog,
        onUpdateConsume = viewModel::updateConsumeDialog,
        onSubmitConsume = viewModel::submitConsumeFefo,
        onOpenAdjust = viewModel::openAdjustDialog,
        onDismissAdjust = viewModel::dismissAdjustDialog,
        onUpdateAdjust = viewModel::updateAdjustDialog,
        onSubmitAdjust = viewModel::submitAdjust,
        onOpenReverse = viewModel::openReverseDialog,
        onDismissReverse = viewModel::dismissReverseDialog,
        onUpdateReverse = viewModel::updateReverseDialog,
        onSubmitReverse = viewModel::submitReverse,
        onEvaluateExpiries = viewModel::evaluateExpiries,
        onClearFeedback = viewModel::clearFeedback,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreditsScreenContent(
    uiState: CreditsUiState,
    onNavigateBack: () -> Unit,
    onLockApp: (() -> Unit)?,
    onSearchQueryChanged: (String) -> Unit,
    onTenantFilterSelected: (String?) -> Unit,
    onStatusFilterSelected: (CreditLotStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onSelectLot: (String) -> Unit,
    onClearSelection: () -> Unit,
    onOpenGrant: () -> Unit,
    onDismissGrant: () -> Unit,
    onUpdateGrant: ((GrantCreditDialogState) -> GrantCreditDialogState) -> Unit,
    onSubmitGrant: () -> Unit,
    onOpenConsume: () -> Unit,
    onDismissConsume: () -> Unit,
    onUpdateConsume: ((ConsumeFefoDialogState) -> ConsumeFefoDialogState) -> Unit,
    onSubmitConsume: () -> Unit,
    onOpenAdjust: (CreditLot, Int) -> Unit,
    onDismissAdjust: () -> Unit,
    onUpdateAdjust: ((AdjustCreditDialogState) -> AdjustCreditDialogState) -> Unit,
    onSubmitAdjust: () -> Unit,
    onOpenReverse: (CreditLot, CreditLedgerEntry, Int) -> Unit,
    onDismissReverse: () -> Unit,
    onUpdateReverse: ((ReverseCreditDialogState) -> ReverseCreditDialogState) -> Unit,
    onSubmitReverse: () -> Unit,
    onEvaluateExpiries: () -> Unit,
    onClearFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(uiState.feedbackMessage) {
        val message = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        onClearFeedback()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp
        val showCompactDetail = !isExpanded && uiState.selectedLotId != null

        BackHandler {
            if (showCompactDetail) {
                onClearSelection()
            } else {
                onNavigateBack()
            }
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("credits_scaffold"),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (showCompactDetail) {
                                uiState.selectedDetail?.lot?.lotId
                                    ?: stringResource(id = R.string.credits_title)
                            } else {
                                stringResource(id = R.string.credits_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (showCompactDetail) onClearSelection() else onNavigateBack()
                            },
                            modifier = Modifier.testTag("credits_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_credits_back),
                            )
                        }
                    },
                    actions = {
                        if (uiState.eligiblePartnerTenants.isNotEmpty()) {
                            IconButton(
                                onClick = onOpenConsume,
                                enabled = !uiState.isSubmitting && !uiState.isEvaluatingExpiry,
                                modifier = Modifier.testTag("credits_consume_fefo_action"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.RemoveCircleOutline,
                                    contentDescription = stringResource(id = R.string.cd_consume_credits_fefo),
                                )
                            }
                        }
                        IconButton(
                            onClick = onEvaluateExpiries,
                            enabled = !uiState.isSubmitting && !uiState.isEvaluatingExpiry,
                            modifier = Modifier.testTag("credits_evaluate_expiry_action"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.EventBusy,
                                contentDescription = stringResource(id = R.string.cd_evaluate_credit_expiry),
                            )
                        }
                        if (onLockApp != null) {
                            IconButton(
                                onClick = onLockApp,
                                modifier = Modifier.testTag("credits_lock_app_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = stringResource(id = R.string.cd_lock_app_now),
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
            },
            floatingActionButton = {
                if (!showCompactDetail && uiState.eligiblePartnerTenants.isNotEmpty()) {
                    ExtendedFloatingActionButton(
                        onClick = onOpenGrant,
                        icon = {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = stringResource(id = R.string.cd_grant_credit_lot),
                            )
                        },
                        text = { Text(text = stringResource(id = R.string.credits_grant_button)) },
                        modifier = Modifier.testTag("grant_credit_fab"),
                    )
                }
            },
        ) { innerPadding ->
            if (isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    CreditListPane(
                        uiState = uiState,
                        onSearchQueryChanged = onSearchQueryChanged,
                        onTenantFilterSelected = onTenantFilterSelected,
                        onStatusFilterSelected = onStatusFilterSelected,
                        onClearFilters = onClearFilters,
                        onSelectLot = onSelectLot,
                        modifier = Modifier.weight(0.46f),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.weight(0.54f),
                    ) {
                        CreditDetailPane(
                            detail = uiState.selectedDetail,
                            isLoading = uiState.isLoadingDetail,
                            errorMessage = uiState.detailError,
                            isSubmitting = uiState.isSubmitting,
                            onOpenAdjust = onOpenAdjust,
                            onOpenReverse = onOpenReverse,
                        )
                    }
                }
            } else if (showCompactDetail) {
                CreditDetailPane(
                    detail = uiState.selectedDetail,
                    isLoading = uiState.isLoadingDetail,
                    errorMessage = uiState.detailError,
                    isSubmitting = uiState.isSubmitting,
                    onOpenAdjust = onOpenAdjust,
                    onOpenReverse = onOpenReverse,
                    modifier = Modifier.padding(innerPadding),
                )
            } else {
                CreditListPane(
                    uiState = uiState,
                    onSearchQueryChanged = onSearchQueryChanged,
                    onTenantFilterSelected = onTenantFilterSelected,
                    onStatusFilterSelected = onStatusFilterSelected,
                    onClearFilters = onClearFilters,
                    onSelectLot = onSelectLot,
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }

    uiState.grantDialog?.let { dialog ->
        GrantCreditLotDialog(
            state = dialog,
            eligiblePartnerTenants = uiState.eligiblePartnerTenants,
            verifiedPayments = uiState.verifiedPayments,
            isSubmitting = uiState.isSubmitting,
            onUpdate = onUpdateGrant,
            onConfirm = onSubmitGrant,
            onDismiss = onDismissGrant,
        )
    }

    uiState.consumeDialog?.let { dialog ->
        ConsumeCreditsFefoDialog(
            state = dialog,
            eligiblePartnerTenants = uiState.eligiblePartnerTenants,
            isSubmitting = uiState.isSubmitting,
            onUpdate = onUpdateConsume,
            onConfirm = onSubmitConsume,
            onDismiss = onDismissConsume,
        )
    }

    uiState.adjustDialog?.let { dialog ->
        AdjustCreditDialog(
            state = dialog,
            isSubmitting = uiState.isSubmitting,
            onUpdate = onUpdateAdjust,
            onConfirm = onSubmitAdjust,
            onDismiss = onDismissAdjust,
        )
    }

    uiState.reverseDialog?.let { dialog ->
        ReverseCreditDialog(
            state = dialog,
            isSubmitting = uiState.isSubmitting,
            onUpdate = onUpdateReverse,
            onConfirm = onSubmitReverse,
            onDismiss = onDismissReverse,
        )
    }
}

@Composable
private fun CreditListPane(
    uiState: CreditsUiState,
    onSearchQueryChanged: (String) -> Unit,
    onTenantFilterSelected: (String?) -> Unit,
    onStatusFilterSelected: (CreditLotStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onSelectLot: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LaundryReconciliationBlockedBanner()

        Text(
            text = stringResource(id = R.string.credits_separation_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("credits_separation_note"),
        )

        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchQueryChanged,
            singleLine = true,
            leadingIcon = { Icon(imageVector = Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChanged("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Clear,
                            contentDescription = stringResource(id = R.string.cd_clear_search),
                        )
                    }
                }
            },
            placeholder = { Text(stringResource(id = R.string.credits_search_hint)) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("credits_search_input"),
        )

        if (uiState.eligiblePartnerTenants.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                uiState.eligiblePartnerTenants.forEach { tenant ->
                    FilterChip(
                        selected = uiState.selectedTenantFilter == tenant.tenantId,
                        onClick = { onTenantFilterSelected(tenant.tenantId) },
                        label = { Text(tenant.displayName) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("credits_tenant_filter_${tenant.tenantId}"),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CreditLotStatus.entries.forEach { status ->
                FilterChip(
                    selected = uiState.selectedStatusFilter == status,
                    onClick = { onStatusFilterSelected(status) },
                    label = { Text(status.name) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("credits_status_filter_${status.name.lowercase()}"),
                )
            }
        }

        when {
            uiState.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.testTag("credits_loading"))
                }
            }
            uiState.listError != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = uiState.listError,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("credits_list_error"),
                    )
                }
            }
            uiState.allLots.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Token,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.credits_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.testTag("credits_empty_state"),
                        )
                        Text(
                            text = if (uiState.eligiblePartnerTenants.isEmpty()) {
                                stringResource(id = R.string.credits_no_partner_tenants)
                            } else {
                                stringResource(id = R.string.credits_empty_body)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ModuleStatusSummaryStrip(
                            totalCount = uiState.allLots.size,
                            items = creditStatusSummaryItems(uiState.allLots.map { it.lot.status }),
                            testTag = "credits_status_summary_card",
                        )
                    }
                }
            }
            uiState.filteredLots.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.credits_filtered_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.testTag("credits_filtered_empty_state"),
                        )
                        if (uiState.hasActiveFilters) {
                            OutlinedButton(
                                onClick = onClearFilters,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(text = stringResource(id = R.string.credits_clear_filters_button))
                            }
                        }
                        ModuleStatusSummaryStrip(
                            totalCount = uiState.allLots.size,
                            items = creditStatusSummaryItems(uiState.allLots.map { it.lot.status }),
                            testTag = "credits_status_summary_card",
                        )
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "credits_status_summary") {
                        ModuleStatusSummaryStrip(
                            totalCount = uiState.allLots.size,
                            items = creditStatusSummaryItems(uiState.allLots.map { it.lot.status }),
                            testTag = "credits_status_summary_card",
                        )
                    }
                    items(uiState.filteredLots, key = { it.lot.id }) { summary ->
                        val isSelected = summary.lot.id == uiState.selectedLotId
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            ),
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectLot(summary.lot.id) }
                                .testTag("credit_lot_card_${summary.lot.lotId}"),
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
                                        text = summary.lot.lotId,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    CreditLotStatusBadge(status = summary.lot.status)
                                }
                                Text(
                                    text = "${summary.tenantDisplayName} (${summary.lot.tenantId})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(
                                            id = R.string.credits_lot_balance_ratio,
                                            summary.remainingBalance,
                                            summary.lot.grantedQuantity,
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(
                                            id = R.string.credits_expires_short_format,
                                            CommercialFormatters.formatEpochLocal(summary.lot.expiresAt),
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (summary.isExpiredByClock) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
