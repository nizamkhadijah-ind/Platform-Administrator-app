package com.sumberbarokah.adminapp.feature.qrissuer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumberbarokah.adminapp.R
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticAnalyzer
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticEvent
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticSnapshot
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticsRecorder
import com.sumberbarokah.adminapp.core.qr.QrDiagnosticsStore
import com.sumberbarokah.adminapp.core.ui.theme.AdminErrorContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfo
import com.sumberbarokah.adminapp.core.ui.theme.AdminInfoContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccess
import com.sumberbarokah.adminapp.core.ui.theme.AdminSuccessContainer
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarning
import com.sumberbarokah.adminapp.core.ui.theme.AdminWarningContainer
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Halaman diagnostik internal pemindai QR berbahasa Indonesia.
 *
 * - Tidak mengakses kamera secara langsung sehingga saat halaman ini aktif,
 *   sesi `OfflineQrCameraPreview` dilepas bersih tanpa kebocoran resource.
 * - Tidak pernah menampilkan atau mengekspor isi QR, token, challenge,
 *   tenant ID, device ID, atau data pribadi.
 * - Ekspor `.txt` dilakukan melalui Android Storage Access Framework di `Dispatchers.IO`.
 */
@Composable
fun QrDiagnosticsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    recorder: QrDiagnosticsRecorder = QrDiagnosticsStore.recorder,
) {
    val snapshot by recorder.snapshot.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()

    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    val startedNotice = stringResource(id = R.string.qr_diag_recording_started_notice)
    val stoppedNotice = stringResource(id = R.string.qr_diag_recording_stopped_notice)
    val copiedNotice = stringResource(id = R.string.qr_diag_copied_notice)
    val exportCanceledNotice = stringResource(id = R.string.qr_diag_export_canceled)
    val exportingNotice = stringResource(id = R.string.qr_diag_exporting)

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri: Uri? ->
        if (uri == null) {
            feedbackIsError = false
            feedbackMessage = exportCanceledNotice
            return@rememberLauncherForActivityResult
        }
        isExporting = true
        feedbackIsError = false
        feedbackMessage = exportingNotice
        val reportText = QrDiagnosticAnalyzer.buildTextReport(recorder.currentSnapshot())
        coroutineScope.launch {
            val writeResult = withContext(Dispatchers.IO) {
                writeDiagnosticReportToUri(context, uri, reportText)
            }
            isExporting = false
            writeResult
                .onSuccess { displayName ->
                    feedbackIsError = false
                    feedbackMessage = context.getString(R.string.qr_diag_export_success, displayName)
                }
                .onFailure { error ->
                    feedbackIsError = true
                    val reason = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                    feedbackMessage = context.getString(R.string.qr_diag_export_failed, reason)
                }
        }
    }

    BackHandler(onBack = onNavigateBack)

    QrDiagnosticsContent(
        snapshot = snapshot,
        feedbackMessage = feedbackMessage,
        feedbackIsError = feedbackIsError,
        isExporting = isExporting,
        onNavigateBack = onNavigateBack,
        onStartRecording = {
            recorder.startRecording()
            feedbackIsError = false
            feedbackMessage = startedNotice
        },
        onStopRecording = {
            recorder.stopRecording()
            feedbackIsError = false
            feedbackMessage = stoppedNotice
        },
        onCopyReport = {
            val reportText = QrDiagnosticAnalyzer.buildTextReport(recorder.currentSnapshot())
            clipboardManager.setText(AnnotatedString(reportText))
            feedbackIsError = false
            feedbackMessage = copiedNotice
        },
        onExportReport = {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            exportLauncher.launch("diagnostik-qr-admin-$stamp.txt")
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QrDiagnosticsContent(
    snapshot: QrDiagnosticSnapshot,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    isExporting: Boolean,
    onNavigateBack: () -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onCopyReport: () -> Unit,
    onExportReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val timeFormatter = remember {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("qr_diagnostics_scaffold"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.qr_diag_screen_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("qr_diagnostics_back_button"),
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "top_spacer") {
                Spacer(modifier = Modifier.size(4.dp))
            }

            item(key = "recording_badge_and_controls") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RecordingStatusBanner(isRecording = snapshot.isRecording)
                    DiagnosticControlButtons(
                        isRecording = snapshot.isRecording,
                        isExporting = isExporting,
                        onStartRecording = onStartRecording,
                        onStopRecording = onStopRecording,
                        onCopyReport = onCopyReport,
                        onExportReport = onExportReport,
                    )
                    if (!feedbackMessage.isNullOrBlank()) {
                        FeedbackBanner(
                            message = feedbackMessage,
                            isError = feedbackIsError,
                        )
                    }
                }
            }

            item(key = "privacy_badge") {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = AdminInfoContainer,
                    border = BorderStroke(1.dp, AdminInfo.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .testTag("qr_diag_privacy_notice"),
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
                            text = stringResource(id = R.string.qr_diag_privacy_notice),
                            style = MaterialTheme.typography.labelMedium,
                            color = AdminInfo,
                        )
                    }
                }
            }

            item(key = "auto_diagnosis") {
                val isUnknown = snapshot.diagnosticConclusion.startsWith(
                    QrDiagnosticAnalyzer.UNKNOWN_CONCLUSION_PREFIX,
                )
                val isSuccess = snapshot.stats.totalQrFound > 0L &&
                    snapshot.stats.totalCallbacksReceivedByViewModel > 0L
                val containerColor = when {
                    isSuccess -> AdminSuccessContainer
                    isUnknown -> AdminWarningContainer
                    else -> AdminErrorContainer
                }
                val contentColor = when {
                    isSuccess -> AdminSuccess
                    isUnknown -> AdminWarning
                    else -> MaterialTheme.colorScheme.error
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = containerColor,
                    border = BorderStroke(1.dp, contentColor.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .testTag("qr_diag_conclusion_card"),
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
                                imageVector = when {
                                    isSuccess -> Icons.Filled.CheckCircle
                                    isUnknown -> Icons.Outlined.WarningAmber
                                    else -> Icons.Outlined.ErrorOutline
                                },
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.qr_diag_section_diagnosis),
                                style = MaterialTheme.typography.titleSmall,
                                color = contentColor,
                            )
                        }
                        Text(
                            text = snapshot.diagnosticConclusion,
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor,
                            modifier = Modifier.testTag("qr_diag_conclusion_text"),
                        )
                    }
                }
            }

            item(key = "component_status") {
                DiagnosticSectionCard(
                    title = stringResource(id = R.string.qr_diag_section_status),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                ) {
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_status_camera),
                        value = snapshot.cameraStatus,
                        valueTag = "qr_diag_status_camera",
                    )
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_status_analysis),
                        value = snapshot.imageAnalysisStatus,
                        valueTag = "qr_diag_status_analysis",
                    )
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_status_mlkit),
                        value = snapshot.mlKitStatus,
                        valueTag = "qr_diag_status_mlkit",
                    )
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_status_processing),
                        value = snapshot.frameProcessingStatus,
                        valueTag = "qr_diag_status_processing",
                    )
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_status_scan_gate),
                        value = when (snapshot.lastScanEnabled) {
                            true -> "Aktif (scanEnabled=true)"
                            false -> "Nonaktif (${snapshot.lastScanDisabledReason ?: "scanEnabled=false"})"
                            null -> "Belum tercatat"
                        },
                        valueTag = "qr_diag_status_scan_gate",
                    )
                }
            }

            item(key = "frame_info") {
                DiagnosticSectionCard(
                    title = stringResource(id = R.string.qr_diag_section_frame),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                ) {
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_frame_format),
                        value = snapshot.frameInfo.formatLabel,
                        monospace = true,
                    )
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_frame_dimension),
                        value = snapshot.frameInfo.dimensionLabel,
                        monospace = true,
                    )
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_frame_rotation),
                        value = snapshot.frameInfo.rotationDegrees?.let { "${it}°" } ?: "Belum ada",
                        monospace = true,
                    )
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_frame_media),
                        value = when (snapshot.frameInfo.mediaAvailable) {
                            true -> "Tersedia"
                            false -> "Tidak tersedia (null)"
                            null -> "Belum diperiksa"
                        },
                    )
                    DiagnosticInfoRow(
                        label = stringResource(id = R.string.qr_diag_frame_path),
                        value = snapshot.frameInfo.conversionPath ?: "Belum ada",
                        monospace = true,
                    )
                }
            }

            item(key = "stats") {
                DiagnosticSectionCard(
                    title = stringResource(id = R.string.qr_diag_section_stats),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .testTag("qr_diag_stats_card"),
                ) {
                    val s = snapshot.stats
                    DiagnosticStatRow(
                        label = stringResource(id = R.string.qr_diag_stat_received),
                        value = s.totalFramesReceived,
                        valueTag = "qr_diag_stat_received",
                    )
                    DiagnosticStatRow(
                        label = stringResource(id = R.string.qr_diag_stat_skipped),
                        value = s.totalFramesSkipped,
                        valueTag = "qr_diag_stat_skipped",
                    )
                    DiagnosticStatRow(
                        label = stringResource(id = R.string.qr_diag_stat_submitted),
                        value = s.totalFramesSubmittedToMlKit,
                        valueTag = "qr_diag_stat_submitted",
                    )
                    DiagnosticStatRow(
                        label = stringResource(id = R.string.qr_diag_stat_mlkit_success),
                        value = s.totalMlKitSuccess,
                        valueTag = "qr_diag_stat_mlkit_success",
                    )
                    DiagnosticStatRow(
                        label = stringResource(id = R.string.qr_diag_stat_mlkit_failure),
                        value = s.totalMlKitFailure,
                        valueTag = "qr_diag_stat_mlkit_failure",
                    )
                    DiagnosticStatRow(
                        label = stringResource(id = R.string.qr_diag_stat_without_qr),
                        value = s.totalFramesWithoutQr,
                        valueTag = "qr_diag_stat_without_qr",
                    )
                    DiagnosticStatRow(
                        label = stringResource(id = R.string.qr_diag_stat_qr_found),
                        value = s.totalQrFound,
                        valueTag = "qr_diag_stat_qr_found",
                    )
                    DiagnosticStatRow(
                        label = stringResource(id = R.string.qr_diag_stat_vm_callbacks),
                        value = s.totalCallbacksReceivedByViewModel,
                        valueTag = "qr_diag_stat_vm_callbacks",
                    )
                }
            }

            item(key = "history_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(
                            id = R.string.qr_diag_section_history,
                            snapshot.events.size,
                            QrDiagnosticsRecorder.MAX_EVENTS,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(id = R.string.qr_diag_history_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (snapshot.events.isEmpty()) {
                item(key = "history_empty") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .testTag("qr_diag_history_empty"),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.qr_diag_history_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = snapshot.events,
                    key = { event -> event.id },
                ) { event ->
                    DiagnosticEventRow(
                        event = event,
                        timeFormatter = timeFormatter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp),
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun RecordingStatusBanner(isRecording: Boolean) {
    val bgColor = if (isRecording) AdminSuccessContainer else MaterialTheme.colorScheme.surfaceVariant
    val fgColor = if (isRecording) AdminSuccess else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = MaterialTheme.shapes.small,
        color = bgColor,
        border = BorderStroke(1.dp, fgColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qr_diag_recording_status"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isRecording) Icons.Outlined.FiberManualRecord else Icons.Outlined.BugReport,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = if (isRecording) {
                    stringResource(id = R.string.qr_diag_recording_active)
                } else {
                    stringResource(id = R.string.qr_diag_recording_idle)
                },
                style = MaterialTheme.typography.labelLarge,
                color = fgColor,
                modifier = Modifier.testTag("qr_diag_recording_status_text"),
            )
        }
    }
}

