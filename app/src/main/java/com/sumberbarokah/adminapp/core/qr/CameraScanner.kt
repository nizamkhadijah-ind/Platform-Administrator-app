package com.sumberbarokah.adminapp.core.qr

import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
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
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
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

    val frameBusy = remember { AtomicBoolean(false) }
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, retryTrigger) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val disposed = AtomicBoolean(false)
        var boundProvider: ProcessCameraProvider? = null
        var barcodeScanner: com.google.mlkit.vision.barcode.BarcodeScanner? = null

        try {
            val scannerOptions = BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
            val initializedScanner = BarcodeScanning.getClient(scannerOptions)
            barcodeScanner = initializedScanner
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)

            cameraProviderFuture.addListener(
                {
                    if (disposed.get()) return@addListener
                    try {
                        val cameraProvider = cameraProviderFuture.get()
                        if (!cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                            currentOnCameraUnavailable("Kamera belakang tidak tersedia pada perangkat ini.")
                            return@addListener
                        }

                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }

                        val imageAnalysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()

                        imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                            if (disposed.get() || !currentScanEnabled) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            val mediaImage = imageProxy.image
                            if (mediaImage == null) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            if (!frameBusy.compareAndSet(false, true)) {
                                imageProxy.close()
                                return@setAnalyzer
                            }

                            val inputImage = InputImage.fromMediaImage(
                                mediaImage,
                                imageProxy.imageInfo.rotationDegrees,
                            )
                            initializedScanner.process(inputImage)
                                .addOnSuccessListener { barcodes ->
                                    if (!disposed.get() && currentScanEnabled) {
                                        val firstRaw = barcodes
                                            .firstOrNull { !it.rawValue.isNullOrEmpty() }
                                            ?.rawValue
                                        if (firstRaw != null) {
                                            currentOnQrCodeScanned(firstRaw)
                                        }
                                    }
                                }
                                .addOnFailureListener {
                                    if (!disposed.get()) {
                                        currentOnDecodeError("Gagal membaca gambar QR dari kamera. Arahkan ulang ke kode QR.")
                                    }
                                }
                                .addOnCompleteListener {
                                    frameBusy.set(false)
                                    imageProxy.close()
                                }
                        }

                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageAnalysis,
                        )
                        boundProvider = cameraProvider
                        currentOnCameraReady()
                    } catch (_: Throwable) {
                        currentOnCameraUnavailable("Kamera tidak dapat diakses atau sedang digunakan aplikasi lain.")
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
        } catch (_: Throwable) {
            currentOnCameraUnavailable("Layanan kamera atau pemindai QR offline tidak tersedia pada perangkat ini.")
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
