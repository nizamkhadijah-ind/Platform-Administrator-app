package com.sumberbarokah.adminapp.feature.tenants

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.domain.model.TenantStatus

@Composable
fun TenantStatusConfirmDialog(
    state: TenantStatusConfirmState,
    isSubmitting: Boolean,
    onReasonChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val titleRes = when (state.targetStatus) {
        TenantStatus.ACTIVE -> R.string.tenant_confirm_activate_title
        TenantStatus.SUSPENDED -> R.string.tenant_confirm_suspend_title
        TenantStatus.CLOSED -> R.string.tenant_confirm_close_title
    }
    val bodyText = when (state.targetStatus) {
        TenantStatus.ACTIVE -> stringResource(id = R.string.tenant_confirm_activate_body, state.tenant.displayName)
        TenantStatus.SUSPENDED -> stringResource(id = R.string.tenant_confirm_suspend_body, state.tenant.displayName)
        TenantStatus.CLOSED -> stringResource(id = R.string.tenant_confirm_close_body, state.tenant.displayName)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = titleRes)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    enabled = !isSubmitting,
                    label = { Text(text = stringResource(id = R.string.tenant_field_reason)) },
                    isError = state.errorMessage != null,
                    supportingText = state.errorMessage?.let { err -> { Text(text = err) } },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_status_reason_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting,
                colors = if (state.targetStatus == TenantStatus.CLOSED) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tenant_status_confirm_button"),
            ) {
                Text(
                    text = if (isSubmitting) {
                        stringResource(id = R.string.action_saving)
                    } else {
                        stringResource(id = R.string.action_confirm)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tenant_status_cancel_button"),
            ) {
                Text(text = stringResource(id = R.string.action_cancel))
            }
        },
    )
}

/**
 * Dialog edit metadata tenant.
 *
 * Sengaja TIDAK menyediakan input bebas untuk `tenant_id`, `centralBusinessId`,
 * `product_id`, maupun dropdown `customerModel`.
 */
@Composable
fun TenantMetadataEditDialog(
    state: TenantMetadataEditState,
    isSubmitting: Boolean,
    onUpdate: ((TenantMetadataEditState) -> TenantMetadataEditState) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.tenant_edit_metadata_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.tenant_edit_identity_locked_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${state.productIdReadOnly} • ${state.tenantIdReadOnly}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                OutlinedTextField(
                    value = state.displayName,
                    onValueChange = { value -> onUpdate { it.copy(displayName = value) } },
                    enabled = !isSubmitting,
                    singleLine = true,
                    isError = state.errorField == "displayName",
                    label = { Text(text = stringResource(id = R.string.tenant_field_display_name)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_edit_display_name_input"),
                )
                OutlinedTextField(
                    value = state.ownerName,
                    onValueChange = { value -> onUpdate { it.copy(ownerName = value) } },
                    enabled = !isSubmitting,
                    singleLine = true,
                    isError = state.errorField == "ownerName",
                    label = { Text(text = stringResource(id = R.string.tenant_field_owner_name_optional)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_edit_owner_name_input"),
                )
                OutlinedTextField(
                    value = state.contactPhone,
                    onValueChange = { value -> onUpdate { it.copy(contactPhone = value) } },
                    enabled = !isSubmitting,
                    singleLine = true,
                    isError = state.errorField == "contactPhone",
                    label = { Text(text = stringResource(id = R.string.tenant_field_contact_phone_optional)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_edit_contact_phone_input"),
                )
                OutlinedTextField(
                    value = state.email,
                    onValueChange = { value -> onUpdate { it.copy(email = value) } },
                    enabled = !isSubmitting,
                    singleLine = true,
                    isError = state.errorField == "email",
                    label = { Text(text = stringResource(id = R.string.tenant_field_email_optional)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_edit_email_input"),
                )
                OutlinedTextField(
                    value = state.businessReference,
                    onValueChange = { value -> onUpdate { it.copy(businessReference = value) } },
                    enabled = !isSubmitting,
                    singleLine = true,
                    isError = state.errorField == "businessReference",
                    label = { Text(text = stringResource(id = R.string.tenant_field_business_reference_optional)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_edit_business_reference_input"),
                )
                OutlinedTextField(
                    value = state.notes,
                    onValueChange = { value -> onUpdate { it.copy(notes = value) } },
                    enabled = !isSubmitting,
                    minLines = 2,
                    maxLines = 4,
                    isError = state.errorField == "notes",
                    label = { Text(text = stringResource(id = R.string.tenant_field_notes_optional)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_edit_notes_input"),
                )
                OutlinedTextField(
                    value = state.reason,
                    onValueChange = { value -> onUpdate { it.copy(reason = value) } },
                    enabled = !isSubmitting,
                    minLines = 2,
                    maxLines = 3,
                    isError = state.errorField == "reason",
                    label = { Text(text = stringResource(id = R.string.tenant_field_reason)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tenant_edit_reason_input"),
                )

                if (state.fieldError != null) {
                    Text(
                        text = state.fieldError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("tenant_edit_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tenant_edit_save_button"),
            ) {
                Text(
                    text = if (isSubmitting) {
                        stringResource(id = R.string.action_saving)
                    } else {
                        stringResource(id = R.string.action_save_changes)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tenant_edit_cancel_button"),
            ) {
                Text(text = stringResource(id = R.string.action_cancel))
            }
        },
    )
}
