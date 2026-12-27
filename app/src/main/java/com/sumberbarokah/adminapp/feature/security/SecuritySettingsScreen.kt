package com.sumberbarokah.adminapp.feature.security

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminErrorContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyLifecycleAction
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySettingsScreen(
    uiState: SecurityUiState,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    onChangePin: (currentPin: String, newPin: String, newPinConfirmation: String) -> Unit,
    onRequestGenerateNewKey: () -> Unit,
    onRequestKeyAction: (keyId: String, action: SigningKeyLifecycleAction) -> Unit,
    onExportPublicKey: (keyId: String) -> Unit,
    onDismissExportedPublicKey: () -> Unit,
    onConfirmPendingKeyAction: (currentPin: String, reason: String) -> Unit,
    onDismissPendingKeyAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onNavigateBack)

    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var newPinConfirm by remember { mutableStateOf("") }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("security_settings_scaffold"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.security_settings_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("security_settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.cd_navigate_back),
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
                // Ringkasan status keamanan & protokol pending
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
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = stringResource(id = R.string.cd_security_shield_icon),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.security_status_section_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text(
                            text = stringResource(
                                id = R.string.security_status_device_value,
                                uiState.deviceStatus?.name ?: "-",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = AdminInfoContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(id = R.string.security_pending_protocol_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminInfo,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                        OutlinedButton(
                            onClick = onLockApp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("security_lock_app_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(id = R.string.cd_offline_status_icon),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.security_lock_now_button),
                                modifier = Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                // Ubah PIN Administrator (wajib autentikasi ulang dengan PIN lama)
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
                        Text(
                            text = stringResource(id = R.string.security_change_pin_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        OutlinedTextField(
                            value = currentPin,
                            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) currentPin = it },
                            label = { Text(stringResource(id = R.string.security_current_pin_label)) },
                            singleLine = true,
                            isError = uiState.pinChangeErrorField == "currentPin",
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("change_pin_current_input"),
                        )
                        OutlinedTextField(
                            value = newPin,
                            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) newPin = it },
                            label = { Text(stringResource(id = R.string.security_new_pin_label)) },
                            supportingText = { Text(stringResource(id = R.string.security_pin_helper)) },
                            singleLine = true,
                            isError = uiState.pinChangeErrorField == "pin",
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("change_pin_new_input"),
                        )
                        OutlinedTextField(
                            value = newPinConfirm,
                            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) newPinConfirm = it },
                            label = { Text(stringResource(id = R.string.security_new_pin_confirm_label)) },
                            singleLine = true,
                            isError = uiState.pinChangeErrorField == "pinConfirmation",
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("change_pin_confirm_input"),
                        )

                        if (uiState.pinChangeErrorMessage != null) {
                            Text(
                                text = uiState.pinChangeErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("change_pin_error_text"),
                            )
                        }
                        if (uiState.pinChangeSuccessMessage != null) {
                            Text(
                                text = uiState.pinChangeSuccessMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminSuccess,
                                modifier = Modifier.testTag("change_pin_success_text"),
                            )
                        }

                        Button(
                            onClick = {
                                val old = currentPin
                                val next = newPin
                                val confirm = newPinConfirm
                                currentPin = ""
                                newPin = ""
                                newPinConfirm = ""
                                onChangePin(old, next, confirm)
                            },
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("change_pin_submit_button"),
                        ) {
                            Text(
                                text = stringResource(id = R.string.security_change_pin_submit),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                // Signing Keys metadata (Android Keystore — tanpa private key)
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
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Key,
                                    contentDescription = stringResource(id = R.string.cd_signing_key_icon),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.security_keys_section_title),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }

                        Text(
                            text = stringResource(id = R.string.security_keys_section_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (uiState.keyActionErrorMessage != null) {
                            Text(
                                text = uiState.keyActionErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (uiState.keyActionSuccessMessage != null) {
                            Text(
                                text = uiState.keyActionSuccessMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminSuccess,
                            )
                        }

                        Button(
                            onClick = onRequestGenerateNewKey,
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("security_generate_key_button"),
                        ) {
                            Text(
                                text = stringResource(id = R.string.security_generate_key_button),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }

                        if (uiState.signingKeys.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.security_keys_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            uiState.signingKeys.forEachIndexed { index, key ->
                                if (index > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                }
                                SigningKeyMetadataRow(
                                    signingKey = key,
                                    isSubmitting = uiState.isSubmitting,
                                    onExportPublicKey = { onExportPublicKey(key.keyId) },
                                    onActivate = {
                                        onRequestKeyAction(key.keyId, SigningKeyLifecycleAction.ACTIVATE)
                                    },
                                    onRetire = {
                                        onRequestKeyAction(key.keyId, SigningKeyLifecycleAction.RETIRE)
                                    },
                                    onRevoke = {
                                        onRequestKeyAction(key.keyId, SigningKeyLifecycleAction.REVOKE)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    uiState.exportedPublicKey?.let { exported ->
        PublicKeyExportDialog(
            export = exported,
            onDismiss = onDismissExportedPublicKey,
        )
    }

    uiState.pendingKeyAction?.let { pending ->
        KeyActionReauthDialog(
            pendingAction = pending,
            isSubmitting = uiState.isSubmitting,
            errorMessage = uiState.reauthDialogError,
            onConfirm = onConfirmPendingKeyAction,
            onDismiss = onDismissPendingKeyAction,
        )
    }
}

@Composable
private fun SigningKeyMetadataRow(
    signingKey: SigningKey,
    isSubmitting: Boolean,
    onExportPublicKey: () -> Unit,
    onActivate: () -> Unit,
    onRetire: () -> Unit,
    onRevoke: () -> Unit,
) {
    val (statusBg, statusFg, statusIcon) = when (signingKey.status) {
        SigningKeyStatus.ACTIVE -> Triple(AdminSuccessContainer, AdminSuccess, Icons.Filled.CheckCircle)
        SigningKeyStatus.PENDING -> Triple(AdminInfoContainer, AdminInfo, Icons.Outlined.Schedule)
        SigningKeyStatus.RETIRED -> Triple(AdminWarningContainer, AdminWarning, Icons.Outlined.WarningAmber)
        SigningKeyStatus.REVOKED -> Triple(AdminErrorContainer, MaterialTheme.colorScheme.error, Icons.Outlined.Block)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("signing_key_row_${signingKey.keyId}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = signingKey.keyId,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = MaterialTheme.shapes.small,
                color = statusBg,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusFg,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = signingKey.status.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusFg,
                    )
                }
            }
        }
        Text(
            text = stringResource(
                id = R.string.security_key_algorithm_label,
                signingKey.algorithm ?: stringResource(id = R.string.security_key_algorithm_pending),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                id = R.string.security_key_fingerprint_label,
                signingKey.publicKeyFingerprint?.take(24)?.plus("…") ?: "-",
            ),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onExportPublicKey,
                enabled = !isSubmitting,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("export_public_key_${signingKey.keyId}"),
            ) {
                Text(stringResource(id = R.string.security_export_public_key_button))
            }
            if (signingKey.status == SigningKeyStatus.PENDING) {
                Button(
                    onClick = onActivate,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("activate_key_${signingKey.keyId}"),
                ) {
                    Text(stringResource(id = R.string.security_activate_key_button))
                }
            }
        }
        if (signingKey.status == SigningKeyStatus.ACTIVE || signingKey.status == SigningKeyStatus.PENDING) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onRetire,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("retire_key_${signingKey.keyId}"),
                ) {
                    Text(stringResource(id = R.string.security_retire_key_button))
                }
                OutlinedButton(
                    onClick = onRevoke,
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("revoke_key_${signingKey.keyId}"),
                ) {
                    Text(stringResource(id = R.string.security_revoke_key_button))
                }
            }
        }
    }
}

@Composable
private fun PublicKeyExportDialog(
    export: PublicKeyExport,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.security_public_key_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Key ID: ${export.keyId}",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = "Fingerprint SHA-256:",
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = export.publicKeyFingerprint,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
                Text(
                    text = "Public Key (PEM):",
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = export.publicKeyPem,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("public_key_dialog_close_button"),
            ) {
                Text(stringResource(id = R.string.action_close))
            }
        },
        modifier = Modifier.testTag("public_key_export_dialog"),
    )
}

@Composable
private fun KeyActionReauthDialog(
    pendingAction: PendingKeyAction,
    isSubmitting: Boolean,
    errorMessage: String?,
    onConfirm: (currentPin: String, reason: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    val requiresReason = pendingAction is PendingKeyAction.ChangeLifecycle
    val titleRes = when (pendingAction) {
        PendingKeyAction.GenerateNewKey -> R.string.security_reauth_generate_key_title
        is PendingKeyAction.ChangeLifecycle -> when (pendingAction.action) {
            SigningKeyLifecycleAction.ACTIVATE -> R.string.security_reauth_activate_key_title
            SigningKeyLifecycleAction.RETIRE -> R.string.security_reauth_retire_key_title
            SigningKeyLifecycleAction.REVOKE -> R.string.security_reauth_revoke_key_title
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(id = titleRes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(id = R.string.security_reauth_prompt),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pin = it },
                    label = { Text(stringResource(id = R.string.security_current_pin_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reauth_pin_input"),
                )
                if (requiresReason) {
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text(stringResource(id = R.string.security_key_reason_label)) },
                        enabled = !isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reauth_reason_input"),
                    )
                }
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
                    val enteredPin = pin
                    val enteredReason = reason
                    pin = ""
                    onConfirm(enteredPin, enteredReason)
                },
                enabled = !isSubmitting,
                modifier = Modifier.testTag("reauth_confirm_button"),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(id = R.string.action_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}
