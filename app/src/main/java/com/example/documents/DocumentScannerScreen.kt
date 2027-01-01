package com.example.documents

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.CrashDiagnostics
import com.example.core.PermissionsHelper
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraElevatedSurface
import com.example.ui.theme.MiraFocusGreen
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGraphite
import com.example.ui.theme.MiraObsidian
import com.example.ui.theme.MiraOnAmber
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import com.example.ui.theme.MiraMotion
import coil.compose.AsyncImage
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot

@Composable
fun DocumentScannerScreen(
    viewModel: DocumentScannerViewModel,
    onBack: () -> Unit,
    onOpenDocumentsGallery: () -> Unit = onBack,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var showCameraMode by remember { mutableStateOf(state.pages.isEmpty()) }
    var hasCameraPerm by remember { mutableStateOf(PermissionsHelper.hasCameraPermission(context)) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }

    // Permissions may change in Android Settings while this destination remains on the back stack.
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = PermissionsHelper.hasCameraPermission(context)
                hasCameraPerm = granted
                if (!granted) imageCaptureRef = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Never keep a capture use case from a previous scanner preview instance.
    LaunchedEffect(showCameraMode, hasCameraPerm) {
        imageCaptureRef = null
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importImageUris(uris)
            showCameraMode = false
        }
    }

    BackHandler {
        when {
            state.showCornerEditor -> viewModel.openCornerEditor(false)
            !showCameraMode && state.pages.isNotEmpty() -> showCameraMode = true
            else -> onBack()
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.clearStatus()
    }

    fun triggerCapture() {
        val capture = imageCaptureRef ?: return
        val outFile = File(context.cacheDir, "mira_doc_${System.currentTimeMillis()}.jpg")
        val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
        capture.takePicture(
            opts,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    viewModel.addCapturedFile(outFile, state.liveQuad)
                    showCameraMode = false
                }

                override fun onError(exception: ImageCaptureException) {
                    outFile.delete()
                    Toast.makeText(context, "Capture failed: ${exception.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraObsidian)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MiraGraphite)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("scanner_back_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MiraTextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Document Scanner",
                    style = MaterialTheme.typography.titleMedium,
                    color = MiraTextPrimary,
                )
                Text(
                    text = "${state.pages.size} page(s) • Offline PDF & Latin OCR",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiraTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showCameraMode) {
                TextButton(
                    onClick = viewModel::toggleAutoCapture,
                    modifier = Modifier.testTag("scanner_autocapture_toggle"),
                ) {
                    Text(
                        text = if (state.autoCaptureEnabled) "AUTO ON" else "MANUAL",
                        color = if (state.autoCaptureEnabled) MiraFocusGreen else MiraTextSecondary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            IconButton(
                onClick = {
                    pickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                modifier = Modifier.testTag("scanner_import_button"),
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Import document image", tint = MiraAmberBright)
            }
        }

        // Main Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.showCornerEditor && state.activePage != null -> {
                    ManualCornerEditor(
                        page = state.activePage!!,
                        onCancel = { viewModel.openCornerEditor(false) },
                        onApply = { viewModel.applyQuadToActive(it) },
                    )
                }
                showCameraMode -> {
                    if (!hasCameraPerm) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                Icons.Filled.DocumentScanner,
                                contentDescription = null,
                                tint = MiraAmberBright,
                                modifier = Modifier.size(56.dp),
                            )
                            Spacer(Modifier.height(14.dp))
                            Text("Camera permission needed to scan", color = MiraTextPrimary, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "You can also import images directly with the + button above.",
                                color = MiraTextSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = { cameraPermLauncher.launch(android.Manifest.permission.CAMERA) },
                                colors = ButtonDefaults.buttonColors(containerColor = MiraAmber, contentColor = MiraOnAmber),
                            ) {
                                Text("Grant Camera")
                            }
                        }
                    } else {
                        ScannerCameraPreview(
                            lifecycleOwner = lifecycleOwner,
                            liveQuad = state.liveQuad,
                            isQuadStable = state.isQuadStable,
                            showQuadOverlay = state.pageDetectionEnabled,
                            onImageCaptureReady = { imageCaptureRef = it },
                            onQuadDetected = { q ->
                                viewModel.onLiveQuadDetected(q) { triggerCapture() }
                            },
                        )
                    }
                }
                state.activePage != null -> {
                    DocumentPagePreview(page = state.activePage!!)
                }
                else -> {
                    LaunchedEffect(Unit) { showCameraMode = true }
                }
            }

            if (state.isProcessing || state.isExporting || state.isRunningOcr) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = MiraAmberBright)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = when {
                                state.isExporting -> "Creating offline PDF…"
                                state.isRunningOcr -> "Reading Latin text offline…"
                                else -> "Enhancing page…"
                            },
                            color = MiraTextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        // Bottom Controls
        if (!state.showCornerEditor) {
            if (showCameraMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MiraGraphite)
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { if (state.pages.isNotEmpty()) showCameraMode = false },
                        enabled = state.pages.isNotEmpty(),
                    ) {
                        Text(
                            text = if (state.pages.isEmpty()) "0 Pages" else "Review (${state.pages.size})",
                            color = if (state.pages.isEmpty()) MiraTextMuted else MiraAmberBright,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .border(3.dp, MiraAmberBright, CircleShape)
                            .clickable(
                                enabled = hasCameraPerm && imageCaptureRef != null && !state.isProcessing,
                                onClick = { triggerCapture() },
                            )
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(MiraAmberBright)
                            .testTag("scanner_shutter_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = "Scan page", tint = MiraOnAmber)
                    }

                    TextButton(
                        onClick = { if (state.pages.isNotEmpty()) viewModel.setShowExportDialog(true) },
                        enabled = state.pages.isNotEmpty(),
                    ) {
                        Text(
                            text = "Save PDF",
                            color = if (state.pages.isEmpty()) MiraTextMuted else MiraTextPrimary,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MiraGraphite)
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Page strip
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(state.pages, key = { _, p -> p.id }) { idx, page ->
                            val selected = idx == state.selectedPageIndex
                            val pageBorderColor by animateColorAsState(
                                targetValue = if (selected) MiraAmberBright else MiraGlassBorderSubtle,
                                label = "document_page_border",
                            )
                            val pageBorderWidth by animateDpAsState(
                                targetValue = if (selected) 2.dp else 0.75.dp,
                                label = "document_page_border_width",
                            )
                            Box(
                                modifier = Modifier
                                    .animateItem(
                                        fadeInSpec = MiraMotion.itemFadeIn,
                                        fadeOutSpec = MiraMotion.itemFadeOut,
                                        placementSpec = MiraMotion.itemPlacement,
                                    )
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MiraCardSurface)
                                    .border(
                                        width = pageBorderWidth,
                                        color = pageBorderColor,
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .clickable { viewModel.selectPage(idx) },
                                contentAlignment = Alignment.Center,
                            ) {
                                AsyncImage(
                                    model = File(page.previewPath),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(topStart = 4.dp))
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }

                    // Filter strip
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(DocFilter.entries, key = { it.id }) { filter ->
                            val active = state.activePage?.filter == filter
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (active) MiraAmber.copy(alpha = 0.24f) else MiraElevatedSurface,
                                modifier = Modifier
                                    .clickable { viewModel.applyFilterToActive(filter) },
                            ) {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) MiraAmberBright else MiraTextSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    // Action bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { showCameraMode = true }) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = "Add scan page", tint = MiraTextPrimary)
                        }
                        IconButton(onClick = { viewModel.openCornerEditor(true) }) {
                            Icon(Icons.Filled.Crop, contentDescription = "Adjust corners", tint = MiraTextPrimary)
                        }
                        IconButton(onClick = viewModel::rotateActivePage) {
                            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90°", tint = MiraTextPrimary)
                        }
                        IconButton(
                            onClick = { viewModel.moveActivePage(-1) },
                            enabled = state.selectedPageIndex > 0,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move page left", tint = if (state.selectedPageIndex > 0) MiraTextPrimary else MiraTextMuted)
                        }
                        IconButton(
                            onClick = { viewModel.moveActivePage(1) },
                            enabled = state.selectedPageIndex < state.pages.lastIndex,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move page right", tint = if (state.selectedPageIndex < state.pages.lastIndex) MiraTextPrimary else MiraTextMuted)
                        }
                        IconButton(
                            onClick = viewModel::runOcrOnActivePage,
                            modifier = Modifier.testTag("scanner_ocr_button"),
                        ) {
                            Icon(Icons.Filled.TextFields, contentDescription = "Offline Latin OCR", tint = MiraAmberBright)
                        }
                        IconButton(onClick = viewModel::deleteActivePage) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete page", tint = MiraRecordRed)
                        }
                    }

                    Button(
                        onClick = { viewModel.setShowExportDialog(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = MiraAmber, contentColor = MiraOnAmber),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .height(48.dp)
                            .testTag("scanner_export_pdf_button"),
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save PDF (${state.pages.size} page${if (state.pages.size == 1) "" else "s"})")
                    }
                }
            }
        }
    }

    if (state.showOcrDialog) {
        val text = state.ocrResultText.orEmpty()
        AlertDialog(
            onDismissRequest = viewModel::dismissOcrDialog,
            containerColor = MiraCardSurface,
            title = {
                Column {
                    Text("Extracted Text (Latin OCR)", color = MiraTextPrimary)
                    Text(
                        "Offline ML Kit Latin script only (Bengali OCR is not bundled).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiraTextSecondary,
                    )
                }
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(text, color = MiraTextPrimary, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("MIRA OCR Text", text))
                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                        viewModel.dismissOcrDialog()
                    }
                ) {
                    Text("Copy", color = MiraAmberBright)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissOcrDialog) {
                    Text("Close", color = MiraTextSecondary)
                }
            },
        )
    }

    if (state.showExportDialog) {
        var docTitle by remember { mutableStateOf("MIRA_Scan") }
        AlertDialog(
            onDismissRequest = { viewModel.setShowExportDialog(false) },
            containerColor = MiraCardSurface,
            title = { Text("Export Multi-Page PDF", color = MiraTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = docTitle,
                        onValueChange = { docTitle = it },
                        label = { Text("Document name") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MiraAmber,
                            unfocusedBorderColor = MiraGlassBorderSubtle,
                            focusedTextColor = MiraTextPrimary,
                            unfocusedTextColor = MiraTextPrimary,
                        ),
                    )
                    Text("Page Size", style = MaterialTheme.typography.labelMedium, color = MiraTextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PdfPageSize.entries.forEach { size ->
                            val active = state.pdfPageSize == size
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (active) MiraAmber.copy(alpha = 0.24f) else MiraElevatedSurface,
                                modifier = Modifier.clickable { viewModel.setPdfPageSize(size) },
                            ) {
                                Text(
                                    size.label,
                                    color = if (active) MiraAmberBright else MiraTextSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                    Text(
                        "Saved offline to Documents/MIRA and indexed in Gallery → Documents.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiraTextMuted,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.exportToPdf(docTitle) { uri ->
                            if (uri != null) onOpenDocumentsGallery()
                        }
                    }
                ) {
                    Text("Export PDF", color = MiraAmberBright)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.setShowExportDialog(false) }) {
                    Text("Cancel", color = MiraTextSecondary)
                }
            },
        )
    }
}

