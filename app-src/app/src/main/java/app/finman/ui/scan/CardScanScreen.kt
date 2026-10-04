package app.finman.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Result of a successful card scan. */
data class CardScanResult(
    val pan: String,
    val expiryMonth: Int?,
    val expiryYear: Int?,
    val holderName: String,
)

/**
 * Live camera card scanner. Continuously analyzes frames with on-device ML Kit
 * text recognition and returns as soon as a Luhn-valid PAN is found.
 */
@Composable
fun CardScanScreen(
    onResult: (CardScanResult) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasPermission = granted }

    var status by remember { mutableStateOf("Point the camera at your card") }
    var modelError by remember { mutableStateOf(false) }
    val delivered = remember { AtomicBoolean(false) }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val bgExecutor = remember { Executors.newSingleThreadExecutor() }

    fun deliver(result: CardScanResult) {
        if (delivered.compareAndSet(false, true)) {
            mainHandler.post { onResult(result) }
        }
    }

    // Two-sided capture: front first, then optionally the back (max 2 images).
    var side by remember { mutableStateOf(1) }
    var frontText by remember { mutableStateOf<String?>(null) }
    var frontResult by remember { mutableStateOf<CardScanResult?>(null) }
    var frontDone by remember { mutableStateOf(false) }
    val scanOpen = remember { AtomicBoolean(true) }

    /** Accepts the front even when the number is printed on the back (common on
     * newer cards). Only requires non-trivial OCR text; extraction happens at
     * Done / back-side time. Runs on the main thread. */
    fun captureFront(text: String): Boolean {
        if (text.trim().length < 8) return false
        frontText = text
        frontResult = extractCardData(text) ?: extractCardData(text, strict = false)
        frontDone = true
        scanOpen.set(false)
        status = "Front captured. Scan the back, or tap Done."
        return true
    }

    /** Back side: merge with the front and extract. Runs on the main thread. */
    fun captureBack(text: String) {
        val merged = listOfNotNull(frontText, text).joinToString("\n")
        val r = extractCardData(merged) ?: extractCardData(merged, strict = false)
        if (r != null) {
            deliver(r)
        } else {
            status = "Couldn't read the back — hold steady, or tap Done."
        }
    }

    // Gallery fallback: pick a card photo and run the same OCR pipeline on it.
    var galleryBusy by remember { mutableStateOf(false) }
    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        galleryBusy = true
        status = "Reading card photo…"
        try {
            val image = InputImage.fromFilePath(context, uri)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    galleryBusy = false
                    if (side == 1) {
                        if (!captureFront(visionText.text)) {
                            status = "Couldn't read that photo. Try a clearer shot."
                        }
                    } else {
                        captureBack(visionText.text)
                    }
                }
                .addOnFailureListener {
                    galleryBusy = false
                    modelError = true
                    status = "Couldn't start the text scanner " +
                        "(first scan needs internet to fetch the model)."
                }
        } catch (_: Exception) {
            galleryBusy = false
            status = "Couldn't read that image."
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    DisposableEffect(Unit) {
        onDispose {
            bgExecutor.shutdown()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScanTopBar(onCancel = onCancel)
        Box(modifier = Modifier.weight(1f)) {
            if (!hasPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(64.dp))
                    Text(
                        "Camera permission is needed to scan cards.",
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Grant permission")
                    }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                        val providerFuture = ProcessCameraProvider.getInstance(ctx)
                        providerFuture.addListener(
                            {
                                val provider = providerFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.setSurfaceProvider(previewView.surfaceProvider)
                                }
                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                analysis.setAnalyzer(bgExecutor) { proxy ->
                                    val mediaImage = proxy.image
                                    if (mediaImage == null) {
                                        proxy.close()
                                        return@setAnalyzer
                                    }
                                    val input = InputImage.fromMediaImage(
                                        mediaImage,
                                        proxy.imageInfo.rotationDegrees,
                                    )
                                    recognizer.process(input)
                                        .addOnSuccessListener { visionText ->
                                            if (!delivered.get() && scanOpen.get()) {
                                                mainHandler.post {
                                                    if (delivered.get() || !scanOpen.get()) return@post
                                                    if (side == 1) {
                                                        captureFront(visionText.text)
                                                    } else {
                                                        captureBack(visionText.text)
                                                    }
                                                }
                                            }
                                        }
                                        .addOnFailureListener {
                                            mainHandler.post {
                                                modelError = true
                                                status = "Couldn't start the text scanner " +
                                                    "(first scan needs internet to fetch the model)."
                                            }
                                        }
                                        .addOnCompleteListener { proxy.close() }
                                }
                                provider.unbindAll()
                                provider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    analysis,
                                )
                            },
                            ContextCompat.getMainExecutor(ctx),
                        )
                        previewView
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (!modelError) {
            Text(
                text = status,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = status,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (frontDone) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        side = 2
                        frontDone = false
                        scanOpen.set(true)
                        status = "Now scan the back of the card"
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Scan back side") }
                Button(
                    onClick = {
                        val r = frontResult
                            ?: frontText?.let { extractCardData(it, strict = false) }
                        if (r != null) deliver(r)
                        else status = "No card number on the front — scan the back side."
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Done") }
            }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(
            onClick = { galleryPicker.launch("image/*") },
            enabled = !galleryBusy,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                if (galleryBusy) "Reading…"
                else if (side == 2) "Choose back-side photo"
                else "Choose from gallery instead",
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun ScanTopBar(onCancel: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCancel) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel scan")
        }
    }
}

/**
 * Extracts PAN (Luhn-validated), expiry and a holder-name heuristic from OCR text.
 * Returns null until a plausible PAN is seen.
 */
fun extractCardData(text: String, strict: Boolean = true): CardScanResult? {
    // OCR often splits the PAN across lines ("4111 1111\n1111 1111"): join
    // whitespace that sits between two digits before looking for the number.
    val joined = text.replace(Regex("(?<=\\d)\\s+(?=\\d)"), "")
    val pan = Regex("""\b(?:\d[ \-]?){13,19}\b""")
        .findAll(joined)
        .map { it.value.filter(Char::isDigit) }
        .firstOrNull { it.length in 13..19 && luhnValid(it) }
        ?: (if (!strict) {
            // Lenient fallback (gallery): longest digit run, user corrects it
            // in the form. Better than a dead end.
            Regex("""\d{13,19}""").findAll(joined)
                .map { it.value }
                .maxByOrNull { it.length }
                ?.takeIf { it.length in 13..19 }
        } else null)
        ?: return null

    val exp = Regex("""\b(0[1-9]|1[0-2])\s*[/\-]\s*(\d{2}|\d{4})\b""").find(text)
    val month = exp?.groupValues?.get(1)?.toIntOrNull()
    var year = exp?.groupValues?.get(2)?.toIntOrNull()
    if (year != null && year < 100) year += 2000

    val holder = text.lines()
        .map { it.trim() }
        .firstOrNull { line ->
            if (line.any(Char::isDigit)) return@firstOrNull false
            val words = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
            words.size in 2..4 &&
                words.all { w ->
                    w.any(Char::isLetter) && w.all { c -> c.isUpperCase() || c == '.' || c == '-' }
                }
        } ?: ""

    return CardScanResult(pan = pan, expiryMonth = month, expiryYear = year, holderName = holder)
}

fun luhnValid(pan: String): Boolean {
    var sum = 0
    var alternate = false
    for (i in pan.length - 1 downTo 0) {
        var d = pan[i] - '0'
        if (alternate) {
            d *= 2
            if (d > 9) d -= 9
        }
        sum += d
        alternate = !alternate
    }
    return pan.isNotEmpty() && sum % 10 == 0
}
