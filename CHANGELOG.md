# Changelog

All notable changes to **MIRA Camera** will be documented in this file.

## [Unreleased]

### Website and public presentation
- Rebuilt the GitHub Pages website as a photography-led editorial product experience with responsive navigation, accessible motion, refined typography and a warm ivory / forest visual system.
- Separated genuine MIRA application screenshots from illustrative photography throughout the website and README.
- Added a dedicated interface gallery with meaningful alt text and unmodified application screenshot assets.
- Added a curated photography moodboard, clear illustrative-image disclosure, product feature storytelling, privacy notes and device-capability FAQ.
- Refreshed the README structure, project navigation links, screenshot descriptions and build-artifact guidance.
- Updated Open Graph and Twitter preview metadata to use the repository's local branded social-preview asset.
- No Android application code or build workflow behaviour was changed by this website update.

## [1.3.0] - 2026-12-21

### Added
- **Adaptive Hardware, Thermal, Memory & Scheduling Core**
  - Added honest runtime HardwareCapabilityInspector (ABI, CPU cores, RAM/heap budget, GLES/Vulkan flags; no chipset-name NPU guesses).
  - Added ThermalAndMemoryMonitor (API 29+ thermal status listener, API 30+ rate-limited getThermalHeadroom ≥ 3.5s using official 0.0=cool, 1.0=limit semantics, Battery Saver broadcast receiver, and ComponentCallbacks2.onTrimMemory integration).
  - Added bounded P0–P4 AIScheduler keeping camera capture saving (P0) unblocked from heavy background AI (P3) and PDF/export tasks (P4), always rethrowing CancellationException.
  - Added local-only CrashDiagnostics ring buffer and API 30+ ApplicationExitInfo inspection surfaced in Settings.
- **Integrated Offline Document Scanner, PDF Suite & Bundled Latin OCR**
  - Added Room v2 (DocumentEntity, DocumentPageEntity with CASCADE FK + index) and non-destructive MIGRATION_1_2.
  - Added DocumentProcessor with boundary detection, Matrix.setPolyToPoly perspective warp, 7 ink/handwriting-safe document filters, rotation, multi-page PdfDocument export (Documents/MIRA), PdfRenderer viewer, page-to-JPEG extraction, and PDF merge.
  - Added bundled offline ML Kit Latin OCR (com.google.mlkit:text-recognition:16.0.1). **Latin script only** — Bengali OCR is not bundled and is explicitly noted in UI, Settings, and docs.
  - Added DocumentScannerScreen (live CameraX preview, quad overlay, stability-gated auto-capture, manual capture, Photo Picker import, filter strip, manual 4-corner editor, OCR & PDF export modals).
- **Upgraded Gallery & 11-Category Settings**
  - Added Documents tab in Gallery (DocumentsGallerySection) with zero-permission SAF OpenMultipleDocuments PDF import, search, rename, favourite, share, delete, and merge.
  - Reorganized Settings into 11 clean categories with live hardware, thermal headroom, heap, scheduler, OCR script, and ApplicationExitInfo diagnostics.

### Changed & Fixed
- Fixed potential null ProcessCameraProvider cast crash in CameraEngine.ensureInitialized() and cleared ImageAnalysis analyzer on release.
- Removed android:largeHeap="true" and configured a bounded Coil ImageLoader (18% heap memory cache, 64 MB disk cache) trimmed under memory pressure.
- Switched capture defaults to full original quality (jpegQuality = 100, ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY with safe fallback, and raw JPEG byte copy bypassing unnecessary recompression for untouched natural_pure captures).
- Added memory-bounded MiraAIEngine.applyFullResStripsSync(...) fallback so post-capture AI preserves exact width × height even on 2–3 GB RAM devices.
- Eliminated O(N²) indexOf lookup in GalleryScreen using a precomputed uriToIndex map.
- Rewrote MediaViewerScreen with URI-keyed HorizontalPager, clean 1× swipe vs zoomed pan vs pull-down dismiss gesture handling, zoom reset per page, lifecycle-safe VideoView with off-screen/background pause, stopPlayback() disposal, error listener, scrub slider, and Original vs AI Enhanced badge.