@Composable
private fun ScannerCameraPreview(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    liveQuad: DocQuad,
    isQuadStable: Boolean,
    showQuadOverlay: Boolean,
    onImageCaptureReady: (ImageCapture?) -> Unit,
    onQuadDetected: (DocQuad) -> Unit,
) {
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val latestOnImageCaptureReady = rememberUpdatedState(onImageCaptureReady)
    val latestOnQuadDetected = rememberUpdatedState(onQuadDetected)
    val executor = remember(lifecycleOwner) { Executors.newSingleThreadExecutor() }
    val lastAnalyzeMs = remember(lifecycleOwner) { AtomicLong(0L) }

    DisposableEffect(lifecycleOwner, context, executor) {
        // CameraX is process-wide. This scanner must unbind only its own use cases,
        // never the Main Camera screen's independently lifecycle-bound session.
        val disposed = AtomicBoolean(false)
        var boundProvider: ProcessCameraProvider? = null
        var boundUseCases: Array<UseCase> = emptyArray()
        var analysisUseCase: ImageAnalysis? = null

        val future = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            if (disposed.get()) return@Runnable
            try {
                val provider = future.get()
                if (disposed.get()) return@Runnable

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { useCase ->
                        useCase.setAnalyzer(executor) { image ->
                            try {
                                val now = System.currentTimeMillis()
                                if (now - lastAnalyzeMs.get() >= 380L) {
                                    lastAnalyzeMs.set(now)
                                    var bitmap: Bitmap? = null
                                    try {
                                        bitmap = image.toBitmap()
                                        val quad = DocumentProcessor.detectDocumentQuad(bitmap)
                                        ContextCompat.getMainExecutor(context).execute {
                                            if (!disposed.get()) {
                                                latestOnQuadDetected.value(quad)
                                            }
                                        }
                                    } finally {
                                        bitmap?.takeIf { !it.isRecycled }?.recycle()
                                    }
                                }
                            } catch (t: Throwable) {
                                CrashDiagnostics.recordThrowable("DocumentScannerAnalysis", t)
                            } finally {
                                image.close()
                            }
                        }
                    }

                boundProvider = provider
                boundUseCases = arrayOf(preview, capture, analysis)
                analysisUseCase = analysis
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture,
                    analysis,
                )
                if (!disposed.get()) {
                    latestOnImageCaptureReady.value(capture)
                }
            } catch (t: Throwable) {
                CrashDiagnostics.recordThrowable("DocumentScannerCameraBind", t)
                if (!disposed.get()) {
                    latestOnImageCaptureReady.value(null)
                }
            }
        }
        future.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed.set(true)
            latestOnImageCaptureReady.value(null)
            analysisUseCase?.clearAnalyzer()
            val provider = boundProvider
            if (provider != null && boundUseCases.isNotEmpty()) {
                runCatching { provider.unbind(*boundUseCases) }
                    .onFailure { CrashDiagnostics.recordThrowable("DocumentScannerCameraRelease", it) }
            }
            executor.shutdown()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        if (showQuadOverlay) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pts = liveQuad.asList().map { Offset(it.x * size.width, it.y * size.height) }
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                    lineTo(pts[3].x, pts[3].y)
                    close()
                }
                val strokeColor = if (isQuadStable) MiraFocusGreen else MiraAmberBright
                drawPath(path, color = strokeColor.copy(alpha = 0.14f))
                drawPath(path, color = strokeColor, style = Stroke(width = 4f))
            }
        }
        Surface(
            color = MiraObsidian.copy(alpha = 0.72f),
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = if (isQuadStable) MiraFocusGreen else MiraAmberBright, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isQuadStable) "Page steady — ready" else "Align document edges",
                    color = MiraTextPrimary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun DocumentPagePreview(page: ScannedPageDraft) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraObsidian)
            .padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(8.dp), color = Color.White) {
            AsyncImage(
                model = File(page.previewPath),
                contentDescription = "Scanned page preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ManualCornerEditor(
    page: ScannedPageDraft,
    onCancel: () -> Unit,
    onApply: (DocQuad) -> Unit,
) {
    var quad by remember(page.id) { mutableStateOf(page.quad) }
    var activeCorner by remember { mutableIntStateOf(-1) }

    Column(modifier = Modifier.fillMaxSize().background(MiraObsidian)) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val nx = (start.x / size.width).coerceIn(0f, 1f)
                            val ny = (start.y / size.height).coerceIn(0f, 1f)
                            val pts = quad.asList()
                            activeCorner = pts.indices.minByOrNull { i ->
                                hypot(pts[i].x - nx, pts[i].y - ny)
                            } ?: -1
                        },
                        onDragEnd = { activeCorner = -1 },
                        onDragCancel = { activeCorner = -1 },
                        onDrag = { change, _ ->
                            if (activeCorner < 0) return@detectDragGestures
                            change.consume()
                            val nx = (change.position.x / size.width).coerceIn(0.01f, 0.99f)
                            val ny = (change.position.y / size.height).coerceIn(0.01f, 0.99f)
                            val p = DocPoint(nx, ny)
                            quad = when (activeCorner) {
                                0 -> quad.copy(topLeft = p)
                                1 -> quad.copy(topRight = p)
                                2 -> quad.copy(bottomRight = p)
                                else -> quad.copy(bottomLeft = p)
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = File(page.originalPath),
                contentDescription = "Original page for corner adjustment",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pts = quad.asList().map { Offset(it.x * size.width, it.y * size.height) }
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                    lineTo(pts[3].x, pts[3].y)
                    close()
                }
                drawPath(path, color = MiraAmberBright, style = Stroke(width = 4f))
                pts.forEach { pt ->
                    drawCircle(color = MiraAmberBright, radius = 16f, center = pt)
                    drawCircle(color = MiraObsidian, radius = 8f, center = pt)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MiraGraphite)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onCancel) { Text("Cancel", color = MiraTextSecondary) }
            TextButton(onClick = { quad = DocQuad.FULL_PAGE }) { Text("Full Page", color = MiraTextPrimary) }
            Button(
                onClick = { onApply(quad) },
                colors = ButtonDefaults.buttonColors(containerColor = MiraAmber, contentColor = MiraOnAmber),
            ) {
                Text("Apply Crop")
            }
        }
    }
}
