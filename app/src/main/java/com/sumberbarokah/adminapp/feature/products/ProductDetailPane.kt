package com.sumberbarokah.adminapp.feature.products

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.IntegrationStatus
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.model.ProductStatus
import com.sumberbarokah.adminapp.domain.usecase.product.PosActivationPrerequisites
import com.sumberbarokah.adminapp.domain.usecase.product.ProductDetail

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductDetailPane(
    detail: ProductDetail?,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onEditClick: () -> Unit,
    onToggleStatusClick: (Product, ProductStatus) -> Unit,
    onDeleteClick: (Product) -> Unit,
    onActivatePosIntegrationClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    when {
        isLoading && detail == null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("product_detail_loading"),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
            }
        }

        errorMessage != null && detail == null -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp)
                    .testTag("product_detail_error"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .heightIn(min = 48.dp)
                        .testTag("product_detail_retry_button"),
                ) {
                    Text(stringResource(id = R.string.action_retry))
                }
            }
        }

        detail == null -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp)
                    .testTag("product_detail_empty"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Inventory2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = stringResource(id = R.string.product_detail_select_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        else -> {
            val product = detail.product
            val isLaundry = product.productId == PlatformProductIds.LAUNDRY_MANAGEMENT
            val isPos = product.productId == PlatformProductIds.POS_PARFUM
            val nextStatus = if (product.status == ProductStatus.ACTIVE) {
                ProductStatus.INACTIVE
            } else {
                ProductStatus.ACTIVE
            }

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .testTag("product_detail_content"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header identitas & status terpisah.
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = product.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("product_detail_name"),
                            )
                            Text(
                                text = product.productId,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("product_detail_product_id"),
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ProductStatusBadge(
                                status = product.status,
                                modifier = Modifier.testTag("product_detail_status_badge"),
                            )
                            IntegrationStatusBadge(
                                status = product.integrationStatus,
                                modifier = Modifier.testTag("product_detail_integration_badge"),
                            )
                        }

                        if (!detail.canEditProductId) {
                            Text(
                                text = stringResource(id = R.string.product_field_product_id_locked),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                        DetailMetadataRow(
                            label = stringResource(id = R.string.product_field_application_id),
                            value = product.applicationId ?: "-",
                        )
                        DetailMetadataRow(
                            label = stringResource(id = R.string.product_field_namespace),
                            value = product.androidNamespace ?: "-",
                        )
                        DetailMetadataRow(
                            label = stringResource(id = R.string.product_field_contract_version),
                            value = product.currentContractVersion,
                        )
                        DetailMetadataRow(
                            label = stringResource(id = R.string.product_field_adapter_key),
                            value = product.adapterKey,
                        )
                        DetailMetadataRow(
                            label = stringResource(id = R.string.product_field_metadata_json),
                            value = product.metadataJson,
                        )
                    }
                }

                // Prasyarat aktivasi integrasi POS v2 (live check terpisah dari status produk ACTIVE).
                val posPrereq = detail.posPrerequisites
                if (isPos && posPrereq != null) {
                    PosPrerequisitesCard(
                        prerequisites = posPrereq,
                        integrationEnabled = product.integrationStatus == IntegrationStatus.ENABLED,
                        onActivateClick = onActivatePosIntegrationClick,
                    )
                }

                // Peringatan eksplisit kesiapan QR (tanpa tombol penerbitan QR).
                if (isLaundry || (isPos && product.integrationStatus != IntegrationStatus.ENABLED && posPrereq == null) || detail.qrIssuanceError != null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = AdminWarningContainer,
                        border = BorderStroke(1.dp, AdminWarning.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("product_integration_warning_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = stringResource(id = R.string.cd_warning_icon),
                                tint = AdminWarning,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (isLaundry) {
                                        stringResource(id = R.string.product_laundry_qr_unavailable_title)
                                    } else {
                                        stringResource(id = R.string.product_qr_not_ready_title)
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = AdminWarning,
                                )
                                Text(
                                    text = when {
                                        isLaundry -> stringResource(id = R.string.product_laundry_qr_unavailable_body)
                                        isPos -> detail.qrIssuanceError?.message
                                            ?: stringResource(id = R.string.product_pos_qr_pending_body)
                                        else -> detail.qrIssuanceError?.message
                                            ?: stringResource(id = R.string.product_integration_disabled_note)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                // Ringkasan relasi & histori (tenant, perangkat, paket, dsb.).
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_detail_relations_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.product_relations_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val counts = detail.relatedCounts
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RelationCountBox(
                                label = stringResource(id = R.string.product_relation_tenants),
                                count = counts.tenantsCount,
                                modifier = Modifier.weight(1f),
                            )
                            RelationCountBox(
                                label = stringResource(id = R.string.product_relation_plans),
                                count = counts.plansCount,
                                modifier = Modifier.weight(1f),
                            )
                            RelationCountBox(
                                label = stringResource(id = R.string.product_relation_devices),
                                count = counts.devicesCount,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (counts.totalCount > 0) {
                            Text(
                                text = stringResource(id = R.string.product_history_preserved_note, counts.totalCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                text = stringResource(id = R.string.product_no_relations_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Aksi pengelolaan produk.
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onEditClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("product_edit_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.product_action_edit_metadata),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }

                    OutlinedButton(
                        onClick = { onToggleStatusClick(product, nextStatus) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("product_toggle_status_button"),
                    ) {
                        Icon(
                            imageVector = if (nextStatus == ProductStatus.ACTIVE) {
                                Icons.Outlined.PlayCircleOutline
                            } else {
                                Icons.Outlined.PauseCircleOutline
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (nextStatus == ProductStatus.ACTIVE) {
                                stringResource(id = R.string.product_action_activate)
                            } else {
                                stringResource(id = R.string.product_action_deactivate)
                            },
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }

                    if (detail.canDeleteProduct) {
                        TextButton(
                            onClick = { onDeleteClick(product) },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("product_delete_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.product_action_delete_unused),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosPrerequisitesCard(
    prerequisites: PosActivationPrerequisites,
    integrationEnabled: Boolean,
    onActivateClick: (() -> Unit)?,
) {
    val allPassed = prerequisites.allSatisfied
    val bgColor = if (allPassed) AdminSuccessContainer else AdminWarningContainer
    val accentColor = if (allPassed) AdminSuccess else AdminWarning

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = bgColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("product_pos_prerequisites_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (allPassed) {
                    stringResource(id = R.string.product_pos_prereq_ready_title)
                } else {
                    stringResource(id = R.string.product_pos_prereq_section_title)
                },
                style = MaterialTheme.typography.titleSmall,
                color = accentColor,
            )
            Text(
                text = if (allPassed) {
                    stringResource(id = R.string.product_pos_prereq_ready_body)
                } else {
                    stringResource(id = R.string.product_pos_prereq_blocked_body)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            PrerequisiteCheckRow(
                label = "Adapter pos_parfum aktif (mendukung POS_V2 & POS_V3)",
                passed = prerequisites.adapterRegisteredAndEnabled,
            )
            PrerequisiteCheckRow(
                label = "Signing key aktif Administrator tersedia di Keystore",
                passed = prerequisites.activeSigningKeyAvailable,
            )
            PrerequisiteCheckRow(
                label = "Public Key Admin tertanam di POS terverifikasi (self-test)",
                passed = prerequisites.trustedKeyVerifiedForPos,
            )
            PrerequisiteCheckRow(
                label = "Kontrak QR RELEASE POS v2 (POSQR-V2) terverifikasi",
                passed = prerequisites.contractVerified,
            )
            val blocker = prerequisites.blockerDetail
            if (!allPassed && !blocker.isNullOrBlank()) {
                Text(
                    text = blocker,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .testTag("product_pos_prerequisites_blockers"),
                )
            }
            if (allPassed && !integrationEnabled && onActivateClick != null) {
                Button(
                    onClick = onActivateClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .heightIn(min = 48.dp)
                        .testTag("product_pos_enable_integration_button"),
                ) {
                    Text(stringResource(id = R.string.product_pos_action_enable_integration))
                }
            }
        }
    }
}

@Composable
private fun PrerequisiteCheckRow(
    label: String,
    passed: Boolean,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (passed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            contentDescription = if (passed) "Lulus" else "Belum lulus",
            tint = if (passed) AdminSuccess else AdminWarning,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun ProductStatusConfirmDialog(
    state: ProductStatusConfirmState,
    isSubmitting: Boolean,
    onReasonChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isActivating = state.targetStatus == ProductStatus.ACTIVE
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("product_status_confirm_dialog"),
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                if (isActivating) {
                    stringResource(id = R.string.product_confirm_activate_title)
                } else {
                    stringResource(id = R.string.product_confirm_deactivate_title)
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isActivating) {
                        stringResource(id = R.string.product_confirm_activate_body, state.product.productId)
                    } else {
                        stringResource(id = R.string.product_confirm_deactivate_body, state.product.productId)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    label = { Text(stringResource(id = R.string.product_field_reason)) },
                    enabled = !isSubmitting,
                    isError = state.errorMessage != null,
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_status_reason_input"),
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
                enabled = !isSubmitting,
                colors = if (isActivating) {
                    ButtonDefaults.buttonColors()
                } else {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("product_status_confirm_button"),
            ) {
                Text(stringResource(id = R.string.action_confirm))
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
fun ProductDeleteConfirmDialog(
    state: ProductDeleteConfirmState,
    isSubmitting: Boolean,
    onReasonChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("product_delete_confirm_dialog"),
        shape = MaterialTheme.shapes.large,
        title = { Text(stringResource(id = R.string.product_confirm_delete_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(id = R.string.product_confirm_delete_body, state.product.productId),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    label = { Text(stringResource(id = R.string.product_field_reason)) },
                    enabled = !isSubmitting,
                    isError = state.errorMessage != null,
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_delete_reason_input"),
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
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("product_delete_confirm_button"),
            ) {
                Text(stringResource(id = R.string.product_action_delete_confirm))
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
private fun DetailMetadataRow(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun RelationCountBox(
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
