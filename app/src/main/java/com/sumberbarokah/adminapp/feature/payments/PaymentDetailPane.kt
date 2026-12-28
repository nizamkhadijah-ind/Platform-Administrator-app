package com.sumberbarokah.adminapp.feature.payments

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Splitscreen
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminError
import com.sumberbarokah.adminapp.core.ui.theme.AdminErrorContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.Payment
import com.sumberbarokah.adminapp.domain.model.PaymentAllocation
import com.sumberbarokah.adminapp.domain.model.PaymentStatus
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentDetail
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentPolicy
import com.sumberbarokah.adminapp.domain.usecase.payment.PaymentVerificationDecision
import com.sumberbarokah.adminapp.feature.plans.CommercialFormatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentDetailPane(
    detail: PaymentDetail?,
    proofAccessStatus: ProofAccessStatus,
    isLoading: Boolean,
    isSubmitting: Boolean,
    errorMessage: String?,
    onAttachProof: () -> Unit,
    onRequestDecision: (Payment, PaymentVerificationDecision) -> Unit,
    onOpenAllocate: (Payment, Long) -> Unit,
    onRetryLoad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        isLoading && detail == null -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.testTag("payment_detail_loading"))
            }
        }
        errorMessage != null && detail == null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(
                        onClick = onRetryLoad,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("payment_detail_retry_button"),
                    ) {
                        Text(text = stringResource(id = R.string.payments_retry_button))
                    }
                }
            }
        }
        detail == null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(id = R.string.payments_select_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        else -> {
            val payment = detail.payment
            val canVerifyOrReject = payment.status == PaymentStatus.RECORDED ||
                payment.status == PaymentStatus.PENDING_VERIFICATION
            val canAllocate = payment.status == PaymentStatus.VERIFIED && detail.remainingAmount > 0L
            val canAttachProof = PaymentPolicy.canAttachOrUpdateProof(payment.status)
            val progress = if (payment.amount > 0L) {
                (detail.totalAllocated.toFloat() / payment.amount.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .testTag("payment_detail_content"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header card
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
                                text = payment.paymentId,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("payment_detail_code"),
                            )
                            PaymentStatusBadge(
                                status = payment.status,
                                modifier = Modifier.testTag("payment_detail_status_badge"),
                            )
                        }

                        Text(
                            text = CommercialFormatters.formatMoney(payment.amount, payment.currency),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("payment_detail_amount"),
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PaymentMethodBadge(method = payment.method)
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                        DetailMetaRow(
                            label = stringResource(id = R.string.payments_label_product),
                            value = detail.product?.let { "${it.name} (${it.productId})" } ?: payment.productId,
                        )
                        DetailMetaRow(
                            label = stringResource(id = R.string.payments_label_tenant),
                            value = detail.tenant?.let { "${it.displayName} (${it.tenantId})" } ?: payment.tenantId,
                        )
                        DetailMetaRow(
                            label = stringResource(id = R.string.payments_label_reference),
                            value = payment.referenceNumber ?: "-",
                        )
                        DetailMetaRow(
                            label = stringResource(id = R.string.payments_label_paid_at),
                            value = payment.paidAt?.let { CommercialFormatters.formatEpochLocal(it) } ?: "-",
                        )
                        DetailMetaRow(
                            label = stringResource(id = R.string.payments_label_verified_at),
                            value = payment.verifiedAt?.let { CommercialFormatters.formatEpochLocal(it) } ?: "-",
                        )
                        DetailMetaRow(
                            label = stringResource(id = R.string.payments_label_note),
                            value = payment.verificationNote ?: "-",
                        )
                    }
                }

                // Action buttons card (verifikasi, tolak, void)
                if (canVerifyOrReject) {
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
                            Text(
                                text = stringResource(id = R.string.payments_actions_section_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(id = R.string.payments_reauth_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onRequestDecision(payment, PaymentVerificationDecision.VERIFY) },
                                    enabled = !isSubmitting,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("payment_verify_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(id = R.string.payments_verify_button),
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onRequestDecision(payment, PaymentVerificationDecision.REJECT) },
                                    enabled = !isSubmitting,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("payment_reject_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Cancel,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(id = R.string.payments_reject_button),
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onRequestDecision(payment, PaymentVerificationDecision.VOID) },
                                enabled = !isSubmitting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("payment_void_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Block,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.payments_void_button),
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                    }
                }

                // Proof card (SAF status)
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.payments_proof_section_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                        ProofStatusBanner(proofAccessStatus)
                        if (canAttachProof) {
                            OutlinedButton(
                                onClick = onAttachProof,
                                enabled = !isSubmitting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("payment_attach_proof_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AttachFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = if (payment.proofUri.isNullOrBlank()) {
                                        stringResource(id = R.string.payments_attach_proof_button)
                                    } else {
                                        stringResource(id = R.string.payments_replace_proof_button)
                                    },
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                    }
                }

                // Allocation card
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Splitscreen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.payments_allocation_section_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = stringResource(id = R.string.payments_allocated_total_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = CommercialFormatters.formatMoney(detail.totalAllocated, payment.currency),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.testTag("payment_detail_allocated_total"),
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = stringResource(id = R.string.payments_remaining_amount_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = CommercialFormatters.formatMoney(detail.remainingAmount, payment.currency),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (detail.remainingAmount > 0L && payment.status == PaymentStatus.VERIFIED) {
                                        AdminSuccess
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.testTag("payment_detail_remaining_amount"),
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (payment.status != PaymentStatus.VERIFIED) {
                            Text(
                                text = stringResource(id = R.string.payments_allocation_requires_verified),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (canAllocate) {
                            Button(
                                onClick = { onOpenAllocate(payment, detail.remainingAmount) },
                                enabled = !isSubmitting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("payment_allocate_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Splitscreen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.payments_allocate_button),
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }

                        if (detail.allocations.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.payments_no_allocations),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            detail.allocations.forEach { allocation ->
                                AllocationItemRow(
                                    allocation = allocation,
                                    currency = payment.currency,
                                    auditId = detail.allocationAuditIds[allocation.id],
                                )
                            }
                        }
                    }
                }

                // Audit trail card
                if (detail.paymentAuditEvents.isNotEmpty()) {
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
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.payments_audit_section_title),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            detail.paymentAuditEvents.take(10).forEach { event ->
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
                                            text = event.action,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                        Text(
                                            text = event.reason ?: "-",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = "${CommercialFormatters.formatEpochLocal(event.occurredAt)} • ID: ${event.id.take(8)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }
}

@Composable
private fun ProofStatusBanner(status: ProofAccessStatus) {
    val (bg, fg, icon, title, subtitle) = when (status) {
        ProofAccessStatus.NoProof -> ProofBannerSpec(
            bg = MaterialTheme.colorScheme.surfaceVariant,
            fg = MaterialTheme.colorScheme.onSurfaceVariant,
            icon = Icons.Outlined.Info,
            title = stringResource(id = R.string.payments_proof_none),
            subtitle = stringResource(id = R.string.payments_proof_none_hint),
        )
        is ProofAccessStatus.Accessible -> ProofBannerSpec(
            bg = AdminSuccessContainer,
            fg = AdminSuccess,
            icon = Icons.Outlined.CheckCircle,
            title = status.displayName,
            subtitle = "${status.mimeType} • ${PaymentProofAccess.formatFileSize(status.sizeBytes)}",
        )
        ProofAccessStatus.AccessRevoked -> ProofBannerSpec(
            bg = AdminWarningContainer,
            fg = AdminWarning,
            icon = Icons.Outlined.WarningAmber,
            title = stringResource(id = R.string.payments_proof_revoked),
            subtitle = stringResource(id = R.string.payments_proof_revoked_hint),
        )
        ProofAccessStatus.MissingOrDeleted -> ProofBannerSpec(
            bg = AdminErrorContainer,
            fg = AdminError,
            icon = Icons.Outlined.ErrorOutline,
            title = stringResource(id = R.string.payments_proof_missing),
            subtitle = stringResource(id = R.string.payments_proof_missing_hint),
        )
        is ProofAccessStatus.UnsupportedFormat -> ProofBannerSpec(
            bg = AdminErrorContainer,
            fg = AdminError,
            icon = Icons.Outlined.ErrorOutline,
            title = stringResource(id = R.string.payments_proof_unsupported),
            subtitle = status.mimeType ?: "-",
        )
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("payment_proof_status_banner"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.labelMedium, color = fg)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = fg)
            }
        }
    }
}

@Composable
private fun AllocationItemRow(
    allocation: PaymentAllocation,
    currency: String,
    auditId: String?,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = AdminInfoContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, AdminInfo.copy(alpha = 0.2f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("payment_allocation_item_${allocation.id}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AllocationTargetBadge(targetType = allocation.targetType)
                Text(
                    text = CommercialFormatters.formatMoney(allocation.allocatedAmount, currency),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Text(
                text = "Target ID: ${allocation.targetId}",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = buildString {
                    append(CommercialFormatters.formatEpochLocal(allocation.createdAt))
                    if (auditId != null) {
                        append(" • Audit: ${auditId.take(8)}")
                    }
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DetailMetaRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private data class ProofBannerSpec(
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val subtitle: String,
)
