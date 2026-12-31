package com.sumberbarokah.adminapp.feature.security

import android.os.CancellationSignal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.security.AdminSessionState
import com.sumberbarokah.adminapp.core.security.BiometricGate
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning

/**
 * Gerbang keamanan root aplikasi yang mengunci akses di balik:
 * 1. First-run Administrator Bootstrap (satu kali).
 * 2. App Lock (PIN + biometrik opsional non-bypass) saat dibuka kembali / dari background.
 * 3. Recovery Required (fail-closed tanpa bypass lokal).
 */
@Composable
fun SecurityGateHost(
    viewModel: SecurityViewModel,
    unlockedContent: @Composable (onOpenSecuritySettings: () -> Unit, onLockApp: () -> Unit) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var activeBiometricSignal by remember { mutableStateOf<CancellationSignal?>(null) }

    LaunchedEffect(context) {
        viewModel.updateBiometricAvailability(BiometricGate.checkAvailability(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                activeBiometricSignal?.cancel()
                activeBiometricSignal = null
                viewModel.onAppBackgrounded()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.updateBiometricAvailability(BiometricGate.checkAvailability(context))
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            activeBiometricSignal?.cancel()
            activeBiometricSignal = null
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    when (val session = uiState.sessionState) {
        AdminSessionState.Loading -> {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("security_loading_scaffold"),
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = MaterialTheme.colorScheme.background,
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            }
        }

        AdminSessionState.SetupRequired -> {
            BootstrapScreen(
                uiState = uiState,
                onSubmitBootstrap = viewModel::submitBootstrap,
            )
        }

        is AdminSessionState.Locked -> {
            val biometricTitle = stringResource(id = R.string.security_biometric_prompt_title)
            val biometricSubtitle = stringResource(id = R.string.security_biometric_prompt_subtitle)
            val biometricNegative = stringResource(id = R.string.security_biometric_prompt_negative)

            AppLockScreen(
                uiState = uiState,
                onUnlockWithPin = viewModel::submitUnlock,
                onRequestBiometricUnlock = {
                    activeBiometricSignal?.cancel()
                    activeBiometricSignal = BiometricGate.authenticate(
                        context = context,
                        title = biometricTitle,
                        subtitle = biometricSubtitle,
                        negativeButtonText = biometricNegative,
                        onSuccess = {
                            activeBiometricSignal = null
                            viewModel.onBiometricAuthenticated()
                        },
                        onError = { message ->
                            activeBiometricSignal = null
                            viewModel.onBiometricError(message)
                        },
                        onCancelled = {
                            activeBiometricSignal = null
                        },
                    )
                },
                onShowRecoveryInfo = viewModel::showRecoveryInfoDialog,
                onDismissRecoveryInfo = viewModel::dismissRecoveryInfoDialog,
            )
        }

        AdminSessionState.RecoveryRequired -> {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("recovery_required_scaffold"),
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = MaterialTheme.colorScheme.background,
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = stringResource(id = R.string.cd_warning_icon),
                        tint = AdminWarning,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = stringResource(id = R.string.security_recovery_dialog_title),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    Text(
                        text = stringResource(id = R.string.security_recovery_dialog_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }

        is AdminSessionState.Error -> {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("security_error_scaffold"),
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = MaterialTheme.colorScheme.background,
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = session.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        is AdminSessionState.Unlocked -> {
            if (uiState.showSecuritySettings) {
                SecuritySettingsScreen(
                    uiState = uiState,
                    onNavigateBack = viewModel::closeSecuritySettings,
                    onLockApp = viewModel::lockApp,
                    onChangePin = viewModel::submitChangePin,
                    onRequestGenerateNewKey = viewModel::requestGenerateNewKey,
                    onRequestKeyAction = viewModel::requestKeyLifecycleAction,
                    onRequestVerifyPosTrustedKey = viewModel::requestVerifyPosTrustedKey,
                    onRequestClearPosTrustedKey = viewModel::requestClearPosTrustedKey,
                    onExportPublicKey = viewModel::exportPublicKey,
                    onDismissExportedPublicKey = viewModel::dismissExportedPublicKey,
                    onConfirmPendingKeyAction = viewModel::confirmPendingKeyAction,
                    onDismissPendingKeyAction = viewModel::dismissPendingKeyAction,
                )
            } else {
                unlockedContent(
                    viewModel::openSecuritySettings,
                    viewModel::lockApp,
                )
            }
        }
    }
}
