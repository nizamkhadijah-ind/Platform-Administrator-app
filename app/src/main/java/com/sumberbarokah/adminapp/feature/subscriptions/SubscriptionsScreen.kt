package com.sumberbarokah.adminapp.feature.subscriptions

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
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Schedule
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
import androidx.compose.material3.Surface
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
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.domain.model.Plan
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.core.ui.ModuleStatusSummaryStrip
import com.sumberbarokah.adminapp.core.ui.subscriptionStatusSummaryItems
import com.sumberbarokah.adminapp.domain.model.SubscriptionStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.feature.plans.CommercialFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    viewModel: SubscriptionsViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: (() -> Unit)? = null,
    onOpenPlans: (() -> Unit)? = null,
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
        val showingCompactDetail = !isExpanded && uiState.selectedSubscriptionId != null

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
                .testTag("subscriptions_screen_scaffold"),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (!showingCompactDetail) {
                    FloatingActionButton(
                        onClick = viewModel::openActivateDialog,
                        modifier = Modifier.testTag("subscriptions_add_fab"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = stringResource(id = R.string.cd_activate_subscription),
                        )
                    }
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (showingCompactDetail) {
                                stringResource(id = R.string.subscriptions_detail_title)
                            } else {
                                stringResource(id = R.string.subscriptions_screen_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (showingCompactDetail) viewModel.clearSelection() else onNavigateBack()
                            },
                            modifier = Modifier.testTag("subscriptions_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_navigate_back),
                            )
                        }
                    },
                    actions = {
                        if (onOpenPlans != null) {
                            TextButton(
                                onClick = onOpenPlans,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("subscriptions_open_plans_button"),
                            ) {
                                Text(stringResource(id = R.string.plans_short_button))
                            }
                        }
                        if (onLockApp != null) {
                            IconButton(
                                onClick = onLockApp,
                                modifier = Modifier.testTag("subscriptions_lock_app_button"),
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
                    SubscriptionListPane(
                        uiState = uiState,
                        onSearchChange = viewModel::updateSearchQuery,
                        onProductFilterChange = viewModel::updateProductFilter,
                        onStatusFilterChange = viewModel::updateStatusFilter,
                        onClearFilters = viewModel::clearAllFilters,
                        onRetry = viewModel::retryLoad,
                        onSelectSubscription = viewModel::selectSubscription,
                        onOpenActivate = viewModel::openActivateDialog,
                        onEvaluateStatuses = viewModel::evaluateTimeBasedStatuses,
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight(),
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outline)
                    SubscriptionDetailPane(
                        detail = uiState.selectedDetail,
                        isLoading = uiState.isDetailLoading,
                        errorMessage = uiState.detailError,
                        isSubmitting = uiState.isSubmitting,
                        onRetry = viewModel::refreshSelectedDetail,
                        onOpenRenew = viewModel::openRenewDialog,
                        onOpenChangePlan = viewModel::openChangePlanDialog,
                        onRequestTransition = viewModel::openTransitionDialog,
                        modifier = Modifier
                            .weight(0.56f)
                            .fillMaxHeight(),
                    )
                }
            } else if (showingCompactDetail) {
                SubscriptionDetailPane(
                    detail = uiState.selectedDetail,
                    isLoading = uiState.isDetailLoading,
                    errorMessage = uiState.detailError,
                    isSubmitting = uiState.isSubmitting,
                    onRetry = viewModel::refreshSelectedDetail,
                    onOpenRenew = viewModel::openRenewDialog,
                    onOpenChangePlan = viewModel::openChangePlanDialog,
                    onRequestTransition = viewModel::openTransitionDialog,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            } else {
                SubscriptionListPane(
                    uiState = uiState,
                    onSearchChange = viewModel::updateSearchQuery,
                    onProductFilterChange = viewModel::updateProductFilter,
                    onStatusFilterChange = viewModel::updateStatusFilter,
                    onClearFilters = viewModel::clearAllFilters,
                    onRetry = viewModel::retryLoad,
                    onSelectSubscription = viewModel::selectSubscription,
                    onOpenActivate = viewModel::openActivateDialog,
                    onEvaluateStatuses = viewModel::evaluateTimeBasedStatuses,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
        }
    }

    uiState.activateFormState?.let { form ->
        ActivateSubscriptionDialog(
            state = form,
            tenants = uiState.tenants,
            plans = uiState.plans,
            isSubmitting = uiState.isSubmitting,
            onUpdate = viewModel::updateActivateForm,
            onConfirm = viewModel::submitActivateSubscription,
            onDismiss = viewModel::dismissActivateDialog,
        )
    }

    uiState.renewDialogState?.let { dialog ->
        RenewSubscriptionDialog(
            state = dialog,
            plans = uiState.plans,
            isSubmitting = uiState.isSubmitting,
            onUpdate = viewModel::updateRenewDialog,
            onConfirm = viewModel::submitRenewSubscription,
            onDismiss = viewModel::dismissRenewDialog,
        )
    }

    uiState.changePlanDialogState?.let { dialog ->
        ChangePlanDialog(
            state = dialog,
            plans = uiState.plans,
            isSubmitting = uiState.isSubmitting,
            onUpdate = viewModel::updateChangePlanDialog,
            onConfirm = viewModel::submitChangePlan,
            onDismiss = viewModel::dismissChangePlanDialog,
        )
    }

    uiState.transitionDialogState?.let { dialog ->
        TransitionStatusDialog(
            state = dialog,
            isSubmitting = uiState.isSubmitting,
            onReasonChange = viewModel::updateTransitionReason,
            onConfirm = viewModel::submitTransitionStatus,
            onDismiss = viewModel::dismissTransitionDialog,
        )
    }
}

@Composable
private fun SubscriptionListPane(
    uiState: SubscriptionsUiState,
    onSearchChange: (String) -> Unit,
    onProductFilterChange: (String?) -> Unit,
    onStatusFilterChange: (SubscriptionStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onSelectSubscription: (String) -> Unit,
    onOpenActivate: () -> Unit,
    onEvaluateStatuses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tenantById = remember(uiState.tenants) { uiState.tenants.associateBy { it.tenantId } }
    val planById = remember(uiState.plans) { uiState.plans.associateBy { it.id } }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = AdminInfoContainer,
                border = BorderStroke(1.dp, AdminInfo.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = AdminInfo,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(id = R.string.subscription_model_boundary_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = AdminInfo,
                    )
                }
            }

            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                label = { Text(stringResource(id = R.string.subscriptions_search_label)) },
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
                    .testTag("subscriptions_search_input"),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onEvaluateStatuses,
                    enabled = !uiState.isEvaluating,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("subscriptions_evaluate_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(
                            id = if (uiState.isEvaluating) {
                                R.string.subscription_action_evaluating
                            } else {
                                R.string.subscription_action_evaluate
                            },
                        ),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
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
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = uiState.selectedStatusFilter == null,
                    onClick = { onStatusFilterChange(null) },
                    label = { Text(stringResource(id = R.string.subscriptions_filter_all_status)) },
                )
                SubscriptionStatus.entries.forEach { status ->
                    FilterChip(
                        selected = uiState.selectedStatusFilter == status,
                        onClick = {
                            onStatusFilterChange(if (uiState.selectedStatusFilter == status) null else status)
                        },
                        label = { Text(status.name) },
                        modifier = Modifier.testTag("subscription_filter_status_${status.name}"),
                    )
                }
            }
        }

        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("subscriptions_loading_state"),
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
                        .testTag("subscriptions_error_state"),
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
            uiState.filteredSubscriptions.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp)
                        .testTag("subscriptions_empty_state"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CreditCard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = stringResource(
                            id = if (uiState.hasActiveFilter) {
                                R.string.subscriptions_empty_filtered_title
                            } else {
                                R.string.subscriptions_empty_title
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Text(
                        text = stringResource(
                            id = if (uiState.hasActiveFilter) {
                                R.string.subscriptions_empty_filtered_body
                            } else {
                                R.string.subscriptions_empty_body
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
                            onClick = onOpenActivate,
                            modifier = Modifier
                                .padding(top = 12.dp)
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(id = R.string.subscription_action_activate))
                        }
                    }
                    Spacer(modifier = Modifier.padding(top = 16.dp))
                    ModuleStatusSummaryStrip(
                        totalCount = uiState.allSubscriptions.size,
                        items = subscriptionStatusSummaryItems(uiState.allSubscriptions.map { it.status }),
                        testTag = "subscriptions_status_summary_card",
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("subscriptions_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "subscriptions_status_summary") {
                        ModuleStatusSummaryStrip(
                            totalCount = uiState.allSubscriptions.size,
                            items = subscriptionStatusSummaryItems(uiState.allSubscriptions.map { it.status }),
                            testTag = "subscriptions_status_summary_card",
                        )
                    }
                    items(uiState.filteredSubscriptions, key = { it.id }) { subscription ->
                        SubscriptionListItemCard(
                            subscription = subscription,
                            tenant = tenantById[subscription.tenantId],
                            plan = planById[subscription.planIdRef],
                            selected = subscription.id == uiState.selectedSubscriptionId,
                            onClick = { onSelectSubscription(subscription.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubscriptionListItemCard(
    subscription: Subscription,
    tenant: Tenant?,
    plan: Plan?,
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
            .testTag("subscription_item_${subscription.subscriptionId}"),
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
                    text = tenant?.displayName ?: subscription.tenantId,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                SubscriptionStatusBadge(status = subscription.status)
            }
            Text(
                text = "${subscription.subscriptionId} • ${subscription.productId}",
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
                Text(
                    text = plan?.planId ?: subscription.planIdRef,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        id = R.string.subscription_valid_until_compact,
                        CommercialFormatters.formatEpochLocal(subscription.validUntil),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
