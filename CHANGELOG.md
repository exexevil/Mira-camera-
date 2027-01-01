## 1.3.2 — Offline Permissions & Scanner Lifecycle Hardening

- Remove transitive INTERNET and ACCESS_NETWORK_STATE permissions from the final merged Android manifest, preserving the offline-only runtime boundary.
- Isolate the Document Scanner's CameraX cleanup to its own use cases instead of unbinding every camera session in the process.
- Refresh scanner camera permission state on resume, clear stale capture references when the preview is recreated, and disable shutter capture until the new use case is bound.
- Keep scanner callbacks current across recompositions and close every analysis frame and temporary bitmap on success or failure.
- Make document preview rebuilding recover from processing errors and guarantee intermediate bitmap cleanup.
- Bump Android version to 1.3.2 (versionCode 6) for update-compatible releases using the same signing key.

## 1.3.1 — Fully On-Device Runtime

- Removed Google Photos API upload, OAuth/Morphe MicroG account integration, upload queue, background worker, related Gallery and Settings controls, and cloud status indicators.
- Removed the app's `INTERNET` and `ACCESS_NETWORK_STATE` permissions and external Maps launcher. The app no longer declares app-level network access.
- Disabled Android Auto Backup for MIRA app data; local photos, edits, documents, and databases remain stored on-device.
- Restricted optional photo geotagging to the device GPS provider; removed network-based and fused location providers from MIRA's location lookup.
- Added a Room 4→5 migration that drops only the legacy Google Photos upload-queue table while preserving local media and editing data.
- Added a merged-manifest regression test to guard against accidental network-permission reintroduction.

# Changelog

All notable changes to **MIRA Camera** will be documented in this file.

## [Unreleased]

### Manual Gallery AI and low-light aesthetics
- Disable automatic post-capture AI processing; every MIRA photo is registered as an Original first and is processed only after the user presses Run AI in Gallery.
- Add a per-photo Run AI / Retry AI action for managed MIRA captures, with duplicate-tap protection and visible pending/running states.
- Add an adaptive on-device Night Aesthetic pass for low-light captures, preserving dark ambience, controlling highlights, applying restrained cool-shadow / warm-highlight grading and protecting detected skin tones.
- Keep Low-Light Recovery out of automatic scene enhancement and the Gallery Run AI path; it remains an explicit manual MIRA Editor action.

### Gallery search and scrolling
- Remove AI-generated scene/tag, OCR and quality-classification data from Gallery text search and remove AI-derived smart-search shortcuts; retain normal filename, folder, date and MIME-type search.
- Keep camera AI capture processing, Editor AI tools, Gallery final-version pairing and viewer on-device tag details intact.
- Apply the standard Jetpack Compose fling behavior to Gallery timeline, Trash, albums and document lists, with stable item keys and document content types.

### Code quality and runtime reliability
- Correctly distinguish foreground low-memory pressure from Android UI-hidden/background trim callbacks, and clear stale pressure when the app returns to the foreground.
- Add regression coverage for foreground versus background memory-trim levels.
- Remove inactive Secrets/Google Services Gradle plugins, commented dependency entries and unused version-catalog libraries.
- Replace deprecated CameraX video-quality discovery, EXIF ISO tag constant, Material auto-mirrored icon and obsolete Google Play Services status handling.


### UI smoothness and animation performance
- Move document page thumbnails, page previews and manual-corner source images to Coil-backed asynchronous loading instead of decoding large bitmaps inside Composable execution.
- Replace editor filter-strip bitmap scaling on the main thread with size-aware asynchronous image loading.
- Stop repeatedly copying the camera PreviewView into bitmaps while the filter drawer is closed; capture a bounded one-shot thumbnail only when the drawer opens.
- Centralize short, low-bounce motion timings; defer shutter/flash animation reads to graphics layers and animate document/settings list changes.

### Morphe MicroG integration
- Replace the Google Play Services Identity dependency and sign-in flow with Android AccountManager OAuth token retrieval through Morphe MicroG.
- Detect Morphe MicroG 8.x and legacy ReVanced-branded 7.x package/account types; keep the Photos Library API append-only scope and the existing token-in-memory-only security model.
- Keep local/native Google Photos folder backup separate from MicroG authorization, with a clear setup state when MicroG or Photos API consent is unavailable.

### Android reliability and Google Photos upload queue
- Refresh camera and microphone permission state when returning from Android Settings, preventing a stale camera-permission gate.
- Recycle intermediate capture bitmaps and remove temporary camera files on success, cancellation, and failure; treat MediaStore publish failures as failed exports.
- Schedule finite Google Photos upload retries after transient item failures and quota backoff; restore in-flight rows after early API errors or Worker/process interruption without unpausing intentional pauses.
- Reduce duplicate APK copies in the Actions artifact and correct the README privacy badge to disclose local AI with opt-in cloud backup.

