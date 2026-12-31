package com.sumberbarokah.adminapp.feature.qrissuer

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.text.TextUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.qr.OfflineQrCameraLog
import com.sumberbarokah.adminapp.core.qr.OfflineQrCameraPreview
import com.sumberbarokah.adminapp.core.qr.QrValidationStatus
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.DomainErrorCode
import com.sumberbarokah.adminapp.domain.model.PlatformProductIds
import com.sumberbarokah.adminapp.domain.usecase.qr.QrScanPreview
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Layar pemindaian QR Request multi-produk (M7-04A), registrasi tenant & binding perangkat POS
 * Parfum (M7-04C), dan penerbitan QR Response POS Parfum (`POSQR-RES|v1|`, M7-04B).
 *
 * - `LAUNDRY_MANAGEMENT` tetap pratinjau saja (`DISABLED_PENDING_CONTRACT`).
 * - Identitas `tenant_id` dan `device_id` hanya berasal dari QR Request tervalidasi.
 * - Penerbitan QR Response POS tetap dilindungi seluruh gerbang fail-closed termasuk
 *   `PosTrustedKeyProvisioningGate` dan re-autentikasi PIN administrator.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScannerScreen(
    viewModel: QrScannerViewModel,
    onNavigateBack: () -> Unit,
    onLockApp: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var autoRequestedOnce by rememberSaveable { mutableStateOf(false) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }

    if (showDiagnostics) {
        QrDiagnosticsScreen(
            onNavigateBack = { showDiagnostics = false },
            modifier = modifier,
        )
        return
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val showRationale = findActivity(context)?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
        } ?: true
        OfflineQrCameraLog.i(
            "PERMISSION",
            "result granted=$granted, shouldShowRationale=$showRationale",
        )
        viewModel.onPermissionResult(granted = granted, shouldShowRationale = showRationale)
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.syncPermissionGranted(granted)
        if (!granted && !autoRequestedOnce) {
            autoRequestedOnce = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA,
                ) == PackageManager.PERMISSION_GRANTED
                viewModel.syncPermissionGranted(granted)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(onBack = onNavigateBack)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("qr_scanner_scaffold"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.qr_scanner_screen_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("qr_scanner_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.cd_navigate_back),
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showDiagnostics = true },
                        modifier = Modifier.testTag("qr_scanner_diagnostics_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BugReport,
                            contentDescription = stringResource(id = R.string.cd_qr_diag_open),
                        )
                    }
                    if (onLockApp != null) {
                        IconButton(
                            onClick = onLockApp,
                            modifier = Modifier.testTag("qr_scanner_lock_app_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(id = R.string.cd_lock_app_now),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val isExpanded = maxWidth >= 840.dp

            if (isExpanded) {
                Row(modifier = Modifier.fillMaxSize()) {
                    QrScannerCameraPane(
                        uiState = uiState,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        onOpenAppSettings = { openApplicationSettings(context) },
                        onCameraInitializing = viewModel::onCameraInitializing,
                        onCameraReady = viewModel::onCameraReady,
                        onCameraUnavailable = viewModel::onCameraUnavailable,
                        onRetryCamera = viewModel::retryCamera,
                        onQrScanned = { raw -> viewModel.onQrScanned(raw) },
                        onDecodeError = viewModel::onDecodeError,
                        onDismissDecodeError = viewModel::dismissDecodeError,
                        onOpenDiagnostics = { showDiagnostics = true },
                        modifier = Modifier
                            .weight(0.48f)
                            .fillMaxHeight(),
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outline)
                    QrScanPreviewPane(
                        uiState = uiState,
                        onRescan = viewModel::rescan,
                        onRegisterAndBindPos = { displayName ->
                            viewModel.registerAndBindPosFromQr(tenantDisplayName = displayName)
                        },
                        onPairingCodeConfirmed = viewModel::setPairingCodeConfirmed,
                        onRequestAuthorizePosDevice = viewModel::requestAuthorizeBoundPosDevice,
                        onRequestPosIssuance = viewModel::requestPosIssuance,
                        modifier = Modifier
                            .weight(0.52f)
                            .fillMaxHeight(),
                    )
                }
            } else {
                val activePreview = uiState.preview
                if (activePreview != null) {
                    QrScanPreviewPane(
                        uiState = uiState,
                        onRescan = viewModel::rescan,
                        onRegisterAndBindPos = { displayName ->
                            viewModel.registerAndBindPosFromQr(tenantDisplayName = displayName)
                        },
                        onPairingCodeConfirmed = viewModel::setPairingCodeConfirmed,
                        onRequestAuthorizePosDevice = viewModel::requestAuthorizeBoundPosDevice,
                        onRequestPosIssuance = viewModel::requestPosIssuance,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    QrScannerCameraPane(
                        uiState = uiState,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        onOpenAppSettings = { openApplicationSettings(context) },
                        onCameraInitializing = viewModel::onCameraInitializing,
                        onCameraReady = viewModel::onCameraReady,
                        onCameraUnavailable = viewModel::onCameraUnavailable,
                        onRetryCamera = viewModel::retryCamera,
                        onQrScanned = { raw -> viewModel.onQrScanned(raw) },
                        onDecodeError = viewModel::onDecodeError,
                        onDismissDecodeError = viewModel::dismissDecodeError,
                        onOpenDiagnostics = { showDiagnostics = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    if (uiState.showPosDeviceAuthorizeDialog) {
        val targetDeviceId = uiState.posBindingResult?.device?.deviceId
            ?: uiState.posBindingInspection?.deviceId
            ?: uiState.preview?.deviceId.orEmpty()
        PosDeviceAuthorizePinDialog(
            deviceId = targetDeviceId,
            isSubmitting = uiState.isAuthorizingPosDevice,
            errorMessage = uiState.posDeviceAuthorizeErrorMessage,
            onDismiss = viewModel::dismissPosDeviceAuthorizeDialog,
            onConfirm = { pin, reason ->
                viewModel.confirmAuthorizeBoundPosDeviceWithPin(pin = pin, reason = reason)
            },
        )
    }

    if (uiState.showPosReauthDialog) {
        PosPinReauthDialog(
            isSubmitting = uiState.isIssuingPosQr,
            errorMessage = uiState.posReauthErrorMessage,
            onDismiss = viewModel::dismissPosReauthDialog,
            onConfirm = viewModel::confirmPosIssuanceWithPin,
        )
    }
}

@Composable
private fun QrScannerCameraPane(
    uiState: QrScannerUiState,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onCameraInitializing: () -> Unit,
    onCameraReady: () -> Unit,
    onCameraUnavailable: (String) -> Unit,
    onRetryCamera: () -> Unit,
    onQrScanned: (String) -> Unit,
    onDecodeError: (String) -> Unit,
    onDismissDecodeError: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = AdminInfoContainer,
                border = BorderStroke(1.dp, AdminInfo.copy(alpha = 0.25f)),
                modifier = Modifier.testTag("qr_offline_preview_badge"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Security,
                        contentDescription = null,
                        tint = AdminInfo,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(id = R.string.qr_scanner_offline_boundary_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = AdminInfo,
                    )
                }
            }

            when (uiState.permissionStatus) {
                CameraPermissionStatus.GRANTED -> {
                    if (uiState.cameraState == CameraHardwareState.UNAVAILABLE) {
                        QrCameraUnavailableCard(
                            message = uiState.cameraErrorMessage
                                ?: stringResource(id = R.string.qr_camera_unavailable_body),
                            onRetry = onRetryCamera,
                        )
                    } else {
                        QrLiveCameraCard(
                            uiState = uiState,
                            onCameraInitializing = onCameraInitializing,
                            onCameraReady = onCameraReady,
                            onCameraUnavailable = onCameraUnavailable,
                            onQrScanned = onQrScanned,
                            onDecodeError = onDecodeError,
                        )
                    }
                }
                CameraPermissionStatus.DENIED,
                CameraPermissionStatus.PERMANENTLY_DENIED,
                CameraPermissionStatus.UNKNOWN,
                -> {
                    QrPermissionRequiredCard(
                        permanentlyDenied = uiState.permissionStatus == CameraPermissionStatus.PERMANENTLY_DENIED,
                        onRequestPermission = onRequestPermission,
                        onOpenSettings = onOpenAppSettings,
                    )
                }
            }

            uiState.decodeErrorMessage?.let { decodeError ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = AdminWarningContainer,
                    border = BorderStroke(1.dp, AdminWarning.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_decode_error_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = stringResource(id = R.string.cd_warning_icon),
                            tint = AdminWarning,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = decodeError,
                            style = MaterialTheme.typography.bodySmall,
                            color = AdminWarning,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onDismissDecodeError,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(text = stringResource(id = R.string.action_close))
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenDiagnostics,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("qr_open_diagnostics_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.BugReport,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.qr_diag_open_button),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun QrLiveCameraCard(
    uiState: QrScannerUiState,
    onCameraInitializing: () -> Unit,
    onCameraReady: () -> Unit,
    onCameraUnavailable: (String) -> Unit,
    onQrScanned: (String) -> Unit,
    onDecodeError: (String) -> Unit,
) {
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
            Text(
                text = stringResource(id = R.string.qr_viewfinder_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(id = R.string.qr_viewfinder_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .testTag("qr_camera_preview_box"),
                contentAlignment = Alignment.Center,
            ) {
                OfflineQrCameraPreview(
                    scanEnabled = uiState.canAcceptCameraFrame,
                    retryTrigger = uiState.cameraRetryCount,
                    onCameraReady = onCameraReady,
                    onCameraUnavailable = onCameraUnavailable,
                    onQrCodeScanned = onQrScanned,
                    onDecodeError = onDecodeError,
                    onCameraInitializing = onCameraInitializing,
                    scanDisabledReason = uiState.scanDisabledReason,
                    modifier = Modifier.fillMaxSize(),
                )

                val frameColor = MaterialTheme.colorScheme.primary
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val reticleSize = size.minDimension * 0.64f
                    val left = (size.width - reticleSize) / 2f
                    val top = (size.height - reticleSize) / 2f
                    drawRoundRect(
                        color = frameColor,
                        topLeft = Offset(left, top),
                        size = Size(reticleSize, reticleSize),
                        cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }

                if (uiState.cameraState == CameraHardwareState.INITIALIZING) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = stringResource(id = R.string.qr_camera_initializing),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }

                if (uiState.isProcessingScan) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        modifier = Modifier.testTag("qr_processing_indicator"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = stringResource(id = R.string.qr_processing_payload),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QrPermissionRequiredCard(
    permanentlyDenied: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qr_permission_denied_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = AdminWarningContainer,
            ) {
                Icon(
                    imageVector = Icons.Outlined.CameraAlt,
                    contentDescription = null,
                    tint = AdminWarning,
                    modifier = Modifier
                        .padding(14.dp)
                        .size(28.dp),
                )
            }
            Text(
                text = stringResource(id = R.string.qr_permission_required_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (permanentlyDenied) {
                    stringResource(id = R.string.qr_permission_permanently_denied_body)
                } else {
                    stringResource(id = R.string.qr_permission_denied_body)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (permanentlyDenied) {
                Button(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("qr_open_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(id = R.string.qr_open_app_settings),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            } else {
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("qr_grant_camera_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(id = R.string.qr_grant_camera_permission),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun QrCameraUnavailableCard(
    message: String,
    onRetry: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qr_camera_unavailable_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = stringResource(id = R.string.cd_warning_icon),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = stringResource(id = R.string.qr_camera_unavailable_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("qr_retry_camera_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.action_retry),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun QrScanPreviewPane(
    uiState: QrScannerUiState,
    onRescan: () -> Unit,
    onRegisterAndBindPos: (String) -> Unit,
    onPairingCodeConfirmed: (Boolean) -> Unit,
    onRequestAuthorizePosDevice: () -> Unit,
    onRequestPosIssuance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview = uiState.preview
    if (uiState.isProcessingScan && preview == null) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    if (preview == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp)
                .testTag("qr_preview_empty_state"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Icon(
                    imageVector = Icons.Outlined.QrCodeScanner,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(16.dp)
                        .size(32.dp),
                )
            }
            Text(
                text = stringResource(id = R.string.qr_preview_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(id = R.string.qr_preview_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("qr_preview_result_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            QrValidationStatusCard(preview = preview)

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
                        text = stringResource(id = R.string.qr_summary_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    val notAvailable = stringResource(id = R.string.qr_value_unavailable)
                    val resolvedCentralBusinessId = uiState.posBindingResult?.centralBusinessId
                        ?: uiState.posBindingInspection?.existingTenant?.id
                    val challengeDisplay = when {
                        preview.status == QrValidationStatus.VALID ->
                            stringResource(id = R.string.qr_challenge_redacted_valid)
                        preview.requestId != null ->
                            stringResource(id = R.string.qr_challenge_redacted_present)
                        else -> notAvailable
                    }
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_product),
                        value = preview.productDisplay ?: notAvailable,
                        valueTag = "qr_summary_product",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_tenant_id),
                        value = preview.tenantId ?: notAvailable,
                        monospace = true,
                        valueTag = "qr_summary_tenant_id",
                    )
                    if (!resolvedCentralBusinessId.isNullOrBlank()) {
                        QrSummaryRow(
                            label = stringResource(id = R.string.qr_field_central_business_id),
                            value = resolvedCentralBusinessId,
                            monospace = true,
                            valueTag = "qr_summary_central_business_id",
                        )
                    }
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_device_id),
                        value = preview.deviceId ?: notAvailable,
                        monospace = true,
                        valueTag = "qr_summary_device_id",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_request_id),
                        value = preview.requestId ?: notAvailable,
                        monospace = true,
                        valueTag = "qr_summary_request_id",
                    )
                    if (!uiState.preview?.pairingCode.isNullOrBlank()) {
                        QrSummaryRow(
                            label = "Kode pencocokan perangkat",
                            value = preview.pairingCode,
                            monospace = true,
                            valueTag = "qr_summary_pairing_code",
                        )
                    }
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_challenge),
                        value = challengeDisplay,
                        valueTag = "qr_summary_challenge",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_contract_version),
                        value = preview.schemaVersion ?: notAvailable,
                        monospace = preview.schemaVersion != null,
                        valueTag = "qr_summary_contract_version",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_issued_at),
                        value = formatQrTimestamp(preview.issuedAtEpochMs),
                        valueTag = "qr_summary_issued_at",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_expires_at),
                        value = formatQrTimestamp(preview.expiresAtEpochMs),
                        valueTag = "qr_summary_expires_at",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_validation_status),
                        value = statusLabel(preview.status),
                        valueTag = "qr_summary_status",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_field_adapter_status),
                        value = resolveAdapterStatusLabel(preview = preview, uiState = uiState),
                        monospace = preview.canonicalProductId == PlatformProductIds.LAUNDRY_MANAGEMENT,
                        valueTag = "qr_summary_adapter_status",
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qr_adapter_boundary_notice"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = preview.adapterBoundaryNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (preview.canonicalProductId == PlatformProductIds.POS_PARFUM &&
                preview.status == QrValidationStatus.VALID
            ) {
                PosSixStageStatusCard(preview = preview, uiState = uiState)
                PosQrBindingSection(
                    uiState = uiState,
                    onRegisterAndBindPos = onRegisterAndBindPos,
                    onPairingCodeConfirmed = onPairingCodeConfirmed,
                    onRequestAuthorizePosDevice = onRequestAuthorizePosDevice,
                )
                PosQrIssuanceSection(
                    uiState = uiState,
                    onRequestPosIssuance = onRequestPosIssuance,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onRescan,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("qr_rescan_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.qr_rescan_button),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PosQrBindingSection(
    uiState: QrScannerUiState,
    onRegisterAndBindPos: (String) -> Unit,
    onPairingCodeConfirmed: (Boolean) -> Unit,
    onRequestAuthorizePosDevice: () -> Unit,
) {
    val inspection = uiState.posBindingInspection
    val bindingResult = uiState.posBindingResult
    val bindingError = uiState.posBindingErrorMessage

    if (!uiState.isInspectingPosBinding &&
        inspection == null &&
        bindingResult == null &&
        bindingError == null
    ) {
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.isInspectingPosBinding && inspection == null && bindingResult == null) {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qr_pos_binding_loading"),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(id = R.string.qr_pos_binding_checking),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            return
        }

        if (bindingError != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qr_pos_binding_error_card"),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.qr_pos_binding_blocked_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = bindingError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.testTag("qr_pos_binding_error_message"),
                    )
                    uiState.posBindingErrorCode?.let { code ->
                        Text(
                            text = stringResource(id = R.string.qr_error_code_label, code.name),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.testTag("qr_pos_binding_error_code"),
                        )
                    }
                }
            }
            return
        }

        val resolvedTenantId = bindingResult?.tenantId ?: inspection?.tenantId ?: return
        val resolvedCentralId = bindingResult?.centralBusinessId ?: inspection?.existingTenant?.id
        val resolvedDeviceId = bindingResult?.device?.deviceId ?: inspection?.deviceId ?: return
        val resolvedTenantStatus = bindingResult?.tenantStatus?.name
            ?: inspection?.existingTenant?.status?.name
            ?: stringResource(id = R.string.qr_pos_binding_not_registered)
        val resolvedDeviceStatusEnum = bindingResult?.device?.status ?: inspection?.existingDevice?.status
        val resolvedDeviceStatus = resolvedDeviceStatusEnum?.name
            ?: stringResource(id = R.string.qr_pos_binding_not_registered)
        val needsRegistration = if (inspection != null) {
            inspection.needsTenantRegistration || inspection.needsDeviceRegistration
        } else {
            false
        }
        val activeDevices = bindingResult?.activeDevicesForTenant ?: inspection?.activeDevicesForTenant ?: 0
        val maxDevices = bindingResult?.maxDevicesLimit ?: inspection?.maxDevicesLimit
        val canAuthorize = bindingResult?.canAuthorizeDevice ?: inspection?.canAuthorizeDevice ?: false
        val authBlocker = bindingResult?.authorizationBlockerMessage ?: inspection?.authorizationBlockerMessage

        var outletDisplayName by rememberSaveable(resolvedTenantId) { mutableStateOf("") }

        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("qr_pos_binding_card"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.qr_pos_binding_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                QrSummaryRow(
                    label = stringResource(id = R.string.qr_field_tenant_id),
                    value = resolvedTenantId,
                    monospace = true,
                    valueTag = "qr_pos_binding_tenant_id",
                )
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_pos_binding_central_id_label),
                    value = resolvedCentralId
                        ?: stringResource(id = R.string.qr_pos_binding_central_id_pending),
                    monospace = resolvedCentralId != null,
                    valueTag = "qr_pos_binding_central_id",
                )
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_field_device_id),
                    value = resolvedDeviceId,
                    monospace = true,
                    valueTag = "qr_pos_binding_device_id",
                )
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_pos_binding_tenant_status_label),
                    value = resolvedTenantStatus,
                    valueTag = "qr_pos_binding_tenant_status",
                )
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_pos_binding_device_status_label),
                    value = resolvedDeviceStatus,
                    valueTag = "qr_pos_binding_device_status",
                )
                if (maxDevices != null) {
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_pos_binding_quota_label),
                        value = stringResource(id = R.string.qr_pos_binding_quota_value, activeDevices, maxDevices),
                        valueTag = "qr_pos_binding_quota",
                    )
                }

                if (needsRegistration && inspection != null) {
                    if (inspection.needsTenantRegistration) {
                        OutlinedTextField(
                            value = outletDisplayName,
                            onValueChange = { outletDisplayName = it },
                            label = { Text(stringResource(id = R.string.qr_pos_tenant_display_name_label)) },
                            supportingText = {
                                Text(stringResource(id = R.string.qr_pos_tenant_display_name_helper))
                            },
                            singleLine = true,
                            enabled = !uiState.isBindingPosEntity,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("qr_pos_tenant_display_name_input"),
                        )
                    }
                    if (!uiState.preview?.pairingCode.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("qr_pos_pairing_confirmation"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(
                                checked = uiState.pairingCodeConfirmed,
                                onCheckedChange = onPairingCodeConfirmed,
                                modifier = Modifier.testTag("qr_pos_pairing_confirm_checkbox"),
                            )
                            Text(
                                text = "Saya sudah mencocokkan kode 8 digit pada POS dan Admin.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    if (inspection.canRegisterAndBind) {
                        Button(
                            onClick = { onRegisterAndBindPos(outletDisplayName) },
                            enabled = !uiState.isBindingPosEntity &&
                                (uiState.preview?.pairingCode.isNullOrBlank() == true || uiState.pairingCodeConfirmed),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("qr_pos_bind_button"),
                        ) {
                            if (uiState.isBindingPosEntity) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Text(
                                    text = stringResource(id = R.string.qr_pos_binding_in_progress),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            } else {
                                Text(
                                    text = stringResource(
                                        id = if (inspection.needsTenantRegistration) {
                                            R.string.qr_pos_bind_tenant_device_button
                                        } else {
                                            R.string.qr_pos_bind_device_only_button
                                        },
                                    ),
                                )
                            }
                        }
                    } else {
                        inspection.bindingBlockerMessage?.let { blocker ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = AdminWarningContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("qr_pos_binding_quota_blocked_note"),
                            ) {
                                Text(
                                    text = blocker,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AdminWarning,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                } else if (resolvedDeviceStatusEnum == DeviceStatus.PENDING) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = AdminInfoContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(id = R.string.qr_pos_binding_pending_auth_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = AdminInfo,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    if (canAuthorize) {
                        Button(
                            onClick = onRequestAuthorizePosDevice,
                            enabled = !uiState.isAuthorizingPosDevice,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("qr_pos_authorize_device_button"),
                        ) {
                            if (uiState.isAuthorizingPosDevice) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Text(
                                    text = stringResource(id = R.string.qr_pos_authorizing_device_progress),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            } else {
                                Text(text = stringResource(id = R.string.qr_pos_authorize_device_button))
                            }
                        }
                    } else if (!authBlocker.isNullOrBlank()) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = AdminWarningContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("qr_pos_device_auth_blocked_note"),
                        ) {
                            Text(
                                text = authBlocker,
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminWarning,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                } else if (resolvedDeviceStatusEnum == DeviceStatus.ACTIVE) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = AdminSuccessContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qr_pos_binding_active_badge"),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = AdminSuccess,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.qr_pos_binding_active_badge),
                                style = MaterialTheme.typography.bodySmall,
                                color = AdminSuccess,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosQrIssuanceSection(
    uiState: QrScannerUiState,
    onRequestPosIssuance: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.isCheckingPosReadiness) {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qr_pos_readiness_loading"),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(id = R.string.qr_pos_checking_readiness),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            return
        }

        val issued = uiState.posIssuedQr
        if (issued != null) {
            PosIssuedQrResultCard(issued = issued)
            return
        }

        val issuanceError = uiState.posIssuanceErrorMessage
        if (issuanceError != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qr_pos_issuance_error_card"),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.qr_pos_blocked_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = issuanceError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.testTag("qr_pos_issuance_error_message"),
                    )
                    uiState.posIssuanceErrorCode?.let { code ->
                        Text(
                            text = stringResource(id = R.string.qr_error_code_label, code.name),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
            return
        }

        val readiness = uiState.posReadiness
        if (readiness != null) {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, AdminSuccess.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qr_pos_ready_card"),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.qr_pos_issuance_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_pos_field_tenant),
                        value = readiness.tenantDisplayName,
                        valueTag = "qr_pos_ready_tenant",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_pos_field_device),
                        value = readiness.deviceId,
                        monospace = true,
                        valueTag = "qr_pos_ready_device",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_pos_field_plan),
                        value = "${readiness.planCode} • ${readiness.subscriptionStatus.name}",
                        valueTag = "qr_pos_ready_plan_status",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_pos_field_next_sequence),
                        value = readiness.nextSequence.toString(),
                        monospace = true,
                        valueTag = "qr_pos_ready_sequence",
                    )
                    QrSummaryRow(
                        label = stringResource(id = R.string.qr_pos_field_signing_key),
                        value = readiness.signingKeyId,
                        monospace = true,
                        valueTag = "qr_pos_ready_key_id",
                    )
                    if (readiness.isIdempotentRetry) {
                        Text(
                            text = stringResource(id = R.string.qr_pos_ready_idempotent),
                            style = MaterialTheme.typography.bodySmall,
                            color = AdminInfo,
                        )
                    }
                    Button(
                        onClick = onRequestPosIssuance,
                        enabled = !uiState.isIssuingPosQr,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("qr_issue_pos_button"),
                    ) {
                        if (uiState.isIssuingPosQr) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Text(
                                text = stringResource(id = R.string.qr_pos_issuing_progress),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.QrCode2,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(
                                    id = if (readiness.isIdempotentRetry) {
                                        R.string.qr_pos_reissue_idempotent_button
                                    } else {
                                        R.string.qr_pos_issue_button
                                    },
                                ),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
            return
        }

        val readinessError = uiState.posReadinessErrorMessage
        if (readinessError != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = AdminWarningContainer,
                border = BorderStroke(1.dp, AdminWarning.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qr_pos_blocked_card"),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.qr_pos_blocked_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = AdminWarning,
                    )
                    Text(
                        text = readinessError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AdminWarning,
                        modifier = Modifier.testTag("qr_pos_blocked_message"),
                    )
                    uiState.posReadinessErrorCode?.let { code ->
                        Text(
                            text = stringResource(id = R.string.qr_error_code_label, code.name),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = AdminWarning,
                            modifier = Modifier.testTag("qr_pos_blocked_code"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PosIssuedQrResultCard(issued: PosIssuedQrDisplay) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    var wireCopied by remember(issued.wireResponse) { mutableStateOf(false) }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, AdminSuccess.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qr_pos_issued_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = AdminSuccess,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(id = R.string.qr_pos_response_success_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = AdminSuccess,
                    modifier = Modifier.testTag("qr_pos_issued_title"),
                )
            }

            if (issued.isIdempotentRetry) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = AdminInfoContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(id = R.string.qr_pos_response_idempotent_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = AdminInfo,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .background(Color.White)
                    .padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = issued.qrBitmap.asImageBitmap(),
                    contentDescription = stringResource(id = R.string.qr_pos_response_bitmap_desc),
                    modifier = Modifier
                        .size(220.dp)
                        .testTag("qr_response_bitmap_image"),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_pos_field_response_id),
                    value = issued.responseId,
                    monospace = true,
                    valueTag = "qr_response_response_id",
                )
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_pos_field_license_id),
                    value = issued.licenseId,
                    monospace = true,
                    valueTag = "qr_response_license_id",
                )
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_pos_field_sequence),
                    value = issued.sequenceNumber.toString(),
                    monospace = true,
                    valueTag = "qr_response_sequence",
                )
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_pos_field_key_id),
                    value = issued.keyId,
                    monospace = true,
                    valueTag = "qr_response_key_id",
                )
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_pos_field_plan),
                    value = "${issued.planCode} • ${issued.subscriptionStatus.name}",
                    valueTag = "qr_response_plan_status",
                )
                val validityDisplay = if (issued.validFromEpochMs > 0L) {
                    stringResource(
                        id = R.string.qr_pos_field_validity_range,
                        formatQrTimestamp(issued.validFromEpochMs),
                        formatQrTimestamp(issued.validUntilEpochMs),
                    )
                } else {
                    formatQrTimestamp(issued.validUntilEpochMs)
                }
                QrSummaryRow(
                    label = stringResource(id = R.string.qr_pos_field_validity),
                    value = validityDisplay,
                    valueTag = "qr_response_valid_until",
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.qr_pos_response_wire_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = issued.wireResponse,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(10.dp)
                            .testTag("qr_response_wire_text"),
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(issued.wireResponse))
                    wireCopied = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("qr_copy_wire_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.qr_pos_copy_wire_button),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            if (wireCopied) {
                Text(
                    text = stringResource(id = R.string.qr_pos_wire_copied_notice),
                    style = MaterialTheme.typography.labelSmall,
                    color = AdminSuccess,
                    modifier = Modifier.testTag("qr_wire_copied_notice"),
                )
            }
        }
    }
}

@Composable
private fun PosPinReauthDialog(
    isSubmitting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var pinInput by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(text = stringResource(id = R.string.qr_pos_reauth_dialog_title))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.qr_pos_reauth_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { next ->
                        if (next.length <= 16 && next.all { it.isDigit() }) {
                            pinInput = next
                        }
                    },
                    label = { Text(stringResource(id = R.string.qr_pos_reauth_pin_label)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_pos_reauth_pin_input"),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("qr_pos_reauth_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pinInput) },
                enabled = !isSubmitting && pinInput.isNotBlank(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("qr_pos_reauth_confirm_button"),
            ) {
                Text(text = stringResource(id = R.string.qr_pos_reauth_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("qr_pos_reauth_cancel_button"),
            ) {
                Text(text = stringResource(id = android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun PosDeviceAuthorizePinDialog(
    deviceId: String,
    isSubmitting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var pinInput by rememberSaveable { mutableStateOf("") }
    val defaultReason = stringResource(id = R.string.qr_pos_device_auth_default_reason)
    var reasonInput by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(text = stringResource(id = R.string.qr_pos_device_auth_dialog_title))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.qr_pos_device_auth_dialog_body, deviceId),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = reasonInput,
                    onValueChange = { reasonInput = it },
                    label = { Text(stringResource(id = R.string.qr_pos_device_auth_reason_label)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_pos_device_auth_reason_input"),
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { next ->
                        if (next.length <= 16 && next.all { it.isDigit() }) {
                            pinInput = next
                        }
                    },
                    label = { Text(stringResource(id = R.string.qr_pos_reauth_pin_label)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_pos_device_auth_pin_input"),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("qr_pos_device_auth_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val effectiveReason = reasonInput.trim().ifEmpty { defaultReason }
                    onConfirm(pinInput, effectiveReason)
                },
                enabled = !isSubmitting && pinInput.isNotBlank(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("qr_pos_device_auth_confirm_button"),
            ) {
                Text(text = stringResource(id = R.string.qr_pos_device_auth_confirm_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("qr_pos_device_auth_cancel_button"),
            ) {
                Text(text = stringResource(id = android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun QrValidationStatusCard(preview: QrScanPreview) {
    val visual = statusVisualSpec(preview.status)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = visual.containerColor,
        border = BorderStroke(1.dp, visual.contentColor.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qr_validation_status_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.contentColor,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = visual.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = visual.contentColor,
                    modifier = Modifier.testTag("qr_validation_status_label"),
                )
            }
            Text(
                text = preview.statusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = visual.contentColor,
                modifier = Modifier.testTag("qr_validation_status_message"),
            )
            preview.errorCode?.let { code ->
                Text(
                    text = stringResource(id = R.string.qr_error_code_label, code.name),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = visual.contentColor,
                )
            }
            if (preview.status == QrValidationStatus.VALID) {
                Text(
                    text = stringResource(id = R.string.qr_status_request_only_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = visual.contentColor,
                    modifier = Modifier.testTag("qr_validation_request_only_note"),
                )
            }
        }
    }
}

@Composable
private fun PosSixStageStatusCard(
    preview: QrScanPreview,
    uiState: QrScannerUiState,
) {
    val protocolLabel = preview.protocol?.name ?: "POS"
    val stage1Read = "Berhasil dibaca ($protocolLabel)"
    val stage2Contract = "Valid ($protocolLabel)"
    val stage3Product = resolveAdapterStatusLabel(preview = preview, uiState = uiState)
    val stage4TrustedKey = when {
        uiState.posBindingErrorCode == DomainErrorCode.ADAPTER_UNAVAILABLE ||
            uiState.posReadinessErrorCode == DomainErrorCode.ADAPTER_UNAVAILABLE ->
            "Belum diperiksa (diblokir di tahap produk)"
        uiState.posReadinessErrorCode == DomainErrorCode.SIGNING_UNAVAILABLE ||
            uiState.posIssuanceErrorCode == DomainErrorCode.SIGNING_UNAVAILABLE ->
            "Belum terverifikasi: ${uiState.posReadinessErrorMessage ?: uiState.posIssuanceErrorMessage ?: "SIGNING_UNAVAILABLE"}"
        uiState.isInspectingPosBinding || uiState.isCheckingPosReadiness ->
            "Memeriksa trusted key & signing key aktif…"
        uiState.posReadiness != null ->
            "Terverifikasi (key_id: ${uiState.posReadiness.signingKeyId})"
        uiState.posIssuedQr != null ->
            "Terverifikasi (key_id: ${uiState.posIssuedQr.keyId})"
        uiState.posReadinessErrorMessage != null ->
            "Tertunda / diblokir: ${uiState.posReadinessErrorMessage}"
        else -> "Menunggu binding & pemeriksaan kesiapan"
    }
    val stage5Binding = when {
        uiState.isInspectingPosBinding -> "Memeriksa tenant & perangkat…"
        uiState.posBindingErrorCode == DomainErrorCode.ADAPTER_UNAVAILABLE ->
            "Diblokir: ${uiState.posBindingErrorMessage ?: "Produk/adapter belum aktif"}"
        uiState.posBindingResult != null ->
            "Berhasil (Tenant: ${uiState.posBindingResult.tenantStatus.name}, Perangkat: ${uiState.posBindingResult.device.status.name})"
        uiState.posBindingInspection?.existingTenant != null &&
            uiState.posBindingInspection.existingDevice != null ->
            "Terikat (Tenant: ${uiState.posBindingInspection.existingTenant.status.name}, Perangkat: ${uiState.posBindingInspection.existingDevice.status.name})"
        uiState.posBindingInspection?.existingTenant != null &&
            uiState.posBindingInspection.needsDeviceRegistration ->
            "Tenant terdaftar (${uiState.posBindingInspection.existingTenant.status.name}), perangkat belum terikat"
        uiState.posBindingInspection?.needsTenantRegistration == true ->
            "Belum terdaftar (perlu registrasi & binding)"
        uiState.posBindingErrorMessage != null ->
            "Diblokir: ${uiState.posBindingErrorMessage}"
        else -> "Menunggu pemeriksaan"
    }
    val issuedQr = uiState.posIssuedQr
    val stage6Issued = when {
        uiState.isIssuingPosQr -> "Menandatangani & menyimpan QR Response…"
        issuedQr != null ->
            if (issuedQr.isIdempotentRetry) {
                "Berhasil diterbitkan (idempotent retry, seq #${issuedQr.sequenceNumber})"
            } else {
                "Berhasil diterbitkan & tersimpan (seq #${issuedQr.sequenceNumber})"
            }
        uiState.posIssuanceErrorMessage != null -> "Gagal: ${uiState.posIssuanceErrorMessage}"
        uiState.posReadiness != null -> "Belum diterbitkan (siap seq #${uiState.posReadiness.nextSequence})"
        else -> "Belum diterbitkan"
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qr_pos_six_stage_status_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Status Proses Aktivasi POS (6 Tahap)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            QrSummaryRow(label = "1. QR berhasil dibaca", value = stage1Read, valueTag = "qr_stage_read")
            QrSummaryRow(label = "2. Kontrak QR valid", value = stage2Contract, valueTag = "qr_stage_request")
            QrSummaryRow(label = "3. Produk siap digunakan", value = stage3Product, valueTag = "qr_stage_product")
            QrSummaryRow(label = "4. Trusted key terverifikasi", value = stage4TrustedKey, valueTag = "qr_stage_trusted_key")
            QrSummaryRow(label = "5. Binding berhasil", value = stage5Binding, valueTag = "qr_stage_device")
            QrSummaryRow(label = "6. QR Response berhasil diterbitkan", value = stage6Issued, valueTag = "qr_stage_issuance")
        }
    }
}

@Composable
private fun QrSummaryRow(
    label: String,
    value: String,
    monospace: Boolean = false,
    valueTag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (monospace) FontFamily.Monospace else null,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(valueTag),
        )
    }
}

@Composable
private fun formatQrTimestamp(epochMs: Long?): String {
    if (epochMs == null || epochMs <= 0L) {
        return stringResource(id = R.string.qr_value_unavailable)
    }
    val formatter = remember {
        SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.forLanguageTag("id-ID"))
    }
    return formatter.format(Date(epochMs))
}

@Composable
private fun statusLabel(status: QrValidationStatus): String = when (status) {
    QrValidationStatus.VALID -> stringResource(id = R.string.qr_status_valid)
    QrValidationStatus.EXPIRED -> stringResource(id = R.string.qr_status_expired)
    QrValidationStatus.UNKNOWN_FORMAT -> stringResource(id = R.string.qr_status_unknown_format)
    QrValidationStatus.IDENTITY_MISMATCH -> stringResource(id = R.string.qr_status_identity_mismatch)
    QrValidationStatus.UNKNOWN_PRODUCT -> stringResource(id = R.string.qr_status_unknown_product)
    QrValidationStatus.INVALID_REQUEST -> stringResource(id = R.string.qr_status_invalid_request)
}

@Composable
private fun resolveAdapterStatusLabel(
    preview: QrScanPreview,
    uiState: QrScannerUiState,
): String = when (preview.canonicalProductId) {
    PlatformProductIds.LAUNDRY_MANAGEMENT ->
        stringResource(id = R.string.qr_adapter_status_pending_contract)
    PlatformProductIds.POS_PARFUM -> when {
        uiState.posBindingErrorCode == DomainErrorCode.ADAPTER_UNAVAILABLE ||
            uiState.posReadinessErrorCode == DomainErrorCode.ADAPTER_UNAVAILABLE ||
            uiState.posIssuanceErrorCode == DomainErrorCode.ADAPTER_UNAVAILABLE ->
            stringResource(id = R.string.qr_adapter_status_disabled)
        uiState.posReadinessErrorCode == DomainErrorCode.SIGNING_UNAVAILABLE ||
            uiState.posIssuanceErrorCode == DomainErrorCode.SIGNING_UNAVAILABLE ->
            stringResource(id = R.string.qr_adapter_status_enabled_key_pending)
        uiState.isInspectingPosBinding || uiState.isCheckingPosReadiness ->
            stringResource(id = R.string.qr_adapter_status_checking)
        uiState.posReadiness != null || uiState.posIssuedQr != null ->
            stringResource(id = R.string.qr_adapter_status_enabled)
        else ->
            stringResource(id = R.string.qr_adapter_status_checking)
    }
    else -> stringResource(id = R.string.qr_value_unavailable)
}

@Composable
private fun statusVisualSpec(status: QrValidationStatus): QrStatusVisual = when (status) {
    QrValidationStatus.VALID -> QrStatusVisual(
        label = stringResource(id = R.string.qr_status_valid),
        icon = Icons.Filled.CheckCircle,
        containerColor = AdminSuccessContainer,
        contentColor = AdminSuccess,
    )
    QrValidationStatus.EXPIRED -> QrStatusVisual(
        label = stringResource(id = R.string.qr_status_expired),
        icon = Icons.Outlined.Schedule,
        containerColor = AdminWarningContainer,
        contentColor = AdminWarning,
    )
    QrValidationStatus.UNKNOWN_FORMAT -> QrStatusVisual(
        label = stringResource(id = R.string.qr_status_unknown_format),
        icon = Icons.Outlined.ErrorOutline,
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    )
    QrValidationStatus.IDENTITY_MISMATCH -> QrStatusVisual(
        label = stringResource(id = R.string.qr_status_identity_mismatch),
        icon = Icons.Outlined.Block,
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    )
    QrValidationStatus.UNKNOWN_PRODUCT -> QrStatusVisual(
        label = stringResource(id = R.string.qr_status_unknown_product),
        icon = Icons.Outlined.WarningAmber,
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    )
    QrValidationStatus.INVALID_REQUEST -> QrStatusVisual(
        label = stringResource(id = R.string.qr_status_invalid_request),
        icon = Icons.Outlined.ErrorOutline,
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    )
}

private data class QrStatusVisual(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)

private fun findActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is android.content.ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun openApplicationSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
