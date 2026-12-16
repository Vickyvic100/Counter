package com.example.ui.components

import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.hypot

@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    torchEnabled: Boolean = false,
    onTorchAvailabilityChanged: (Boolean) -> Unit = {},
    onBarcodeDetected: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember { PreviewView(context) }

    val scannerOptions = remember {
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
    }
    val scanner = remember { BarcodeScanning.getClient(scannerOptions) }

    val latestOnBarcodeDetected by rememberUpdatedState(onBarcodeDetected)
    val latestOnTorchAvailabilityChanged by rememberUpdatedState(onTorchAvailabilityChanged)

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    // Per-QR cooldown map so moving rapidly between different foams has 0ms delay,
    // while holding steady on the same QR code does not spam duplicate alerts.
    val recentScans = remember { ConcurrentHashMap<String, Long>() }
    val cooldownMs = 1500L

    LaunchedEffect(boundCamera, torchEnabled) {
        val cam = boundCamera ?: return@LaunchedEffect
        if (cam.cameraInfo.hasFlashUnit()) {
            runCatching { cam.cameraControl.enableTorch(torchEnabled) }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@Runnable

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val imageAnalyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { analysis ->
                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                        val mediaImage = imageProxy.image
                        if (mediaImage != null) {
                            val image = InputImage.fromMediaImage(
                                mediaImage,
                                imageProxy.imageInfo.rotationDegrees
                            )
                            val centerX = imageProxy.width / 2f
                            val centerY = imageProxy.height / 2f

                            scanner.process(image)
                                .addOnSuccessListener { barcodes ->
                                    // Pick the QR code closest to the center of the reticle
                                    // so adjacent stacked foams aren't accidentally counted.
                                    val targetBarcode = barcodes
                                        .filter { !it.rawValue.isNullOrBlank() }
                                        .minByOrNull { barcode ->
                                            val box = barcode.boundingBox
                                            if (box != null) {
                                                hypot(
                                                    (box.centerX() - centerX).toDouble(),
                                                    (box.centerY() - centerY).toDouble()
                                                )
                                            } else {
                                                Double.MAX_VALUE
                                            }
                                        }

                                    val rawValue = targetBarcode?.rawValue?.trim()
                                    if (!rawValue.isNullOrEmpty()) {
                                        val now = System.currentTimeMillis()
                                        val lastTime = recentScans[rawValue] ?: 0L
                                        if (now - lastTime > cooldownMs) {
                                            if (recentScans.size > 200) {
                                                recentScans.clear()
                                            }
                                            recentScans[rawValue] = now
                                            latestOnBarcodeDetected(rawValue)
                                        }
                                    }
                                }
                                .addOnFailureListener {
                                    Log.e("CameraPreview", "Barcode scanning failed", it)
                                }
                                .addOnCompleteListener {
                                    imageProxy.close()
                                }
                        } else {
                            imageProxy.close()
                        }
                    }
                }

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            try {
                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    imageAnalyzer
                )
                boundCamera = camera
                cameraProviderRef = cameraProvider
                latestOnTorchAvailabilityChanged(camera.cameraInfo.hasFlashUnit())
                if (camera.cameraInfo.hasFlashUnit()) {
                    camera.cameraControl.enableTorch(torchEnabled)
                }
            } catch (e: Exception) {
                Log.e("CameraPreview", "Use case binding failed", e)
            }
        }

        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching {
                boundCamera?.cameraControl?.enableTorch(false)
                cameraProviderRef?.unbindAll()
            }
            boundCamera = null
            cameraProviderRef = null
            cameraExecutor.shutdown()
            scanner.close()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier.fillMaxSize()
    )
}
