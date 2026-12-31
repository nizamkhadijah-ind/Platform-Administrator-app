package com.sumberbarokah.adminapp.feature.products

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.domain.model.Product

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductsScreen(
    viewModel: ProductsViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.feedbackMessage) {
        val message = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearFeedback()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp
        val showCompactDetail = !isExpanded && uiState.selectedProductId != null

        BackHandler {
            if (showCompactDetail) {
                viewModel.clearSelection()
            } else {
                onNavigateBack()
            }
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("products_screen_scaffold"),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (showCompactDetail) {
                                uiState.selectedDetail?.product?.name
                                    ?: stringResource(id = R.string.products_detail_title)
                            } else {
                                stringResource(id = R.string.products_screen_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (showCompactDetail) {
                                    viewModel.clearSelection()
                                } else {
                                    onNavigateBack()
                                }
                            },
                            modifier = Modifier.testTag("products_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_navigate_back),
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onLockApp,
                            modifier = Modifier.testTag("products_lock_button"),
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
            floatingActionButton = {
                if (!showCompactDetail) {
                    FloatingActionButton(
                        onClick = viewModel::openCreateForm,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("products_add_fab"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = stringResource(id = R.string.cd_add_product),
                        )
                    }
                }
            },
        ) { innerPadding ->
            if (isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    ProductListPane(
                        uiState = uiState,
                        onSearchChange = viewModel::updateSearchQuery,
                        onFilterChange = viewModel::updateStatusFilter,
                        onSelectProduct = viewModel::selectProduct,
                        onAddClick = viewModel::openCreateForm,
                        onRetry = viewModel::retryLoad,
                        modifier = Modifier
                            .weight(0.45f)
                            .fillMaxHeight(),
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outline)
                    ProductDetailPane(
                        detail = uiState.selectedDetail,
                        isLoading = uiState.isDetailLoading,
                        errorMessage = uiState.detailError,
                        onRetry = viewModel::refreshSelectedDetail,
                        onEditClick = { viewModel.openEditForm() },
                        onToggleStatusClick = viewModel::requestStatusChange,
                        onDeleteClick = viewModel::requestDeleteProduct,
                        onActivatePosIntegrationClick = {
                            viewModel.openEditForm(presetIntegrationStatus = com.sumberbarokah.adminapp.domain.model.IntegrationStatus.ENABLED)
                        },
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight(),
                    )
                }
            } else if (showCompactDetail) {
                ProductDetailPane(
                    detail = uiState.selectedDetail,
                    isLoading = uiState.isDetailLoading,
                    errorMessage = uiState.detailError,
                    onRetry = viewModel::refreshSelectedDetail,
                    onEditClick = { viewModel.openEditForm() },
                    onToggleStatusClick = viewModel::requestStatusChange,
                    onDeleteClick = viewModel::requestDeleteProduct,
                    onActivatePosIntegrationClick = {
                        viewModel.openEditForm(presetIntegrationStatus = com.sumberbarokah.adminapp.domain.model.IntegrationStatus.ENABLED)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            } else {
                ProductListPane(
                    uiState = uiState,
                    onSearchChange = viewModel::updateSearchQuery,
                    onFilterChange = viewModel::updateStatusFilter,
                    onSelectProduct = viewModel::selectProduct,
                    onAddClick = viewModel::openCreateForm,
                    onRetry = viewModel::retryLoad,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
        }
    }

    uiState.formState?.let { form ->
        ProductFormDialog(
            formState = form,
            selectableIntegrationStatuses = viewModel.selectableIntegrationStatuses(form),
            isSubmitting = uiState.isSubmitting,
            onUpdateForm = viewModel::updateForm,
            onSubmit = viewModel::submitForm,
            onDismiss = viewModel::dismissForm,
        )
    }

    uiState.statusConfirmState?.let { confirm ->
        ProductStatusConfirmDialog(
            state = confirm,
            isSubmitting = uiState.isSubmitting,
            onReasonChange = viewModel::updateStatusConfirmReason,
            onConfirm = viewModel::confirmStatusChange,
            onDismiss = viewModel::dismissStatusConfirm,
        )
    }

    uiState.deleteConfirmState?.let { confirm ->
        ProductDeleteConfirmDialog(
            state = confirm,
            isSubmitting = uiState.isSubmitting,
            onReasonChange = viewModel::updateDeleteConfirmReason,
            onConfirm = viewModel::confirmDeleteProduct,
            onDismiss = viewModel::dismissDeleteConfirm,
        )
    }
}

@Composable
private fun ProductListPane(
    uiState: ProductsUiState,
    onSearchChange: (String) -> Unit,
    onFilterChange: (ProductStatusFilter) -> Unit,
    onSelectProduct: (String) -> Unit,
    onAddClick: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchChange,
            label = { Text(stringResource(id = R.string.products_search_label)) },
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
                        modifier = Modifier.testTag("products_search_clear_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(id = R.string.cd_clear_search),
                        )
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("products_search_input"),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ProductStatusFilter.entries.forEach { filter ->
                val label = when (filter) {
                    ProductStatusFilter.ALL -> stringResource(id = R.string.products_filter_all)
                    ProductStatusFilter.ACTIVE -> stringResource(id = R.string.product_status_active)
                    ProductStatusFilter.INACTIVE -> stringResource(id = R.string.product_status_inactive)
                }
                FilterChip(
                    selected = uiState.statusFilter == filter,
                    onClick = { onFilterChange(filter) },
                    label = { Text(label) },
                    modifier = Modifier.testTag("products_filter_${filter.name.lowercase()}"),
                )
            }
        }

        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("products_loading_state"),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            }

            uiState.loadError != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .testTag("products_error_state"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = uiState.loadError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .heightIn(min = 48.dp)
                            .testTag("products_retry_button"),
                    ) {
                        Text(stringResource(id = R.string.action_retry))
                    }
                }
            }

            uiState.filteredProducts.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .testTag("products_empty_state"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Inventory2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = if (uiState.allProducts.isEmpty()) {
                            stringResource(id = R.string.products_empty_title)
                        } else {
                            stringResource(id = R.string.products_empty_filtered_title)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    if (uiState.allProducts.isEmpty()) {
                        OutlinedButton(
                            onClick = onAddClick,
                            modifier = Modifier
                                .padding(top = 12.dp)
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(id = R.string.product_form_create_title))
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("products_list"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(
                        items = uiState.filteredProducts,
                        key = { it.productId },
                    ) { product ->
                        ProductListCard(
                            product = product,
                            isSelected = uiState.selectedProductId == product.productId,
                            onClick = { onSelectProduct(product.productId) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductListCard(
    product: Product,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("product_card_${product.productId}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = product.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = product.productId,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = product.applicationId ?: stringResource(id = R.string.product_no_application_id),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ProductStatusBadge(status = product.status)
                IntegrationStatusBadge(status = product.integrationStatus)
            }
        }
    }
}
