package com.example.documents

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AIPriority
import com.example.ai.AIScheduler
import com.example.core.CrashDiagnostics
import com.example.core.ImageExportHelper
import com.example.core.SettingsRepository
import com.example.data.DocumentEntity
import com.example.data.DocumentPageEntity
import com.example.data.MiraDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ScannedPageDraft(
    val id: String = UUID.randomUUID().toString(),
    val originalPath: String,
    val quad: DocQuad = DocQuad(),
    val filter: DocFilter = DocFilter.MAGIC_COLOR,
    val rotationDeg: Int = 0,
    val previewPath: String,
)

data class DocumentScannerUiState(
    val pages: List<ScannedPageDraft> = emptyList(),
    val selectedPageIndex: Int = 0,
    val liveQuad: DocQuad = DocQuad(),
    val isQuadStable: Boolean = false,
    val isProcessing: Boolean = false,
    val isExporting: Boolean = false,
    val isRunningOcr: Boolean = false,
    val autoCaptureEnabled: Boolean = false,
    val pageDetectionEnabled: Boolean = true,
    val defaultFilter: DocFilter = DocFilter.MAGIC_COLOR,
    val pdfPageSize: PdfPageSize = PdfPageSize.A4,
    val saveFolder: String = "Documents/MIRA",
    val ocrResultText: String? = null,
    val showOcrDialog: Boolean = false,
    val showCornerEditor: Boolean = false,
    val showExportDialog: Boolean = false,
    val statusMessage: String? = null,
    val lastExportedUri: Uri? = null,
) {
    val activePage: ScannedPageDraft?
        get() = pages.getOrNull(selectedPageIndex)
}

class DocumentScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = MiraDatabase.getInstance(application).miraDao()
    private val settingsRepo = SettingsRepository(application)
    private val draftDir = File(application.cacheDir, "mira_scan_drafts").apply { mkdirs() }

    private val _uiState = MutableStateFlow(DocumentScannerUiState())
    val uiState: StateFlow<DocumentScannerUiState> = _uiState.asStateFlow()

    private var lastDetectedQuad: DocQuad = DocQuad()
    private var stableHits: Int = 0
    private var lastAutoCaptureMs: Long = 0L

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                _uiState.update {
                    it.copy(
                        autoCaptureEnabled = s.docAutoCapture,
                        pageDetectionEnabled = s.docPageDetection,
                        defaultFilter = DocFilter.fromId(s.docDefaultFilter),
                        pdfPageSize = PdfPageSize.fromId(s.docPdfPageSize),
                        saveFolder = s.docSaveFolder,
                    )
                }
            }
        }
    }

    fun onLiveQuadDetected(quad: DocQuad, onAutoCaptureTrigger: () -> Unit) {
        if (!_uiState.value.pageDetectionEnabled) return
        val stable = quad.isValid() && quad.isCloseTo(lastDetectedQuad, tolerance = 0.04f)
        if (stable) {
            stableHits = (stableHits + 1).coerceAtMost(8)
        } else {
            stableHits = 0
        }
        lastDetectedQuad = quad
        val ready = stableHits >= 4
        _uiState.update { it.copy(liveQuad = quad, isQuadStable = ready) }

        val now = System.currentTimeMillis()
        if (ready && _uiState.value.autoCaptureEnabled && !_uiState.value.isProcessing &&
            (now - lastAutoCaptureMs) > 2600L
        ) {
            lastAutoCaptureMs = now
            stableHits = 0
            onAutoCaptureTrigger()
        }
    }

    fun addCapturedFile(file: File, quadHint: DocQuad) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "Detecting & enhancing page…") }
            try {
                val draft = AIScheduler.runPrioritized(
                    priority = AIPriority.P2_DOCUMENT_SCAN,
                    taskName = "Scan Page Warp",
                    dispatcher = Dispatchers.Default,
                ) {
                    val raw = DocumentProcessor.loadBitmapFromPath(file.absolutePath, maxDimension = 2200)
                        ?: return@runPrioritized null
                    try {
                        val savedOrig = saveBitmapToDraft(raw, "orig")
                        val detected = if (quadHint.isValid() && quadHint != DocQuad()) {
                            quadHint
                        } else {
                            DocumentProcessor.detectDocumentQuad(raw)
                        }
                        val filter = _uiState.value.defaultFilter
                        val previewPath = renderDraftPreview(raw, detected, filter, rotationDeg = 0)
                        ScannedPageDraft(
                            originalPath = savedOrig,
                            quad = detected,
                            filter = filter,
                            rotationDeg = 0,
                            previewPath = previewPath,
                        )
                    } finally {
                        if (!raw.isRecycled) raw.recycle()
                    }
                }
                if (draft != null) {
                    _uiState.update { curr ->
                        val next = curr.pages + draft
                        curr.copy(
                            pages = next,
                            selectedPageIndex = next.lastIndex,
                            isProcessing = false,
                            statusMessage = "Page ${next.size} added",
                        )
                    }
                } else {
                    _uiState.update { it.copy(isProcessing = false, statusMessage = "Could not process captured page") }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                CrashDiagnostics.recordThrowable("DocCapture", t)
                _uiState.update { it.copy(isProcessing = false, statusMessage = "Scan error: ${t.localizedMessage}") }
            } finally {
                file.delete()
            }
        }
    }

    fun importImageUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "Importing ${uris.size} image(s)…") }
            val imported = mutableListOf<ScannedPageDraft>()
            try {
                for (uri in uris) {
                    val bmp = ImageExportHelper.decodeSampledBitmap(getApplication(), uri, maxDimension = 2200)
                        ?: continue
                    try {
                        val origPath = saveBitmapToDraft(bmp, "imp")
                        val quad = DocumentProcessor.detectDocumentQuad(bmp)
                        val filter = _uiState.value.defaultFilter
                        val previewPath = renderDraftPreview(bmp, quad, filter, rotationDeg = 0)
                        imported.add(
                            ScannedPageDraft(
                                originalPath = origPath,
                                quad = quad,
                                filter = filter,
                                rotationDeg = 0,
                                previewPath = previewPath,
                            )
                        )
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
                _uiState.update { curr ->
                    val next = curr.pages + imported
                    curr.copy(
                        pages = next,
                        selectedPageIndex = if (next.isNotEmpty()) next.lastIndex else 0,
                        isProcessing = false,
                        statusMessage = if (imported.isNotEmpty()) "Imported ${imported.size} page(s)" else "No valid images imported",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                CrashDiagnostics.recordThrowable("DocImport", t)
                _uiState.update { it.copy(isProcessing = false, statusMessage = "Import failed") }
            }
        }
    }

    fun selectPage(index: Int) {
        _uiState.update { curr ->
            if (curr.pages.isEmpty()) curr else curr.copy(selectedPageIndex = index.coerceIn(0, curr.pages.lastIndex))
        }
    }

    fun applyFilterToActive(filter: DocFilter) {
        val page = _uiState.value.activePage ?: return
        rebuildActivePage(page.copy(filter = filter))
    }

    fun rotateActivePage() {
        val page = _uiState.value.activePage ?: return
        rebuildActivePage(page.copy(rotationDeg = (page.rotationDeg + 90) % 360))
    }

    fun openCornerEditor(open: Boolean) {
        _uiState.update { it.copy(showCornerEditor = open) }
    }

    fun applyQuadToActive(quad: DocQuad) {
        val page = _uiState.value.activePage ?: return
        _uiState.update { it.copy(showCornerEditor = false) }
        rebuildActivePage(page.copy(quad = quad))
    }

    fun moveActivePage(direction: Int) {
        _uiState.update { curr ->
            val idx = curr.selectedPageIndex
            val target = idx + direction
            if (idx !in curr.pages.indices || target !in curr.pages.indices) return@update curr
            val mutable = curr.pages.toMutableList()
            val item = mutable.removeAt(idx)
            mutable.add(target, item)
            curr.copy(pages = mutable, selectedPageIndex = target)
        }
    }

    fun deleteActivePage() {
        _uiState.update { curr ->
            val idx = curr.selectedPageIndex
            if (idx !in curr.pages.indices) return@update curr
            val mutable = curr.pages.toMutableList()
            val removed = mutable.removeAt(idx)
            File(removed.previewPath).delete()
            File(removed.originalPath).delete()
            curr.copy(
                pages = mutable,
                selectedPageIndex = (idx - 1).coerceAtLeast(0),
                statusMessage = "Page removed",
            )
        }
    }

    fun toggleAutoCapture() {
        val next = !_uiState.value.autoCaptureEnabled
        _uiState.update { it.copy(autoCaptureEnabled = next) }
        viewModelScope.launch { settingsRepo.update { it.copy(docAutoCapture = next) } }
    }

    fun setPdfPageSize(size: PdfPageSize) {
        _uiState.update { it.copy(pdfPageSize = size) }
        viewModelScope.launch { settingsRepo.update { it.copy(docPdfPageSize = size.id) } }
    }

    fun setShowExportDialog(show: Boolean) {
        _uiState.update { it.copy(showExportDialog = show) }
    }

    fun runOcrOnActivePage() {
        val page = _uiState.value.activePage ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningOcr = true, statusMessage = "Running offline Latin OCR…") }
            val text = try {
                AIScheduler.runPrioritized(
                    priority = AIPriority.P2_DOCUMENT_SCAN,
                    taskName = "Offline Latin OCR",
                    dispatcher = Dispatchers.Default,
                ) {
                    val bmp = DocumentProcessor.loadBitmapFromPath(page.previewPath, maxDimension = 1800)
                        ?: return@runPrioritized ""
                    try {
                        DocumentProcessor.runOfflineLatinOcr(bmp)
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                CrashDiagnostics.recordThrowable("DocOCR", t)
                ""
            }
            _uiState.update {
                it.copy(
                    isRunningOcr = false,
                    ocrResultText = text.ifBlank { "No Latin text detected on this page." },
                    showOcrDialog = true,
                    statusMessage = null,
                )
            }
        }
    }

    fun dismissOcrDialog() {
        _uiState.update { it.copy(showOcrDialog = false) }
    }

    fun exportToPdf(title: String, onComplete: (Uri?) -> Unit) {
        val drafts = _uiState.value.pages
        if (drafts.isEmpty()) return
        val pageSize = _uiState.value.pdfPageSize
        val folder = _uiState.value.saveFolder

        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, showExportDialog = false, statusMessage = "Generating PDF…") }
            val result = try {
                AIScheduler.runPrioritized(
                    priority = AIPriority.P4_BACKGROUND_INDEX,
                    taskName = "Export Multi-Page PDF",
                    dispatcher = Dispatchers.IO,
                ) {
                    val bitmaps = mutableListOf<Bitmap>()
                    try {
                        for (d in drafts) {
                            val bmp = DocumentProcessor.loadBitmapFromPath(d.previewPath, maxDimension = 2000)
                            if (bmp != null) bitmaps.add(bmp)
                        }
                        val defaultTitle = title.ifBlank {
                            "MIRA_Scan_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}"
                        }
                        val exported = DocumentProcessor.exportPagesToPdf(
                            context = getApplication(),
                            title = defaultTitle,
                            pages = bitmaps,
                            pageSize = pageSize,
                            folder = folder,
                        )
                        if (exported != null) {
                            val docId = UUID.randomUUID().toString()
                            val docEntity = DocumentEntity(
                                id = docId,
                                title = exported.fileName.removeSuffix(".pdf"),
                                fileUri = exported.uri.toString(),
                                pageCount = exported.pageCount,
                                sizeBytes = exported.sizeBytes,
                                ocrText = _uiState.value.ocrResultText.orEmpty(),
                            )
                            dao.upsertDocument(docEntity)
                            val pageEntities = drafts.mapIndexed { idx, p ->
                                DocumentPageEntity(
                                    id = UUID.randomUUID().toString(),
                                    documentId = docId,
                                    pageIndex = idx,
                                    imagePath = p.previewPath,
                                    filterId = p.filter.id,
                                    rotationDeg = p.rotationDeg,
                                )
                            }
                            dao.upsertDocumentPages(pageEntities)
                        }
                        exported
                    } finally {
                        bitmaps.forEach { if (!it.isRecycled) it.recycle() }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                CrashDiagnostics.recordThrowable("DocExport", t)
                null
            }

            _uiState.update {
                it.copy(
                    isExporting = false,
                    lastExportedUri = result?.uri,
                    statusMessage = if (result != null) {
                        "Saved ${result.fileName} (${result.pageCount} pg) to Documents/MIRA"
                    } else {
                        "PDF export failed"
                    },
                )
            }
            onComplete(result?.uri)
        }
    }

    fun clearStatus() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun rebuildActivePage(updated: ScannedPageDraft) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = "Enhancing page…") }
            try {
                val newPreview = withContext(Dispatchers.Default) {
                    val orig = DocumentProcessor.loadBitmapFromPath(updated.originalPath, maxDimension = 2200)
                        ?: return@withContext updated.previewPath
                    try {
                        renderDraftPreview(orig, updated.quad, updated.filter, updated.rotationDeg)
                    } finally {
                        if (!orig.isRecycled) orig.recycle()
                    }
                }
                _uiState.update { curr ->
                    val list = curr.pages.toMutableList()
                    val idx = list.indexOfFirst { it.id == updated.id }
                    if (idx >= 0) {
                        val oldPreview = list[idx].previewPath
                        list[idx] = updated.copy(previewPath = newPreview)
                        if (oldPreview != newPreview) File(oldPreview).delete()
                    }
                    curr.copy(pages = list, isProcessing = false, statusMessage = null)
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isProcessing = false) }
                throw ce
            } catch (t: Exception) {
                CrashDiagnostics.recordThrowable("DocumentPreviewRebuild", t)
                _uiState.update {
                    it.copy(isProcessing = false, statusMessage = "Could not update page preview")
                }
            }
        }
    }

    private fun renderDraftPreview(
        original: Bitmap,
        quad: DocQuad,
        filter: DocFilter,
        rotationDeg: Int,
    ): String {
        var warped: Bitmap? = null
        var filtered: Bitmap? = null
        var rotated: Bitmap? = null
        try {
            warped = DocumentProcessor.warpPerspective(original, quad, maxOutputDimension = 2000)
            filtered = DocumentProcessor.applyDocumentFilter(warped, filter)
            rotated = DocumentProcessor.rotateBitmap(filtered, rotationDeg.toFloat())
            return saveBitmapToDraft(rotated, "prev")
        } finally {
            rotated?.takeIf { !it.isRecycled }?.recycle()
            filtered?.takeIf { it !== rotated && !it.isRecycled }?.recycle()
            warped?.takeIf { it !== filtered && it !== rotated && !it.isRecycled }?.recycle()
        }
    }

    private fun saveBitmapToDraft(bitmap: Bitmap, prefix: String): String {
        val file = File(draftDir, "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
        try {
            FileOutputStream(file).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) {
                    "Could not encode document preview"
                }
            }
            check(file.length() > 0L) { "Document preview file is empty" }
            return file.absolutePath
        } catch (t: Throwable) {
            file.delete()
            throw t
        }
    }
}
