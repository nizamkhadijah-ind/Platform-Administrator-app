package com.sumberbarokah.adminapp.core.qr

import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Viewfinder kamera offline berbasis CameraX + ML Kit Barcode Scanning (bundled model).
 * Tidak menggunakan jaringan/internet dan menutup analyzer secara deterministik saat hasil
 * sedang diproses agar tidak terjadi pemindaian berulang.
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
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentScanEnabled by rememberUpdatedState(scanEnabled)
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

    DisposableEffect(lifecycleOwner, retryTrigger) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val disposed = AtomicBoolean(false)
        val frameBusy = AtomicBoolean(false)
        var boundProvider: ProcessCameraProvider? = null
        var barcodeScanner: com.google.mlkit.vision.barcode.BarcodeScanner? = null

        try {
            val scannerOptions = BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
            val initializedScanner = BarcodeScanning.getClient(scannerOptions)
            barcodeScanner = initializedScanner
            val frameProcessor = OfflineQrFrameProcessor<InputImage>(
                frameBusy = frameBusy,
                isDisposed = { disposed.get() },
                isScanEnabled = { currentScanEnabled },
                onQrCodeScanned = { raw -> currentOnQrCodeScanned(raw) },
                onDecodeError = { message -> currentOnDecodeError(message) },
                extractMedia = OfflineQrFrameProcessor.Companion::defaultExtractMedia,
                scanImage = { inputImage -> initializedScanner.process(inputImage) },
            )
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)

            cameraProviderFuture.addListener(
                {
                    if (disposed.get()) return@addListener
                    try {
                        val cameraProvider = cameraProviderFuture.get()
                        // A camera may be reported as present but fail during binding.
                        // Try rear first, then front; do not stop after the first bind failure.
                        val selectors = listOf(
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            CameraSelector.DEFAULT_FRONT_CAMERA,
                        )
                        val availableSelectors = selectors.filter { selector ->
                            runCatching { cameraProvider.hasCamera(selector) }.getOrDefault(false)
                        }
                        if (availableSelectors.isEmpty()) {
                            if (!disposed.get()) {
                                currentOnCameraUnavailable("Perangkat tidak menyediakan kamera yang dapat digunakan.")
                            }
                            return@addListener
                        }

                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val imageAnalysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                            frameProcessor.analyze(imageProxy)
                        }

                        var bindFailure: Throwable? = null
                        var cameraBound = false
                        for (selector in availableSelectors) {
                            if (disposed.get()) break
                            try {
                                cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    selector,
                                    preview,
                                    imageAnalysis,
                                )
                                cameraBound = true
                                break
                            } catch (failure: Throwable) {
                                bindFailure = failure
                                runCatching { cameraProvider.unbind(preview, imageAnalysis) }
                            }
                        }

                        if (!cameraBound) {
                            val failureType = bindFailure?.javaClass?.simpleName ?: "Unknown"
                            android.util.Log.e(
                                "OfflineQrCamera",
                                "CameraX could not bind any available camera ($failureType).",
                                bindFailure,
                            )
                            if (!disposed.get()) {
                                currentOnCameraUnavailable(
                                    "Kamera terdeteksi, tetapi gagal diaktifkan ($failureType). Tutup aplikasi lain yang memakai kamera, lalu tekan Coba lagi.",
                                )
                            }
                            return@addListener
                        }

                        boundProvider = cameraProvider
                        if (!disposed.get()) {
                            currentOnCameraReady()
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        if (!disposed.get()) {
                            currentOnCameraUnavailable("Kamera tidak dapat diakses atau sedang digunakan aplikasi lain.")
                        }
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            if (!disposed.get()) {
                currentOnCameraUnavailable("Layanan kamera atau pemindai QR offline tidak tersedia pada perangkat ini.")
            }
        }

        onDispose {
            disposed.set(true)
            runCatching { boundProvider?.unbindAll() }
            runCatching { barcodeScanner?.close() }
            analysisExecutor.shutdownNow()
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
                .addOnFailureListener {
                    if (!isDisposed()) {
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
        } catch (_: Throwable) {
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