### Android application — Gallery, Versioning, Shutter Dock & Modular Settings
- **Rebuilt Gallery (`com.example.gallery`, `MediaRepository`)**: Added incremental paged MediaStore loading, `ContentObserver` auto-refresh, API 34+ partial media access (`READ_MEDIA_VISUAL_USER_SELECTED`) banner, multi-volume queries, custom albums CRUD, smart collections, system Trash/Restore/Delete (`createTrashRequest`/`createDeleteRequest`), persisted sort order, batch `ACTION_SEND_MULTIPLE` sharing, and bounded on-device duplicate/similar (`dHash` + 256 KB SHA-256) and quality-advisory scanning.
- **Original + AI Edited Version Workflow (`MiraDatabase` v3, `PostCaptureAiQueue`)**: Added non-destructive `MIGRATION_2_3` with `photo_versions`, `custom_albums`, `album_media`, `media_index_meta`, and `media_intelligence`. Replaced the single-job dropping post-capture AI call in `CameraViewModel` with a sequential FIFO queue registering every original immediately and optionally setting AI output as Final (`autoUseAiAsFinal`, default ON) while always preserving originals.
- **Upgraded Media Viewer & Editor Integration**: Added before/after slider & side-by-side comparison, explicit Final version selection, AI processing/retry banners, safe pair delete dialog, edit source chooser, and version-linked export with `"Set as Final version"` toggle inside the Editor.
- **Camera Shutter Dock Layout Fix**: Anchored the shutter button independently at `Alignment.Center` inside a `BoxWithConstraints` with `displayCutout` insets so unequal side controls never shift the shutter horizontally.
- **Modular Settings Architecture**: Split the monolithic `SettingsScreen.kt` into a searchable Category Hub and 13 focused category files under `com.example.settings`, preserving all existing DataStore keys and adding `autoUseAiAsFinal`, `galleryDefaultSort`, `autoShowComparisonInViewer`, and `galleryEnableBackgroundIndex`.
- **Tests**: Added `GalleryAndVersionTests.kt` (unit & Robolectric `@Config(sdk = [36])`) covering `MIGRATION_2_3`, `PhotoVersionEntity` lifecycle, custom album cascades, logical pair collapsing/sorting, `MediaIntelligenceEngine`, and Settings search keywords.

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
  - Added honest runtime `HardwareCapabilityInspector` (ABI, CPU cores, RAM/heap budget, GLES/Vulkan flags; no chipset-name NPU guesses).
  - Added `ThermalAndMemoryMonitor` (API 29+ thermal status listener, API 30+ rate-limited `getThermalHeadroom` ≥ 3.5s using official `0.0=cool, 1.0=limit` semantics, Battery Saver broadcast receiver, and `ComponentCallbacks2.onTrimMemory` integration).
  - Added bounded P0–P4 `AIScheduler` keeping camera capture saving (`P0`) unblocked from heavy background AI (`P3`) and PDF/export tasks (`P4`), always rethrowing `CancellationException`.
  - Added local-only `CrashDiagnostics` ring buffer and API 30+ `ApplicationExitInfo` inspection surfaced in Settings.
- **Integrated Offline Document Scanner, PDF Suite & Bundled Latin OCR**
  - Added Room v2 (`DocumentEntity`, `DocumentPageEntity` with CASCADE FK + index) and non-destructive `MIGRATION_1_2`.
  - Added `DocumentProcessor` with boundary detection, `Matrix.setPolyToPoly` perspective warp, 7 ink/handwriting-safe document filters, rotation, multi-page `PdfDocument` export (`Documents/MIRA`), `PdfRenderer` viewer, page-to-JPEG extraction, and PDF merge.
  - Added bundled offline ML Kit Latin OCR (`com.google.mlkit:text-recognition:16.0.1`). **Latin script only** — Bengali OCR is not bundled and is explicitly noted in UI, Settings, and docs.
  - Added `DocumentScannerScreen` (live CameraX preview, quad overlay, stability-gated auto-capture, manual capture, Photo Picker import, filter strip, manual 4-corner editor, OCR & PDF export modals) and `PdfViewerDialog`.
- **Upgraded Gallery & 11-Category Settings**
  - Added **Documents** tab in Gallery (`DocumentsGallerySection`) with zero-permission SAF `OpenMultipleDocuments` PDF import, search, rename, favourite, share, delete, and merge.
  - Reorganized Settings into 11 clean categories with live hardware, thermal headroom, heap, scheduler, OCR script, and `ApplicationExitInfo` diagnostics.