@Composable
private fun DiagnosticControlButtons(
    isRecording: Boolean,
    isExporting: Boolean,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onCopyReport: () -> Unit,
    onExportReport: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onStartRecording,
                enabled = !isRecording && !isExporting,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("qr_diag_start_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FiberManualRecord,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.qr_diag_start_button),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            OutlinedButton(
                onClick = onStopRecording,
                enabled = isRecording && !isExporting,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("qr_diag_stop_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.StopCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.qr_diag_stop_button),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onCopyReport,
                enabled = !isExporting,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("qr_diag_copy_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.qr_diag_copy_button),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            OutlinedButton(
                onClick = onExportReport,
                enabled = !isExporting,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("qr_diag_export_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(id = R.string.qr_diag_export_button),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun FeedbackBanner(
    message: String,
    isError: Boolean,
) {
    val bgColor = if (isError) AdminErrorContainer else AdminSuccessContainer
    val fgColor = if (isError) MaterialTheme.colorScheme.error else AdminSuccess
    Surface(
        shape = MaterialTheme.shapes.small,
        color = bgColor,
        border = BorderStroke(1.dp, fgColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qr_diag_feedback_banner"),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = fgColor,
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("qr_diag_feedback_banner_text"),
        )
    }
}

@Composable
private fun DiagnosticSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            content()
        }
    }
}

@Composable
private fun DiagnosticInfoRow(
    label: String,
    value: String,
    monospace: Boolean = false,
    valueTag: String? = null,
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
            modifier = if (valueTag != null) Modifier.testTag(valueTag) else Modifier,
        )
    }
}

