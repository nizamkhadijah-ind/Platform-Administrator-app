package com.sumberbarokah.adminapp.feature.security

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun KeyBackupExportDialog(
    state: KeyBackupDialogState,
    isSubmitting: Boolean,
    onSubmit: (password: String, passwordConfirmation: String, adminPin: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember(state.destinationUri) { mutableStateOf("") }
    var confirmPassword by remember(state.destinationUri) { mutableStateOf("") }
    var adminPin by remember(state.destinationUri) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = {
            if (!isSubmitting) {
                password = ""
                confirmPassword = ""
                adminPin = ""
                onDismiss()
            }
        },
        title = { Text(stringResource(id = R.string.security_key_backup_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.security_key_backup_dialog_body, state.keyId),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!state.displayName.isNullOrBlank()) {
                    Text(
                        text = stringResource(id = R.string.security_key_backup_target_file, state.displayName),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = AdminWarningContainer,
                    border = BorderStroke(1.dp, AdminWarning.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = AdminWarning,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.security_key_backup_password_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = AdminWarning,
                        )
                    }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(id = R.string.security_key_backup_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("key_backup_password_input"),
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text(stringResource(id = R.string.security_key_backup_password_confirm_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("key_backup_password_confirm_input"),
                )
                OutlinedTextField(
                    value = adminPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) adminPin = it },
                    label = { Text(stringResource(id = R.string.security_current_pin_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("key_backup_admin_pin_input"),
                )
                if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("key_backup_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val pw = password
                    val cf = confirmPassword
                    val pin = adminPin
                    adminPin = ""
                    onSubmit(pw, cf, pin)
                },
                enabled = !isSubmitting && password.isNotEmpty() && confirmPassword.isNotEmpty() && adminPin.isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("key_backup_submit_button"),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(id = R.string.security_key_backup_submit_button))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    password = ""
                    confirmPassword = ""
                    adminPin = ""
                    onDismiss()
                },
                enabled = !isSubmitting,
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
        modifier = Modifier.testTag("key_backup_export_dialog"),
    )
}

@Composable
internal fun KeyBackupRestoreDialog(
    state: KeyRestoreDialogState,
    isSubmitting: Boolean,
    onValidate: (password: String) -> Unit,
    onToggleConfirmReplace: (Boolean) -> Unit,
    onConfirmRestore: (password: String, adminPin: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember(state.sourceUri) { mutableStateOf("") }
    var adminPin by remember(state.sourceUri) { mutableStateOf("") }
    val preview = state.preview
    val requiresReplaceConfirm = preview?.willReplaceDifferentActiveKey == true

    AlertDialog(
        onDismissRequest = {
            if (!isSubmitting && !state.isValidating) {
                password = ""
                adminPin = ""
                onDismiss()
            }
        },
        title = { Text(stringResource(id = R.string.security_key_restore_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.security_key_restore_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!state.displayName.isNullOrBlank()) {
                    Text(
                        text = stringResource(id = R.string.security_key_restore_source_file, state.displayName),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(id = R.string.security_key_restore_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    enabled = !isSubmitting && !state.isValidating && preview == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("key_restore_password_input"),
                )

                if (preview == null) {
                    OutlinedButton(
                        onClick = { onValidate(password) },
                        enabled = !isSubmitting && !state.isValidating && password.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("key_restore_validate_button"),
                    ) {
                        if (state.isValidating) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(id = R.string.security_key_restore_validate_button))
                        }
                    }
                } else {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = AdminSuccessContainer,
                        border = BorderStroke(1.dp, AdminSuccess.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("key_restore_preview_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = AdminSuccess,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.security_key_restore_preview_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AdminSuccess,
                                )
                            }
                            Text(
                                text = "ID Kunci: ${preview.keyId}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                            Text(
                                text = "Kode Pengenal Kunci: ${preview.fingerprintSha256}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            )
                            Text(
                                text = "Dibuat: ${formatKeyBackupDate(preview.createdAtEpochMs)} • Versi app: ${preview.appVersion}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (requiresReplaceConfirm) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = AdminWarningContainer,
                            border = BorderStroke(1.dp, AdminWarning.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(
                                    id = R.string.security_key_restore_replace_warning,
                                    preview.activeKeyIdToReplace.orEmpty(),
                                    preview.keyId,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminWarning,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(
                                    value = state.confirmReplaceActive,
                                    enabled = !isSubmitting,
                                    role = Role.Checkbox,
                                    onValueChange = onToggleConfirmReplace,
                                )
                                .testTag("key_restore_confirm_replace_checkbox"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(
                                checked = state.confirmReplaceActive,
                                onCheckedChange = null,
                                enabled = !isSubmitting,
                            )
                            Text(
                                text = stringResource(id = R.string.security_key_restore_confirm_replace_label),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = adminPin,
                        onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) adminPin = it },
                        label = { Text(stringResource(id = R.string.security_current_pin_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        enabled = !isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("key_restore_admin_pin_input"),
                    )
                }

                if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("key_restore_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            if (preview != null) {
                Button(
                    onClick = {
                        val pw = password
                        val pin = adminPin
                        adminPin = ""
                        onConfirmRestore(pw, pin)
                    },
                    enabled = !isSubmitting &&
                        adminPin.isNotEmpty() &&
                        (!requiresReplaceConfirm || state.confirmReplaceActive),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("key_restore_submit_button"),
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(id = R.string.security_key_restore_submit_button))
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    password = ""
                    adminPin = ""
                    onDismiss()
                },
                enabled = !isSubmitting && !state.isValidating,
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
        modifier = Modifier.testTag("key_backup_restore_dialog"),
    )
}

internal fun formatKeyBackupDate(epochMs: Long): String {
    val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
    return formatter.format(Date(epochMs))
}
