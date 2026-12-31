package com.sumberbarokah.adminapp.feature.security

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.qr.PosQrSignatureVerifier
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningContract
import com.sumberbarokah.adminapp.core.ui.theme.AdminErrorContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.PublicKeyExport
import com.sumberbarokah.adminapp.domain.model.SigningKey
import com.sumberbarokah.adminapp.domain.model.SigningKeyLifecycleAction
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SigningKeyMetadataRow(
    signingKey: SigningKey,
    isSubmitting: Boolean,
    onExportPublicKey: () -> Unit,
    onActivate: () -> Unit,
    onRetire: () -> Unit,
    onRevoke: () -> Unit,
    isRecoverable: Boolean = false,
    lastBackupAtEpochMs: Long? = null,
    onBackupKey: (() -> Unit)? = null,
) {
    val clipboard = LocalClipboardManager.current
    var showTechDetails by remember(signingKey.keyId) { mutableStateOf(false) }
    var copiedNotice by remember(signingKey.keyId) { mutableStateOf(false) }

    val (roleLabelRes, statusLabelRes, statusBg, statusFg, statusIcon) = when (signingKey.status) {
        SigningKeyStatus.ACTIVE -> KeyVisualMeta(
            roleLabelRes = R.string.security_key_active_label,
            statusLabelRes = R.string.security_key_status_active,
            bg = AdminSuccessContainer,
            fg = AdminSuccess,
            icon = Icons.Filled.CheckCircle,
        )
        SigningKeyStatus.PENDING -> KeyVisualMeta(
            roleLabelRes = R.string.security_key_pending_label,
            statusLabelRes = R.string.security_key_status_pending,
            bg = AdminInfoContainer,
            fg = AdminInfo,
            icon = Icons.Outlined.Schedule,
        )
        SigningKeyStatus.RETIRED -> KeyVisualMeta(
            roleLabelRes = R.string.security_key_old_label,
            statusLabelRes = R.string.security_key_status_retired,
            bg = AdminWarningContainer,
            fg = AdminWarning,
            icon = Icons.Outlined.WarningAmber,
        )
        SigningKeyStatus.REVOKED -> KeyVisualMeta(
            roleLabelRes = R.string.security_key_revoked_label,
            statusLabelRes = R.string.security_key_status_revoked,
            bg = AdminErrorContainer,
            fg = MaterialTheme.colorScheme.error,
            icon = Icons.Outlined.Block,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("signing_key_row_${signingKey.keyId}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(id = roleLabelRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = signingKey.keyId,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = statusBg,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusFg,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(id = statusLabelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = statusFg,
                    )
                }
            }
        }

        // Status ketersediaan cadangan / kunci lama (hanya metadata non-rahasia)
        val (backupBadgeText, backupBadgeBg, backupBadgeFg) = when {
            !isRecoverable -> Triple(
                stringResource(id = R.string.security_key_backup_status_legacy),
                AdminWarningContainer,
                AdminWarning,
            )
            lastBackupAtEpochMs != null -> Triple(
                stringResource(
                    id = R.string.security_key_backup_status_backed_up,
                    formatKeyBackupDate(lastBackupAtEpochMs),
                ),
                AdminSuccessContainer,
                AdminSuccess,
            )
            else -> Triple(
                stringResource(id = R.string.security_key_backup_status_not_backed_up),
                AdminWarningContainer,
                AdminWarning,
            )
        }
        Surface(
            shape = MaterialTheme.shapes.small,
            color = backupBadgeBg,
            border = BorderStroke(1.dp, backupBadgeFg.copy(alpha = 0.2f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("signing_key_backup_status_${signingKey.keyId}"),
        ) {
            Text(
                text = backupBadgeText,
                style = MaterialTheme.typography.bodySmall,
                color = backupBadgeFg,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onExportPublicKey,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("export_public_key_${signingKey.keyId}"),
            ) {
                Text(stringResource(id = R.string.security_export_public_key_button))
            }
            if (isRecoverable && onBackupKey != null && signingKey.status != SigningKeyStatus.REVOKED) {
                OutlinedButton(
                    onClick = onBackupKey,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("backup_signing_key_${signingKey.keyId}"),
                ) {
                    Text(stringResource(id = R.string.security_key_backup_button))
                }
            }
            if (signingKey.status == SigningKeyStatus.PENDING) {
                Button(
                    onClick = onActivate,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("activate_key_${signingKey.keyId}"),
                ) {
                    Text(stringResource(id = R.string.security_activate_key_button))
                }
            }
        }

        if (signingKey.status == SigningKeyStatus.ACTIVE || signingKey.status == SigningKeyStatus.PENDING) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onRetire,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("retire_key_${signingKey.keyId}"),
                ) {
                    Text(stringResource(id = R.string.security_retire_key_button))
                }
                OutlinedButton(
                    onClick = onRevoke,
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("revoke_key_${signingKey.keyId}"),
                ) {
                    Text(stringResource(id = R.string.security_revoke_key_button))
                }
            }
        }

        TextButton(
            onClick = { showTechDetails = !showTechDetails },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("signing_key_tech_toggle_${signingKey.keyId}"),
        ) {
            Text(
                text = stringResource(
                    id = if (showTechDetails) R.string.security_tech_info_hide else R.string.security_tech_info_show,
                ),
                style = MaterialTheme.typography.labelMedium,
            )
            Icon(
                imageVector = if (showTechDetails) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(18.dp),
            )
        }

        AnimatedVisibility(visible = showTechDetails) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TechDetailLine(
                        label = "ID Kunci",
                        value = signingKey.keyId,
                        onCopy = {
                            clipboard.setText(AnnotatedString(signingKey.keyId))
                            copiedNotice = true
                        },
                    )
                    TechDetailLine(
                        label = "Kode Pengenal Kunci",
                        value = signingKey.publicKeyFingerprint ?: "-",
                        onCopy = signingKey.publicKeyFingerprint?.let { fp ->
                            {
                                clipboard.setText(AnnotatedString(fp))
                                copiedNotice = true
                            }
                        },
                    )
                    Text(
                        text = stringResource(
                            id = R.string.security_key_algorithm_label,
                            signingKey.algorithm ?: stringResource(id = R.string.security_key_algorithm_pending),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Format Kunci Publik: ${PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (copiedNotice) {
                        Text(
                            text = stringResource(id = R.string.security_copied_notice, "Data"),
                            style = MaterialTheme.typography.labelSmall,
                            color = AdminSuccess,
                        )
                    }
                }
            }
        }
    }
}