@Composable
private fun DiagnosticStatRow(
    label: String,
    value: Long,
    valueTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(valueTag),
        )
    }
}

@Composable
private fun DiagnosticEventRow(
    event: QrDiagnosticEvent,
    timeFormatter: SimpleDateFormat,
    modifier: Modifier = Modifier,
) {
    val badgeColor = if (event.success) AdminSuccess else MaterialTheme.colorScheme.error
    val badgeBg = if (event.success) AdminSuccessContainer else AdminErrorContainer
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier,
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
                Text(
                    text = event.stage.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = badgeBg,
                ) {
                    Text(
                        text = if (event.success) "BERHASIL" else "GAGAL",
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = timeFormatter.format(Date(event.timestampEpochMs)),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = event.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!event.exceptionType.isNullOrBlank()) {
                val excText = if (event.exceptionMessage.isNullOrBlank()) {
                    event.exceptionType
                } else {
                    "${event.exceptionType}: ${event.exceptionMessage}"
                }
                Text(
                    text = excText,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun writeDiagnosticReportToUri(
    context: Context,
    uri: Uri,
    reportText: String,
): Result<String> = runCatching {
    val stream = context.contentResolver.openOutputStream(uri, "wt")
        ?: throw IOException("Tidak dapat membuka file tujuan melalui SAF.")
    stream.use { out ->
        out.write(reportText.toByteArray(Charsets.UTF_8))
        out.flush()
    }
    resolveDisplayName(context, uri)
}

private fun resolveDisplayName(context: Context, uri: Uri): String {
    val queried = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
    }.getOrNull()
    return queried?.takeIf { it.isNotBlank() } ?: "laporan-diagnostik-qr.txt"
}
