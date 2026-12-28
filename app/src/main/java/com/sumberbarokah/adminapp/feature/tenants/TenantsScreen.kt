package com.sumberbarokah.adminapp.feature.tenants

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.model.TenantStatus

/**
 * Layar Tenant Registry (T06).
 *
 * Sengaja TIDAK menyediakan FAB/tombol buat tenant manual maupun input `tenant_id` bebas:
 * tenant hanya masuk melalui alur QR Request produk tervalidasi (T12).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TenantsScreen(
    viewModel: TenantsViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: (() -> Unit)? = null,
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
        val showingCompactDetail = !isExpanded && uiState.selectedCentralBusinessId != null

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
                .testTag("tenants_screen_scaffold"),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (showingCompactDetail) {
                                stringResource(id = R.string.tenants_detail_title)
                            } else {
                                stringResource(id = R.string.tenants_screen_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (showingCompactDetail) {
                                    viewModel.clearSelection()
                                } else {
                                    onNavigateBack()
                                }
                            },
                            modifier = Modifier.testTag("tenants_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_navigate_back),
                            )
                        }
                    },
                    actions = {
                        if (onLockApp != null) {
                            IconButton(
                                onClick = onLockApp,
                                modifier = Modifier.testTag("tenants_lock_app_button"),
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
                    TenantListPane(
                        uiState = uiState,
                        onSearchChange = viewModel::updateSearchQuery,
                        onProductFilterChange = viewModel::updateProductFilter,
                        onModelFilterChange = viewModel::updateCustomerModelFilter,
                        onStatusFilterChange = viewModel::updateStatusFilter,
                        onClearFilters = viewModel::clearAllFilters,
                        onRetry = viewModel::retryLoad,
                        onSelectTenant = viewModel::selectTenant,
                        modifier = Modifier
                            .weight(0.45f)
                            .fillMaxHeight(),
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outline)
                    TenantDetailPane(
                        detail = uiState.selectedDetail,
                        isLoading = uiState.isDetailLoading,
                        errorMessage = uiState.detailError,
                        onRetry = viewModel::refreshSelectedDetail,
                        onEditMetadata = viewModel::openEditMetadata,
                        onRequestStatusChange = viewModel::requestStatusChange,
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight(),
                    )
                }
            } else if (showingCompactDetail) {
                TenantDetailPane(
                    detail = uiState.selectedDetail,
                    isLoading = uiState.isDetailLoading,
                    errorMessage = uiState.detailError,
                    onRetry = viewModel::refreshSelectedDetail,
                    onEditMetadata = viewModel::openEditMetadata,
                    onRequestStatusChange = viewModel::requestStatusChange,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            } else {
                TenantListPane(
                    uiState = uiState,
                    onSearchChange = viewModel::updateSearchQuery,
                    onProductFilterChange = viewModel::updateProductFilter,
                    onModelFilterChange = viewModel::updateCustomerModelFilter,
                    onStatusFilterChange = viewModel::updateStatusFilter,
                    onClearFilters = viewModel::clearAllFilters,
                    onRetry = viewModel::retryLoad,
                    onSelectTenant = viewModel::selectTenant,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
        }
    }

    uiState.statusConfirmState?.let { confirmState ->
        TenantStatusConfirmDialog(
            state = confirmState,
            isSubmitting = uiState.isSubmitting,
            onReasonChange = viewModel::updateStatusReason,
            onDismiss = viewModel::dismissStatusDialog,
            onConfirm = viewModel::confirmStatusChange,
        )
    }

    uiState.editMetadataState?.let { editState ->
        TenantMetadataEditDialog(
            state = editState,
            isSubmitting = uiState.isSubmitting,
            onUpdate = viewModel::updateEditMetadata,
            onDismiss = viewModel::dismissEditMetadata,
            onSubmit = viewModel::submitEditMetadata,
        )
    }
}

@Composable
private fun TenantListPane(
    uiState: TenantsUiState,
    onSearchChange: (String) -> Unit,
    onProductFilterChange: (String?) -> Unit,
    onModelFilterChange: (CustomerModel?) -> Unit,
    onStatusFilterChange: (TenantStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onSelectTenant: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasActiveFilters = uiState.searchQuery.isNotBlank() ||
        uiState.productFilter != null ||
        uiState.customerModelFilter != null ||
        uiState.statusFilter != null

    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchChange,
            singleLine = true,
            label = { Text(text = stringResource(id = R.string.tenants_search_label)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                )
            },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { onSearchChange("") },
                        modifier = Modifier.testTag("tenants_search_clear_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Clear,
                            contentDescription = stringResource(id = R.string.cd_clear_search),
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tenants_search_input"),
        )

        TenantFilterBar(
            products = uiState.availableProducts,
            selectedProductId = uiState.productFilter,
            selectedModel = uiState.customerModelFilter,
            selectedStatus = uiState.statusFilter,
            hasActiveFilters = hasActiveFilters,
            onProductSelect = onProductFilterChange,
            onModelSelect = onModelFilterChange,
            onStatusSelect = onStatusFilterChange,
            onClearAll = onClearFilters,
        )

        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tenants_loading_state"),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            uiState.loadError != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .testTag("tenants_error_state"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = stringResource(id = R.string.cd_warning_icon),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = uiState.loadError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tenants_retry_button"),
                    ) {
                        Text(text = stringResource(id = R.string.action_retry))
                    }
                }
            }
            uiState.allTenants.isEmpty() -> {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .testTag("tenants_empty_state"),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Business,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.tenants_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(id = R.string.tenants_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.tenants_qr_origin_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            uiState.filteredTenants.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                        .testTag("tenants_filtered_empty_state"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.tenants_empty_filtered_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    TextButton(
                        onClick = onClearFilters,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tenants_reset_filters_button"),
                    ) {
                        Text(text = stringResource(id = R.string.tenants_filter_reset))
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tenants_list"),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = uiState.filteredTenants,
                        key = { it.id },
                    ) { tenant ->
                        TenantListCard(
                            tenant = tenant,
                            isSelected = tenant.id == uiState.selectedCentralBusinessId,
                            onClick = { onSelectTenant(tenant.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TenantFilterBar(
    products: List<Product>,
    selectedProductId: String?,
    selectedModel: CustomerModel?,
    selectedStatus: TenantStatus?,
    hasActiveFilters: Boolean,
    onProductSelect: (String?) -> Unit,
    onModelSelect: (CustomerModel?) -> Unit,
    onStatusSelect: (TenantStatus?) -> Unit,
    onClearAll: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = selectedProductId == null,
                onClick = { onProductSelect(null) },
                label = { Text(text = stringResource(id = R.string.tenants_filter_all_products)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tenants_filter_product_all"),
            )
            products.forEach { product ->
                FilterChip(
                    selected = selectedProductId == product.productId,
                    onClick = {
                        onProductSelect(if (selectedProductId == product.productId) null else product.productId)
                    },
                    label = { Text(text = product.productId) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tenants_filter_product_${product.productId}"),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = selectedModel == CustomerModel.STANDARD_SUBSCRIPTION,
                onClick = {
                    onModelSelect(
                        if (selectedModel == CustomerModel.STANDARD_SUBSCRIPTION) {
                            null
                        } else {
                            CustomerModel.STANDARD_SUBSCRIPTION
                        },
                    )
                },
                label = { Text(text = stringResource(id = R.string.tenant_model_standard_subscription)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tenants_filter_model_subscription"),
            )
            FilterChip(
                selected = selectedModel == CustomerModel.PERFUME_PARTNER_CREDIT,
                onClick = {
                    onModelSelect(
                        if (selectedModel == CustomerModel.PERFUME_PARTNER_CREDIT) {
                            null
                        } else {
                            CustomerModel.PERFUME_PARTNER_CREDIT
                        },
                    )
                },
                label = { Text(text = stringResource(id = R.string.tenant_model_partner_credit)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tenants_filter_model_credit"),
            )
            TenantStatus.entries.forEach { status ->
                val labelRes = when (status) {
                    TenantStatus.ACTIVE -> R.string.tenant_status_active
                    TenantStatus.SUSPENDED -> R.string.tenant_status_suspended
                    TenantStatus.CLOSED -> R.string.tenant_status_closed
                }
                FilterChip(
                    selected = selectedStatus == status,
                    onClick = { onStatusSelect(if (selectedStatus == status) null else status) },
                    label = { Text(text = stringResource(id = labelRes)) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tenants_filter_status_${status.name.lowercase()}"),
                )
            }
            if (hasActiveFilters) {
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tenants_clear_all_filters_button"),
                ) {
                    Text(text = stringResource(id = R.string.tenants_filter_reset))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TenantListCard(
    tenant: Tenant,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("tenant_card_${tenant.id}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tenant.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = tenant.productId,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            Text(
                text = tenant.tenantId,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TenantStatusBadge(status = tenant.status)
                CustomerModelBadge(customerModel = tenant.customerModel)
            }
        }
    }
}
