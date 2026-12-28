package com.sumberbarokah.adminapp.feature.payments

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.PaymentAllocationTargetType
import com.sumberbarokah.adminapp.domain.model.PaymentMethod
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.Subscription
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentPolicy
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentVerificationDecision
import com.sumberbarokah.adminapp.feature.plans.CommercialFormatters

@Composable
fun RecordPaymentDialog(
    form: RecordPaymentFormState,
    products: List<Product>,
    tenants: List<Tenant>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onProductSelected: (String) -> Unit,
    onUpdateForm: ((RecordPaymentFormState) -> RecordPaymentFormState) -> Unit,
    onPickProof: () -> Unit,
    onClearProof: () -> Unit,
    onSubmit: () -> Unit,
) {
    val matchingTenants = tenants.filter { it.productId == form.productId }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(
                text = stringResource(id = R.string.payments_record_dialog_title),
                modifier = Modifier.testTag("record_payment_dialog_title"),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = form.paymentId,
                    onValueChange = { value -> onUpdateForm { it.copy(paymentId = value) } },
                    label = { Text(stringResource(id = R.string.payments_field_code_optional)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("record_payment_code_input"),
                )

                Text(
                    text = stringResource(id = R.string.payments_label_product),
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
                            selected = form.productId == product.productId,
                            onClick = { onProductSelected(product.productId) },
                            enabled = !isSubmitting,
                            label = { Text(product.name) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("record_payment_product_${product.productId}"),
                        )
                    }
                }

                Text(
                    text = stringResource(id = R.string.payments_label_tenant),
                    style = MaterialTheme.typography.labelMedium,
                )
                if (matchingTenants.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.payments_no_tenants_for_product),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        matchingTenants.forEach { tenant ->
                            FilterChip(
                                selected = form.tenantId == tenant.tenantId,
                                onClick = { onUpdateForm { it.copy(tenantId = tenant.tenantId) } },
                                enabled = !isSubmitting,
                                label = { Text(tenant.displayName) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("record_payment_tenant_${tenant.tenantId}"),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = form.amountInput,
                    onValueChange = { value ->
                        val digits = value.filter { it.isDigit() }
                        onUpdateForm { it.copy(amountInput = digits) }
                    },
                    label = { Text(stringResource(id = R.string.payments_field_amount)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("record_payment_amount_input"),
                )

                OutlinedTextField(
                    value = form.currency,
                    onValueChange = { value ->
                        onUpdateForm { it.copy(currency = value.uppercase().take(3)) }
                    },
                    label = { Text(stringResource(id = R.string.payments_field_currency)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("record_payment_currency_input"),
                )

                Text(
                    text = stringResource(id = R.string.payments_field_method),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaymentMethod.entries.forEach { method ->
                        FilterChip(
                            selected = form.method == method,
                            onClick = { onUpdateForm { it.copy(method = method) } },
                            enabled = !isSubmitting,
                            label = {
                                Text(
                                    when (method) {
                                        PaymentMethod.CASH -> stringResource(id = R.string.payment_method_cash)
                                        PaymentMethod.BANK_TRANSFER -> stringResource(id = R.string.payment_method_bank_transfer)
                                        PaymentMethod.OTHER -> stringResource(id = R.string.payment_method_other)
                                    },
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("record_payment_method_${method.name}"),
                        )
                    }
                }

                Text(
                    text = stringResource(id = R.string.payments_field_initial_status),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaymentPolicy.ALLOWED_INITIAL_STATUSES.forEach { status ->
                        FilterChip(
                            selected = form.initialStatus == status,
                            onClick = { onUpdateForm { it.copy(initialStatus = status) } },
                            enabled = !isSubmitting,
                            label = {
                                Text(
                                    if (status == PaymentStatus.PENDING_VERIFICATION) {
                                        stringResource(id = R.string.payment_status_pending)
                                    } else {
                                        stringResource(id = R.string.payment_status_recorded)
                                    },
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("record_payment_status_${status.name}"),
                        )
                    }
                }

                OutlinedTextField(
                    value = form.referenceNumber,
                    onValueChange = { value -> onUpdateForm { it.copy(referenceNumber = value) } },
                    label = { Text(stringResource(id = R.string.payments_field_reference_optional)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("record_payment_reference_input"),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = form.paidNow,
                        onCheckedChange = { checked -> onUpdateForm { it.copy(paidNow = checked) } },
                        enabled = !isSubmitting,
                    )
                    Text(
                        text = stringResource(id = R.string.payments_field_paid_now),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                // SAF Proof Attachment
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onPickProof,
                        enabled = !isSubmitting,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("record_payment_pick_proof_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AttachFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = form.proofDisplayName ?: stringResource(id = R.string.payments_attach_proof_optional),
                            modifier = Modifier.padding(start = 6.dp),
                            maxLines = 1,
                        )
                    }
                    if (form.proofUri != null) {
                        IconButton(
                            onClick = onClearProof,
                            enabled = !isSubmitting,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Clear,
                                contentDescription = stringResource(id = R.string.cd_clear_payment_proof),
                            )
                        }
                    }
                }

                if (form.errorMessage != null) {
                    Text(
                        text = form.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("record_payment_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !isSubmitting && matchingTenants.isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("record_payment_submit_button"),
            ) {
                Text(stringResource(id = R.string.payments_save_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.payments_cancel_button))
            }
        },
    )
}

@Composable
fun VerifyPaymentDialog(
    state: VerifyPaymentDialogState,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onNoteChanged: (String) -> Unit,
    onPinChanged: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val titleRes = when (state.decision) {
        PaymentVerificationDecision.VERIFY -> R.string.payments_dialog_verify_title
        PaymentVerificationDecision.REJECT -> R.string.payments_dialog_reject_title
        PaymentVerificationDecision.VOID -> R.string.payments_dialog_void_title
    }
    val noteRequired = state.decision != PaymentVerificationDecision.VERIFY

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(
                text = stringResource(id = titleRes),
                modifier = Modifier.testTag("verify_payment_dialog_title"),
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "${state.payment.paymentId} • ${CommercialFormatters.formatMoney(state.payment.amount, state.payment.currency)}",
                    style = MaterialTheme.typography.titleSmall,
                )
                OutlinedTextField(
                    value = state.note,
                    onValueChange = onNoteChanged,
                    label = {
                        Text(
                            if (noteRequired) {
                                stringResource(id = R.string.payments_field_note_required)
                            } else {
                                stringResource(id = R.string.payments_field_note_optional)
                            },
                        )
                    },
                    enabled = !isSubmitting,
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("verify_payment_note_input"),
                )
                OutlinedTextField(
                    value = state.pinInput,
                    onValueChange = onPinChanged,
                    label = { Text(stringResource(id = R.string.payments_field_admin_pin)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("verify_payment_pin_input"),
                )
                if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("verify_payment_error"),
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
                    .testTag("verify_payment_confirm_button"),
            ) {
                Text(stringResource(id = R.string.payments_confirm_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.payments_cancel_button))
            }
        },
    )
}

@Composable
fun AllocatePaymentDialog(
    state: AllocatePaymentDialogState,
    subscriptions: List<Subscription>,
    creditLots: List<CreditLot>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onTargetTypeChanged: (PaymentAllocationTargetType) -> Unit,
    onTargetSelected: (String) -> Unit,
    onAmountChanged: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val matchingSubscriptions = subscriptions.filter {
        it.productId == state.payment.productId && it.tenantId == state.payment.tenantId
    }
    val matchingCreditLots = creditLots.filter {
        it.productId == state.payment.productId && it.tenantId == state.payment.tenantId
    }
    val parsedAmount = state.amountInput.toLongOrNull() ?: 0L
    val overLimit = parsedAmount > state.remainingAmount

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(
                text = stringResource(id = R.string.payments_allocate_dialog_title),
                modifier = Modifier.testTag("allocate_payment_dialog_title"),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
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
                            text = state.payment.paymentId,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Text(
                            text = "${stringResource(id = R.string.payments_remaining_amount_label)}: ${CommercialFormatters.formatMoney(state.remainingAmount, state.payment.currency)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Text(
                    text = stringResource(id = R.string.payments_field_target_type),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaymentAllocationTargetType.entries.forEach { targetType ->
                        FilterChip(
                            selected = state.targetType == targetType,
                            onClick = { onTargetTypeChanged(targetType) },
                            enabled = !isSubmitting,
                            label = {
                                Text(
                                    if (targetType == PaymentAllocationTargetType.SUBSCRIPTION) {
                                        stringResource(id = R.string.payment_target_subscription)
                                    } else {
                                        stringResource(id = R.string.payment_target_credit_lot)
                                    },
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("allocate_target_type_${targetType.name}"),
                        )
                    }
                }

                Text(
                    text = stringResource(id = R.string.payments_field_target_entity),
                    style = MaterialTheme.typography.labelMedium,
                )
                when (state.targetType) {
                    PaymentAllocationTargetType.SUBSCRIPTION -> {
                        if (matchingSubscriptions.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.payments_no_matching_subscriptions),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("allocate_no_targets_message"),
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                matchingSubscriptions.forEach { sub ->
                                    FilterChip(
                                        selected = state.selectedTargetId == sub.id,
                                        onClick = { onTargetSelected(sub.id) },
                                        enabled = !isSubmitting,
                                        label = { Text(sub.subscriptionId) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("allocate_target_item_${sub.subscriptionId}"),
                                    )
                                }
                            }
                        }
                    }
                    PaymentAllocationTargetType.CREDIT_LOT -> {
                        if (matchingCreditLots.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.payments_no_matching_credit_lots),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("allocate_no_targets_message"),
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                matchingCreditLots.forEach { lot ->
                                    FilterChip(
                                        selected = state.selectedTargetId == lot.id,
                                        onClick = { onTargetSelected(lot.id) },
                                        enabled = !isSubmitting,
                                        label = { Text(lot.lotId) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("allocate_target_item_${lot.lotId}"),
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = state.amountInput,
                    onValueChange = onAmountChanged,
                    label = { Text(stringResource(id = R.string.payments_field_allocate_amount)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    isError = overLimit,
                    supportingText = {
                        if (overLimit) {
                            Text(stringResource(id = R.string.payments_allocate_exceeds_remaining))
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("allocate_payment_amount_input"),
                )

                if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("allocate_payment_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !isSubmitting && !overLimit && state.selectedTargetId.isNotBlank() && parsedAmount > 0L,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("allocate_payment_submit_button"),
            ) {
                Text(stringResource(id = R.string.payments_allocate_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.payments_cancel_button))
            }
        },
    )
}
