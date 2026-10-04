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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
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

/** Result of a successful ID scan, used to prefill the Add ID form. */
data class IdScanResult(
    val idType: String, // Aadhaar, PAN, Driving Licence, Passport, Voter ID, Other
    val idNumber: String,
    val nameOnId: String,
    val notes: String, // DOB etc.
)

/**
 * Live camera ID scanner (Aadhaar / PAN / Driving Licence / Passport /
 * Voter ID). Same on-device ML Kit pipeline as the card scanner; returns as
 * soon as an ID number is recognized. The user always reviews the prefilled
 * form before saving.
 */
@Composable
fun IdScanScreen(
    onResult: (IdScanResult) -> Unit,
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

    var status by remember { mutableStateOf("Point the camera at the ID") }
    var modelError by remember { mutableStateOf(false) }
    val delivered = remember { AtomicBoolean(false) }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val bgExecutor = remember { Executors.newSingleThreadExecutor() }

    fun deliver(result: IdScanResult) {
        if (delivered.compareAndSet(false, true)) {
            mainHandler.post { onResult(result) }
        }
    }

    var galleryBusy by remember { mutableStateOf(false) }
    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        galleryBusy = true
        status = "Reading ID photo…"
        try {
            val image = InputImage.fromFilePath(context, uri)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    galleryBusy = false
                    val result = extractIdData(visionText.text)
                    if (result != null) {
                        deliver(result)
                    } else {
                        status = "No ID number found in that photo. Try a clearer shot."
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
                        "Camera permission is needed to scan IDs.",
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
                                            if (!delivered.get()) {
                                                extractIdData(visionText.text)?.let { deliver(it) }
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
        Text(
            text = status,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = if (modelError) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = { galleryPicker.launch("image/*") },
            enabled = !galleryBusy,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(if (galleryBusy) "Reading…" else "Choose from gallery instead")
        }
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * Detects Indian ID documents in OCR text and extracts the ID number.
 * Detection order matters: each type requires its identifying keywords so a
 * PAN-shaped string on a passport doesn't misfire.
 */
fun extractIdData(text: String): IdScanResult? {
    val upper = text.uppercase()
    val name = guessIdName(text)
    val notes = dobNotes(text)

    // PAN card: ABCDE1234F
    val pan = Regex("""\b[A-Z]{5}[0-9]{4}[A-Z]\b""").find(upper)?.value
    if (pan != null && ("PERMANENT ACCOUNT NUMBER" in upper || "INCOME TAX" in upper)) {
        return IdScanResult("PAN", pan, name, notes)
    }
    // Aadhaar: 12 digits (keyword-guarded so card numbers can't match)
    if ("AADHAAR" in upper || "UIDAI" in upper) {
        val aadhaar = Regex("""\b\d{4}\s?\d{4}\s?\d{4}\b""").find(text)
            ?.value?.filter(Char::isDigit)?.takeIf { it.length == 12 }
        if (aadhaar != null) return IdScanResult("Aadhaar", aadhaar, name, notes)
    }
    // Passport: 1 letter + 7 digits
    if ("PASSPORT" in upper) {
        val pp = Regex("""\b[A-Z][0-9]{7}\b""").find(upper)?.value
        if (pp != null) return IdScanResult("Passport", pp, name, notes)
    }
    // Driving licence: state code + 13 digits (e.g. KA0120110001234)
    if ("DRIVING LICENCE" in upper || "DRIVING LICENSE" in upper || "DL NO" in upper) {
        val dl = Regex("""\b[A-Z]{2}\d{13}\b""").find(upper)?.value
            ?: Regex("""\b[A-Z]{2}-?\d{4,13}\b""").find(upper)?.value
        if (dl != null) return IdScanResult("Driving Licence", dl, name, notes)
    }
    // Voter ID / EPIC: 3 letters + 7 digits
    if ("ELECTION COMMISSION" in upper || "EPIC" in upper ||
        ("VOTER" in upper && "IDENTITY CARD" in upper)
    ) {
        val epic = Regex("""\b[A-Z]{3}[0-9]{7}\b""").find(upper)?.value
        if (epic != null) return IdScanResult("Voter ID", epic, name, notes)
    }
    return null
}

/** First all-caps multi-word line without digits — usually the holder's name. */
private fun guessIdName(text: String): String =
    text.lines()
        .map { it.trim() }
        .firstOrNull { line ->
            if (line.any(Char::isDigit)) return@firstOrNull false
            val words = line.split(Regex("""\s+""")).filter { it.isNotEmpty() }
            words.size in 2..4 &&
                words.all { w ->
                    w.any(Char::isLetter) && w.all { c -> c.isUpperCase() || c == '.' || c == '-' }
                }
        } ?: ""

/** DOB after a DOB/Date-of-Birth label, kept in notes. */
private fun dobNotes(text: String): String {
    val m = Regex(
        """(?i)(?:dob|date of birth)\s*[:\-]?\s*(\d{1,2}[/-]\d{1,2}[/-]\d{2,4})""",
    ).find(text) ?: return ""
    return "DOB: ${m.groupValues[1]}"
}
