package com.sumberbarokah.adminapp.feature.security

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.security.BiometricAvailability
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer

@Composable
fun AppLockScreen(
    uiState: SecurityUiState,
    onUnlockWithPin: (String) -> Unit,
    onRequestBiometricUnlock: () -> Unit,
    onShowRecoveryInfo: () -> Unit,
    onDismissRecoveryInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pin by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    val isLockedOut = uiState.remainingLockoutSeconds > 0L

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("app_lock_scaffold"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_admin_emblem),
                    contentDescription = stringResource(id = R.string.cd_admin_emblem),
                    modifier = Modifier
                        .size(64.dp)
                        .clip(MaterialTheme.shapes.medium),
                )
                Text(
                    text = stringResource(id = R.string.app_full_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )

                if (uiState.successMessage != null) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = AdminSuccessContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = uiState.successMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = AdminSuccess,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(id = R.string.cd_offline_status_icon),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.security_lock_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("app_lock_title"),
                            )
                        }

                        if (isLockedOut) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = AdminWarningContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("app_lock_lockout_banner"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = stringResource(id = R.string.cd_warning_icon),
                                        tint = AdminWarning,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(
                                            id = R.string.security_lock_throttled_message,
                                            uiState.remainingLockoutSeconds,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = pin,
                            onValueChange = { input ->
                                if (input.length <= 12 && input.all { it.isDigit() }) pin = input
                            },
                            label = { Text(stringResource(id = R.string.security_pin_label)) },
                            singleLine = true,
                            isError = uiState.errorField == "pin",
                            visualTransformation = if (showPin) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            trailingIcon = {
                                IconButton(
                                    onClick = { showPin = !showPin },
                                    modifier = Modifier.testTag("app_lock_toggle_pin_visibility"),
                                ) {
                                    Icon(
                                        imageVector = if (showPin) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = stringResource(id = R.string.cd_toggle_pin_visibility),
                                    )
                                }
                            },
                            enabled = !uiState.isSubmitting && !isLockedOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("app_lock_pin_input"),
                        )

                        if (uiState.errorMessage != null) {
                            Text(
                                text = uiState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("app_lock_error_text"),
                            )
                        }

                        Button(
                            onClick = {
                                val entered = pin
                                pin = ""
                                onUnlockWithPin(entered)
                            },
                            enabled = !uiState.isSubmitting && !isLockedOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("app_lock_unlock_button"),
                        ) {
                            if (uiState.isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Text(
                                    text = stringResource(id = R.string.security_lock_unlock_button),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }

                        if (uiState.biometricAvailability == BiometricAvailability.AVAILABLE && !isLockedOut) {
                            OutlinedButton(
                                onClick = onRequestBiometricUnlock,
                                enabled = !uiState.isSubmitting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("app_lock_biometric_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Fingerprint,
                                    contentDescription = stringResource(id = R.string.cd_biometric_icon),
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(id = R.string.security_lock_biometric_button),
                                    modifier = Modifier.padding(start = 8.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }

                        TextButton(
                            onClick = onShowRecoveryInfo,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .testTag("app_lock_forgot_pin_button"),
                        ) {
                            Text(text = stringResource(id = R.string.security_lock_forgot_pin))
                        }
                    }
                }
            }
        }
    }

    if (uiState.showRecoveryInfoDialog) {
        RecoveryInfoDialog(onDismiss = onDismissRecoveryInfo)
    }
}

@Composable
internal fun RecoveryInfoDialog(
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = stringResource(id = R.string.cd_warning_icon),
                tint = AdminWarning,
            )
        },
        title = {
            Text(text = stringResource(id = R.string.security_recovery_dialog_title))
        },
        text = {
            Text(
                text = stringResource(id = R.string.security_recovery_dialog_body),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("recovery_dialog_dismiss_button"),
            ) {
                Text(stringResource(id = R.string.action_close))
            }
        },
        modifier = Modifier.testTag("recovery_info_dialog"),
    )
}