private data class KeyVisualMeta(
    val roleLabelRes: Int,
    val statusLabelRes: Int,
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

@Composable
internal fun PosTrustedKeyProvisioningCard(
    uiState: SecurityUiState,
    hasKnownPosMismatch: Boolean,
    onVerify: (posKeyId: String, posPublicKeyPemOrSpkiB64: String, posFingerprintSha256: String) -> Unit,
    onClear: () -> Unit,
    onRecheck: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val attestation = uiState.posTrustedKeyAttestation
    val activeKeyId = uiState.activeSigningKeyId
    val activeKey = uiState.signingKeys.firstOrNull {
        it.keyId == activeKeyId && it.status == SigningKeyStatus.ACTIVE
    } ?: uiState.signingKeys.firstOrNull { it.status == SigningKeyStatus.ACTIVE }
    val effectiveActiveKeyId = activeKey?.keyId ?: activeKeyId
    val activeFingerprint = activeKey?.publicKeyFingerprint?.trim()?.lowercase()
    val pinnedKeyId = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID
    val pinnedFingerprint = PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_FINGERPRINT_SHA256.lowercase()

    val attestationFpMatchesActive = attestation != null && (
        activeFingerprint.isNullOrEmpty() ||
            attestation.fingerprintSha256.equals(activeFingerprint, ignoreCase = true)
        )
    val keyMatchesActive = attestation != null &&
        effectiveActiveKeyId != null &&
        attestation.keyId == effectiveActiveKeyId &&
        attestationFpMatchesActive
    val isLiveVerified = attestation != null && keyMatchesActive && uiState.posTrustedKeyLiveVerified && !hasKnownPosMismatch

    // Jangan pernah mengisi kolom ID/fingerprint POS dengan data kunci aktif Administrator.
    var posKeyId by rememberSaveable(attestation?.keyId) { mutableStateOf(attestation?.keyId.orEmpty()) }
    var posPublicKey by rememberSaveable { mutableStateOf("") }
    var posFingerprint by rememberSaveable(attestation?.fingerprintSha256) {
        mutableStateOf(attestation?.fingerprintSha256.orEmpty())
    }
    var hasConsent by rememberSaveable { mutableStateOf(false) }
    var posDataLoaded by rememberSaveable { mutableStateOf(false) }
    var showTechDetails by remember { mutableStateOf(false) }
    var techCopiedLabel by remember { mutableStateOf<String?>(null) }

    val inputKeyMismatch = posKeyId.isNotBlank() && effectiveActiveKeyId != null && posKeyId.trim() != effectiveActiveKeyId
    val inputFpMismatch = posFingerprint.isNotBlank() &&
        !activeFingerprint.isNullOrEmpty() &&
        posFingerprint.trim().lowercase() != activeFingerprint
    val hasAnyMismatch = hasKnownPosMismatch || inputKeyMismatch || inputFpMismatch || (attestation != null && !keyMatchesActive)

    val isFingerprintFormatValid = SHA256_HEX_REGEX.matches(posFingerprint.trim().lowercase())
    val decodedPosPublicKey = remember(posPublicKey) {
        val normalized = PosTrustedKeyProvisioningContract.normalizeSpkiBase64(posPublicKey)
        if (normalized.isBlank()) null else PosQrSignatureVerifier.decodeX509SpkiPublicKey(normalized)
    }
    val isSpkiInvalid = posPublicKey.isNotBlank() && decodedPosPublicKey == null
    val isSpkiValid = posPublicKey.isNotBlank() && decodedPosPublicKey != null

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("security_pos_trusted_key_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(id = R.string.security_pos_trusted_key_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(id = R.string.security_pos_trusted_key_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Panduan 4 langkah bernomor
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.security_pos_step_1),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(id = R.string.security_pos_step_2),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(id = R.string.security_pos_step_3),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(id = R.string.security_pos_step_4),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // Status / peringatan tunggal yang ringkas dan mudah dipahami
            val (statusTitle, statusBody, statusHint, statusBg, statusFg, statusIcon) = when {
                uiState.isCheckingPosTrustedKey -> StatusBoxModel(
                    title = stringResource(id = R.string.security_pos_trusted_key_checking),
                    body = null,
                    hint = null,
                    bg = AdminInfoContainer,
                    fg = AdminInfo,
                    icon = Icons.Outlined.Schedule,
                )
                hasAnyMismatch -> StatusBoxModel(
                    title = stringResource(id = R.string.security_pos_trusted_key_mismatch_title),
                    body = stringResource(id = R.string.security_pos_trusted_key_mismatch),
                    hint = stringResource(id = R.string.security_pos_trusted_key_mismatch_hint),
                    bg = AdminWarningContainer,
                    fg = AdminWarning,
                    icon = Icons.Outlined.WarningAmber,
                )
                isLiveVerified -> StatusBoxModel(
                    title = stringResource(id = R.string.security_pos_trusted_key_verified),
                    body = null,
                    hint = null,
                    bg = AdminSuccessContainer,
                    fg = AdminSuccess,
                    icon = Icons.Filled.CheckCircle,
                )
                else -> StatusBoxModel(
                    title = stringResource(id = R.string.security_pos_trusted_key_not_verified),
                    body = null,
                    hint = null,
                    bg = AdminErrorContainer,
                    fg = MaterialTheme.colorScheme.error,
                    icon = Icons.Outlined.WarningAmber,
                )
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = statusBg,
                border = BorderStroke(1.dp, statusFg.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("security_pos_trusted_key_status"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusFg,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = statusTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = statusFg,
                        )
                        if (statusBody != null) {
                            Text(
                                text = statusBody,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (statusHint != null) {
                            Text(
                                text = statusHint,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = statusFg,
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    // Isi hanya metadata publik POS Release yang tertanam — bukan kunci aktif Administrator.
                    posKeyId = pinnedKeyId
                    posFingerprint = pinnedFingerprint
                    posDataLoaded = true
                    hasConsent = false
                },
                enabled = !uiState.isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("pos_trusted_key_fill_pin_button"),
            ) {
                Text(stringResource(id = R.string.security_pos_trusted_key_fill_pin_button))
            }
            Text(
                text = stringResource(
                    id = if (posDataLoaded && !hasAnyMismatch) {
                        R.string.security_pos_trusted_key_data_loaded
                    } else {
                        R.string.security_pos_trusted_key_fill_pin_note
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (posDataLoaded && !hasAnyMismatch) AdminSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (posDataLoaded) {
                var summaryCopiedLabel by remember { mutableStateOf<String?>(null) }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (hasAnyMismatch) AdminWarning.copy(alpha = 0.4f) else AdminSuccess.copy(alpha = 0.35f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_trusted_key_loaded_summary"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.security_pos_trusted_key_loaded_summary_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        TechDetailLine(
                            label = "key_id POS Release",
                            value = posKeyId,
                            onCopy = {
                                clipboard.setText(AnnotatedString(posKeyId))
                                summaryCopiedLabel = "ID Kunci POS"
                            },
                        )
                        Text(
                            text = "Algoritma: ${PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TechDetailLine(
                            label = "Kode Pengenal Kunci POS Release (SHA-256)",
                            value = posFingerprint,
                            onCopy = {
                                clipboard.setText(AnnotatedString(posFingerprint))
                                summaryCopiedLabel = "Kode Pengenal Kunci POS"
                            },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Text(
                            text = stringResource(id = R.string.security_pos_trusted_key_admin_comparison_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Kunci Aktif Administrator: ${effectiveActiveKeyId ?: "-"}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (hasAnyMismatch) AdminWarning else AdminSuccess,
                        )
                        Text(
                            text = stringResource(id = R.string.security_pos_trusted_key_device_distinction),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        summaryCopiedLabel?.let { label ->
                            Text(
                                text = stringResource(id = R.string.security_copied_notice, label),
                                style = MaterialTheme.typography.labelSmall,
                                color = AdminSuccess,
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = posPublicKey,
                onValueChange = {
                    posPublicKey = it
                    hasConsent = false
                },
                label = { Text(stringResource(id = R.string.security_pos_trusted_key_public_input_label)) },
                isError = isSpkiInvalid,
                supportingText = {
                    Text(
                        text = stringResource(
                            id = if (isSpkiInvalid) {
                                R.string.security_pos_trusted_key_spki_invalid
                            } else {
                                R.string.security_pos_trusted_key_public_input_helper
                            },
                        ),
                    )
                },
                minLines = 2,
                maxLines = 4,
                enabled = !uiState.isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pos_trusted_key_spki_input"),
            )

            // Seluruh area checkbox + label dapat disentuh dan tidak pernah dikunci oleh validasi field atau mismatch.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = hasConsent,
                        enabled = !uiState.isSubmitting,
                        role = Role.Checkbox,
                        onValueChange = { hasConsent = it },
                    )
                    .padding(vertical = 4.dp)
                    .testTag("pos_trusted_key_consent_checkbox"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(
                    checked = hasConsent,
                    onCheckedChange = null,
                    enabled = !uiState.isSubmitting,
                )
                Text(
                    text = stringResource(id = R.string.security_pos_trusted_key_consent_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }

            Button(
                onClick = { onVerify(posKeyId, posPublicKey, posFingerprint) },
                enabled = !uiState.isSubmitting &&
                    !hasAnyMismatch &&
                    effectiveActiveKeyId != null &&
                    posKeyId.isNotBlank() &&
                    isFingerprintFormatValid &&
                    isSpkiValid &&
                    hasConsent,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("pos_trusted_key_verify_button"),
            ) {
                Text(stringResource(id = R.string.security_pos_trusted_key_verify_button))
            }

            if (hasAnyMismatch && hasConsent) {
                Text(
                    text = stringResource(id = R.string.security_pos_trusted_key_verify_blocked_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = AdminWarning,
                    modifier = Modifier.testTag("pos_trusted_key_verify_blocked_hint"),
                )
            }

            if (attestation != null) {
                OutlinedButton(
                    onClick = onRecheck,
                    enabled = !uiState.isSubmitting && !uiState.isCheckingPosTrustedKey,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pos_trusted_key_recheck_button"),
                ) {
                    Text(stringResource(id = R.string.security_pos_trusted_key_recheck_button))
                }
                OutlinedButton(
                    onClick = onClear,
                    enabled = !uiState.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pos_trusted_key_clear_button"),
                ) {
                    Text(stringResource(id = R.string.security_pos_trusted_key_clear_button))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            // Informasi Teknis (dapat dibuka bila diperlukan)
            TextButton(
                onClick = { showTechDetails = !showTechDetails },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("pos_trusted_key_tech_details_toggle"),
            ) {
                Text(
                    text = stringResource(
                        id = if (showTechDetails) R.string.security_tech_info_hide else R.string.security_tech_info_show,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
                Icon(
                    imageVector = if (showTechDetails) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(18.dp),
                )
            }

            AnimatedVisibility(visible = showTechDetails) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_trusted_key_tech_details_content"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(id = R.string.security_tech_info_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(id = R.string.security_pos_trusted_key_device_distinction),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TechDetailLine(
                                label = "ID Kunci Admin Aktif",
                                value = effectiveActiveKeyId ?: "-",
                                onCopy = effectiveActiveKeyId?.let { id ->
                                    {
                                        clipboard.setText(AnnotatedString(id))
                                        techCopiedLabel = "ID Kunci Admin"
                                    }
                                },
                            )
                            TechDetailLine(
                                label = "Kode Pengenal Kunci Admin Aktif",
                                value = activeFingerprint ?: "-",
                                onCopy = activeFingerprint?.let { fp ->
                                    {
                                        clipboard.setText(AnnotatedString(fp))
                                        techCopiedLabel = "Kode Pengenal Kunci Admin"
                                    }
                                },
                            )
                            TechDetailLine(
                                label = "ID Kunci POS Release",
                                value = pinnedKeyId,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(pinnedKeyId))
                                    techCopiedLabel = "ID Kunci POS"
                                },
                            )
                            TechDetailLine(
                                label = "Kode Pengenal Kunci POS Release",
                                value = pinnedFingerprint,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(pinnedFingerprint))
                                    techCopiedLabel = "Kode Pengenal Kunci POS"
                                },
                            )
                            Text(
                                text = "Algoritma: ${PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM} (${PosTrustedKeyProvisioningContract.REQUIRED_CURVE_LABEL}) • Format Kunci Publik: ${PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (attestation != null) {
                                Text(
                                    text = "Hasil tersimpan: ${attestation.keyId} (${attestation.algorithm}, ${attestation.keyFormat})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TechDetailLine(
                                    label = "Kode Pengenal Hasil Tersimpan",
                                    value = attestation.fingerprintSha256,
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(attestation.fingerprintSha256))
                                        techCopiedLabel = "Kode Pengenal Hasil Tersimpan"
                                    },
                                )
                            }
                            if (!uiState.posTrustedKeyLiveError.isNullOrBlank()) {
                                Text(
                                    text = "Detail diagnostik: ${uiState.posTrustedKeyLiveError}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            techCopiedLabel?.let { label ->
                                Text(
                                    text = stringResource(id = R.string.security_copied_notice, label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AdminSuccess,
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = posKeyId,
                        onValueChange = {
                            posKeyId = it
                            hasConsent = false
                        },
                        label = { Text("ID Kunci Admin di POS") },
                        singleLine = true,
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pos_trusted_key_id_input"),
                    )
                    OutlinedTextField(
                        value = posFingerprint,
                        onValueChange = {
                            posFingerprint = it
                            hasConsent = false
                        },
                        label = { Text("Kode Pengenal Kunci POS (64 karakter hex)") },
                        singleLine = true,
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pos_trusted_key_fingerprint_input"),
                    )
                }
            }
        }
    }
}

private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")

private data class StatusBoxModel(
    val title: String,
    val body: String?,
    val hint: String?,
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

@Composable
private fun TechDetailLine(
    label: String,
    value: String,
    onCopy: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (onCopy != null) {
            IconButton(onClick = onCopy) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Salin $label",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
internal fun PublicKeyExportDialog(
    export: PublicKeyExport,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var copiedLabel by remember(export.keyId) { mutableStateOf<String?>(null) }
    var showTechDetails by remember(export.keyId) { mutableStateOf(false) }
    val spkiBase64 = remember(export.publicKeyPem) {
        PosTrustedKeyProvisioningContract.normalizeSpkiBase64(export.publicKeyPem)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.security_public_key_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Kunci ini digunakan untuk membuktikan keaslian jawaban dari Administrator. Bagikan hanya Kunci Publik, bukan kunci rahasia.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "ID Kunci: ${export.keyId}",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = "Kode Pengenal Kunci:",
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = export.publicKeyFingerprint,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(export.publicKeyFingerprint))
                        copiedLabel = "Kode Pengenal Kunci"
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("copy_public_key_fingerprint_button"),
                ) {
                    Text(stringResource(id = R.string.security_copy_fingerprint_button))
                }
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(spkiBase64))
                        copiedLabel = "Format Kunci Publik"
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("copy_public_key_spki_button"),
                ) {
                    Text(stringResource(id = R.string.security_copy_spki_button))
                }
                TextButton(
                    onClick = { showTechDetails = !showTechDetails },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(
                            id = if (showTechDetails) R.string.security_tech_info_hide else R.string.security_tech_info_show,
                        ),
                    )
                }
                AnimatedVisibility(visible = showTechDetails) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Algoritma: ${PosTrustedKeyProvisioningContract.REQUIRED_ALGORITHM} (${PosTrustedKeyProvisioningContract.REQUIRED_CURVE_LABEL}) • Format Kunci Publik: ${PosTrustedKeyProvisioningContract.REQUIRED_KEY_FORMAT}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Data Format Kunci Publik (Base64):",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Text(
                            text = spkiBase64,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                        Text(
                            text = "Format PEM:",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Text(
                            text = export.publicKeyPem,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(export.publicKeyPem))
                                copiedLabel = "Format PEM"
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("copy_public_key_pem_button"),
                        ) {
                            Text(stringResource(id = R.string.security_copy_pem_button))
                        }
                    }
                }
                copiedLabel?.let { label ->
                    Text(
                        text = stringResource(id = R.string.security_copied_notice, label),
                        style = MaterialTheme.typography.bodySmall,
                        color = AdminSuccess,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("public_key_dialog_close_button"),
            ) {
                Text(stringResource(id = R.string.action_close))
            }
        },
        modifier = Modifier.testTag("public_key_export_dialog"),
    )
}

@Composable
internal fun KeyActionReauthDialog(
    pendingAction: PendingKeyAction,
    isSubmitting: Boolean,
    errorMessage: String?,
    onConfirm: (currentPin: String, reason: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    val requiresReason = pendingAction is PendingKeyAction.ChangeLifecycle ||
        pendingAction is PendingKeyAction.ClearPosTrustedKey
    val titleRes = when (pendingAction) {
        PendingKeyAction.GenerateNewKey -> R.string.security_reauth_generate_key_title
        is PendingKeyAction.ChangeLifecycle -> when (pendingAction.action) {
            SigningKeyLifecycleAction.ACTIVATE -> R.string.security_reauth_activate_key_title
            SigningKeyLifecycleAction.RETIRE -> R.string.security_reauth_retire_key_title
            SigningKeyLifecycleAction.REVOKE -> R.string.security_reauth_revoke_key_title
        }
        is PendingKeyAction.VerifyPosTrustedKey -> R.string.security_reauth_verify_pos_key_title
        PendingKeyAction.ClearPosTrustedKey -> R.string.security_reauth_clear_pos_key_title
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(id = titleRes)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (pendingAction is PendingKeyAction.GenerateNewKey) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = AdminWarningContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(id = R.string.security_generate_key_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = AdminWarning,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                if (pendingAction is PendingKeyAction.VerifyPosTrustedKey) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = AdminInfoContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reauth_pos_key_summary"),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(id = R.string.security_reauth_verify_pos_key_detail_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = AdminInfo,
                            )
                            Text(
                                text = "ID Kunci: ${pendingAction.posKeyId.trim()}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Kode Pengenal Kunci: ${pendingAction.posFingerprintSha256.trim().lowercase()}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(id = R.string.security_pos_trusted_key_device_distinction),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(id = R.string.security_reauth_prompt),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pin = it },
                    label = { Text(stringResource(id = R.string.security_current_pin_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reauth_pin_input"),
                )
                if (requiresReason) {
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text(stringResource(id = R.string.security_key_reason_label)) },
                        enabled = !isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reauth_reason_input"),
                    )
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val enteredPin = pin
                    val enteredReason = reason
                    pin = ""
                    onConfirm(enteredPin, enteredReason)
                },
                enabled = !isSubmitting,
                modifier = Modifier.testTag("reauth_confirm_button"),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(id = R.string.action_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
            ) {
                Text(stringResource(id = R.string.action_cancel))
            }
        },
    )
}
