package com.attendify.pro.ui

import android.os.SystemClock
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

/** Finds a 12-digit LRN in text printed on a school ID (spaces/hyphens inside the number are allowed). */
object IdText {
    private val LRN = Regex("(?<!\\d)\\d{12}(?!\\d)")
    private val SEP = Regex("[\\s-]")

    fun findLrn(text: String): String? {
        LRN.find(text)?.let { return it.value }
        for (line in text.lines()) {
            LRN.find(line.replace(SEP, ""))?.let { return it.value }
        }
        return null
    }
}

/** Reads QR codes and ID barcodes first; falls back to the printed LRN (needs 3 identical reads). */
class QrAnalyzer(private val onQr: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val barcodes = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(
            Barcode.FORMAT_QR_CODE, Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39,
            Barcode.FORMAT_EAN_13, Barcode.FORMAT_ITF
        ).build()
    )
    private val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var stable: String? = null
    private var streak = 0
    private var lastOcr = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null) { proxy.close(); return }
        val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
        barcodes.process(image)
            .addOnSuccessListener { codes ->
                val raw = codes.firstNotNullOfOrNull { it.rawValue }
                if (raw != null) {
                    stable = null; streak = 0
                    onQr(raw.trim())
                    proxy.close()
                } else {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastOcr < OCR_INTERVAL_MS) {
                        proxy.close()
                    } else {
                        lastOcr = now
                        ocr.process(image)
                            .addOnSuccessListener { handleText(it.text) }
                            .addOnCompleteListener { proxy.close() }
                    }
                }
            }
            .addOnFailureListener { proxy.close() }
    }

    private fun handleText(text: String) {
        val lrn = IdText.findLrn(text)
        if (lrn == null) { stable = null; streak = 0; return }
        if (lrn == stable) streak++ else { stable = lrn; streak = 1 }
        if (streak >= NEEDED) { stable = null; streak = 0; onQr(lrn) }
    }

    private companion object {
        const val OCR_INTERVAL_MS = 400L
        const val NEEDED = 3
    }
}

@Composable
fun QrScannerView(modifier: Modifier, torchOn: Boolean, onFlashAvailable: (Boolean) -> Unit, onQr: (String) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(ctx) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val latestOnQr by rememberUpdatedState(onQr)

    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val selector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                ).build()
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                .also { it.setAnalyzer(executor, QrAnalyzer { raw -> latestOnQr(raw) }) }
            provider.unbindAll()
            val cam = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            camera = cam
            onFlashAvailable(cam.cameraInfo.hasFlashUnit())
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            runCatching { future.get().unbindAll() }
            executor.shutdown()
        }
    }

    LaunchedEffect(torchOn, camera) {
        val cam = camera ?: return@LaunchedEffect
        val isOn = cam.cameraInfo.torchState.value == TorchState.ON
        if (torchOn != isOn) cam.cameraControl.enableTorch(torchOn)
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}