package com.sumberbarokah.adminapp.feature.plans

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.PlanStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlansScreen(
    viewModel: PlansViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: (() -> Unit)? = null,
    onOpenSubscriptions: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.feedbackMessage) {
        val message = uiState.feedbackMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearFeedback()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp
        val showingCompactDetail = !isExpanded && uiState.selectedPlanId != null

        BackHandler {
            if (showingCompactDetail) {
                viewModel.clearSelection()
            } else {
                onNavigateBack()
            }
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("plans_screen_scaffold"),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (!showingCompactDetail) {
                    FloatingActionButton(
                        onClick = viewModel::openCreatePlanDialog,
                        modifier = Modifier.testTag("plans_add_fab"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = stringResource(id = R.string.cd_add_plan),
                        )
                    }
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (showingCompactDetail) {
                                stringResource(id = R.string.plans_detail_title)
                            } else {
                                stringResource(id = R.string.plans_screen_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (showingCompactDetail) viewModel.clearSelection() else onNavigateBack()
                            },
                            modifier = Modifier.testTag("plans_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_navigate_back),
                            )
                        }
                    },
                    actions = {
                        if (onOpenSubscriptions != null) {
                            TextButton(
                                onClick = onOpenSubscriptions,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("plans_open_subscriptions_button"),
                            ) {
                                Text(stringResource(id = R.string.subscriptions_short_button))
                            }
                        }
                        if (onLockApp != null) {
                            IconButton(
                                onClick = onLockApp,
                                modifier = Modifier.testTag("plans_lock_app_button"),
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
        ) { innerPadding ->
            if (isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    PlanListPane(
                        uiState = uiState,
                        onSearchChange = viewModel::updateSearchQuery,
                        onProductFilterChange = viewModel::updateProductFilter,
                        onStatusFilterChange = viewModel::updateStatusFilter,
                        onClearFilters = viewModel::clearAllFilters,
                        onRetry = viewModel::retryLoad,
                        onSelectPlan = viewModel::selectPlan,
                        onCreatePlan = viewModel::openCreatePlanDialog,
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight(),
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outline)
                    PlanDetailPane(
                        detail = uiState.selectedDetail,
                        isLoading = uiState.isDetailLoading,
                        errorMessage = uiState.detailError,
                        isSubmitting = uiState.isSubmitting,
                        onRetry = viewModel::refreshSelectedDetail,
                        onEditPlan = viewModel::openEditPlanDialog,
                        onRequestStatusChange = viewModel::requestPlanStatusChange,
                        onRequestDeleteUnused = viewModel::requestDeleteUnusedPlan,
                        onAddEntitlement = viewModel::openAddEntitlementDialog,
                        onEditEntitlement = viewModel::openEditEntitlementDialog,
                        onRemoveEntitlement = viewModel::requestRemoveEntitlement,
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight(),
                    )
                }
            } else if (showingCompactDetail) {
                PlanDetailPane(
                    detail = uiState.selectedDetail,
                    isLoading = uiState.isDetailLoading,
                    errorMessage = uiState.detailError,
                    isSubmitting = uiState.isSubmitting,
                    onRetry = viewModel::refreshSelectedDetail,
                    onEditPlan = viewModel::openEditPlanDialog,
                    onRequestStatusChange = viewModel::requestPlanStatusChange,
                    onRequestDeleteUnused = viewModel::requestDeleteUnusedPlan,
                    onAddEntitlement = viewModel::openAddEntitlementDialog,
                    onEditEntitlement = viewModel::openEditEntitlementDialog,
                    onRemoveEntitlement = viewModel::requestRemoveEntitlement,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            } else {
                PlanListPane(
                    uiState = uiState,
                    onSearchChange = viewModel::updateSearchQuery,
                    onProductFilterChange = viewModel::updateProductFilter,
                    onStatusFilterChange = viewModel::updateStatusFilter,
                    onClearFilters = viewModel::clearAllFilters,
                    onRetry = viewModel::retryLoad,
                    onSelectPlan = viewModel::selectPlan,
                    onCreatePlan = viewModel::openCreatePlanDialog,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
        }
    }

    uiState.planFormState?.let { form ->
        PlanFormDialog(
            state = form,
            products = uiState.products,
            isSubmitting = uiState.isSubmitting,
            onUpdate = viewModel::updatePlanForm,
            onConfirm = viewModel::submitPlanForm,
            onDismiss = viewModel::dismissPlanForm,
        )
    }

    uiState.entitlementFormState?.let { form ->
        EntitlementFormDialog(
            state = form,
            isSubmitting = uiState.isSubmitting,
            onUpdate = viewModel::updateEntitlementForm,
            onConfirm = viewModel::submitEntitlementForm,
            onDismiss = viewModel::dismissEntitlementForm,
        )
    }

    uiState.confirmDialogState?.let { confirm ->
        PlanConfirmDialog(
            state = confirm,
            isSubmitting = uiState.isSubmitting,
            onReasonChange = viewModel::updateConfirmReason,
            onConfirm = viewModel::confirmDialogAction,
            onDismiss = viewModel::dismissConfirmDialog,
        )
    }
}

@Composable
private fun PlanListPane(
    uiState: PlansUiState,
    onSearchChange: (String) -> Unit,
    onProductFilterChange: (String?) -> Unit,
    onStatusFilterChange: (PlanStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onSelectPlan: (String) -> Unit,
    onCreatePlan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                label = { Text(stringResource(id = R.string.plans_search_label)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Outlined.Clear,
                                contentDescription = stringResource(id = R.string.cd_clear_search),
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("plans_search_input"),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = uiState.selectedProductFilter == null,
                    onClick = { onProductFilterChange(null) },
                    label = { Text(stringResource(id = R.string.products_filter_all)) },
                )
                uiState.products.forEach { product ->
                    FilterChip(
                        selected = uiState.selectedProductFilter == product.productId,
                        onClick = {
                            onProductFilterChange(
                                if (uiState.selectedProductFilter == product.productId) null else product.productId,
                            )
                        },
                        label = { Text(product.productId) },
                    )
                }
                PlanStatus.entries.forEach { status ->
                    FilterChip(
                        selected = uiState.selectedStatusFilter == status,
                        onClick = {
                            onStatusFilterChange(if (uiState.selectedStatusFilter == status) null else status)
                        },
                        label = { Text(status.name) },
                    )
                }
            }
        }

        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("plans_loading_state"),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            }
            uiState.listError != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .testTag("plans_error_state"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = stringResource(id = R.string.cd_warning_icon),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = uiState.listError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(id = R.string.action_retry))
                    }
                }
            }
            uiState.filteredPlans.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .testTag("plans_empty_state"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Layers,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = stringResource(
                            id = if (uiState.hasActiveFilter) {
                                R.string.plans_empty_filtered_title
                            } else {
                                R.string.plans_empty_title
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Text(
                        text = stringResource(
                            id = if (uiState.hasActiveFilter) {
                                R.string.plans_empty_filtered_body
                            } else {
                                R.string.plans_empty_body
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    if (uiState.hasActiveFilter) {
                        TextButton(
                            onClick = onClearFilters,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(id = R.string.tenants_filter_reset))
                        }
                    } else {
                        Button(
                            onClick = onCreatePlan,
                            modifier = Modifier
                                .padding(top = 12.dp)
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(id = R.string.plan_action_create))
                        }
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("plans_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(uiState.filteredPlans, key = { it.id }) { plan ->
                        PlanListItemCard(
                            plan = plan,
                            selected = plan.id == uiState.selectedPlanId,
                            onClick = { onSelectPlan(plan.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanListItemCard(
    plan: Plan,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("plan_item_${plan.planId}"),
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
                    text = plan.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                PlanStatusBadge(status = plan.status)
            }
            Text(
                text = "${plan.planId} • ${plan.productId}",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlanTypeBadge(planType = plan.planType)
                Text(
                    text = CommercialFormatters.formatMoney(plan.priceAmount, plan.currency),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
