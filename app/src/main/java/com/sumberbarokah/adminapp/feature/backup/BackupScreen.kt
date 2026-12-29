package com.sumberbarokah.adminapp.feature.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminErrorContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.BackupRecord
import com.sumberbarokah.adminapp.domain.model.BackupStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupScreen(
    viewModel: BackupViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val exportSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        viewModel.onExportUriPicked(
            uriString = uri?.toString(),
            displayName = uri?.let { resolveDisplayName(context, it) },
        )
    }

    val restoreSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        viewModel.onRestoreSourcePicked(
            uriString = uri?.toString(),
            displayName = uri?.let { resolveDisplayName(context, it) },
        )
    }

    BackupScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onLockApp = onLockApp,
        onLaunchCreateBackupSaf = {
            val timestamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
            exportSafLauncher.launch("sumber-barokah-admin-$timestamp.sbadm")
        },
        onLaunchPickRestoreSaf = {
            restoreSafLauncher.launch(arrayOf("*/*"))
        },
        onRetryHistory = viewModel::retryLoad,
        onUpdateCreateNote = viewModel::updateCreateBackupNote,
        onSubmitCreateBackup = viewModel::submitCreateBackup,
        onCancelCreateDialog = viewModel::cancelCreateBackupDialog,
        onSubmitValidateBackup = viewModel::submitValidateBackup,
        onOpenRestoreConfirm = viewModel::openRestoreConfirmation,
        onDismissRestoreConfirm = viewModel::dismissRestoreConfirmation,
        onConfirmRestore = viewModel::confirmRestoreWithPin,
        onCancelRestoreFlow = viewModel::cancelValidatedRestore,
        onToggleOldDeviceUnused = viewModel::updateOldDeviceNoLongerUsed,
        onToggleOldDeviceDeactivated = viewModel::updateOldDeviceDeactivated,
        onSelectRecoveryKey = viewModel::selectRecoveryKey,
        onUpdateRootEnvelope = viewModel::updateRootEnvelopeInput,
        onRequestPrepareRecoveryKey = viewModel::requestPrepareRecoveryKeyPair,
        onRequestSubmitRootAuth = viewModel::requestSubmitRootAuthorization,
        onConfirmRecoveryPin = viewModel::confirmRecoveryPinAction,
        onDismissRecoveryPin = viewModel::dismissRecoveryPinDialog,
        onDismissStatusBanner = viewModel::clearOperationStatus,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreenContent(
    uiState: BackupUiState,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    onLaunchCreateBackupSaf: () -> Unit,
    onLaunchPickRestoreSaf: () -> Unit,
    onRetryHistory: () -> Unit,
    onUpdateCreateNote: (String) -> Unit,
    onSubmitCreateBackup: (password: String, passwordConfirmation: String, adminPin: String) -> Unit,
    onCancelCreateDialog: () -> Unit,
    onSubmitValidateBackup: (password: String) -> Unit,
    onOpenRestoreConfirm: () -> Unit,
    onDismissRestoreConfirm: () -> Unit,
    onConfirmRestore: (adminPin: String) -> Unit,
    onCancelRestoreFlow: () -> Unit,
    onToggleOldDeviceUnused: (Boolean) -> Unit,
    onToggleOldDeviceDeactivated: (Boolean) -> Unit,
    onSelectRecoveryKey: (String) -> Unit,
    onUpdateRootEnvelope: (String) -> Unit,
    onRequestPrepareRecoveryKey: () -> Unit,
    onRequestSubmitRootAuth: () -> Unit,
    onConfirmRecoveryPin: (adminPin: String) -> Unit,
    onDismissRecoveryPin: () -> Unit,
    onDismissStatusBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = !uiState.isBusy, onBack = onNavigateBack)

    var restorePassword by remember { mutableStateOf("") }
    var showRestorePassword by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("backup_scaffold"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.backup_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.testTag("backup_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.cd_backup_back),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onLockApp,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.testTag("backup_lock_button"),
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (uiState.isMaintenanceMode) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = AdminWarningContainer,
                        border = BorderStroke(1.dp, AdminWarning),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_maintenance_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = stringResource(id = R.string.cd_warning_icon),
                                tint = AdminWarning,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(id = R.string.backup_maintenance_banner_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(id = R.string.backup_maintenance_banner_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                OperationStatusBanner(
                    status = uiState.operationStatus,
                    onDismiss = onDismissStatusBanner,
                )

                // Bagian 1: Create Backup + SAF Export + Riwayat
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
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Backup,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(id = R.string.backup_section_export_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text(
                            text = stringResource(id = R.string.backup_section_export_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        val latest = uiState.latestBackup
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = AdminInfoContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (latest == null) {
                                    stringResource(id = R.string.backup_last_summary_empty)
                                } else {
                                    stringResource(
                                        id = R.string.backup_last_summary_label,
                                        formatEpoch(latest.createdAt),
                                        latest.status.name,
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminInfo,
                                modifier = Modifier.padding(12.dp),
                            )
                        }

                        Button(
                            onClick = onLaunchCreateBackupSaf,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("backup_create_saf_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Backup,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.backup_create_saf_button),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(id = R.string.backup_history_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }

                        when {
                            uiState.isLoadingHistory -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                        .testTag("backup_history_loading"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "Memuat metadata backup lokal…",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            uiState.historyLoadError != null -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("backup_history_error"),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = uiState.historyLoadError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    OutlinedButton(
                                        onClick = onRetryHistory,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("backup_history_retry_button"),
                                    ) {
                                        Text(stringResource(id = R.string.backup_history_retry))
                                    }
                                }
                            }
                            uiState.backupHistory.isEmpty() -> {
                                Text(
                                    text = "Belum ada catatan ekspor atau restore backup di perangkat ini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("backup_history_empty"),
                                )
                            }
                            else -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    uiState.backupHistory.take(5).forEach { record ->
                                        BackupHistoryItem(record = record)
                                    }
                                }
                            }
                        }
                    }
                }

                // Bagian 2: Validate & Restore SAF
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
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Restore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(id = R.string.backup_section_restore_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text(
                            text = stringResource(id = R.string.backup_section_restore_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        OutlinedButton(
                            onClick = onLaunchPickRestoreSaf,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("backup_restore_pick_saf_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FileOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.backup_pick_saf_button),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }

                        val selectedUri = uiState.restoreFlow.selectedSourceUri
                        if (selectedUri != null) {
                            Text(
                                text = stringResource(
                                    id = R.string.backup_selected_file_label,
                                    uiState.restoreFlow.selectedDisplayName ?: selectedUri,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )

                            OutlinedTextField(
                                value = restorePassword,
                                onValueChange = { restorePassword = it },
                                label = { Text(stringResource(id = R.string.backup_restore_password_label)) },
                                singleLine = true,
                                visualTransformation = if (showRestorePassword) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingIcon = {
                                    IconButton(onClick = { showRestorePassword = !showRestorePassword }) {
                                        Icon(
                                            imageVector = if (showRestorePassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = stringResource(id = R.string.cd_toggle_pin_visibility),
                                        )
                                    }
                                },
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("backup_restore_password_input"),
                            )

                            if (uiState.restoreFlow.validationError != null) {
                                Text(
                                    text = uiState.restoreFlow.validationError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.testTag("backup_restore_validation_error"),
                                )
                            }

                            Button(
                                onClick = {
                                    val submitted = restorePassword
                                    restorePassword = ""
                                    onSubmitValidateBackup(submitted)
                                },
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("backup_validate_button"),
                            ) {
                                Text(stringResource(id = R.string.backup_validate_button))
                            }
                        }

                        uiState.restoreFlow.validatedPreview?.let { preview ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = AdminSuccessContainer,
                                border = BorderStroke(1.dp, AdminSuccess),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("backup_validation_preview_card"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = AdminSuccess,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = stringResource(id = R.string.backup_preview_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = AdminSuccess,
                                        )
                                    }
                                    Text(
                                        text = "Backup ID: ${preview.backupId}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        text = "Dibuat: ${formatEpoch(preview.createdAtEpochMs)} • Schema v${preview.schemaVersion} • App ${preview.appVersion}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        text = "Suite: ${preview.cipherSuite} + ${preview.kdfId} (${preview.totalFileBytes} byte)",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        text = "Integrity Check: LULUS • Foreign Key Check: LULUS • Kompatibilitas: LULUS",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AdminSuccess,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Button(
                                            onClick = onOpenRestoreConfirm,
                                            enabled = !uiState.isBusy,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("backup_restore_trigger_button"),
                                        ) {
                                            Text(stringResource(id = R.string.backup_restore_trigger_button))
                                        }
                                        OutlinedButton(
                                            onClick = onCancelRestoreFlow,
                                            enabled = !uiState.isBusy,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("backup_restore_cancel_button"),
                                        ) {
                                            Text(stringResource(id = R.string.action_cancel))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bagian 3: Administrator Recovery & Batas Sistem Offline (Fail-Closed)
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recovery_section_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(id = R.string.backup_section_recovery_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }

                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = AdminWarningContainer,
                            border = BorderStroke(1.dp, AdminWarning),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recovery_offline_limitation_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = stringResource(id = R.string.cd_warning_icon),
                                    tint = AdminWarning,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.backup_recovery_offline_notice),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        val keyPresenceText = if (uiState.recovery.activeSigningKeyId == null) {
                            "Belum ada active signing key pada metadata database."
                        } else if (uiState.recovery.activeKeyPresentInLocalKeystore) {
                            "Key aktif (${uiState.recovery.activeSigningKeyId}) tersedia di Android Keystore perangkat ini."
                        } else {
                            "Key aktif (${uiState.recovery.activeSigningKeyId}) TIDAK ditemukan di Android Keystore perangkat ini (skenario perangkat baru/restore). Signing tetap diblokir sampai key baru diotorisasi oleh Root Key."
                        }
                        Text(
                            text = keyPresenceText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("recovery_local_key_status"),
                        )

                        OutlinedButton(
                            onClick = onRequestPrepareRecoveryKey,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("recovery_prepare_key_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.backup_recovery_prepare_key_button),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }

                        if (uiState.recovery.pendingRecoveryKeys.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Keypair Pengganti (PENDING):",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                uiState.recovery.pendingRecoveryKeys.forEach { key ->
                                    val selected = key.keyId == uiState.recovery.selectedRecoveryKeyId
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clickable { onSelectRecoveryKey(key.keyId) },
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(
                                                text = "${key.keyId} (${key.status.name})",
                                                style = MaterialTheme.typography.labelLarge,
                                            )
                                            Text(
                                                text = "Fingerprint: ${key.publicKeyFingerprint?.take(24) ?: "-"}…",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Checkbox, enabled = !uiState.isBusy) {
                                    onToggleOldDeviceUnused(!uiState.recovery.oldDeviceNoLongerUsedConfirmed)
                                }
                                .padding(vertical = 4.dp)
                                .testTag("recovery_confirm_old_unused_checkbox"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(
                                checked = uiState.recovery.oldDeviceNoLongerUsedConfirmed,
                                onCheckedChange = null,
                                enabled = !uiState.isBusy,
                            )
                            Text(
                                text = stringResource(id = R.string.backup_recovery_owner_check_1),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Checkbox, enabled = !uiState.isBusy) {
                                    onToggleOldDeviceDeactivated(!uiState.recovery.oldDeviceOperationallyDeactivatedConfirmed)
                                }
                                .padding(vertical = 4.dp)
                                .testTag("recovery_confirm_old_deactivated_checkbox"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(
                                checked = uiState.recovery.oldDeviceOperationallyDeactivatedConfirmed,
                                onCheckedChange = null,
                                enabled = !uiState.isBusy,
                            )
                            Text(
                                text = stringResource(id = R.string.backup_recovery_owner_check_2),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }

                        OutlinedTextField(
                            value = uiState.recovery.rootEnvelopeInput,
                            onValueChange = onUpdateRootEnvelope,
                            label = { Text(stringResource(id = R.string.backup_recovery_envelope_label)) },
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recovery_root_envelope_input"),
                        )

                        if (uiState.recovery.recoveryFeedbackMessage != null) {
                            Text(
                                text = uiState.recovery.recoveryFeedbackMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminSuccess,
                            )
                        }

                        if (!uiState.recovery.rootPublicKeyProvisioned || uiState.recovery.recoveryBlockedMessage != null) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = AdminErrorContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("recovery_blocked_banner"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Block,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = stringResource(id = R.string.backup_recovery_blocked_title),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                        Text(
                                            text = uiState.recovery.recoveryBlockedMessage
                                                ?: "Root public key tepercaya dan protokol Root authorization resmi belum diprovision pada build ini. Aktivasi perangkat pengganti bersifat fail-closed (RECOVERY_NOT_AUTHORIZED) dan tidak dapat dilewati dengan PIN lokal atau password backup.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = onRequestSubmitRootAuth,
                            enabled = !uiState.isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("recovery_submit_root_button"),
                        ) {
                            Text(stringResource(id = R.string.backup_recovery_submit_root_button))
                        }
                    }
                }
            }
        }
    }

    uiState.createBackupDialog?.let { dialog ->
        CreateBackupDialog(
            state = dialog,
            isBusy = uiState.isBusy,
            onNoteChange = onUpdateCreateNote,
            onConfirm = onSubmitCreateBackup,
            onDismiss = onCancelCreateDialog,
        )
    }

    if (uiState.restoreFlow.showRestoreConfirmDialog && uiState.restoreFlow.validatedPreview != null) {
        RestoreConfirmDialog(
            preview = uiState.restoreFlow.validatedPreview,
            errorMessage = uiState.restoreFlow.restoreDialogError,
            isBusy = uiState.isBusy,
            onConfirm = onConfirmRestore,
            onDismiss = onDismissRestoreConfirm,
        )
    }

    if (uiState.recovery.pendingPinAction != null) {
        RecoveryPinDialog(
            errorMessage = uiState.recovery.recoveryPinDialogError,
            isBusy = uiState.isBusy,
            onConfirm = onConfirmRecoveryPin,
            onDismiss = onDismissRecoveryPin,
        )
    }
}

@Composable
private fun OperationStatusBanner(
    status: BackupOperationStatus,
    onDismiss: () -> Unit,
) {
    when (status) {
        BackupOperationStatus.Idle -> Unit
        is BackupOperationStatus.InProgress -> {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = AdminInfoContainer,
                border = BorderStroke(1.dp, AdminInfo),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_progress_card"),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = status.phaseLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = AdminInfo,
                    )
                }
            }
        }
        is BackupOperationStatus.ExportSuccess -> {
            StatusBannerCard(
                containerColor = AdminSuccessContainer,
                borderColor = AdminSuccess,
                icon = Icons.Filled.CheckCircle,
                title = "Backup Terenkripsi Berhasil Diekspor",
                body = "ID: ${status.result.backupRecord.backupId} • ${status.result.totalEncryptedBytes} byte • Digest: ${status.result.integrityDigestSha256Hex.take(20)}…",
                testTag = "backup_status_banner",
                onDismiss = onDismiss,
            )
        }
        is BackupOperationStatus.RestoreSuccess -> {
            val keyNote = if (status.result.localSigningKeyAvailable) {
                "Signing key aktif tersedia di Android Keystore perangkat ini."
            } else {
                "Signing key perangkat lama tidak ada di Android Keystore perangkat ini; gunakan prosedur Administrator Recovery."
            }
            StatusBannerCard(
                containerColor = AdminSuccessContainer,
                borderColor = AdminSuccess,
                icon = Icons.Filled.CheckCircle,
                title = "Restore Database Berhasil & Terverifikasi",
                body = "Backup ${status.result.backupId} (schema v${status.result.schemaVersion}) dipulihkan. $keyNote",
                testTag = "backup_status_banner",
                onDismiss = onDismiss,
            )
        }
        is BackupOperationStatus.Error -> {
            StatusBannerCard(
                containerColor = AdminErrorContainer,
                borderColor = MaterialTheme.colorScheme.error,
                icon = Icons.Outlined.ErrorOutline,
                title = "Operasi Gagal (${status.code?.name ?: "ERROR"})",
                body = status.message,
                testTag = "backup_status_banner",
                onDismiss = onDismiss,
            )
        }
        is BackupOperationStatus.Cancelled -> {
            StatusBannerCard(
                containerColor = AdminWarningContainer,
                borderColor = AdminWarning,
                icon = Icons.Outlined.Cancel,
                title = "Operasi Dibatalkan",
                body = status.message,
                testTag = "backup_status_banner",
                onDismiss = onDismiss,
            )
        }
        is BackupOperationStatus.RecoveryBlocked -> {
            StatusBannerCard(
                containerColor = AdminErrorContainer,
                borderColor = MaterialTheme.colorScheme.error,
                icon = Icons.Outlined.Block,
                title = "Recovery Diblokir (Fail-Closed)",
                body = status.message,
                testTag = "backup_status_banner",
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun StatusBannerCard(
    containerColor: androidx.compose.ui.graphics.Color,
    borderColor: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    testTag: String,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = borderColor,
                modifier = Modifier.size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, color = borderColor)
                Text(text = body, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.action_close))
            }
        }
    }
}

@Composable
private fun BackupHistoryItem(record: BackupRecord) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_history_row_${record.backupId}"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = record.backupId,
                    style = MaterialTheme.typography.labelLarge,
                )
                val statusColor = when (record.status) {
                    BackupStatus.EXPORTED, BackupStatus.VERIFIED, BackupStatus.RESTORED -> AdminSuccess
                    BackupStatus.CREATED -> AdminInfo
                    BackupStatus.REJECTED -> MaterialTheme.colorScheme.error
                }
                Text(
                    text = record.status.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                )
            }
            Text(
                text = "${formatEpoch(record.createdAt)} • schema v${record.schemaVersion} • app ${record.appVersion}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${record.cipherSuite} + ${record.kdfId} • ${record.fileSize ?: 0L} byte",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CreateBackupDialog(
    state: CreateBackupDialogState,
    isBusy: Boolean,
    onNoteChange: (String) -> Unit,
    onConfirm: (password: String, passwordConfirmation: String, adminPin: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var passwordConfirm by remember { mutableStateOf("") }
    var adminPin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(id = R.string.backup_create_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(
                        id = R.string.backup_create_dialog_file,
                        state.displayName ?: state.destinationUri,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(id = R.string.backup_password_label)) },
                    singleLine = true,
                    isError = state.errorField == "password",
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_create_password_input"),
                )
                OutlinedTextField(
                    value = passwordConfirm,
                    onValueChange = { passwordConfirm = it },
                    label = { Text(stringResource(id = R.string.backup_password_confirm_label)) },
                    singleLine = true,
                    isError = state.errorField == "passwordConfirmation",
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_create_password_confirm_input"),
                )
                OutlinedTextField(
                    value = state.note,
                    onValueChange = onNoteChange,
                    label = { Text(stringResource(id = R.string.backup_note_label)) },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_create_note_input"),
                )
                OutlinedTextField(
                    value = adminPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) adminPin = it },
                    label = { Text(stringResource(id = R.string.backup_pin_reauth_label)) },
                    singleLine = true,
                    isError = state.errorField == "pin",
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_create_pin_input"),
                )
                if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = password
                    val c = passwordConfirm
                    val pin = adminPin
                    password = ""
                    passwordConfirm = ""
                    adminPin = ""
                    onConfirm(p, c, pin)
                },
                enabled = !isBusy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("backup_create_confirm_button"),
            ) {
                Text(stringResource(id = R.string.backup_create_submit))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    password = ""
                    passwordConfirm = ""
                    adminPin = ""
                    onDismiss()
                },
                enabled = !isBusy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("backup_create_cancel_button"),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
        modifier = Modifier.testTag("backup_create_dialog"),
    )
}

@Composable
private fun RestoreConfirmDialog(
    preview: com.sumberbarokah.adminapp.core.backup.ValidatedBackupPreview,
    errorMessage: String?,
    isBusy: Boolean,
    onConfirm: (adminPin: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var adminPin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(id = R.string.backup_restore_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(id = R.string.backup_restore_confirm_body, preview.backupId),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = adminPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) adminPin = it },
                    label = { Text(stringResource(id = R.string.backup_pin_reauth_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_restore_pin_input"),
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val pin = adminPin
                    adminPin = ""
                    onConfirm(pin)
                },
                enabled = !isBusy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("backup_restore_confirm_button"),
            ) {
                Text(stringResource(id = R.string.backup_restore_confirm_submit))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    adminPin = ""
                    onDismiss()
                },
                enabled = !isBusy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("backup_restore_dialog_cancel_button"),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
        modifier = Modifier.testTag("backup_restore_confirm_dialog"),
    )
}

@Composable
private fun RecoveryPinDialog(
    errorMessage: String?,
    isBusy: Boolean,
    onConfirm: (adminPin: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var adminPin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(id = R.string.backup_recovery_pin_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(id = R.string.security_reauth_prompt),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = adminPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) adminPin = it },
                    label = { Text(stringResource(id = R.string.backup_pin_reauth_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recovery_pin_input"),
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val pin = adminPin
                    adminPin = ""
                    onConfirm(pin)
                },
                enabled = !isBusy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("recovery_pin_confirm_button"),
            ) {
                Text(stringResource(id = R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    adminPin = ""
                    onDismiss()
                },
                enabled = !isBusy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("recovery_pin_cancel_button"),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
        modifier = Modifier.testTag("recovery_pin_dialog"),
    )
}

private fun resolveDisplayName(context: Context, uri: Uri): String? = try {
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx) else null
        } else {
            null
        }
    }
} catch (_: Throwable) {
    null
}

private fun formatEpoch(epochMs: Long): String =
    SimpleDateFormat("dd MMM yyyy HH:mm", Locale.forLanguageTag("id-ID")).format(Date(epochMs))
