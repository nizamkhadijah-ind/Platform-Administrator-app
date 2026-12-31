package com.sumberbarokah.adminapp.feature.products

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductFormDialog(
    formState: ProductFormState,
    selectableIntegrationStatuses: List<IntegrationStatus>,
    isSubmitting: Boolean,
    onUpdateForm: ((ProductFormState) -> ProductFormState) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isEdit = formState.mode is ProductFormMode.Edit
    val canEditProductId = when (val mode = formState.mode) {
        ProductFormMode.Create -> true
        is ProductFormMode.Edit -> mode.canEditProductId
    }
    val isLaundryLocked = formState.mode is ProductFormMode.Edit && formState.mode.isLaundryCore
    val isPosProduct = formState.mode is ProductFormMode.Edit &&
        formState.mode.originalProductId == PlatformProductIds.POS_PARFUM

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("product_form_dialog"),
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = if (isEdit) {
                    stringResource(id = R.string.product_form_edit_title)
                } else {
                    stringResource(id = R.string.product_form_create_title)
                },
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = formState.productId,
                    onValueChange = { value -> onUpdateForm { it.copy(productId = value.uppercase()) } },
                    label = { Text(stringResource(id = R.string.product_field_product_id)) },
                    supportingText = {
                        Text(
                            if (canEditProductId) {
                                stringResource(id = R.string.product_field_product_id_helper)
                            } else {
                                stringResource(id = R.string.product_field_product_id_locked)
                            },
                        )
                    },
                    enabled = canEditProductId && !isSubmitting,
                    isError = formState.errorField == "productId",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_form_product_id_input"),
                )

                OutlinedTextField(
                    value = formState.name,
                    onValueChange = { value -> onUpdateForm { it.copy(name = value) } },
                    label = { Text(stringResource(id = R.string.product_field_name)) },
                    enabled = !isSubmitting,
                    isError = formState.errorField == "name",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_form_name_input"),
                )

                OutlinedTextField(
                    value = formState.applicationId,
                    onValueChange = { value -> onUpdateForm { it.copy(applicationId = value) } },
                    label = { Text(stringResource(id = R.string.product_field_application_id)) },
                    enabled = !isSubmitting,
                    isError = formState.errorField == "applicationId",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_form_application_id_input"),
                )

                OutlinedTextField(
                    value = formState.androidNamespace,
                    onValueChange = { value -> onUpdateForm { it.copy(androidNamespace = value) } },
                    label = { Text(stringResource(id = R.string.product_field_namespace)) },
                    enabled = !isSubmitting,
                    isError = formState.errorField == "androidNamespace",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_form_namespace_input"),
                )

                OutlinedTextField(
                    value = formState.currentContractVersion,
                    onValueChange = { value -> onUpdateForm { it.copy(currentContractVersion = value) } },
                    label = { Text(stringResource(id = R.string.product_field_contract_version)) },
                    enabled = !isSubmitting,
                    isError = formState.errorField == "currentContractVersion",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_form_contract_version_input"),
                )

                OutlinedTextField(
                    value = formState.adapterKey,
                    onValueChange = { value -> onUpdateForm { it.copy(adapterKey = value.lowercase()) } },
                    label = { Text(stringResource(id = R.string.product_field_adapter_key)) },
                    enabled = !isSubmitting,
                    isError = formState.errorField == "adapterKey",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_form_adapter_key_input"),
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(id = R.string.product_field_integration_status),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        selectableIntegrationStatuses.forEach { option ->
                            val label = when (option) {
                                IntegrationStatus.DISABLED_PENDING_CONTRACT ->
                                    stringResource(id = R.string.product_integration_pending_contract)
                                IntegrationStatus.DISABLED ->
                                    stringResource(id = R.string.product_integration_disabled)
                                IntegrationStatus.ENABLED ->
                                    stringResource(id = R.string.product_integration_enabled)
                            }
                            FilterChip(
                                selected = formState.integrationStatus == option,
                                onClick = { onUpdateForm { it.copy(integrationStatus = option) } },
                                enabled = !isSubmitting,
                                label = { Text(label) },
                                modifier = Modifier.testTag("product_form_integration_${option.name.lowercase()}"),
                            )
                        }
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = AdminWarningContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = when {
                                isLaundryLocked -> stringResource(id = R.string.product_laundry_integration_locked_note)
                                isPosProduct && formState.integrationStatus == IntegrationStatus.ENABLED ->
                                    stringResource(id = R.string.product_pos_form_enabled_check_note)
                                isPosProduct -> stringResource(id = R.string.product_pos_qr_pending_body)
                                else -> stringResource(id = R.string.product_integration_disabled_note)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = AdminWarning,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = formState.metadataJson,
                    onValueChange = { value -> onUpdateForm { it.copy(metadataJson = value) } },
                    label = { Text(stringResource(id = R.string.product_field_metadata_json)) },
                    supportingText = { Text(stringResource(id = R.string.product_field_metadata_helper)) },
                    enabled = !isSubmitting,
                    isError = formState.errorField == "metadataJson",
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_form_metadata_input"),
                )

                if (isEdit) {
                    OutlinedTextField(
                        value = formState.reason,
                        onValueChange = { value -> onUpdateForm { it.copy(reason = value) } },
                        label = { Text(stringResource(id = R.string.product_field_reason)) },
                        enabled = !isSubmitting,
                        isError = formState.errorField == "reason",
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("product_form_reason_input"),
                    )
                }

                if (formState.fieldError != null) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("product_form_error_banner"),
                    ) {
                        Text(
                            text = formState.fieldError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("product_form_submit_button"),
            ) {
                if (isSubmitting) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(stringResource(id = R.string.action_saving))
                    }
                } else {
                    Text(
                        if (isEdit) {
                            stringResource(id = R.string.action_save_changes)
                        } else {
                            stringResource(id = R.string.action_save_product)
                        },
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("product_form_cancel_button"),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}