### Changed & Fixed
- Fixed potential `null as ProcessCameraProvider` cast crash in `CameraEngine.ensureInitialized()` and cleared `ImageAnalysis` analyzer on release.
- Removed `android:largeHeap="true"` and configured a bounded Coil `ImageLoader` (`18%` heap memory cache, `64 MB` disk cache) trimmed under memory pressure.
- Switched capture defaults to full original quality (`jpegQuality = 100`, `ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY` with safe fallback, and raw JPEG byte copy bypassing unnecessary recompression for untouched `natural_pure` captures).
- Added memory-bounded `MiraAIEngine.applyFullResStripsSync(...)` fallback so post-capture AI preserves exact original `width × height` even on 2–3 GB RAM devices.
- Eliminated `O(N²)` `indexOf` lookup in `GalleryScreen` using a precomputed `uriToIndex` map.
- Rewrote `MediaViewerScreen` with URI-keyed `HorizontalPager`, clean `1×` swipe vs zoomed pan vs pull-down dismiss gesture handling, zoom reset per page, lifecycle-safe `VideoView` with off-screen/background pause, `stopPlayback()` disposal, error listener, scrub slider, and Original vs AI Enhanced badge.

## [1.2.0] - 2026-12-21

### Added
- **MIRA Smart AI — 100% On-Device Computational Photography Engine (`com.example.ai`)**
  - Added bundled offline ML Kit dependencies: `segmentation-selfie:16.0.0-beta6`, `image-labeling:17.0.9`, and `object-detection:17.0.2` (reusing existing `face-detection:16.1.7`), requiring zero internet, cloud uploads, or Play Services dynamic downloads.
  - Added `ImageAnalysisMath` with pixel luminance/color/noise/edge stats, `O(W·H)` Fast Guided Filter, edge-preserving bilateral filter, multi-pass separable bokeh blur, and chroma/luma denoising.
  - Added hybrid `SceneClassifier` covering Portrait, Group Portrait, Pet/Animal, Nature/Landscape, Architecture, Food, Product/Object, Indoor, Night/Low-Light, and General scenes plus lightweight live viewfinder hints.
  - Added `PortraitEnhancementEngine` with face-aware exposure/backlit/highlight/WB recovery, texture-preserving bilateral skin evening, optional **Natural Blemish Cleanup** with eye/brow/lip exclusion and freckle/mole preservation, and per-face selection in group photos (no identity recognition or shape warping).
  - Added `SubjectSegmentationEngine` & `BackgroundBlurEngine` separating human ML segmentation from non-human object color-guided matting, with automatic skip rules for landscapes, architecture, wide groups, and low-confidence scenes.
  - Added restrained single-image `SceneEnhancementEngines` for Auto Lighting, Nature, Architecture, Food/Product, Indoor, and Low-Light recovery.
- **Camera, Settings & Editor AI Integration**
  - Non-blocking post-capture AI background worker saving `MIRA_AI_*.jpg` alongside untouched original `MIRA_*.jpg`, with sleek live AI Scene Pill inside the clipped viewfinder frame and quick `AI` mode chip.
  - Dedicated **MIRA SMART AI (ON-DEVICE)** Settings section with live toggles, mode/blur/quality selectors, battery-saving mode, and bundled model availability status.
  - Added **AI** tab (`EditorAiWorkbenchPanel`) in the non-destructive Photo Editor with one-tap quick actions, face selector chips, blur presets, sliders, undo/redo, original compare, and backward-compatible JSON persistence in Room.
- **Tests**
  - Added pure JVM unit tests for `ImageAnalysisMath`, `FastGuidedFilter`, `SceneClassifier`, blur skip rules, and `AutoLighting`, plus Robolectric tests for legacy/AI `EditRecipe` JSON round-trips and non-mutating `MiraAIEngine` processing.

## [1.1.0] - 2026-12-21

### Added
- **Real-Time Offline Face Tracking**
  - Bundled ML Kit Face Detection (`16.1.7`, `PERFORMANCE_MODE_FAST`, tracking IDs enabled, atomic backpressure, throttled ~110ms) with zero cloud dependency.
  - Pure `CoordinateMapper` handling `cropRect`, 0/90/180/270 rotation, front-camera mirroring, and `FILL_CENTER` viewport cropping.
  - `FaceBoxSmoother` with adaptive EMA smoothing and 380ms stale-face expiration.
  - Clean thin amber rounded rectangular outlines (`FaceTrackingOverlay`) with transparent interior and zero clutter, plus optional throttled **Face-Priority Focus** (default OFF).
