package com.sumberbarokah.adminapp.feature.credits

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminError
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntry
import com.sumberbarokah.adminapp.domain.model.CreditLedgerEntryType
import com.sumberbarokah.adminapp.domain.model.CreditLot
import com.sumberbarokah.adminapp.domain.model.CreditLotStatus
import com.sumberbarokah.adminapp.domain.model.CustomerModel
import com.sumberbarokah.adminapp.domain.usecase.credit.CreditLotDetail
import com.sumberbarokah.adminapp.feature.plans.CommercialFormatters

@Composable
internal fun CreditDetailPane(
    detail: CreditLotDetail?,
    isLoading: Boolean,
    errorMessage: String?,
    isSubmitting: Boolean,
    onOpenAdjust: (CreditLot, Int) -> Unit,
    onOpenReverse: (CreditLot, CreditLedgerEntry, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        isLoading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.testTag("credit_detail_loading"))
            }
        }
        errorMessage != null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("credit_detail_error"),
                )
            }
        }
        detail == null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(id = R.string.credits_select_lot_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("credit_detail_empty_hint"),
                )
            }
        }
        else -> {
            val lot = detail.lot
            val isPartnerTenant = detail.tenant?.customerModel == CustomerModel.PERFUME_PARTNER_CREDIT
            val canAdjust = isPartnerTenant && lot.status != CreditLotStatus.REVOKED && !isSubmitting

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .testTag("credit_detail_pane"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                                text = lot.lotId,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("credit_detail_lot_id"),
                            )
                            CreditLotStatusBadge(status = lot.status)
                        }

                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(id = R.string.credits_remaining_balance_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = detail.remainingBalance.toString(),
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("credit_detail_remaining_balance"),
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = stringResource(id = R.string.credits_granted_quantity_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = lot.grantedQuantity.toString(),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                        CreditMetaRow(
                            label = stringResource(id = R.string.credits_product_label),
                            value = detail.product?.let { "${it.name} (${it.productId})" } ?: lot.productId,
                        )
                        CreditMetaRow(
                            label = stringResource(id = R.string.credits_tenant_label),
                            value = detail.tenant?.let { "${it.displayName} (${it.tenantId})" } ?: lot.tenantId,
                        )
                        CreditMetaRow(
                            label = stringResource(id = R.string.credits_received_at_label),
                            value = "${CommercialFormatters.formatEpochLocal(lot.receivedAt)}\nUTC: ${CommercialFormatters.formatEpochUtc(lot.receivedAt)}",
                        )
                        CreditMetaRow(
                            label = stringResource(id = R.string.credits_expires_at_label),
                            value = "${CommercialFormatters.formatEpochLocal(lot.expiresAt)}\nUTC: ${CommercialFormatters.formatEpochUtc(lot.expiresAt)}",
                        )
                        if (lot.sourcePaymentIdRef != null) {
                            CreditMetaRow(
                                label = stringResource(id = R.string.credits_source_payment_label),
                                value = lot.sourcePaymentIdRef,
                            )
                        }

                        if (detail.isExpiredByClock && lot.status == CreditLotStatus.ACTIVE) {
                            Text(
                                text = stringResource(id = R.string.credits_expired_clock_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        if (isPartnerTenant && lot.status != CreditLotStatus.REVOKED) {
                            OutlinedButton(
                                onClick = { onOpenAdjust(lot, detail.remainingBalance) },
                                enabled = canAdjust,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("credit_adjust_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.credits_adjust_button),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }

                LaundryReconciliationBlockedBanner()

                Text(
                    text = stringResource(id = R.string.credits_ledger_history_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(id = R.string.credits_ledger_append_only_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (detail.ledgerEntries.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.credits_ledger_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    detail.ledgerEntries.forEach { entry ->
                        val isReversible = isPartnerTenant &&
                            entry.entryType != CreditLedgerEntryType.GRANT &&
                            entry.entryType != CreditLedgerEntryType.REVERSAL &&
                            entry.entryId !in detail.reversedEntryIds
                        CreditLedgerEntryCard(
                            entry = entry,
                            isAlreadyReversed = entry.entryId in detail.reversedEntryIds,
                            canReverse = isReversible && !isSubmitting,
                            onReverse = { onOpenReverse(lot, entry, detail.remainingBalance) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreditLedgerEntryCard(
    entry: CreditLedgerEntry,
    isAlreadyReversed: Boolean,
    canReverse: Boolean,
    onReverse: () -> Unit,
) {
    val deltaColor = if (entry.quantityDelta >= 0) AdminSuccess else AdminError
    val deltaText = if (entry.quantityDelta >= 0) "+${entry.quantityDelta}" else "${entry.quantityDelta}"

    Card(
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("credit_ledger_entry_${entry.entryId}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CreditLedgerTypeBadge(entryType = entry.entryType)
                    CreditEvidenceBadge(status = entry.evidenceStatus)
                }
                Text(
                    text = deltaText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = deltaColor,
                )
            }
            Text(
                text = "${entry.entryId} • ${CommercialFormatters.formatEpochLocal(entry.occurredAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!entry.sourceReference.isNullOrBlank()) {
                Text(
                    text = stringResource(id = R.string.credits_source_ref_format, entry.sourceReference),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!entry.note.isNullOrBlank()) {
                Text(
                    text = entry.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (isAlreadyReversed) {
                Text(
                    text = stringResource(id = R.string.credits_already_reversed_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (
                entry.entryType != CreditLedgerEntryType.GRANT &&
                entry.entryType != CreditLedgerEntryType.REVERSAL
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = onReverse,
                        enabled = canReverse,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("credit_reverse_entry_button_${entry.entryId}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.credits_reverse_button),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreditMetaRow(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
