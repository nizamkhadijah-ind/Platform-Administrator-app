package com.sumberbarokah.adminapp.feature.audit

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.sumberbarokah.adminapp.domain.usecase.audit.SafeAuditMetadataFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AuditScreen(
    viewModel: AuditViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AuditScreenContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onLockApp = onLockApp,
        onRefresh = viewModel::refreshAll,
        onRetry = viewModel::retryLoad,
        onSearchChange = viewModel::updateSearchQuery,
        onOutcomeChange = viewModel::updateOutcomeFilter,
        onEntityTypeChange = viewModel::updateEntityTypeFilter,
        onActionChange = viewModel::updateActionFilter,
        onTimeRangeChange = viewModel::updateTimeRangePreset,
        onClearFilters = viewModel::clearAllFilters,
        onPreviousPage = viewModel::previousPage,
        onNextPage = viewModel::nextPage,
        onSelectEvent = viewModel::selectEvent,
        onClearSelection = viewModel::clearSelection,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditScreenContent(
    state: AuditUiState,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOutcomeChange: (AuditOutcome?) -> Unit,
    onEntityTypeChange: (String?) -> Unit,
    onActionChange: (String?) -> Unit,
    onTimeRangeChange: (AuditTimeRangePreset) -> Unit,
    onClearFilters: () -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onSelectEvent: (String) -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("audit_screen"),
    ) {
        val isExpanded = maxWidth >= 840.dp
        val selectedEvent = state.selectedEvent

        BackHandler(enabled = !isExpanded && selectedEvent != null) {
            onClearSelection()
        }

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (!isExpanded && selectedEvent != null) {
                                stringResource(id = R.string.audit_detail_title)
                            } else {
                                stringResource(id = R.string.audit_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (!isExpanded && selectedEvent != null) {
                                    onClearSelection()
                                } else {
                                    onNavigateBack()
                                }
                            },
                            modifier = Modifier.testTag("audit_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_audit_back),
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("audit_refresh_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(id = R.string.cd_audit_refresh),
                            )
                        }
                        IconButton(
                            onClick = onLockApp,
                            modifier = Modifier.testTag("audit_lock_button"),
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
                isExpanded -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        AuditListPane(
                            state = state,
                            onSearchChange = onSearchChange,
                            onOutcomeChange = onOutcomeChange,
                            onEntityTypeChange = onEntityTypeChange,
                            onActionChange = onActionChange,
                            onTimeRangeChange = onTimeRangeChange,
                            onClearFilters = onClearFilters,
                            onRetry = onRetry,
                            onPreviousPage = onPreviousPage,
                            onNextPage = onNextPage,
                            onSelectEvent = onSelectEvent,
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
                            if (selectedEvent != null) {
                                AuditDetailPane(
                                    event = selectedEvent,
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
                                        text = stringResource(id = R.string.audit_select_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                selectedEvent != null -> {
                    AuditDetailPane(
                        event = selectedEvent,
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
                        AuditListPane(
                            state = state,
                            onSearchChange = onSearchChange,
                            onOutcomeChange = onOutcomeChange,
                            onEntityTypeChange = onEntityTypeChange,
                            onActionChange = onActionChange,
                            onTimeRangeChange = onTimeRangeChange,
                            onClearFilters = onClearFilters,
                            onRetry = onRetry,
                            onPreviousPage = onPreviousPage,
                            onNextPage = onNextPage,
                            onSelectEvent = onSelectEvent,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 680.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditListPane(
    state: AuditUiState,
    onSearchChange: (String) -> Unit,
    onOutcomeChange: (AuditOutcome?) -> Unit,
    onEntityTypeChange: (String?) -> Unit,
    onActionChange: (String?) -> Unit,
    onTimeRangeChange: (AuditTimeRangePreset) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onSelectEvent: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        // Read-only badge + safe search + filters
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = AdminInfoContainer,
                border = BorderStroke(1.dp, AdminInfo.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("audit_readonly_banner"),
            ) {
                Text(
                    text = stringResource(id = R.string.audit_readonly_banner),
                    style = MaterialTheme.typography.labelMedium,
                    color = AdminInfo,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(stringResource(id = R.string.audit_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchChange("") },
                            modifier = Modifier.testTag("audit_search_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = stringResource(id = R.string.audit_clear_search_cd),
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("audit_search_input"),
            )

            // Outcome filter row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.outcomeFilter == null,
                    onClick = { onOutcomeChange(null) },
                    label = { Text(stringResource(id = R.string.audit_filter_all_outcomes)) },
                    modifier = Modifier.testTag("audit_filter_outcome_all"),
                )
                FilterChip(
                    selected = state.outcomeFilter == AuditOutcome.SUCCESS,
                    onClick = {
                        onOutcomeChange(if (state.outcomeFilter == AuditOutcome.SUCCESS) null else AuditOutcome.SUCCESS)
                    },
                    label = { Text(AuditOutcome.SUCCESS.name) },
                    modifier = Modifier.testTag("audit_filter_outcome_success"),
                )
                FilterChip(
                    selected = state.outcomeFilter == AuditOutcome.FAILURE,
                    onClick = {
                        onOutcomeChange(if (state.outcomeFilter == AuditOutcome.FAILURE) null else AuditOutcome.FAILURE)
                    },
                    label = { Text(AuditOutcome.FAILURE.name) },
                    modifier = Modifier.testTag("audit_filter_outcome_failure"),
                )
            }

            // Time range presets row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TimeRangeChip(
                    label = stringResource(id = R.string.audit_time_all),
                    selected = state.timeRangePreset == AuditTimeRangePreset.ALL,
                    onClick = { onTimeRangeChange(AuditTimeRangePreset.ALL) },
                    testTag = "audit_filter_time_all",
                )
                TimeRangeChip(
                    label = stringResource(id = R.string.audit_time_24h),
                    selected = state.timeRangePreset == AuditTimeRangePreset.LAST_24_HOURS,
                    onClick = { onTimeRangeChange(AuditTimeRangePreset.LAST_24_HOURS) },
                    testTag = "audit_filter_time_24h",
                )
                TimeRangeChip(
                    label = stringResource(id = R.string.audit_time_7d),
                    selected = state.timeRangePreset == AuditTimeRangePreset.LAST_7_DAYS,
                    onClick = { onTimeRangeChange(AuditTimeRangePreset.LAST_7_DAYS) },
                    testTag = "audit_filter_time_7d",
                )
                TimeRangeChip(
                    label = stringResource(id = R.string.audit_time_30d),
                    selected = state.timeRangePreset == AuditTimeRangePreset.LAST_30_DAYS,
                    onClick = { onTimeRangeChange(AuditTimeRangePreset.LAST_30_DAYS) },
                    testTag = "audit_filter_time_30d",
                )
            }

            // Entity & Action dropdown filter chips
            if (state.availableEntityTypes.isNotEmpty() || state.availableActions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.availableEntityTypes.isNotEmpty()) {
                        DropdownFilterChip(
                            prefix = stringResource(id = R.string.audit_filter_entity_prefix),
                            selectedValue = state.entityTypeFilter,
                            allLabel = stringResource(id = R.string.audit_filter_all),
                            options = state.availableEntityTypes,
                            onSelect = onEntityTypeChange,
                            testTag = "audit_filter_entity_chip",
                        )
                    }
                    if (state.availableActions.isNotEmpty()) {
                        DropdownFilterChip(
                            prefix = stringResource(id = R.string.audit_filter_action_prefix),
                            selectedValue = state.actionFilter,
                            allLabel = stringResource(id = R.string.audit_filter_all),
                            options = state.availableActions,
                            onSelect = onActionChange,
                            testTag = "audit_filter_action_chip",
                        )
                    }
                    if (state.hasActiveFilters) {
                        OutlinedButton(
                            onClick = onClearFilters,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("audit_clear_filters_button"),
                        ) {
                            Text(stringResource(id = R.string.audit_clear_filters_button))
                        }
                    }
                }
            }
        }

        // Main content area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("audit_loading_state"),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                state.errorMessage != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .testTag("audit_error_state"),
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
                                text = state.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Button(
                                onClick = onRetry,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("audit_retry_button"),
                            ) {
                                Text(stringResource(id = R.string.audit_retry_button))
                            }
                        }
                    }
                }
                state.events.isEmpty() && !state.hasActiveFilters -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .testTag("audit_empty_state"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.audit_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(id = R.string.audit_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                state.events.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .testTag("audit_filtered_empty_state"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(id = R.string.audit_filtered_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = onClearFilters,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("audit_filtered_clear_button"),
                            ) {
                                Text(stringResource(id = R.string.audit_clear_filters_button))
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("audit_list"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.events, key = { it.id }) { event ->
                            AuditEventCard(
                                event = event,
                                selected = event.id == state.selectedEventId,
                                onClick = { onSelectEvent(event.id) },
                            )
                        }
                    }
                }
            }
        }

        // Stable pagination footer
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("audit_pagination_bar"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onPreviousPage,
                enabled = state.hasPreviousPage && !state.isLoading,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("audit_prev_page_button"),
            ) {
                Text(stringResource(id = R.string.audit_prev_page))
            }
            Text(
                text = stringResource(
                    id = R.string.audit_page_indicator,
                    state.page + 1,
                    state.totalPages,
                    state.totalCount,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("audit_page_indicator"),
            )
            OutlinedButton(
                onClick = onNextPage,
                enabled = state.hasNextPage && !state.isLoading,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("audit_next_page_button"),
            ) {
                Text(stringResource(id = R.string.audit_next_page))
            }
        }
    }
}

@Composable
private fun TimeRangeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.testTag(testTag),
    )
}

@Composable
private fun DropdownFilterChip(
    prefix: String,
    selectedValue: String?,
    allLabel: String,
    options: List<String>,
    onSelect: (String?) -> Unit,
    testTag: String,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selectedValue != null,
            onClick = { expanded = true },
            label = {
                Text(
                    text = if (selectedValue == null) "$prefix: $allLabel" else "$prefix: $selectedValue",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.testTag(testTag),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(allLabel) },
                onClick = {
                    expanded = false
                    onSelect(null)
                },
            )
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun AuditEventCard(
    event: AuditEvent,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val sanitizedReason = remember(event.reason) { SafeAuditMetadataFormatter.sanitizeText(event.reason) }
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
            .testTag("audit_event_card_${event.eventId}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = event.action,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                AuditOutcomeBadge(outcome = event.outcome)
            }
            Text(
                text = "${event.entityType}${if (!event.entityId.isNullOrBlank()) " • ${event.entityId}" else ""}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!sanitizedReason.isNullOrBlank()) {
                Text(
                    text = sanitizedReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${event.actorType.name}${if (!event.actorId.isNullOrBlank()) " (${SafeAuditMetadataFormatter.sanitizeText(event.actorId)})" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatAuditEpoch(event.occurredAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AuditDetailPane(
    event: AuditEvent,
    modifier: Modifier = Modifier,
) {
    val sanitizedReason = remember(event.reason) { SafeAuditMetadataFormatter.sanitizeText(event.reason) }
    val sanitizedActorId = remember(event.actorId) { SafeAuditMetadataFormatter.sanitizeText(event.actorId) }
    val metadataView = remember(event.metadataJson) { SafeAuditMetadataFormatter.format(event.metadataJson) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("audit_detail_pane"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = AdminInfoContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(id = R.string.audit_detail_readonly_note),
                style = MaterialTheme.typography.bodySmall,
                color = AdminInfo,
                modifier = Modifier.padding(10.dp),
            )
        }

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
                    Text(
                        text = event.action,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AuditOutcomeBadge(outcome = event.outcome)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                AuditDetailField(stringResource(id = R.string.audit_label_event_id), event.eventId, monospace = true)
                AuditDetailField(stringResource(id = R.string.audit_label_occurred_at), formatAuditEpoch(event.occurredAt))
                AuditDetailField(
                    stringResource(id = R.string.audit_label_actor),
                    "${event.actorType.name}${if (!sanitizedActorId.isNullOrBlank()) " ($sanitizedActorId)" else ""}",
                )
                AuditDetailField(stringResource(id = R.string.audit_label_entity), "${event.entityType}${if (!event.entityId.isNullOrBlank()) " / ${event.entityId}" else ""}", monospace = true)
                AuditDetailField(
                    stringResource(id = R.string.audit_label_reason),
                    sanitizedReason?.takeIf { it.isNotBlank() } ?: "-",
                )
                AuditDetailField(
                    stringResource(id = R.string.audit_label_event_digest),
                    event.eventDigest,
                    monospace = true,
                )
                AuditDetailField(
                    stringResource(id = R.string.audit_label_prev_digest),
                    event.previousEventDigest?.takeIf { it.isNotBlank() } ?: "-",
                    monospace = true,
                )
            }
        }

        if (metadataView.hadRedactions) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = AdminWarningContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("audit_redaction_notice"),
            ) {
                Text(
                    text = stringResource(id = R.string.audit_redaction_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = AdminWarning,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        if (metadataView.isMalformed) {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(id = R.string.audit_metadata_malformed),
                    style = MaterialTheme.typography.bodySmall,
                    color = AdminWarning,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else if (!metadataView.isEmpty) {
            if (metadataView.beforeEntries.isNotEmpty()) {
                MetadataSectionCard(
                    title = stringResource(id = R.string.audit_metadata_before_title),
                    entries = metadataView.beforeEntries,
                    testTag = "audit_metadata_before_card",
                )
            }
            if (metadataView.afterEntries.isNotEmpty()) {
                MetadataSectionCard(
                    title = stringResource(id = R.string.audit_metadata_after_title),
                    entries = metadataView.afterEntries,
                    testTag = "audit_metadata_after_card",
                )
            }
            if (metadataView.otherEntries.isNotEmpty()) {
                MetadataSectionCard(
                    title = stringResource(id = R.string.audit_metadata_other_title),
                    entries = metadataView.otherEntries,
                    testTag = "audit_metadata_other_card",
                )
            }
        } else {
            Text(
                text = stringResource(id = R.string.audit_metadata_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun MetadataSectionCard(
    title: String,
    entries: List<Pair<String, String>>,
    testTag: String,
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            entries.forEach { (k, v) ->
                AuditDetailField(label = k, value = v, monospace = true)
            }
        }
    }
}

@Composable
private fun AuditOutcomeBadge(outcome: AuditOutcome) {
    val isSuccess = outcome == AuditOutcome.SUCCESS
    val bg = if (isSuccess) AdminSuccessContainer else AdminErrorContainer
    val fg = if (isSuccess) AdminSuccess else AdminError
    val icon = if (isSuccess) Icons.Filled.CheckCircle else Icons.Filled.Error
    Surface(shape = MaterialTheme.shapes.small, color = bg) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Text(
                text = outcome.name,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun AuditDetailField(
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

private fun formatAuditEpoch(epochMs: Long): String {
    if (epochMs <= 0L) return "-"
    return SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale.forLanguageTag("id-ID")).format(Date(epochMs))
}