- **Verified Capture Timestamp & Optional GPS EXIF**
  - Writes and re-reads/verifies `DateTimeOriginal`, `DateTimeDigitized`, `DateTime`, and local timezone offsets (`OffsetTimeOriginal`/`Digitized`/`Time`) directly inside saved JPEG files.
  - Added zero-bloat foreground-only `LocationHelper` using Android `LocationManager` (`FUSED_PROVIDER` on API 31+, GPS, Network) with 5-minute freshness and 500m accuracy gates; **Save Photo Location** defaults **OFF** and never requests background location.
  - Upgraded Gallery EXIF bottom sheet to show separate Capture Date, Capture Time (with UTC offset), Format, Dimensions, real GPS coordinates, altitude, GPS timestamp, and an **Open Location in Maps** button shown strictly when real GPS metadata exists.
- **Unit & Robolectric Coverage**
  - Added tests for `CoordinateMapper`, `FaceBoxSmoother`, `LocationHelper` freshness & status, `ImageExportHelper` EXIF timestamp/display formatters, and aspect-ratio bitmap cropping.

### Changed
- **True `#000000` Aspect-Ratio Framing & Camera Engine**
  - Upgraded `CameraEngine` to bind via `UseCaseGroup` + `ViewPort` matching the selected aspect ratio (`4:3`, `16:9`, `1:1`, sensor-native `Full`) and center-crops saved photos to match the visible frame.
  - Rebuilt `CameraScreen` with pure `#000000` unused margins and `Modifier.clipToBounds()` on the exact preview frame so all overlays (grid, horizon, peaking, zebra, face boxes, histogram, focus reticle, shutter flash) remain strictly inside the frame.
  - Floating filter drawer and Pro panel overlay the bottom edge without resizing `PreviewView`.
  - Replaced redundant `Aspect Ratio Guide` with `Face Tracking` (`FACES` chip in Quick Tools) and `Face-Priority Focus`.
- **Genuine Telemetry**
  - Replaced shifted-channel histogram with genuine ITU-R BT.601 integer `YUV_420_888` -> **RGB • Y** histogram, aligned peaking/zebra points via `CoordinateMapper`, and removed wasteful 1x1 bitmap allocation.
  - Added `nativeSensorAspectMajor` and `supportsVideoStabilization` detection in `CameraCapabilities`.
  - Safe bitmap recycling in `CameraScreen` filter thumbnail sampling loop and `CameraEngine.capturePhoto`.

## [1.0.0] - 2026-12-21

### Added
- **Project Foundation & Design System**
  - Luxury dark graphite glassmorphic Material 3 theme with warm amber brass accent.
  - Bundled local fonts: Space Grotesk, Plus Jakarta Sans, and JetBrains Mono.
  - Custom adaptive aperture launcher icon and native splash screen.
- **Camera Engine (CameraX 1.6.2 + Camera2Interop)**
  - Live viewfinder, front/rear switching, flash/torch, zoom, EV, aspect ratio, self-timer, burst capture, and volume-button shutter/zoom.
  - Hardware-capability-aware Pro controls: ISO, shutter speed, EV, white balance, manual focus, AE/AF lock, JPEG/PNG/HEIF/RAW+JPEG detection.
  - Optional vendor Extensions support for Portrait/Bokeh, Night, and HDR modes.
  - Real-time overlays: luminance histogram, focus peaking, zebra exposure warnings, rule-of-thirds / square / golden-ratio grids, accelerometer horizon level, and aspect guide.
  - Video recording with supported resolution detection, recording timer, pause/resume, and runtime microphone handling.
- **Live Filter Engine**
  - 28 original optical filter presets organized across 10 categories (Natural, Warm, Cool, Film, Cinematic, Vintage, Soft, B&W, Portrait, Artistic).
  - Real-time GPU preview on Android 12+, unified export matrix pipeline, snap-fling carousel, favourites, and intensity slider.
- **Built-in Gallery**
  - Scoped MediaStore timeline with date grouping, Grid/Masonry layouts, pinch-to-resize columns, albums, tabs, search, sort, multi-selection, and Android Photo Picker import.
  - Full-screen viewer with pager swipe, pinch/double-tap zoom, swipe-down dismiss, inline MP4 playback, EXIF info sheet, share, favourite, delete confirmation, and Edit launch.
- **Non-Destructive Photo Editor**
  - Crop/rotate/flip/straighten, Light, Color, 8-channel HSL, 5-point Tone Curve, Vignette, Grain, Sharpening, Fade, Clarity, Split-Tone grading, and integrated filter presets.
  - Undo/redo, press-and-hold original comparison, Room recipe persistence, custom filter preset saver, export copy dialog with GPS stripping, and share.
- **Settings, Privacy & CI/CD**
  - DataStore-persisted customization across camera, overlays, filters, gallery, editor, gestures, haptics, and privacy.
  - Fully offline, zero-account architecture.
  - Automatic GitHub Actions Debug APK workflow (`.github/workflows/android-debug.yml`) with unit tests, lint, APK verification, `BUILD_INFO.txt`, and job summary.
