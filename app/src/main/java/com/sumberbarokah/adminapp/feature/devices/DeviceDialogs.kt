package com.sumberbarokah.adminapp.feature.devices

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R

@Composable
fun DeviceActionReauthDialog(
    state: DeviceActionDialogState,
    isSubmitting: Boolean,
    onReasonChange: (String) -> Unit,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pinInput by remember(state.device.id, state.action) { mutableStateOf("") }
    var pinVisible by remember(state.device.id, state.action) { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { pinInput = "" }
    }

    val titleRes = when (state.action) {
        DeviceReauthActionType.AUTHORIZE -> R.string.device_dialog_authorize_title
        DeviceReauthActionType.SUSPEND -> R.string.device_dialog_suspend_title
        DeviceReauthActionType.REJECT -> R.string.device_dialog_reject_title
        DeviceReauthActionType.REVOKE -> R.string.device_dialog_revoke_title
        DeviceReauthActionType.RECOVER -> R.string.device_dialog_recover_title
        DeviceReauthActionType.DELETE -> R.string.device_dialog_delete_title
    }
    val bodyRes = when (state.action) {
        DeviceReauthActionType.AUTHORIZE -> R.string.device_dialog_authorize_body
        DeviceReauthActionType.SUSPEND -> R.string.device_dialog_suspend_body
        DeviceReauthActionType.REJECT -> R.string.device_dialog_reject_body
        DeviceReauthActionType.REVOKE -> R.string.device_dialog_revoke_body
        DeviceReauthActionType.RECOVER -> R.string.device_dialog_recover_body
        DeviceReauthActionType.DELETE -> R.string.device_dialog_delete_body
    }
    val confirmRes = when (state.action) {
        DeviceReauthActionType.AUTHORIZE -> R.string.device_action_authorize
        DeviceReauthActionType.SUSPEND -> R.string.device_action_suspend
        DeviceReauthActionType.REJECT -> R.string.device_action_reject
        DeviceReauthActionType.REVOKE -> R.string.device_action_revoke
        DeviceReauthActionType.RECOVER -> R.string.device_action_recover
        DeviceReauthActionType.DELETE -> R.string.device_action_delete
    }
    val isDestructive = state.action == DeviceReauthActionType.REVOKE ||
        state.action == DeviceReauthActionType.DELETE
    val canSubmit = !isSubmitting && state.reason.trim().isNotEmpty() && pinInput.isNotEmpty()

    AlertDialog(
        onDismissRequest = {
            if (!isSubmitting) {
                pinInput = ""
                onDismiss()
            }
        },
        icon = {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = stringResource(id = R.string.cd_security_shield_icon),
                tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(text = stringResource(id = titleRes))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(id = bodyRes, state.device.deviceId),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (state.action == DeviceReauthActionType.RECOVER) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("device_recover_identity_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(id = R.string.device_dialog_recover_identity_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    id = R.string.device_dialog_identity_product_tenant,
                                    state.device.productId,
                                    state.tenantName?.let { "$it (${state.device.tenantId})" }
                                        ?: state.device.tenantId,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = state.device.deviceId,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(id = R.string.device_dialog_recover_history_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (state.action == DeviceReauthActionType.DELETE) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("device_delete_confirm_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = state.device.deviceLabel ?: state.device.deviceId,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = state.device.deviceId,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = stringResource(
                                    id = R.string.device_dialog_delete_tenant_info,
                                    state.tenantName?.let { "$it (${state.device.tenantId})" }
                                        ?: state.device.tenantId,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = stringResource(id = R.string.device_dialog_delete_scope_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    label = { Text(text = stringResource(id = R.string.device_field_reason)) },
                    enabled = !isSubmitting,
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_action_reason_input"),
                )

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { raw ->
                        if (raw.all { it.isDigit() } && raw.length <= 12) {
                            pinInput = raw
                        }
                    },
                    label = { Text(text = stringResource(id = R.string.security_current_pin_label)) },
                    enabled = !isSubmitting,
                    singleLine = true,
                    visualTransformation = if (pinVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    trailingIcon = {
                        IconButton(
                            onClick = { pinVisible = !pinVisible },
                            enabled = !isSubmitting,
                        ) {
                            Icon(
                                imageVector = if (pinVisible) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = stringResource(id = R.string.cd_toggle_pin_visibility),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_action_pin_input"),
                )

                state.errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("device_action_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val submitted = pinInput
                    pinInput = ""
                    onConfirm(submitted)
                },
                enabled = canSubmit,
                colors = if (isDestructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("device_action_confirm_button"),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(text = stringResource(id = confirmRes))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    pinInput = ""
                    onDismiss()
                },
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("device_action_cancel_button"),
            ) {
                Text(text = stringResource(id = R.string.action_cancel))
            }
        },
    )
}

/**
 * Dialog transfer perangkat (T07).
 *
 * Target pengganti HANYA dapat dipilih dari daftar perangkat `PENDING` milik tenant dan produk
 * yang sama (hasil registrasi QR tervalidasi). Sengaja TIDAK menyediakan input teks bebas `device_id`.
 */
@Composable
fun DeviceTransferDialog(
    state: DeviceTransferDialogState,
    isSubmitting: Boolean,
    onSelectTarget: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pinInput by remember(state.sourceDevice.id) { mutableStateOf("") }
    var pinVisible by remember(state.sourceDevice.id) { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { pinInput = "" }
    }

    val selectedTarget = state.selectedTarget
    val canSubmit = !isSubmitting &&
        selectedTarget != null &&
        state.reason.trim().isNotEmpty() &&
        pinInput.isNotEmpty()

    AlertDialog(
        onDismissRequest = {
            if (!isSubmitting) {
                pinInput = ""
                onDismiss()
            }
        },
        title = {
            Text(text = stringResource(id = R.string.device_transfer_dialog_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.device_transfer_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Ringkasan sumber -> tujuan
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_transfer_summary_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.device_transfer_source_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = state.sourceDevice.deviceLabel
                                ?: state.sourceDevice.deviceId,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = state.sourceDevice.deviceId,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.device_transfer_target_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = selectedTarget?.let { it.deviceLabel ?: it.deviceId }
                                ?: stringResource(id = R.string.device_transfer_target_unselected),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        selectedTarget?.let {
                            Text(
                                text = it.deviceId,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(id = R.string.device_transfer_pick_target_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (state.eligibleTargets.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.device_transfer_no_eligible_targets),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.eligibleTargets.forEach { candidate ->
                            val isSelected = candidate.id == state.selectedTargetInternalId
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(enabled = !isSubmitting) {
                                        onSelectTarget(candidate.id)
                                    }
                                    .testTag("device_transfer_target_${candidate.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { onSelectTarget(candidate.id) },
                                        enabled = !isSubmitting,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = candidate.deviceLabel ?: candidate.deviceId,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = candidate.deviceId,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    label = { Text(text = stringResource(id = R.string.device_field_reason)) },
                    enabled = !isSubmitting,
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_transfer_reason_input"),
                )

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { raw ->
                        if (raw.all { it.isDigit() } && raw.length <= 12) {
                            pinInput = raw
                        }
                    },
                    label = { Text(text = stringResource(id = R.string.security_current_pin_label)) },
                    enabled = !isSubmitting,
                    singleLine = true,
                    visualTransformation = if (pinVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    trailingIcon = {
                        IconButton(
                            onClick = { pinVisible = !pinVisible },
                            enabled = !isSubmitting,
                        ) {
                            Icon(
                                imageVector = if (pinVisible) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = stringResource(id = R.string.cd_toggle_pin_visibility),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_transfer_pin_input"),
                )

                state.errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("device_transfer_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val submitted = pinInput
                    pinInput = ""
                    onConfirm(submitted)
                },
                enabled = canSubmit,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("device_transfer_confirm_button"),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(text = stringResource(id = R.string.device_transfer_confirm_button))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    pinInput = ""
                    onDismiss()
                },
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("device_transfer_cancel_button"),
            ) {
                Text(text = stringResource(id = R.string.action_cancel))
            }
        },
    )
}
