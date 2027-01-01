package com.sumberbarokah.adminapp.feature.devices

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
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Devices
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
import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.Product

/**
 * Layar Device Registry (T07).
 *
 * Sengaja TIDAK menyediakan FAB/tombol tambah perangkat manual maupun form input bebas `device_id`:
 * perangkat hanya masuk melalui alur QR Request produk tervalidasi (T12).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    viewModel: DevicesViewModel,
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
        val showingCompactDetail = !isExpanded && uiState.selectedDeviceInternalId != null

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
                .testTag("devices_screen_scaffold"),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (showingCompactDetail) {
                                stringResource(id = R.string.devices_detail_title)
                            } else {
                                stringResource(id = R.string.devices_screen_title)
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
                            modifier = Modifier.testTag("devices_back_button"),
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
                                modifier = Modifier.testTag("devices_lock_app_button"),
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
                    DeviceListPane(
                        uiState = uiState,
                        onSearchChange = viewModel::updateSearchQuery,
                        onProductFilterChange = viewModel::updateProductFilter,
                        onStatusFilterChange = viewModel::updateStatusFilter,
                        onClearFilters = viewModel::clearAllFilters,
                        onRetry = viewModel::retryLoad,
                        onSelectDevice = viewModel::selectDevice,
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight(),
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outline)
                    DeviceDetailPane(
                        detail = uiState.selectedDetail,
                        isLoading = uiState.isDetailLoading,
                        errorMessage = uiState.detailError,
                        isSubmitting = uiState.isSubmitting,
                        onRetry = viewModel::refreshSelectedDetail,
                        onRequestAction = viewModel::requestDeviceAction,
                        onOpenTransfer = viewModel::openTransferDialog,
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight(),
                    )
                }
            } else if (showingCompactDetail) {
                DeviceDetailPane(
                    detail = uiState.selectedDetail,
                    isLoading = uiState.isDetailLoading,
                    errorMessage = uiState.detailError,
                    isSubmitting = uiState.isSubmitting,
                    onRetry = viewModel::refreshSelectedDetail,
                    onRequestAction = viewModel::requestDeviceAction,
                    onOpenTransfer = viewModel::openTransferDialog,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            } else {
                DeviceListPane(
                    uiState = uiState,
                    onSearchChange = viewModel::updateSearchQuery,
                    onProductFilterChange = viewModel::updateProductFilter,
                    onStatusFilterChange = viewModel::updateStatusFilter,
                    onClearFilters = viewModel::clearAllFilters,
                    onRetry = viewModel::retryLoad,
                    onSelectDevice = viewModel::selectDevice,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
        }
    }

    uiState.actionDialogState?.let { dialogState ->
        DeviceActionReauthDialog(
            state = dialogState,
            isSubmitting = uiState.isSubmitting,
            onReasonChange = viewModel::updateActionReason,
            onConfirm = viewModel::confirmDeviceAction,
            onDismiss = viewModel::dismissActionDialog,
        )
    }

    uiState.transferDialogState?.let { transferState ->
        DeviceTransferDialog(
            state = transferState,
            isSubmitting = uiState.isSubmitting,
            onSelectTarget = viewModel::selectTransferTarget,
            onReasonChange = viewModel::updateTransferReason,
            onConfirm = viewModel::confirmTransfer,
            onDismiss = viewModel::dismissTransferDialog,
        )
    }
}

@Composable
private fun DeviceListPane(
    uiState: DevicesUiState,
    onSearchChange: (String) -> Unit,
    onProductFilterChange: (String?) -> Unit,
    onStatusFilterChange: (DeviceStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onSelectDevice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
    ) {
        DeviceFilterHeader(
            searchQuery = uiState.searchQuery,
            products = uiState.availableProducts,
            selectedProductId = uiState.productFilter,
            selectedStatus = uiState.statusFilter,
            onSearchChange = onSearchChange,
            onProductFilterChange = onProductFilterChange,
            onStatusFilterChange = onStatusFilterChange,
        )

        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("devices_loading_state"),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            uiState.loadError != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .testTag("devices_error_state"),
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
                            .testTag("devices_retry_button"),
                    ) {
                        Text(text = stringResource(id = R.string.action_retry))
                    }
                }
            }
            uiState.allDevices.isEmpty() -> {
                DeviceEmptyState(
                    title = stringResource(id = R.string.devices_empty_title),
                    body = stringResource(id = R.string.devices_empty_body),
                    note = stringResource(id = R.string.devices_qr_origin_note),
                    showResetButton = false,
                    onResetFilters = onClearFilters,
                    tag = "devices_empty_state",
                )
            }
            uiState.filteredDevices.isEmpty() -> {
                DeviceEmptyState(
                    title = stringResource(id = R.string.devices_empty_filtered_title),
                    body = stringResource(id = R.string.devices_empty_filtered_body),
                    note = null,
                    showResetButton = true,
                    onResetFilters = onClearFilters,
                    tag = "devices_filtered_empty_state",
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("devices_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = uiState.filteredDevices,
                        key = { it.id },
                    ) { device ->
                        DeviceListCard(
                            device = device,
                            isSelected = device.id == uiState.selectedDeviceInternalId,
                            onClick = { onSelectDevice(device.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceFilterHeader(
    searchQuery: String,
    products: List<Product>,
    selectedProductId: String?,
    selectedStatus: DeviceStatus?,
    onSearchChange: (String) -> Unit,
    onProductFilterChange: (String?) -> Unit,
    onStatusFilterChange: (DeviceStatus?) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            label = { Text(text = stringResource(id = R.string.devices_search_label)) },
            singleLine = true,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Clear,
                            contentDescription = stringResource(id = R.string.cd_clear_search),
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("devices_search_input"),
        )

        if (products.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedProductId == null,
                    onClick = { onProductFilterChange(null) },
                    label = { Text(text = stringResource(id = R.string.tenants_filter_all_products)) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("devices_filter_product_all"),
                )
                products.forEach { product ->
                    FilterChip(
                        selected = selectedProductId == product.productId,
                        onClick = { onProductFilterChange(product.productId) },
                        label = { Text(text = product.productId) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("devices_filter_product_${product.productId}"),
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
            FilterChip(
                selected = selectedStatus == null,
                onClick = { onStatusFilterChange(null) },
                label = { Text(text = stringResource(id = R.string.products_filter_all)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("devices_filter_status_all"),
            )
            DeviceStatus.entries.forEach { status ->
                val labelRes = when (status) {
                    DeviceStatus.PENDING -> R.string.device_status_pending
                    DeviceStatus.ACTIVE -> R.string.device_status_active
                    DeviceStatus.SUSPENDED -> R.string.device_status_suspended
                    DeviceStatus.REVOKED -> R.string.device_status_revoked
                    DeviceStatus.REJECTED -> R.string.device_status_rejected
                }
                FilterChip(
                    selected = selectedStatus == status,
                    onClick = { onStatusFilterChange(status) },
                    label = { Text(text = stringResource(id = labelRes)) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("devices_filter_status_${status.name}"),
                )
            }
        }
    }
}

@Composable
private fun DeviceListCard(
    device: Device,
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
            .clickable(onClick = onClick)
            .testTag("device_card_${device.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = device.deviceLabel ?: device.deviceId,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                DeviceStatusBadge(status = device.status)
            }

            Text(
                text = "${device.productId} · ${device.tenantId}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = device.deviceId,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DeviceEmptyState(
    title: String,
    body: String,
    note: String?,
    showResetButton: Boolean,
    onResetFilters: () -> Unit,
    tag: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Icon(
                imageVector = Icons.Outlined.Devices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(16.dp)
                    .size(32.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (note != null) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (showResetButton) {
            TextButton(
                onClick = onResetFilters,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("devices_reset_filters_button"),
            ) {
                Text(text = stringResource(id = R.string.tenants_filter_reset))
            }
        }
    }
}
