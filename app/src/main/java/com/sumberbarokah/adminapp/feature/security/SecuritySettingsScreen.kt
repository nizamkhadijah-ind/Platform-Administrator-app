package com.sumberbarokah.adminapp.feature.security

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.security.PosTrustedKeyProvisioningContract
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.AdministratorDeviceStatus
import com.sumberbarokah.adminapp.domain.model.SigningKeyLifecycleAction
import com.sumberbarokah.adminapp.domain.model.SigningKeyStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySettingsScreen(
    uiState: SecurityUiState,
    onNavigateBack: () -> Unit,
    onLockApp: () -> Unit,
    onChangePin: (currentPin: String, newPin: String, newPinConfirmation: String) -> Unit,
    onRequestGenerateNewKey: () -> Unit,
    onRequestKeyAction: (keyId: String, action: SigningKeyLifecycleAction) -> Unit,
    onRequestVerifyPosTrustedKey: (posKeyId: String, posPublicKeyPemOrSpkiB64: String, posFingerprintSha256: String) -> Unit,
    onRequestClearPosTrustedKey: () -> Unit,
    onExportPublicKey: (keyId: String) -> Unit,
    onDismissExportedPublicKey: () -> Unit,
    onConfirmPendingKeyAction: (currentPin: String, reason: String) -> Unit,
    onDismissPendingKeyAction: () -> Unit,
    modifier: Modifier = Modifier,
    onRecheckPosTrustedKey: () -> Unit = {},
) {
    BackHandler(onBack = onNavigateBack)

    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var newPinConfirm by remember { mutableStateOf("") }

    val activeKeyId = uiState.activeSigningKeyId
    val activeKey = remember(uiState.signingKeys, activeKeyId) {
        uiState.signingKeys.firstOrNull {
            it.keyId == activeKeyId && it.status == SigningKeyStatus.ACTIVE
        } ?: uiState.signingKeys.firstOrNull { it.status == SigningKeyStatus.ACTIVE }
    }
    val effectiveActiveKeyId = activeKey?.keyId ?: activeKeyId
    val activeFingerprint = activeKey?.publicKeyFingerprint?.trim()?.lowercase()
    val hasKnownPosMismatch = effectiveActiveKeyId != null && (
        effectiveActiveKeyId != PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_KEY_ID ||
            (
                !activeFingerprint.isNullOrEmpty() &&
                    activeFingerprint != PosTrustedKeyProvisioningContract.POS_RELEASE_PINNED_FINGERPRINT_SHA256.lowercase()
                )
        )
    val attestation = uiState.posTrustedKeyAttestation
    val attestationFpMatchesActive = attestation != null && (
        activeFingerprint.isNullOrEmpty() ||
            attestation.fingerprintSha256.equals(activeFingerprint, ignoreCase = true)
        )
    val isPosReady = attestation != null &&
        effectiveActiveKeyId != null &&
        attestation.keyId == effectiveActiveKeyId &&
        attestationFpMatchesActive &&
        uiState.posTrustedKeyLiveVerified &&
        !hasKnownPosMismatch
    val isDeviceReady = uiState.deviceStatus == AdministratorDeviceStatus.ACTIVE &&
        effectiveActiveKeyId != null &&
        isPosReady

    val sortedKeys = remember(uiState.signingKeys) {
        uiState.signingKeys.sortedBy {
            when (it.status) {
                SigningKeyStatus.ACTIVE -> 0
                SigningKeyStatus.PENDING -> 1
                SigningKeyStatus.RETIRED -> 2
                SigningKeyStatus.REVOKED -> 3
            }
        }
    }

    val deviceStatusLabel = when (uiState.deviceStatus) {
        AdministratorDeviceStatus.ACTIVE -> stringResource(id = R.string.security_device_status_active)
        AdministratorDeviceStatus.LOCKED -> stringResource(id = R.string.security_device_status_locked)
        AdministratorDeviceStatus.RECOVERY_REQUIRED -> stringResource(id = R.string.security_device_status_pending)
        null -> "-"
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("security_settings_scaffold"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.security_settings_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("security_settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.cd_navigate_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // A. Status Keamanan Perangkat
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("security_status_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = stringResource(id = R.string.cd_security_shield_icon),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.security_status_section_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }

                        val (bannerBg, bannerFg, bannerIcon, bannerTitle, bannerBody) = when {
                            isDeviceReady -> StatusBannerModel(
                                bg = AdminSuccessContainer,
                                fg = AdminSuccess,
                                icon = Icons.Filled.CheckCircle,
                                title = stringResource(id = R.string.security_status_ready_title),
                                body = stringResource(id = R.string.security_status_ready_body),
                            )
                            hasKnownPosMismatch -> StatusBannerModel(
                                bg = AdminWarningContainer,
                                fg = AdminWarning,
                                icon = Icons.Outlined.WarningAmber,
                                title = stringResource(id = R.string.security_status_pending_title),
                                body = stringResource(id = R.string.security_status_mismatch_body),
                            )
                            else -> StatusBannerModel(
                                bg = AdminWarningContainer,
                                fg = AdminWarning,
                                icon = Icons.Outlined.WarningAmber,
                                title = stringResource(id = R.string.security_status_pending_title),
                                body = stringResource(id = R.string.security_status_pending_body),
                            )
                        }
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = bannerBg,
                            border = BorderStroke(1.dp, bannerFg.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = bannerIcon,
                                    contentDescription = null,
                                    tint = bannerFg,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(18.dp),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = bannerTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = bannerFg,
                                    )
                                    Text(
                                        text = bannerBody,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        Text(
                            text = stringResource(id = R.string.security_status_device_value, deviceStatusLabel),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onLockApp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("security_lock_app_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(id = R.string.cd_offline_status_icon),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.security_lock_now_button),
                                modifier = Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                // B. Kunci Identitas Administrator
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("security_keys_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = stringResource(id = R.string.cd_signing_key_icon),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.security_keys_section_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }

                        Text(
                            text = stringResource(id = R.string.security_keys_section_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (uiState.keyActionErrorMessage != null) {
                            Text(
                                text = uiState.keyActionErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (uiState.keyActionSuccessMessage != null) {
                            Text(
                                text = uiState.keyActionSuccessMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminSuccess,
                            )
                        }

                        if (sortedKeys.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.security_keys_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            sortedKeys.forEachIndexed { index, key ->
                                if (index > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                }
                                SigningKeyMetadataRow(
                                    signingKey = key,
                                    isSubmitting = uiState.isSubmitting,
                                    onExportPublicKey = { onExportPublicKey(key.keyId) },
                                    onActivate = {
                                        onRequestKeyAction(key.keyId, SigningKeyLifecycleAction.ACTIVATE)
                                    },
                                    onRetire = {
                                        onRequestKeyAction(key.keyId, SigningKeyLifecycleAction.RETIRE)
                                    },
                                    onRevoke = {
                                        onRequestKeyAction(key.keyId, SigningKeyLifecycleAction.REVOKE)
                                    },
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                        // Membuat kunci baru bukan tindakan utama dan disertai peringatan dampak.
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
                        OutlinedButton(
                            onClick = onRequestGenerateNewKey,
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("security_generate_key_button"),
                        ) {
                            Text(
                                text = stringResource(id = R.string.security_generate_key_button),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                // C. Hubungkan Administrator dengan POS Parfum
                PosTrustedKeyProvisioningCard(
                    uiState = uiState,
                    hasKnownPosMismatch = hasKnownPosMismatch,
                    onVerify = onRequestVerifyPosTrustedKey,
                    onClear = onRequestClearPosTrustedKey,
                    onRecheck = onRecheckPosTrustedKey,
                )

                // D. Ubah PIN Administrator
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
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.security_change_pin_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        OutlinedTextField(
                            value = currentPin,
                            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) currentPin = it },
                            label = { Text(stringResource(id = R.string.security_current_pin_label)) },
                            singleLine = true,
                            isError = uiState.pinChangeErrorField == "currentPin",
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("change_pin_current_input"),
                        )
                        OutlinedTextField(
                            value = newPin,
                            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) newPin = it },
                            label = { Text(stringResource(id = R.string.security_new_pin_label)) },
                            supportingText = { Text(stringResource(id = R.string.security_pin_helper)) },
                            singleLine = true,
                            isError = uiState.pinChangeErrorField == "pin",
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("change_pin_new_input"),
                        )
                        OutlinedTextField(
                            value = newPinConfirm,
                            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) newPinConfirm = it },
                            label = { Text(stringResource(id = R.string.security_new_pin_confirm_label)) },
                            singleLine = true,
                            isError = uiState.pinChangeErrorField == "pinConfirmation",
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("change_pin_confirm_input"),
                        )

                        if (uiState.pinChangeErrorMessage != null) {
                            Text(
                                text = uiState.pinChangeErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("change_pin_error_text"),
                            )
                        }
                        if (uiState.pinChangeSuccessMessage != null) {
                            Text(
                                text = uiState.pinChangeSuccessMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminSuccess,
                                modifier = Modifier.testTag("change_pin_success_text"),
                            )
                        }

                        Button(
                            onClick = {
                                val old = currentPin
                                val next = newPin
                                val confirm = newPinConfirm
                                currentPin = ""
                                newPin = ""
                                newPinConfirm = ""
                                onChangePin(old, next, confirm)
                            },
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("change_pin_submit_button"),
                        ) {
                            Text(
                                text = stringResource(id = R.string.security_change_pin_submit),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }

    uiState.exportedPublicKey?.let { exported ->
        PublicKeyExportDialog(
            export = exported,
            onDismiss = onDismissExportedPublicKey,
        )
    }

    uiState.pendingKeyAction?.let { pending ->
        KeyActionReauthDialog(
            pendingAction = pending,
            isSubmitting = uiState.isSubmitting,
            errorMessage = uiState.reauthDialogError,
            onConfirm = onConfirmPendingKeyAction,
            onDismiss = onDismissPendingKeyAction,
        )
    }
}

private data class StatusBannerModel(
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val body: String,
)
