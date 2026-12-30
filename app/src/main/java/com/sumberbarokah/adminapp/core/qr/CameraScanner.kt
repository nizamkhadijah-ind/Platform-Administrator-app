package com.sumberbarokah.adminapp.core.qr

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.media.Image
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.View
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.CancellationException
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Viewfinder kamera offline berbasis CameraX + ML Kit Barcode Scanning (bundled model).
 * - Tidak menggunakan jaringan/internet.
 * - Mengikat `Preview` + `ImageAnalysis` hanya setelah izin tersedia dan `PreviewView`
 *   terlampir dengan ukuran non-nol.
 * - Melaporkan siap hanya setelah `PreviewView.StreamState.STREAMING` tercapai tanpa error.
 * - Pada `onDispose`, hanya melepaskan use case milik sesi ini (tanpa `unbindAll()`).
 * - Menjaga log diagnostik aman di bawah tag `OfflineQrCamera` tanpa pernah mencatat payload QR.
 */
@OptIn(ExperimentalGetImage::class)
@Composable
fun OfflineQrCameraPreview(
    scanEnabled: Boolean,
    retryTrigger: Int,
    onCameraReady: () -> Unit,
    onCameraUnavailable: (String) -> Unit,
    onQrCodeScanned: (String) -> Unit,
    onDecodeError: (String) -> Unit,
    modifier: Modifier = Modifier,
    onCameraInitializing: () -> Unit = {},
    scanDisabledReason: String? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val diagnostics = QrDiagnosticsStore.recorder

    val scanEnabledState = remember { AtomicBoolean(scanEnabled) }
    val scanDisabledReasonRef = rememberUpdatedState(scanDisabledReason)
    SideEffect {
        val previous = scanEnabledState.getAndSet(scanEnabled)
        if (previous != scanEnabled) {
            OfflineQrCameraLog.i(
                "SCAN_GATE",
                "scanEnabled changed: $previous -> $scanEnabled",
            )
        }
    }
    val currentOnCameraInitializing by rememberUpdatedState(onCameraInitializing)
    val currentOnCameraReady by rememberUpdatedState(onCameraReady)
    val currentOnCameraUnavailable by rememberUpdatedState(onCameraUnavailable)
    val currentOnQrCodeScanned by rememberUpdatedState(onQrCodeScanned)
    val currentOnDecodeError by rememberUpdatedState(onDecodeError)

    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, previewView, retryTrigger) {
        currentOnCameraInitializing()
        val mainHandler = Handler(Looper.getMainLooper())
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val disposed = AtomicBoolean(false)
        val frameBusy = AtomicBoolean(false)
        val scannerClosePending = AtomicBoolean(false)
        val scannerClosed = AtomicBoolean(false)
        val bindStarted = AtomicBoolean(false)

        var barcodeScanner: BarcodeScanner? = null
        var boundProvider: ProcessCameraProvider? = null
        var boundCamera: Camera? = null
        var boundPreview: Preview? = null
        var boundImageAnalysis: ImageAnalysis? = null
        var pendingTimeout: Runnable? = null
        var attachListener: View.OnAttachStateChangeListener? = null
        var layoutListener: View.OnLayoutChangeListener? = null
        var cameraStateObserver: Observer<CameraState>? = null
        var streamStateObserver: Observer<PreviewView.StreamState>? = null

        fun closeScannerOnceSafely() {
            val scanner = barcodeScanner ?: return
            if (scannerClosed.compareAndSet(false, true)) {
                runCatching { scanner.close() }
                    .onFailure {
                        OfflineQrCameraLog.w(
                            "DISPOSE",
                            "BarcodeScanner.close() failed: ${it.javaClass.simpleName}",
                        )
                    }
            }
        }

        val readinessGate = CameraPreviewReadinessGate(
            isDisposed = { disposed.get() },
            onCameraReady = {
                diagnostics.onCameraPreviewActive("Preview kamera mencapai STREAMING")
                currentOnCameraReady()
            },
            onCameraUnavailable = { error ->
                diagnostics.onCameraPreviewUnavailable(
                    stageLabel = error.stage.name,
                    causeType = error.causeType,
                    userMessage = error.userMessage,
                )
                OfflineQrCameraLog.e(
                    error.stage.name,
                    "Camera unavailable (${error.causeType}): ${error.userMessage}",
                )
                currentOnCameraUnavailable(error.userMessage)
            },
            scheduleTimeout = { delayMs, action ->
                pendingTimeout?.let(mainHandler::removeCallbacks)
                val runnable = Runnable {
                    pendingTimeout = null
                    action()
                }
                pendingTimeout = runnable
                mainHandler.postDelayed(runnable, delayMs)
            },
            cancelTimeout = {
                pendingTimeout?.let(mainHandler::removeCallbacks)
                pendingTimeout = null
            },
        )

        fun removeViewWaitListeners() {
            attachListener?.let { listener ->
                runCatching { previewView.removeOnAttachStateChangeListener(listener) }
                attachListener = null
            }
            layoutListener?.let { listener ->
                runCatching { previewView.removeOnLayoutChangeListener(listener) }
                layoutListener = null
            }
        }

        val sessionCleanup = OwnedCameraSessionCleanup(
            clearAnalyzer = { boundImageAnalysis?.clearAnalyzer() },
            clearSurfaceProvider = { boundPreview?.setSurfaceProvider(null) },
            removeObservers = {
                cameraStateObserver?.let { obs ->
                    boundCamera?.cameraInfo?.cameraState?.removeObserver(obs)
                }
                cameraStateObserver = null
                streamStateObserver?.let { obs ->
                    previewView.previewStreamState.removeObserver(obs)
                }
                streamStateObserver = null
            },
            unbindOwnedUseCases = {
                val ownedUseCases = listOfNotNull(boundPreview, boundImageAnalysis)
                if (ownedUseCases.isNotEmpty()) {
                    boundProvider?.unbind(*ownedUseCases.toTypedArray())
                    OfflineQrCameraLog.i(
                        "DISPOSE",
                        "Unbound ${ownedUseCases.size} owned use case(s) without calling unbindAll().",
                    )
                }
            },
        )

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (disposed.get()) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                    OfflineQrCameraLog.d("LIFECYCLE", "event=$event, bound=${boundCamera != null}")
                    if (boundCamera != null) {
                        readinessGate.startOrResumeTimeoutIfNeeded()
                    }
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    OfflineQrCameraLog.d("LIFECYCLE", "event=$event, pausing preview timeout")
                    readinessGate.pauseTimeout()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        OfflineQrCameraLog.i(
            "START",
            "retryTrigger=$retryTrigger, permissionGranted=$hasPermission, scanEnabled=${scanEnabledState.get()}, lifecycle=${lifecycleOwner.lifecycle.currentState}, attached=${previewView.isAttachedToWindow}, size=${previewView.width}x${previewView.height}, implMode=${previewView.implementationMode}",
        )

        if (!hasPermission) {
            readinessGate.onFatalError(
                CameraStartError(
                    stage = CameraErrorStage.PERMISSION,
                    userMessage = CameraScannerErrorMessages.PERMISSION_MISSING,
                    causeType = "MissingCameraPermission",
                ),
            )
        } else {
            val initializedScanner = try {
                val scannerOptions = BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .build()
                BarcodeScanning.getClient(scannerOptions).also {
                    diagnostics.updateMlKitStatus("Siap (FORMAT_QR_CODE)")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (error: Throwable) {
                val mlKitInitialized = runCatching {
                    com.google.mlkit.common.sdkinternal.MlKitContext.getInstance()
                }.isSuccess
                diagnostics.onScannerInitFailure(
                    causeType = error.javaClass.simpleName,
                    message = "mlkitInitialized=$mlKitInitialized ${error.message.orEmpty()}",
                )
                OfflineQrCameraLog.e(
                    "SCANNER_INIT",
                    "ML Kit BarcodeScanning init failed (${error.javaClass.simpleName}, mlkitInitialized=$mlKitInitialized): ${error.message.orEmpty()}",
                    error,
                )
                readinessGate.onFatalError(
                    CameraErrorClassifier.classifyException(CameraErrorStage.SCANNER_INIT, error),
                )
                null
            }

            if (initializedScanner != null && !disposed.get()) {
                barcodeScanner = initializedScanner
                diagnostics.updateCameraStatus("Inisialisasi")
                val frameProcessor = OfflineQrFrameProcessor<InputImage>(
                    frameBusy = frameBusy,
                    isDisposed = { disposed.get() },
                    isScanEnabled = { scanEnabledState.get() },
                    onQrCodeScanned = { raw -> currentOnQrCodeScanned(raw) },
                    onDecodeError = { message -> currentOnDecodeError(message) },
                    extractMedia = OfflineQrFrameProcessor.Companion::defaultExtractMedia,
                    scanImage = { inputImage -> initializedScanner.process(inputImage) },
                    onFrameReleased = {
                        if (scannerClosePending.get() && !frameBusy.get()) {
                            closeScannerOnceSafely()
                        }
                    },
                    getScanDisabledReason = { scanDisabledReasonRef.value },
                    diagnostics = diagnostics,
                )

                fun startCameraProviderAndBind() {
                    if (disposed.get() || !bindStarted.compareAndSet(false, true)) return
                    removeViewWaitListeners()

                    val cameraProviderFuture = try {
                        ProcessCameraProvider.getInstance(context)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (error: Throwable) {
                        OfflineQrCameraLog.e(
                            "PROVIDER_INIT",
                            "ProcessCameraProvider.getInstance failed (${error.javaClass.simpleName}): ${error.message.orEmpty()}",
                            error,
                        )
                        readinessGate.onFatalError(
                            CameraErrorClassifier.classifyException(CameraErrorStage.PROVIDER_INIT, error),
                        )
                        return
                    }

                    cameraProviderFuture.addListener(
                        {
                            if (disposed.get()) return@addListener
                            try {
                                val cameraProvider = cameraProviderFuture.get()
                                if (disposed.get()) return@addListener
                                boundProvider = cameraProvider

                                val availableInfos = try {
                                    cameraProvider.availableCameraInfos
                                } catch (error: Throwable) {
                                    OfflineQrCameraLog.e(
                                        "DISCOVERY",
                                        "availableCameraInfos failed (${error.javaClass.simpleName}): ${error.message.orEmpty()}",
                                        error,
                                    )
                                    emptyList()
                                }

                                val candidateResult = resolveCameraCandidates(
                                    availableCameraInfos = availableInfos,
                                    hasCamera = { selector -> cameraProvider.hasCamera(selector) },
                                )
                                OfflineQrCameraLog.i("DISCOVERY", candidateResult.discoverySummary)

                                if (candidateResult.candidates.isEmpty()) {
                                    val discoveryError = candidateResult.lastDiscoveryError
                                    val classified = if (discoveryError != null) {
                                        CameraErrorClassifier.classifyException(
                                            CameraErrorStage.CAMERA_DISCOVERY,
                                            discoveryError,
                                        )
                                    } else {
                                        CameraStartError(
                                            stage = CameraErrorStage.CAMERA_DISCOVERY,
                                            userMessage = CameraScannerErrorMessages.CAMERA_NOT_FOUND,
                                            causeType = "NoAvailableCameras",
                                        )
                                    }
                                    readinessGate.onFatalError(classified)
                                    return@addListener
                                }

                                val preview = Preview.Builder().build()
                                val imageAnalysis = ImageAnalysis.Builder()
                                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                                    .setResolutionSelector(buildQrAnalysisResolutionSelector())
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                    frameProcessor.analyze(imageProxy)
                                }
                                boundPreview = preview
                                boundImageAnalysis = imageAnalysis

                                // Observe PreviewView.StreamState before binding so no transition is missed.
                                val localStreamObserver = Observer<PreviewView.StreamState> { streamState ->
                                    readinessGate.onPreviewStreamStateChanged(streamState)
                                }
                                streamStateObserver = localStreamObserver
                                previewView.previewStreamState.observe(lifecycleOwner, localStreamObserver)

                                preview.setSurfaceProvider(previewView.surfaceProvider)

                                var bindFailure: Throwable? = null
                                var boundCameraInstance: Camera? = null
                                var boundLabel = ""

                                for ((label, selector) in candidateResult.candidates) {
                                    if (disposed.get()) break
                                    try {
                                        OfflineQrCameraLog.i(
                                            "BIND",
                                            "Attempting bindToLifecycle selector=$label, lifecycle=${lifecycleOwner.lifecycle.currentState}, size=${previewView.width}x${previewView.height}",
                                        )
                                        boundCameraInstance = cameraProvider.bindToLifecycle(
                                            lifecycleOwner,
                                            selector,
                                            preview,
                                            imageAnalysis,
                                        )
                                        boundLabel = label
                                        break
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (failure: Throwable) {
                                        bindFailure = failure
                                        OfflineQrCameraLog.w(
                                            "BIND",
                                            "bindToLifecycle failed for $label (${failure.javaClass.simpleName}): ${failure.message.orEmpty()}",
                                            failure,
                                        )
                                        runCatching { cameraProvider.unbind(preview, imageAnalysis) }
                                    }
                                }

                                if (disposed.get()) {
                                    sessionCleanup.disposeOnce()
                                    return@addListener
                                }

                                val camera = boundCameraInstance
                                if (camera == null) {
                                    sessionCleanup.disposeOnce()
                                    val error = if (bindFailure != null) {
                                        CameraErrorClassifier.classifyException(
                                            CameraErrorStage.BINDING,
                                            bindFailure,
                                        )
                                    } else {
                                        CameraStartError(
                                            stage = CameraErrorStage.BINDING,
                                            userMessage = CameraScannerErrorMessages.bindFailed("Unknown"),
                                            causeType = "BindReturnedNull",
                                        )
                                    }
                                    readinessGate.onFatalError(error)
                                    return@addListener
                                }

                                boundCamera = camera
                                val analysisInfo = imageAnalysis.resolutionInfo
                                diagnostics.updateImageAnalysisStatus(
                                    "Terpasang (YUV_420_888, ${analysisInfo?.resolution?.width}x${analysisInfo?.resolution?.height}, rot=${analysisInfo?.rotationDegrees}°)",
                                )
                                OfflineQrCameraLog.i(
                                    "BIND",
                                    "Bound camera=$boundLabel, lensFacing=${OfflineQrCameraLog.formatLensFacing(camera.cameraInfo.lensFacing)}, sensorRotation=${camera.cameraInfo.sensorRotationDegrees}, analysisResolution=${analysisInfo?.resolution?.width}x${analysisInfo?.resolution?.height}, analysisRotation=${analysisInfo?.rotationDegrees}",
                                )

                                val localCameraStateObserver = Observer<CameraState> { state ->
                                    readinessGate.onCameraStateChanged(state)
                                }
                                cameraStateObserver = localCameraStateObserver
                                camera.cameraInfo.cameraState.observe(lifecycleOwner, localCameraStateObserver)

                                readinessGate.onBindSucceeded()
                                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                                    readinessGate.startOrResumeTimeoutIfNeeded()
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (error: Throwable) {
                                OfflineQrCameraLog.e(
                                    "PROVIDER_INIT",
                                    "CameraX startup failed (${error.javaClass.simpleName}): ${error.message.orEmpty()}",
                                    error,
                                )
                                sessionCleanup.disposeOnce()
                                readinessGate.onFatalError(
                                    CameraErrorClassifier.classifyException(
                                        CameraErrorStage.PROVIDER_INIT,
                                        error,
                                    ),
                                )
                            }
                        },
                        ContextCompat.getMainExecutor(context),
                    )
                }

                fun tryStartWhenPreviewReady() {
                    if (disposed.get() || bindStarted.get()) return
                    if (previewView.isAttachedToWindow && previewView.width > 0 && previewView.height > 0) {
                        startCameraProviderAndBind()
                    }
                }

                if (previewView.isAttachedToWindow && previewView.width > 0 && previewView.height > 0) {
                    startCameraProviderAndBind()
                } else {
                    OfflineQrCameraLog.d(
                        "PREVIEW_WAIT",
                        "Waiting for PreviewView attach/layout (attached=${previewView.isAttachedToWindow}, size=${previewView.width}x${previewView.height}).",
                    )
                    val localAttachListener = object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) {
                            OfflineQrCameraLog.d(
                                "PREVIEW_WAIT",
                                "PreviewView attached (size=${v.width}x${v.height}).",
                            )
                            v.post { tryStartWhenPreviewReady() }
                        }

                        override fun onViewDetachedFromWindow(v: View) = Unit
                    }
                    val localLayoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        if (v.width > 0 && v.height > 0) {
                            v.post { tryStartWhenPreviewReady() }
                        }
                    }
                    attachListener = localAttachListener
                    layoutListener = localLayoutListener
                    previewView.addOnAttachStateChangeListener(localAttachListener)
                    previewView.addOnLayoutChangeListener(localLayoutListener)
                    previewView.post { tryStartWhenPreviewReady() }
                }
            }
        }

        onDispose {
            OfflineQrCameraLog.d("DISPOSE", "Disposing QR camera session (retryTrigger=$retryTrigger, frameBusy=${frameBusy.get()}).")
            disposed.set(true)
            scannerClosePending.set(true)
            removeViewWaitListeners()
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            readinessGate.dispose()
            sessionCleanup.disposeOnce()
            diagnostics.onSessionDisposed()
            if (!frameBusy.get()) {
                closeScannerOnceSafely()
            }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

internal fun selectPreferredQrAnalysisSizes(supportedSizes: List<Size>): List<Size> {
    val hdCapped = supportedSizes.filter { size ->
        maxOf(size.width, size.height) <= 1920 && minOf(size.width, size.height) >= 720
    }
    return if (hdCapped.isNotEmpty()) {
        val remaining = supportedSizes.filterNot { it in hdCapped }
        hdCapped + remaining
    } else {
        supportedSizes
    }
}

internal fun buildQrAnalysisResolutionSelector(): ResolutionSelector =
    ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .setResolutionStrategy(
            ResolutionStrategy(
                Size(1280, 960),
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
            ),
        )
        .setResolutionFilter { supportedSizes, _ ->
            selectPreferredQrAnalysisSizes(supportedSizes)
        }
        .build()

internal fun normalizeRotationDegrees(rotationDegrees: Int): Int {
    val normalized = ((rotationDegrees % 360) + 360) % 360
    return when (normalized) {
        0, 90, 180, 270 -> normalized
        else -> 0
    }
}

internal fun extractBarcodePayload(barcodes: List<Barcode>): String? =
    barcodes
        .asSequence()
        .filter { it.format == Barcode.FORMAT_QR_CODE }
        .firstNotNullOfOrNull { barcode ->
            barcode.rawValue?.takeIf { it.isNotEmpty() }
                ?: barcode.rawBytes?.takeIf { it.isNotEmpty() }?.toString(Charsets.UTF_8)
                ?: barcode.displayValue?.takeIf { it.isNotEmpty() }
        }

internal fun shouldPackYPlaneToNv21(
    format: Int,
    width: Int,
    height: Int,
    rowStride: Int,
    pixelStride: Int,
    bufferRemaining: Int,
): Boolean {
    if (format != ImageFormat.YUV_420_888 || width <= 0 || height <= 0) return false
    val unpaddedStrideOrPixel = pixelStride != 1 || rowStride != width
    val shortLastRowPadding = bufferRemaining < rowStride.toLong() * height.toLong()
    return unpaddedStrideOrPixel || shortLastRowPadding
}

internal fun nv21BufferSize(width: Int, height: Int): Int {
    val ySize = width * height
    val uvSize = 2 * ((width + 1) / 2) * ((height + 1) / 2)
    return ySize + uvSize
}

internal fun packYPlaneToNv21DirectBuffer(
    yBuffer: ByteBuffer,
    width: Int,
    height: Int,
    rowStride: Int,
    pixelStride: Int,
    reusableBuffer: ByteBuffer? = null,
): ByteBuffer? {
    if (width <= 0 || height <= 0 || rowStride <= 0 || pixelStride <= 0) return null
    val source = yBuffer.duplicate()
    source.rewind()
    val minRequiredBytes =
        (height - 1).toLong() * rowStride.toLong() + (width - 1).toLong() * pixelStride.toLong() + 1L
    if (source.remaining().toLong() < minRequiredBytes) {
        return null
    }

    val targetSize = nv21BufferSize(width, height)
    val output = if (reusableBuffer != null && reusableBuffer.isDirect && reusableBuffer.capacity() >= targetSize) {
        reusableBuffer.clear()
        reusableBuffer.limit(targetSize)
        reusableBuffer
    } else {
        ByteBuffer.allocateDirect(targetSize)
    }

    if (pixelStride == 1) {
        val rowScratch = ByteArray(width)
        for (row in 0 until height) {
            source.position(row * rowStride)
            source.get(rowScratch, 0, width)
            output.put(rowScratch, 0, width)
        }
    } else {
        val rowScratch = ByteArray(width)
        for (row in 0 until height) {
            val rowStart = row * rowStride
            for (col in 0 until width) {
                rowScratch[col] = source.get(rowStart + col * pixelStride)
            }
            output.put(rowScratch, 0, width)
        }
    }

    val uvLength = targetSize - (width * height)
    val neutralUv = ByteArray(uvLength) { 0x80.toByte() }
    output.put(neutralUv, 0, uvLength)
    output.rewind()
    return output
}

internal fun packYuv420PlanesToNv21DirectBuffer(
    yBuffer: ByteBuffer,
    yRowStride: Int,
    yPixelStride: Int,
    uBuffer: ByteBuffer,
    uRowStride: Int,
    uPixelStride: Int,
    vBuffer: ByteBuffer,
    vRowStride: Int,
    vPixelStride: Int,
    width: Int,
    height: Int,
    reusableBuffer: ByteBuffer? = null,
): ByteBuffer? {
    if (
        width <= 0 || height <= 0 ||
        yRowStride <= 0 || yPixelStride <= 0 ||
        uRowStride <= 0 || uPixelStride <= 0 ||
        vRowStride <= 0 || vPixelStride <= 0
    ) {
        return null
    }

    val uvWidth = (width + 1) / 2
    val uvHeight = (height + 1) / 2

    val ySrc = yBuffer.duplicate().apply { rewind() }
    val uSrc = uBuffer.duplicate().apply { rewind() }
    val vSrc = vBuffer.duplicate().apply { rewind() }

    val minYBytes =
        (height - 1).toLong() * yRowStride.toLong() + (width - 1).toLong() * yPixelStride.toLong() + 1L
    val minUBytes =
        (uvHeight - 1).toLong() * uRowStride.toLong() + (uvWidth - 1).toLong() * uPixelStride.toLong() + 1L
    val minVBytes =
        (uvHeight - 1).toLong() * vRowStride.toLong() + (uvWidth - 1).toLong() * vPixelStride.toLong() + 1L

    if (
        ySrc.remaining().toLong() < minYBytes ||
        uSrc.remaining().toLong() < minUBytes ||
        vSrc.remaining().toLong() < minVBytes
    ) {
        return null
    }

    val targetSize = nv21BufferSize(width, height)
    val output = if (reusableBuffer != null && reusableBuffer.isDirect && reusableBuffer.capacity() >= targetSize) {
        reusableBuffer.clear()
        reusableBuffer.limit(targetSize)
        reusableBuffer
    } else {
        ByteBuffer.allocateDirect(targetSize)
    }

    val yRowScratch = ByteArray(width)
    if (yPixelStride == 1) {
        for (row in 0 until height) {
            ySrc.position(row * yRowStride)
            ySrc.get(yRowScratch, 0, width)
            output.put(yRowScratch, 0, width)
        }
    } else {
        for (row in 0 until height) {
            val rowStart = row * yRowStride
            for (col in 0 until width) {
                yRowScratch[col] = ySrc.get(rowStart + col * yPixelStride)
            }
            output.put(yRowScratch, 0, width)
        }
    }

    // NV21 interleaves chroma as V, U pairs (Cr first, Cb second).
    val uvRowScratch = ByteArray(uvWidth * 2)
    for (row in 0 until uvHeight) {
        val vRowStart = row * vRowStride
        val uRowStart = row * uRowStride
        var dstIndex = 0
        for (col in 0 until uvWidth) {
            uvRowScratch[dstIndex++] = vSrc.get(vRowStart + col * vPixelStride)
            uvRowScratch[dstIndex++] = uSrc.get(uRowStart + col * uPixelStride)
        }
        output.put(uvRowScratch, 0, uvRowScratch.size)
    }

    output.rewind()
    return output
}

internal fun packYuv420ToNv21DirectBuffer(
    mediaImage: Image,
    width: Int,
    height: Int,
    reusableBuffer: ByteBuffer? = null,
): ByteBuffer? {
    if (mediaImage.format != ImageFormat.YUV_420_888) return null
    val planes = mediaImage.planes
    if (planes.size < 3) return null
    val yPlane = planes[0]
    val uPlane = planes[1]
    val vPlane = planes[2]
    return packYuv420PlanesToNv21DirectBuffer(
        yBuffer = yPlane.buffer ?: return null,
        yRowStride = yPlane.rowStride,
        yPixelStride = yPlane.pixelStride,
        uBuffer = uPlane.buffer ?: return null,
        uRowStride = uPlane.rowStride,
        uPixelStride = uPlane.pixelStride,
        vBuffer = vPlane.buffer ?: return null,
        vRowStride = vPlane.rowStride,
        vPixelStride = vPlane.pixelStride,
        width = width,
        height = height,
        reusableBuffer = reusableBuffer,
    )
}

internal data class BuiltInputImage(
    val inputImage: InputImage,
    val actualPathLabel: String,
    val usedFallback: Boolean = false,
)

internal interface CameraFrameMedia<out I> {
    val debugDescription: String
        get() = "path=CUSTOM"

    val resolvedDebugDescription: String
        get() = debugDescription

    val usedFallback: Boolean
        get() = false

    fun toInputImage(): I
}

internal class OfflineQrFrameProcessor<I>(
    private val frameBusy: AtomicBoolean,
    private val isDisposed: () -> Boolean,
    private val isScanEnabled: () -> Boolean,
    private val onQrCodeScanned: (String) -> Unit,
    private val onDecodeError: (String) -> Unit,
    private val extractMedia: (ImageProxy) -> CameraFrameMedia<I>?,
    private val scanImage: (I) -> Task<List<Barcode>>,
    private val onFrameReleased: () -> Unit = {},
    private val getScanDisabledReason: () -> String? = { null },
    private val diagnostics: QrDiagnosticsRecorder? = null,
) {
    private val frameCounter = AtomicLong(0L)
    private val verboseWindowRemaining = AtomicLong(INITIAL_VERBOSE_FRAMES)
    private val previousScanEnabled = AtomicBoolean(true)

    fun analyze(imageProxy: ImageProxy) {
        val frameSeq = frameCounter.incrementAndGet()
        val disposedNow = isDisposed()
        val scanEnabledNow = isScanEnabled()
        val prevEnabled = previousScanEnabled.getAndSet(scanEnabledNow)
        val becameEnabled = !prevEnabled && scanEnabledNow
        val becameDisabled = prevEnabled && !scanEnabledNow
        if (becameEnabled) {
            verboseWindowRemaining.set(RESCAN_VERBOSE_FRAMES)
        }
        val shouldLogFrame = verboseWindowRemaining.getAndUpdate { rem ->
            if (rem > 0L) rem - 1L else 0L
        } > 0L || frameSeq % PERIODIC_LOG_INTERVAL == 0L

        val frameFormat = imageProxy.format
        val frameWidth = imageProxy.width
        val frameHeight = imageProxy.height
        val frameRotation = imageProxy.imageInfo.rotationDegrees
        val diagLogFrame = diagnostics?.onFrameReceived(
            frameSeq = frameSeq,
            format = frameFormat,
            width = frameWidth,
            height = frameHeight,
            rotationDegrees = frameRotation,
        ) ?: false
        val effectiveLogFrame = shouldLogFrame || diagLogFrame

        if (shouldLogFrame) {
            OfflineQrCameraLog.d(
                "FRAME_RECEIVED",
                "frame=#$frameSeq, size=${frameWidth}x${frameHeight}, format=$frameFormat, rotation=$frameRotation, scanEnabled=$scanEnabledNow, disposed=$disposedNow, busy=${frameBusy.get()}",
            )
        }

        if (disposedNow || !scanEnabledNow) {
            val disabledReason = if (disposedNow) {
                "sesi kamera sudah di-dispose"
            } else {
                getScanDisabledReason() ?: "scanEnabled=false"
            }
            diagnostics?.onScanGateState(
                frameSeq = frameSeq,
                scanEnabled = scanEnabledNow,
                disabledReason = disabledReason,
                skipped = true,
                shouldLogFrame = effectiveLogFrame,
            )
            if (shouldLogFrame || becameDisabled) {
                OfflineQrCameraLog.d(
                    "SCAN_DISABLED",
                    "frame=#$frameSeq skipped (disposed=$disposedNow, scanEnabled=$scanEnabledNow)",
                )
            }
            safeClose(imageProxy)
            diagnostics?.onFrameReleased(
                frameSeq = frameSeq,
                reason = "scan_disabled",
                forceLog = false,
                shouldLogFrame = effectiveLogFrame,
            )
            if (shouldLogFrame) {
                OfflineQrCameraLog.d(
                    "FRAME_RELEASED",
                    "frame=#$frameSeq closed=true, frameBusy=${frameBusy.get()}, reason=scan_disabled",
                )
            }
            return
        }

        if (!frameBusy.compareAndSet(false, true)) {
            diagnostics?.onScanGateState(
                frameSeq = frameSeq,
                scanEnabled = true,
                disabledReason = "frame sebelumnya masih diproses (frame_busy)",
                skipped = true,
                shouldLogFrame = effectiveLogFrame,
            )
            safeClose(imageProxy)
            diagnostics?.onFrameReleased(
                frameSeq = frameSeq,
                reason = "frame_busy",
                forceLog = false,
                shouldLogFrame = effectiveLogFrame,
            )
            if (shouldLogFrame) {
                OfflineQrCameraLog.d(
                    "FRAME_RELEASED",
                    "frame=#$frameSeq closed=true, frameBusy=${frameBusy.get()}, reason=frame_busy",
                )
            }
            return
        }

        diagnostics?.onScanGateState(
            frameSeq = frameSeq,
            scanEnabled = true,
            disabledReason = null,
            skipped = false,
            shouldLogFrame = effectiveLogFrame,
        )

        val released = AtomicBoolean(false)
        fun releaseFrameOnce(reason: String, forceLog: Boolean = false) {
            if (released.compareAndSet(false, true)) {
                try {
                    safeClose(imageProxy)
                } finally {
                    frameBusy.set(false)
                    diagnostics?.onFrameReleased(
                        frameSeq = frameSeq,
                        reason = reason,
                        forceLog = forceLog,
                        shouldLogFrame = effectiveLogFrame,
                    )
                    if (forceLog || shouldLogFrame) {
                        OfflineQrCameraLog.d(
                            "FRAME_RELEASED",
                            "frame=#$frameSeq closed=true, frameBusy=${frameBusy.get()}, reason=$reason",
                        )
                    }
                    runCatching { onFrameReleased() }
                }
            }
        }

        var extractError: Throwable? = null
        val media = try {
            extractMedia(imageProxy)
        } catch (ce: CancellationException) {
            releaseFrameOnce(reason = "extract_cancelled", forceLog = true)
            throw ce
        } catch (error: Throwable) {
            extractError = error
            OfflineQrCameraLog.w(
                "FRAME_MEDIA_NULL",
                "frame=#$frameSeq extractMedia threw ${error.javaClass.simpleName}",
            )
            null
        }
        diagnostics?.onFrameMediaCheck(
            frameSeq = frameSeq,
            format = frameFormat,
            width = frameWidth,
            height = frameHeight,
            rotationDegrees = frameRotation,
            mediaAvailable = media != null,
            conversionPath = media?.debugDescription,
            error = extractError,
            shouldLogFrame = effectiveLogFrame,
        )
        if (media == null) {
            OfflineQrCameraLog.w(
                "FRAME_MEDIA_NULL",
                "frame=#$frameSeq dropped because ImageProxy.image is null or unreadable",
            )
            releaseFrameOnce(reason = "media_null", forceLog = true)
            return
        }

        var handedOffToTask = false
        try {
            if (isDisposed()) {
                releaseFrameOnce(reason = "disposed_before_submit", forceLog = shouldLogFrame)
                return
            }
            diagnostics?.onFrameConversionStart(
                frameSeq = frameSeq,
                detail = media.debugDescription,
                shouldLogFrame = effectiveLogFrame,
            )
            val inputImage = try {
                media.toInputImage().also {
                    diagnostics?.onFrameConversionSuccess(
                        frameSeq = frameSeq,
                        detail = media.resolvedDebugDescription,
                        shouldLogFrame = effectiveLogFrame,
                        conversionPath = media.resolvedDebugDescription,
                        forceLog = media.usedFallback,
                    )
                }
            } catch (ce: CancellationException) {
                releaseFrameOnce(reason = "conversion_cancelled", forceLog = true)
                throw ce
            } catch (error: Throwable) {
                diagnostics?.onFrameConversionFailure(frameSeq = frameSeq, error = error)
                OfflineQrCameraLog.w(
                    "FRAME_CONVERSION_FAILURE",
                    "frame=#$frameSeq conversion failed (${error.javaClass.simpleName})",
                )
                releaseFrameOnce(reason = "conversion_failure", forceLog = true)
                if (!isDisposed()) {
                    onDecodeError(DECODE_ERROR_MESSAGE)
                }
                return
            }

            val task = scanImage(inputImage)
            diagnostics?.onMlKitProcessStart(
                frameSeq = frameSeq,
                detail = "size=${frameWidth}x${frameHeight}, rot=$frameRotation, ${media.resolvedDebugDescription}",
                shouldLogFrame = effectiveLogFrame,
            )
            if (shouldLogFrame || media.usedFallback) {
                OfflineQrCameraLog.d(
                    "FRAME_SUBMITTED",
                    "frame=#$frameSeq submitted to ML Kit (size=${frameWidth}x${frameHeight}, rotation=$frameRotation, ${media.resolvedDebugDescription})",
                )
            }
            var detectedAny = false
            var failedAny = false
            task
                .addOnSuccessListener { barcodes ->
                    val hasResults = barcodes.isNotEmpty()
                    if (hasResults) detectedAny = true
                    diagnostics?.onMlKitProcessSuccess(
                        frameSeq = frameSeq,
                        barcodeCount = barcodes.size,
                        shouldLogFrame = effectiveLogFrame,
                    )
                    if (hasResults || shouldLogFrame) {
                        OfflineQrCameraLog.i(
                            "MLKIT_SUCCESS",
                            "frame=#$frameSeq count=${barcodes.size}, disposed=${isDisposed()}, scanEnabled=${isScanEnabled()}",
                        )
                    }
                    val firstRaw = extractBarcodePayload(barcodes)
                    if (firstRaw != null) {
                        diagnostics?.onQrDetectionFound(
                            frameSeq = frameSeq,
                            payloadLength = firstRaw.length,
                        )
                    } else if (hasResults) {
                        val summary = barcodes.joinToString(prefix = "[", postfix = "]") { bc ->
                            "fmt=${bc.format},rawEmpty=${bc.rawValue.isNullOrEmpty()},bytesEmpty=${bc.rawBytes == null || bc.rawBytes!!.isEmpty()},dispEmpty=${bc.displayValue.isNullOrEmpty()}"
                        }
                        diagnostics?.onQrDetectionEmpty(
                            frameSeq = frameSeq,
                            reason = "non-QR atau payload kosong: $summary",
                            shouldLogFrame = true,
                        )
                        if (!isDisposed() && isScanEnabled()) {
                            OfflineQrCameraLog.w(
                                "QR_CALLBACK",
                                "frame=#$frameSeq skipped non-QR or empty payload barcode(s): $summary",
                            )
                        }
                    } else {
                        diagnostics?.onQrDetectionEmpty(
                            frameSeq = frameSeq,
                            reason = "tidak ada QR terdeteksi (count=0)",
                            shouldLogFrame = effectiveLogFrame,
                        )
                    }
                    if (!isDisposed() && isScanEnabled() && firstRaw != null) {
                        diagnostics?.onQrCallbackInvoked(
                            frameSeq = frameSeq,
                            payloadLength = firstRaw.length,
                        )
                        OfflineQrCameraLog.i(
                            "QR_CALLBACK",
                            "frame=#$frameSeq invoking onQrCodeScanned(payloadLength=${firstRaw.length})",
                        )
                        onQrCodeScanned(firstRaw)
                    }
                }
                .addOnFailureListener { error ->
                    failedAny = true
                    val mlkitErrorCode = (error as? MlKitException)?.errorCode
                    diagnostics?.onMlKitProcessFailure(
                        frameSeq = frameSeq,
                        error = error,
                        reason = "ML Kit gagal memproses frame (mlkitErrorCode=$mlkitErrorCode)",
                    )
                    OfflineQrCameraLog.w(
                        "MLKIT_FAILURE",
                        "frame=#$frameSeq type=${error.javaClass.simpleName}, mlkitErrorCode=$mlkitErrorCode, disposed=${isDisposed()}",
                    )
                    if (!isDisposed()) {
                        onDecodeError(DECODE_ERROR_MESSAGE)
                    }
                }
                .addOnCanceledListener {
                    failedAny = true
                    diagnostics?.onMlKitProcessFailure(
                        frameSeq = frameSeq,
                        error = null,
                        reason = "Task ML Kit dibatalkan (TaskCanceled)",
                    )
                    OfflineQrCameraLog.w(
                        "MLKIT_FAILURE",
                        "frame=#$frameSeq type=TaskCanceled, disposed=${isDisposed()}",
                    )
                }
                .addOnCompleteListener {
                    releaseFrameOnce(
                        reason = if (failedAny) "task_failed" else "task_complete",
                        forceLog = detectedAny || failedAny || shouldLogFrame,
                    )
                }
            handedOffToTask = true
        } catch (ce: CancellationException) {
            releaseFrameOnce(reason = "sync_cancelled", forceLog = true)
            throw ce
        } catch (error: Throwable) {
            diagnostics?.onMlKitProcessFailure(
                frameSeq = frameSeq,
                error = error,
                reason = "Gagal mengirim frame ke ML Kit secara sinkron",
            )
            OfflineQrCameraLog.w(
                "MLKIT_FAILURE",
                "frame=#$frameSeq syncType=${error.javaClass.simpleName}, disposed=${isDisposed()}",
            )
            releaseFrameOnce(reason = "sync_failure", forceLog = true)
            if (!isDisposed()) {
                onDecodeError(DECODE_ERROR_MESSAGE)
            }
        } finally {
            if (!handedOffToTask) {
                releaseFrameOnce(reason = "not_handed_off", forceLog = true)
            }
        }
    }

    private fun safeClose(imageProxy: ImageProxy) {
        try {
            imageProxy.close()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Best-effort close so cleanup cannot throw over caller flow.
        }
    }

    companion object {
        const val DECODE_ERROR_MESSAGE =
            "Gagal membaca gambar QR dari kamera. Arahkan ulang ke kode QR."
        private const val INITIAL_VERBOSE_FRAMES = 10L
        private const val RESCAN_VERBOSE_FRAMES = 5L
        private const val PERIODIC_LOG_INTERVAL = 15L

        @OptIn(ExperimentalGetImage::class)
        fun defaultExtractMedia(imageProxy: ImageProxy): CameraFrameMedia<InputImage>? =
            extractMediaFromProxyWithPath(imageProxy) { mediaImage, rotationDegrees ->
                try {
                    BuiltInputImage(
                        inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees),
                        actualPathLabel = "MEDIA_IMAGE",
                        usedFallback = false,
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (primaryError: Throwable) {
                    val primaryName = primaryError.javaClass.simpleName.ifBlank { "Throwable" }
                    OfflineQrCameraLog.w(
                        "FRAME_CONVERSION_FALLBACK",
                        "InputImage.fromMediaImage failed ($primaryName); trying full YUV->NV21 fallback",
                    )
                    if (mediaImage.format == ImageFormat.YUV_420_888) {
                        val packedNv21 = packYuv420ToNv21DirectBuffer(
                            mediaImage = mediaImage,
                            width = mediaImage.width,
                            height = mediaImage.height,
                        )
                        if (packedNv21 != null) {
                            return@extractMediaFromProxyWithPath BuiltInputImage(
                                inputImage = InputImage.fromByteBuffer(
                                    packedNv21,
                                    mediaImage.width,
                                    mediaImage.height,
                                    rotationDegrees,
                                    InputImage.IMAGE_FORMAT_NV21,
                                ),
                                actualPathLabel = "NV21_PACKED_FALLBACK(from=$primaryName)",
                                usedFallback = true,
                            )
                        }
                    }
                    throw primaryError
                }
            }

        @OptIn(ExperimentalGetImage::class)
        internal fun extractMediaFromProxy(
            imageProxy: ImageProxy,
            buildInputImage: (Image, Int) -> InputImage,
        ): CameraFrameMedia<InputImage>? =
            extractMediaFromProxyWithPath(imageProxy) { mediaImage, rotationDegrees ->
                BuiltInputImage(
                    inputImage = buildInputImage(mediaImage, rotationDegrees),
                    actualPathLabel = "MEDIA_IMAGE",
                    usedFallback = false,
                )
            }

        @OptIn(ExperimentalGetImage::class)
        internal fun extractMediaFromProxyWithPath(
            imageProxy: ImageProxy,
            buildInputImage: (Image, Int) -> BuiltInputImage,
        ): CameraFrameMedia<InputImage>? {
            val mediaImage = imageProxy.image ?: return null
            val rawRotation = imageProxy.imageInfo.rotationDegrees
            val rotationDegrees = normalizeRotationDegrees(rawRotation)
            if (rawRotation != rotationDegrees) {
                OfflineQrCameraLog.w(
                    "FRAME_ROTATION",
                    "Normalized unexpected rotationDegrees $rawRotation -> $rotationDegrees",
                )
            }
            val planes = runCatching { mediaImage.planes }.getOrNull().orEmpty()
            val yPlane = planes.getOrNull(0)
            val uPlane = planes.getOrNull(1)
            val vPlane = planes.getOrNull(2)
            val yRowStride = yPlane?.rowStride ?: -1
            val yPixelStride = yPlane?.pixelStride ?: -1
            val yRemaining = runCatching {
                yPlane?.buffer?.duplicate()?.also { it.rewind() }?.remaining()
            }.getOrNull() ?: -1
            val uRowStride = uPlane?.rowStride ?: -1
            val uPixelStride = uPlane?.pixelStride ?: -1
            val vRowStride = vPlane?.rowStride ?: -1
            val vPixelStride = vPlane?.pixelStride ?: -1
            val crop = runCatching { imageProxy.cropRect }.getOrNull()
            val cropDesc = if (crop != null) {
                "${crop.left},${crop.top}-${crop.right},${crop.bottom}"
            } else {
                "unknown"
            }
            val metaSuffix =
                "fmt=${mediaImage.format}, img=${mediaImage.width}x${mediaImage.height}, " +
                    "planes=${planes.size}, crop=$cropDesc, " +
                    "yRowStride=$yRowStride, yPixelStride=$yPixelStride, yRemaining=$yRemaining, " +
                    "uRowStride=$uRowStride, uPixelStride=$uPixelStride, " +
                    "vRowStride=$vRowStride, vPixelStride=$vPixelStride"
            val initialDesc = "path=MEDIA_IMAGE, $metaSuffix"
            return object : CameraFrameMedia<InputImage> {
                @Volatile
                private var resolvedDesc: String = initialDesc

                @Volatile
                private var fallbackUsed: Boolean = false

                override val debugDescription: String = initialDesc

                override val resolvedDebugDescription: String
                    get() = resolvedDesc

                override val usedFallback: Boolean
                    get() = fallbackUsed

                override fun toInputImage(): InputImage {
                    val built = buildInputImage(mediaImage, rotationDegrees)
                    fallbackUsed = built.usedFallback
                    resolvedDesc = "path=${built.actualPathLabel}, $metaSuffix"
                    return built.inputImage
                }
            }
        }
    }
}
