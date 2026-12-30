package com.sumberbarokah.adminapp.core.qr

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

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
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentScanEnabled by rememberUpdatedState(scanEnabled)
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
            onCameraReady = { currentOnCameraReady() },
            onCameraUnavailable = { error ->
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
            "retryTrigger=$retryTrigger, permissionGranted=$hasPermission, lifecycle=${lifecycleOwner.lifecycle.currentState}, attached=${previewView.isAttachedToWindow}, size=${previewView.width}x${previewView.height}, implMode=${previewView.implementationMode}",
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
                BarcodeScanning.getClient(scannerOptions)
            } catch (ce: CancellationException) {
                throw ce
            } catch (error: Throwable) {
                val mlKitInitialized = runCatching {
                    com.google.mlkit.common.sdkinternal.MlKitContext.getInstance()
                }.isSuccess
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
                val frameProcessor = OfflineQrFrameProcessor<InputImage>(
                    frameBusy = frameBusy,
                    isDisposed = { disposed.get() },
                    isScanEnabled = { currentScanEnabled },
                    onQrCodeScanned = { raw -> currentOnQrCodeScanned(raw) },
                    onDecodeError = { message -> currentOnDecodeError(message) },
                    extractMedia = OfflineQrFrameProcessor.Companion::defaultExtractMedia,
                    scanImage = { inputImage -> initializedScanner.process(inputImage) },
                    onFrameReleased = {
                        if (scannerClosePending.get() && !frameBusy.get()) {
                            closeScannerOnceSafely()
                        }
                    },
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
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                    frameProcessor.analyze(imageProxy)
                                }
                                boundPreview = preview
                                boundImageAnalysis = imageAnalysis

                                // Observe PreviewView.StreamState before binding so no transition is missed.
                                val localStreamObserver = Observer<PreviewView.StreamState> { streamState ->
                                    if (streamState != null) {
                                        readinessGate.onPreviewStreamStateChanged(streamState)
                                    }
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
                                OfflineQrCameraLog.i(
                                    "BIND",
                                    "Bound camera=$boundLabel, lensFacing=${OfflineQrCameraLog.formatLensFacing(camera.cameraInfo.lensFacing)}, sensorRotation=${camera.cameraInfo.sensorRotationDegrees}",
                                )

                                val localCameraStateObserver = Observer<CameraState> { state ->
                                    if (state != null) {
                                        readinessGate.onCameraStateChanged(state)
                                    }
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
            removeViewWaitListeners()
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            readinessGate.dispose()
            sessionCleanup.disposeOnce()
            if (frameBusy.get()) {
                scannerClosePending.set(true)
            } else {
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

internal interface CameraFrameMedia<out I> {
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
) {
    fun analyze(imageProxy: ImageProxy) {
        if (isDisposed() || !isScanEnabled()) {
            safeClose(imageProxy)
            return
        }

        val media = try {
            extractMedia(imageProxy)
        } catch (ce: CancellationException) {
            safeClose(imageProxy)
            throw ce
        } catch (_: Throwable) {
            null
        }
        if (media == null) {
            safeClose(imageProxy)
            return
        }

        if (!frameBusy.compareAndSet(false, true)) {
            safeClose(imageProxy)
            return
        }

        val released = AtomicBoolean(false)
        fun releaseFrameOnce() {
            if (released.compareAndSet(false, true)) {
                try {
                    safeClose(imageProxy)
                } finally {
                    frameBusy.set(false)
                    runCatching { onFrameReleased() }
                }
            }
        }

        var handedOffToTask = false
        try {
            val inputImage = media.toInputImage()
            val task = scanImage(inputImage)
            task
                .addOnSuccessListener { barcodes ->
                    if (!isDisposed() && isScanEnabled()) {
                        val firstRaw = barcodes
                            .firstOrNull { !it.rawValue.isNullOrEmpty() }
                            ?.rawValue
                        if (firstRaw != null) {
                            onQrCodeScanned(firstRaw)
                        }
                    }
                }
                .addOnFailureListener { error ->
                    if (!isDisposed()) {
                        OfflineQrCameraLog.w(
                            "DECODE",
                            "ML Kit frame decode failed (${error.javaClass.simpleName}).",
                        )
                        onDecodeError(DECODE_ERROR_MESSAGE)
                    }
                }
                .addOnCompleteListener {
                    releaseFrameOnce()
                }
            handedOffToTask = true
        } catch (ce: CancellationException) {
            releaseFrameOnce()
            throw ce
        } catch (error: Throwable) {
            OfflineQrCameraLog.w(
                "DECODE",
                "Frame processing failed synchronously (${error.javaClass.simpleName}).",
            )
            releaseFrameOnce()
            if (!isDisposed()) {
                onDecodeError(DECODE_ERROR_MESSAGE)
            }
        } finally {
            if (!handedOffToTask) {
                releaseFrameOnce()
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

        @OptIn(ExperimentalGetImage::class)
        fun defaultExtractMedia(imageProxy: ImageProxy): CameraFrameMedia<InputImage>? {
            val mediaImage = imageProxy.image ?: return null
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            return object : CameraFrameMedia<InputImage> {
                override fun toInputImage(): InputImage =
                    InputImage.fromMediaImage(mediaImage, rotationDegrees)
            }
        }
    }
}
