package com.sumberbarokah.adminapp.feature.payments

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Payments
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.core.ui.ModuleStatusSummaryStrip
import com.sumberbarokah.adminapp.core.ui.paymentStatusSummaryItems
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.feature.plans.CommercialFormatters

private val SUPPORTED_SAF_MIME_TYPES = arrayOf("image/*", "application/pdf")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentsScreen(
    viewModel: PaymentsViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val recordProofPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            when (val picked = PaymentProofAccess.handlePickedDocument(context.contentResolver, uri)) {
                is PaymentProofAccess.PickResult.Accepted -> {
                    viewModel.onRecordProofPicked(picked.uriString, picked.displayName)
                }
                is PaymentProofAccess.PickResult.Rejected -> {
                    viewModel.onRecordProofRejected(picked.message)
                }
            }
        }
    }

    val detailProofPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            when (val picked = PaymentProofAccess.handlePickedDocument(context.contentResolver, uri)) {
                is PaymentProofAccess.PickResult.Accepted -> {
                    viewModel.attachProofToSelected(picked.uriString)
                }
                is PaymentProofAccess.PickResult.Rejected -> {
                    viewModel.showFeedback(picked.message)
                }
            }
        }
    }

    LaunchedEffect(uiState.feedbackMessage) {
        val message = uiState.feedbackMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearFeedback()
        }
    }

    LaunchedEffect(uiState.selectedDetail?.payment?.proofUri) {
        val proofUri = uiState.selectedDetail?.payment?.proofUri
        val status = PaymentProofAccess.checkProofAccess(context.contentResolver, proofUri)
        viewModel.updateProofAccessStatus(status)
    }

    PaymentsScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onLockApp = onLockApp,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onProductFilterSelected = viewModel::onProductFilterSelected,
        onStatusFilterSelected = viewModel::onStatusFilterSelected,
        onClearFilters = viewModel::clearFilters,
        onSelectPayment = viewModel::selectPayment,
        onClearSelection = viewModel::clearSelection,
        onOpenRecordDialog = viewModel::openRecordDialog,
        onAttachDetailProof = { detailProofPicker.launch(SUPPORTED_SAF_MIME_TYPES) },
        onRequestDecision = viewModel::openVerifyDialog,
        onOpenAllocate = viewModel::openAllocateDialog,
        onRetryLoadDetail = viewModel::refreshSelectedDetail,
        modifier = modifier,
    )

    uiState.recordDialog?.let { form ->
        RecordPaymentDialog(
            form = form,
            products = uiState.products,
            tenants = uiState.tenants,
            isSubmitting = uiState.isSubmitting,
            onDismiss = viewModel::dismissRecordDialog,
            onProductSelected = viewModel::onRecordProductSelected,
            onUpdateForm = viewModel::updateRecordForm,
            onPickProof = { recordProofPicker.launch(SUPPORTED_SAF_MIME_TYPES) },
            onClearProof = viewModel::onRecordProofCleared,
            onSubmit = viewModel::submitRecordPayment,
        )
    }

    uiState.verifyDialog?.let { dialog ->
        VerifyPaymentDialog(
            state = dialog,
            isSubmitting = uiState.isSubmitting,
            onDismiss = viewModel::dismissVerifyDialog,
            onNoteChanged = viewModel::updateVerifyNote,
            onPinChanged = viewModel::updateVerifyPin,
            onSubmit = viewModel::submitVerifyDecision,
        )
    }

    uiState.allocateDialog?.let { dialog ->
        AllocatePaymentDialog(
            state = dialog,
            subscriptions = uiState.subscriptions,
            creditLots = uiState.creditLots,
            isSubmitting = uiState.isSubmitting,
            onDismiss = viewModel::dismissAllocateDialog,
            onTargetTypeChanged = viewModel::updateAllocateTargetType,
            onTargetSelected = viewModel::updateAllocateTargetId,
            onAmountChanged = viewModel::updateAllocateAmount,
            onSubmit = viewModel::submitAllocation,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentsScreenContent(
    uiState: PaymentsUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onLockApp: (() -> Unit)? = null,
    onSearchQueryChanged: (String) -> Unit,
    onProductFilterSelected: (String?) -> Unit,
    onStatusFilterSelected: (PaymentStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onSelectPayment: (String) -> Unit,
    onClearSelection: () -> Unit,
    onOpenRecordDialog: () -> Unit,
    onAttachDetailProof: () -> Unit,
    onRequestDecision: (Payment, com.sumberbarokah.adminapp.domain.usecase.payment.PaymentVerificationDecision) -> Unit,
    onOpenAllocate: (Payment, Long) -> Unit,
    onRetryLoadDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp
        val showingCompactDetail = !isExpanded && uiState.selectedPaymentId != null

        BackHandler {
            if (showingCompactDetail) {
                onClearSelection()
            } else {
                onNavigateBack()
            }
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("payments_screen_scaffold"),
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (!showingCompactDetail) {
                    FloatingActionButton(
                        onClick = onOpenRecordDialog,
                        modifier = Modifier.testTag("payments_add_fab"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = stringResource(id = R.string.cd_record_payment),
                        )
                    }
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (showingCompactDetail) {
                                stringResource(id = R.string.payments_detail_title)
                            } else {
                                stringResource(id = R.string.payments_screen_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (showingCompactDetail) onClearSelection() else onNavigateBack()
                            },
                            modifier = Modifier.testTag("payments_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_payments_back),
                            )
                        }
                    },
                    actions = {
                        if (onLockApp != null) {
                            IconButton(
                                onClick = onLockApp,
                                modifier = Modifier.testTag("payments_lock_button"),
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
                    PaymentListPane(
                        uiState = uiState,
                        onSearchQueryChanged = onSearchQueryChanged,
                        onProductFilterSelected = onProductFilterSelected,
                        onStatusFilterSelected = onStatusFilterSelected,
                        onClearFilters = onClearFilters,
                        onSelectPayment = onSelectPayment,
                        onOpenRecordDialog = onOpenRecordDialog,
                        modifier = Modifier
                            .weight(0.45f)
                            .fillMaxHeight(),
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outline)
                    PaymentDetailPane(
                        detail = uiState.selectedDetail,
                        proofAccessStatus = uiState.proofAccessStatus,
                        isLoading = uiState.isLoadingDetail,
                        isSubmitting = uiState.isSubmitting,
                        errorMessage = uiState.detailError,
                        onAttachProof = onAttachDetailProof,
                        onRequestDecision = onRequestDecision,
                        onOpenAllocate = onOpenAllocate,
                        onRetryLoad = onRetryLoadDetail,
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight(),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (showingCompactDetail) {
                        PaymentDetailPane(
                            detail = uiState.selectedDetail,
                            proofAccessStatus = uiState.proofAccessStatus,
                            isLoading = uiState.isLoadingDetail,
                            isSubmitting = uiState.isSubmitting,
                            errorMessage = uiState.detailError,
                            onAttachProof = onAttachDetailProof,
                            onRequestDecision = onRequestDecision,
                            onOpenAllocate = onOpenAllocate,
                            onRetryLoad = onRetryLoadDetail,
                        )
                    } else {
                        PaymentListPane(
                            uiState = uiState,
                            onSearchQueryChanged = onSearchQueryChanged,
                            onProductFilterSelected = onProductFilterSelected,
                            onStatusFilterSelected = onStatusFilterSelected,
                            onClearFilters = onClearFilters,
                            onSelectPayment = onSelectPayment,
                            onOpenRecordDialog = onOpenRecordDialog,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentListPane(
    uiState: PaymentsUiState,
    onSearchQueryChanged: (String) -> Unit,
    onProductFilterSelected: (String?) -> Unit,
    onStatusFilterSelected: (PaymentStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onSelectPayment: (String) -> Unit,
    onOpenRecordDialog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tenantMap = remember(uiState.tenants) { uiState.tenants.associateBy { it.tenantId } }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChanged,
                placeholder = { Text(stringResource(id = R.string.payments_search_placeholder)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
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
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("payments_search_input"),
            )

            // Status filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = uiState.selectedStatusFilter == null,
                    onClick = { onStatusFilterSelected(null) },
                    label = { Text(stringResource(id = R.string.payments_filter_all)) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("payments_filter_status_ALL"),
                )
                PaymentStatus.entries.forEach { status ->
                    FilterChip(
                        selected = uiState.selectedStatusFilter == status,
                        onClick = { onStatusFilterSelected(status) },
                        label = {
                            Text(
                                when (status) {
                                    PaymentStatus.RECORDED -> stringResource(id = R.string.payment_status_recorded)
                                    PaymentStatus.PENDING_VERIFICATION -> stringResource(id = R.string.payment_status_pending)
                                    PaymentStatus.VERIFIED -> stringResource(id = R.string.payment_status_verified)
                                    PaymentStatus.REJECTED -> stringResource(id = R.string.payment_status_rejected)
                                    PaymentStatus.VOIDED -> stringResource(id = R.string.payment_status_voided)
                                },
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("payments_filter_status_${status.name}"),
                    )
                }
            }

            // Product filter chips
            if (uiState.products.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = uiState.selectedProductFilter == null,
                        onClick = { onProductFilterSelected(null) },
                        label = { Text(stringResource(id = R.string.payments_filter_all_products)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    uiState.products.forEach { product ->
                        FilterChip(
                            selected = uiState.selectedProductFilter == product.productId,
                            onClick = { onProductFilterSelected(product.productId) },
                            label = { Text(product.name) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
        }

        when {
            uiState.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.testTag("payments_loading_indicator"))
                }
            }
            uiState.listError != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = uiState.listError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            uiState.allPayments.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Payments,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.payments_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.testTag("payments_empty_state"),
                        )
                        Text(
                            text = stringResource(id = R.string.payments_empty_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = onOpenRecordDialog,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("payments_empty_record_button"),
                        ) {
                            Text(stringResource(id = R.string.payments_record_button))
                        }
                        ModuleStatusSummaryStrip(
                            totalCount = uiState.allPayments.size,
                            items = paymentStatusSummaryItems(uiState.allPayments.map { it.status }),
                            testTag = "payments_status_summary_card",
                        )
                    }
                }
            }
            uiState.filteredPayments.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.payments_filtered_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        OutlinedButton(
                            onClick = onClearFilters,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(id = R.string.payments_clear_filters_button))
                        }
                        ModuleStatusSummaryStrip(
                            totalCount = uiState.allPayments.size,
                            items = paymentStatusSummaryItems(uiState.allPayments.map { it.status }),
                            testTag = "payments_status_summary_card",
                        )
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("payments_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "payments_status_summary") {
                        ModuleStatusSummaryStrip(
                            totalCount = uiState.allPayments.size,
                            items = paymentStatusSummaryItems(uiState.allPayments.map { it.status }),
                            testTag = "payments_status_summary_card",
                        )
                    }
                    items(uiState.filteredPayments, key = { it.id }) { payment ->
                        PaymentListCard(
                            payment = payment,
                            tenant = tenantMap[payment.tenantId],
                            selected = uiState.selectedPaymentId == payment.id,
                            onClick = { onSelectPayment(payment.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentListCard(
    payment: Payment,
    tenant: Tenant?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("payment_item_${payment.paymentId}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = payment.paymentId,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                PaymentStatusBadge(status = payment.status)
            }
            Text(
                text = CommercialFormatters.formatMoney(payment.amount, payment.currency),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = tenant?.displayName ?: payment.tenantId,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PaymentMethodBadge(method = payment.method)
                Text(
                    text = CommercialFormatters.formatEpochLocal(payment.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
