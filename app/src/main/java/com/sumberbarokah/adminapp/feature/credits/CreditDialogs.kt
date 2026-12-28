package com.sumberbarokah.adminapp.feature.credits

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.Tenant
import com.sumberbarokah.adminapp.domain.usecase.common.CreditPolicy
import com.sumberbarokah.adminapp.feature.plans.CommercialFormatters
import java.time.Instant
import java.time.ZoneOffset

@Composable
internal fun GrantCreditLotDialog(
    state: GrantCreditDialogState,
    eligiblePartnerTenants: List<Tenant>,
    verifiedPayments: List<Payment>,
    isSubmitting: Boolean,
    onUpdate: ((GrantCreditDialogState) -> GrantCreditDialogState) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedTenant = eligiblePartnerTenants.firstOrNull { it.tenantId == state.tenantId }
    val matchingPayments = verifiedPayments.filter {
        selectedTenant != null && it.tenantId == selectedTenant.tenantId && it.productId == selectedTenant.productId
    }
    val previewExpiry = CreditPolicy.calculatePartnerCreditExpiryEpochMs(
        receivedAtEpochMs = state.receivedAtEpochMs,
        monthsToAdd = CreditPolicy.PARTNER_CREDIT_VALIDITY_MONTHS,
    )
    val nowMs = System.currentTimeMillis()
    val elevenMonthsAgoMs = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).minusMonths(11).toInstant().toEpochMilli()
    val thirteenMonthsAgoMs = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).minusMonths(13).toInstant().toEpochMilli()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("grant_credit_dialog"),
        title = { Text(text = stringResource(id = R.string.credits_grant_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.credits_partner_only_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text(
                    text = stringResource(id = R.string.credits_field_tenant),
                    style = MaterialTheme.typography.labelMedium,
                )
                if (eligiblePartnerTenants.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.credits_no_partner_tenants),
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
                        eligiblePartnerTenants.forEach { tenant ->
                            FilterChip(
                                selected = state.tenantId == tenant.tenantId,
                                onClick = {
                                    onUpdate { it.copy(tenantId = tenant.tenantId, sourcePaymentId = "") }
                                },
                                label = { Text("${tenant.displayName} (${tenant.tenantId})") },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("grant_tenant_chip_${tenant.tenantId}"),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = state.lotId,
                    onValueChange = { v -> onUpdate { it.copy(lotId = v) } },
                    label = { Text(stringResource(id = R.string.credits_field_lot_id_optional)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_lot_id_input"),
                )

                OutlinedTextField(
                    value = state.quantityInput,
                    onValueChange = { v -> onUpdate { it.copy(quantityInput = v.filter { ch -> ch.isDigit() }) } },
                    label = { Text(stringResource(id = R.string.credits_field_quantity)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_quantity_input"),
                )

                Text(
                    text = stringResource(id = R.string.credits_field_received_at_preset),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = kotlin.math.abs(state.receivedAtEpochMs - nowMs) < 3_600_000L,
                        onClick = { onUpdate { it.copy(receivedAtEpochMs = nowMs) } },
                        label = { Text(stringResource(id = R.string.credits_preset_now)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = kotlin.math.abs(state.receivedAtEpochMs - elevenMonthsAgoMs) < 3_600_000L,
                        onClick = { onUpdate { it.copy(receivedAtEpochMs = elevenMonthsAgoMs) } },
                        label = { Text(stringResource(id = R.string.credits_preset_11m_ago)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = kotlin.math.abs(state.receivedAtEpochMs - thirteenMonthsAgoMs) < 3_600_000L,
                        onClick = { onUpdate { it.copy(receivedAtEpochMs = thirteenMonthsAgoMs) } },
                        label = { Text(stringResource(id = R.string.credits_preset_13m_ago)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_expiry_preview_box"),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.credits_expiry_preview_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = CommercialFormatters.formatEpochLocal(previewExpiry),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "UTC: ${CommercialFormatters.formatEpochUtc(previewExpiry)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (matchingPayments.isNotEmpty()) {
                    Text(
                        text = stringResource(id = R.string.credits_field_verified_payment_optional),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = state.sourcePaymentId.isEmpty(),
                            onClick = { onUpdate { it.copy(sourcePaymentId = "") } },
                            label = { Text(stringResource(id = R.string.credits_manual_no_payment)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        matchingPayments.forEach { payment ->
                            FilterChip(
                                selected = state.sourcePaymentId == payment.paymentId,
                                onClick = { onUpdate { it.copy(sourcePaymentId = payment.paymentId) } },
                                label = { Text("${payment.paymentId} (${CommercialFormatters.formatMoney(payment.amount, payment.currency)})") },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = { v -> onUpdate { it.copy(reason = v) } },
                    label = {
                        Text(
                            stringResource(
                                id = if (state.sourcePaymentId.isEmpty()) {
                                    R.string.credits_field_reason_required
                                } else {
                                    R.string.credits_field_reason_optional
                                },
                            ),
                        )
                    },
                    enabled = !isSubmitting,
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_reason_input"),
                )

                if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("grant_dialog_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting && eligiblePartnerTenants.isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("grant_confirm_button"),
            ) {
                Text(text = stringResource(id = R.string.credits_save_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(text = stringResource(id = R.string.credits_cancel_button))
            }
        },
    )
}

@Composable
internal fun ConsumeCreditsFefoDialog(
    state: ConsumeFefoDialogState,
    eligiblePartnerTenants: List<Tenant>,
    isSubmitting: Boolean,
    onUpdate: ((ConsumeFefoDialogState) -> ConsumeFefoDialogState) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val canSubmit = !isSubmitting &&
        state.tenantId.isNotBlank() &&
        state.previewPlan != null &&
        state.previewError == null &&
        state.reason.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("consume_fefo_dialog"),
        title = { Text(text = stringResource(id = R.string.credits_consume_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LaundryReconciliationBlockedBanner()

                Text(
                    text = stringResource(id = R.string.credits_field_tenant),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    eligiblePartnerTenants.forEach { tenant ->
                        FilterChip(
                            selected = state.tenantId == tenant.tenantId,
                            onClick = { onUpdate { it.copy(tenantId = tenant.tenantId) } },
                            label = { Text("${tenant.displayName} (${tenant.tenantId})") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("consume_tenant_chip_${tenant.tenantId}"),
                        )
                    }
                }

                Text(
                    text = stringResource(id = R.string.credits_active_balance_format, state.availableActiveBalance),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("consume_active_balance"),
                )

                OutlinedTextField(
                    value = state.quantityInput,
                    onValueChange = { v -> onUpdate { it.copy(quantityInput = v.filter { ch -> ch.isDigit() }) } },
                    label = { Text(stringResource(id = R.string.credits_field_consume_quantity)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("consume_quantity_input"),
                )

                val plan = state.previewPlan
                if (plan != null) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("consume_fefo_preview"),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(id = R.string.credits_fefo_preview_title),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            plan.items.forEachIndexed { idx, item ->
                                Text(
                                    text = "${idx + 1}. ${item.lotBusinessId}: -${item.quantityToConsume} (sisa ${item.remainingAfter})",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Text(
                                text = stringResource(id = R.string.credits_fefo_remaining_total_format, plan.totalRemainingAfter),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                if (state.previewError != null) {
                    Text(
                        text = state.previewError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("consume_preview_error"),
                    )
                }

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = { v -> onUpdate { it.copy(reason = v) } },
                    label = { Text(stringResource(id = R.string.credits_field_reason_required)) },
                    enabled = !isSubmitting,
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("consume_reason_input"),
                )

                if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("consume_dialog_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = canSubmit,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("consume_confirm_button"),
            ) {
                Text(text = stringResource(id = R.string.credits_confirm_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(text = stringResource(id = R.string.credits_cancel_button))
            }
        },
    )
}

@Composable
internal fun AdjustCreditDialog(
    state: AdjustCreditDialogState,
    isSubmitting: Boolean,
    onUpdate: ((AdjustCreditDialogState) -> AdjustCreditDialogState) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val parsedAmount = state.amountInput.trim().toIntOrNull()
    val delta = if (parsedAmount != null && parsedAmount > 0) {
        if (state.isAddition) parsedAmount else -parsedAmount
    } else {
        null
    }
    val previewBalance = delta?.let { state.currentBalance.toLong() + it.toLong() }
    val willGoNegative = previewBalance != null && previewBalance < 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("adjust_credit_dialog"),
        title = { Text(text = stringResource(id = R.string.credits_adjust_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "${state.lot.lotId} • Saldo saat ini: ${state.currentBalance}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.isAddition,
                        onClick = { onUpdate { it.copy(isAddition = true) } },
                        label = { Text(stringResource(id = R.string.credits_adjust_add)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("adjust_add_chip"),
                    )
                    FilterChip(
                        selected = !state.isAddition,
                        onClick = { onUpdate { it.copy(isAddition = false) } },
                        label = { Text(stringResource(id = R.string.credits_adjust_subtract)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("adjust_subtract_chip"),
                    )
                }
                OutlinedTextField(
                    value = state.amountInput,
                    onValueChange = { v -> onUpdate { it.copy(amountInput = v.filter { ch -> ch.isDigit() }) } },
                    label = { Text(stringResource(id = R.string.credits_field_adjust_amount)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("adjust_amount_input"),
                )
                if (previewBalance != null) {
                    Text(
                        text = stringResource(id = R.string.credits_preview_new_balance_format, previewBalance),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (willGoNegative) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = state.reason,
                    onValueChange = { v -> onUpdate { it.copy(reason = v) } },
                    label = { Text(stringResource(id = R.string.credits_field_reason_required)) },
                    enabled = !isSubmitting,
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("adjust_reason_input"),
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
                onClick = onConfirm,
                enabled = !isSubmitting && delta != null && !willGoNegative && state.reason.trim().isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("adjust_confirm_button"),
            ) {
                Text(text = stringResource(id = R.string.credits_confirm_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(text = stringResource(id = R.string.credits_cancel_button))
            }
        },
    )
}

@Composable
internal fun ReverseCreditDialog(
    state: ReverseCreditDialogState,
    isSubmitting: Boolean,
    onUpdate: ((ReverseCreditDialogState) -> ReverseCreditDialogState) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val reverseDelta = -state.targetEntry.quantityDelta
    val previewBalance = state.currentBalance.toLong() + reverseDelta.toLong()
    val willGoNegative = previewBalance < 0L
    val deltaText = if (reverseDelta >= 0) "+$reverseDelta" else "$reverseDelta"

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("reverse_credit_dialog"),
        title = { Text(text = stringResource(id = R.string.credits_reverse_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Target: ${state.targetEntry.entryId} (${state.targetEntry.entryType.name}, delta ${state.targetEntry.quantityDelta})",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "Delta reversal: $deltaText • Estimasi saldo baru: $previewBalance",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (willGoNegative) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = state.reason,
                    onValueChange = { v -> onUpdate { it.copy(reason = v) } },
                    label = { Text(stringResource(id = R.string.credits_field_reason_required)) },
                    enabled = !isSubmitting,
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reverse_reason_input"),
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
                onClick = onConfirm,
                enabled = !isSubmitting && !willGoNegative && state.reason.trim().isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("reverse_confirm_button"),
            ) {
                Text(text = stringResource(id = R.string.credits_confirm_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(text = stringResource(id = R.string.credits_cancel_button))
            }
        },
    )
}
