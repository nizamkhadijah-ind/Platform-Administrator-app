package com.sumberbarokah.adminapp.feature.plans

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.domain.model.PlanType
import com.sumberbarokah.adminapp.domain.model.Product

@Composable
fun PlanFormDialog(
    state: PlanFormState,
    products: List<Product>,
    isSubmitting: Boolean,
    onUpdate: ((PlanFormState) -> PlanFormState) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(
                text = stringResource(
                    id = if (state.isEditing) R.string.plan_form_edit_title else R.string.plan_form_create_title,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!state.isEditing) {
                    Text(
                        text = stringResource(id = R.string.plan_field_product),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        products.forEach { product ->
                            FilterChip(
                                selected = state.productId == product.productId,
                                onClick = { onUpdate { it.copy(productId = product.productId) } },
                                label = { Text(product.productId) },
                                modifier = Modifier.testTag("plan_form_product_${product.productId}"),
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(
                            id = R.string.plan_form_identity_locked_note,
                            state.planId,
                            state.productId,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (!state.isEditing) {
                    OutlinedTextField(
                        value = state.planId,
                        onValueChange = { raw -> onUpdate { it.copy(planId = raw.uppercase()) } },
                        label = { Text(stringResource(id = R.string.plan_field_plan_id)) },
                        supportingText = { Text(stringResource(id = R.string.plan_field_plan_id_helper)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("plan_form_plan_id_input"),
                    )
                }

                OutlinedTextField(
                    value = state.name,
                    onValueChange = { raw -> onUpdate { it.copy(name = raw) } },
                    label = { Text(stringResource(id = R.string.plan_field_name)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plan_form_name_input"),
                )

                Text(
                    text = stringResource(id = R.string.plan_field_type),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlanType.entries.forEach { type ->
                        FilterChip(
                            selected = state.planType == type,
                            onClick = { onUpdate { it.copy(planType = type) } },
                            label = { Text(type.name) },
                            modifier = Modifier.testTag("plan_form_type_${type.name}"),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.priceAmountText,
                        onValueChange = { raw -> onUpdate { it.copy(priceAmountText = raw) } },
                        label = { Text(stringResource(id = R.string.plan_field_price)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(0.68f)
                            .testTag("plan_form_price_input"),
                    )
                    OutlinedTextField(
                        value = state.currency,
                        onValueChange = { raw -> onUpdate { it.copy(currency = raw.uppercase()) } },
                        label = { Text(stringResource(id = R.string.plan_field_currency)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(0.32f)
                            .testTag("plan_form_currency_input"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.durationDaysText,
                        onValueChange = { raw -> onUpdate { it.copy(durationDaysText = raw) } },
                        label = { Text(stringResource(id = R.string.plan_field_duration)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("plan_form_duration_input"),
                    )
                    OutlinedTextField(
                        value = state.graceDaysText,
                        onValueChange = { raw -> onUpdate { it.copy(graceDaysText = raw) } },
                        label = { Text(stringResource(id = R.string.plan_field_grace_days)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("plan_form_grace_input"),
                    )
                }

                OutlinedTextField(
                    value = state.maxDevicesText,
                    onValueChange = { raw -> onUpdate { it.copy(maxDevicesText = raw) } },
                    label = { Text(stringResource(id = R.string.plan_field_max_devices_optional)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plan_form_max_devices_input"),
                )

                if (state.isEditing) {
                    OutlinedTextField(
                        value = state.reason,
                        onValueChange = { raw -> onUpdate { it.copy(reason = raw) } },
                        label = { Text(stringResource(id = R.string.plan_field_reason)) },
                        minLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("plan_form_reason_input"),
                    )
                }

                state.errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("plan_form_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("plan_form_submit_button"),
            ) {
                Text(
                    text = stringResource(
                        id = if (isSubmitting) R.string.action_saving
                        else if (state.isEditing) R.string.action_save_changes
                        else R.string.plan_action_save,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}

@Composable
fun EntitlementFormDialog(
    state: EntitlementFormState,
    isSubmitting: Boolean,
    onUpdate: ((EntitlementFormState) -> EntitlementFormState) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(
                text = stringResource(
                    id = if (state.isEditing) R.string.plan_entitlement_edit_title else R.string.plan_entitlement_add_title,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = state.key,
                    onValueChange = { raw -> onUpdate { it.copy(key = raw) } },
                    label = { Text(stringResource(id = R.string.plan_entitlement_key_label)) },
                    enabled = !state.isEditing,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entitlement_key_input"),
                )
                OutlinedTextField(
                    value = state.value,
                    onValueChange = { raw -> onUpdate { it.copy(value = raw) } },
                    label = { Text(stringResource(id = R.string.plan_entitlement_value_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entitlement_value_input"),
                )
                OutlinedTextField(
                    value = state.reason,
                    onValueChange = { raw -> onUpdate { it.copy(reason = raw) } },
                    label = { Text(stringResource(id = R.string.plan_field_reason)) },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entitlement_reason_input"),
                )
                state.errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("entitlement_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("entitlement_submit_button"),
            ) {
                Text(stringResource(id = if (isSubmitting) R.string.action_saving else R.string.action_save_changes))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}

@Composable
fun PlanConfirmDialog(
    state: PlanConfirmDialogState,
    isSubmitting: Boolean,
    onReasonChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isDestructive = state.type == PlanConfirmActionType.DELETE_UNUSED ||
        state.type == PlanConfirmActionType.REMOVE_ENTITLEMENT
    val titleRes = when (state.type) {
        PlanConfirmActionType.ACTIVATE -> R.string.plan_confirm_activate_title
        PlanConfirmActionType.DEACTIVATE -> R.string.plan_confirm_deactivate_title
        PlanConfirmActionType.DELETE_UNUSED -> R.string.plan_confirm_delete_title
        PlanConfirmActionType.REMOVE_ENTITLEMENT -> R.string.plan_confirm_remove_entitlement_title
    }
    val bodyText = when (state.type) {
        PlanConfirmActionType.ACTIVATE -> stringResource(id = R.string.plan_confirm_activate_body, state.targetLabel)
        PlanConfirmActionType.DEACTIVATE -> stringResource(id = R.string.plan_confirm_deactivate_body, state.targetLabel)
        PlanConfirmActionType.DELETE_UNUSED -> stringResource(id = R.string.plan_confirm_delete_body, state.targetLabel)
        PlanConfirmActionType.REMOVE_ENTITLEMENT -> stringResource(id = R.string.plan_confirm_remove_entitlement_body, state.targetLabel)
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(id = titleRes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text = bodyText, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    label = { Text(stringResource(id = R.string.plan_field_reason)) },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plan_confirm_reason_input"),
                )
                state.errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting,
                colors = if (isDestructive) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("plan_confirm_submit_button"),
            ) {
                Text(stringResource(id = if (isSubmitting) R.string.action_saving else R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}
