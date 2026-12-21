<div align="center">

<img src="docs/assets/screenshots/hero-alpine-dusk.jpg" alt="MIRA Camera — illustrative alpine landscape banner" width="100%">

# MIRA Camera

### Capture more. Create better.

A privacy-first Android photography workspace for camera controls, on-device AI, creative filters, a built-in gallery, photo editing and document scanning.

[**Open the website ↗**](https://exexevil.github.io/Mira-camera-/) · [**Explore Android builds ↗**](https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml) · [**View source ↗**](https://github.com/exexevil/Mira-camera-)

[![MIRA Camera Debug APK](https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml/badge.svg)](https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml)
[![Website](https://img.shields.io/badge/Website-MIRA%20Camera-d5ae72?style=flat-square)](https://exexevil.github.io/Mira-camera-/)

</div>

> **Image note:** The banner and photography showcase are illustrative visuals, not verified MIRA Camera captures. The application screenshots below are genuine images from the app.

## Inside MIRA Camera

| Camera · Photo mode | Pro controls | Night mode |
|:--:|:--:|:--:|
| <img src="docs/assets/screenshots/mira-camera-photo.png" alt="Actual MIRA Camera photo mode" width="190"> | <img src="docs/assets/screenshots/mira-camera-pro.png" alt="Actual MIRA Camera Pro control panel" width="190"> | <img src="docs/assets/screenshots/mira-camera-night.png" alt="Actual MIRA Camera night mode" width="190"> |

| Filter browser | Gallery | AI photo editor |
|:--:|:--:|:--:|
| <img src="docs/assets/screenshots/mira-camera-filters.png" alt="Actual MIRA Camera filter selection interface" width="190"> | <img src="docs/assets/screenshots/mira-gallery-grid.png" alt="Actual MIRA Camera gallery grid" width="190"> | <img src="docs/assets/screenshots/mira-editor-ai.png" alt="Actual MIRA Camera AI editor interface" width="190"> |

## Photography moodboard

Illustrative photography used for the website's visual atmosphere. These are not presented as verified MIRA Camera captures.

| Landscape | Botanical | Coast |
|:--:|:--:|:--:|
| <img src="docs/assets/screenshots/misty-mountain-valley.jpg" alt="Misty mountain valley" width="260"> | <img src="docs/assets/screenshots/botanical-bloom.jpg" alt="Botanical flower" width="260"> | <img src="docs/assets/screenshots/coastal-cliffs.jpg" alt="Coastal cliffs" width="260"> |

| City at night | Waterfall | Macro detail |
|:--:|:--:|:--:|
| <img src="docs/assets/screenshots/urban-night-rain.jpg" alt="Rainy city at night" width="260"> | <img src="docs/assets/screenshots/dramatic-waterfall.jpg" alt="Waterfall in a rocky gorge" width="260"> | <img src="docs/assets/screenshots/macro-fern-dew.jpg" alt="Dew on a fern leaf" width="260"> |

---

**MIRA Camera** is a privacy-first, luxury dark Android camera application crafted in **Kotlin** and **Jetpack Compose**, combining a genuine **CameraX 1.6.2 + Camera2Interop** photography engine, **28 real-time optical filters**, a **built-in Gallery**, and a **non-destructive Photo Editor** — engineered to remain smooth even on mid-range and entry-level Android 13 devices.

---

## Major Features

### Camera Engine
- **Live CameraX 1.6.2 Viewfinder** with `UseCaseGroup` + `ViewPort` framing, pure `#000000` black letterboxing around `4:3`, `16:9`, `1:1`, and sensor-native `Full` aspect ratios, and all overlays clipped strictly inside the preview frame.
- **Real-Time Offline Face Tracking**: Bundled **ML Kit Face Detection (`16.1.7`)** renders clean thin yellow/amber rounded rectangular outlines with adaptive EMA smoothing, rotation/mirroring/crop coordinate mapping, and optional throttled face-priority AE/AF metering.
- **Shooting Modes**: Photo, Video, Portrait/Bokeh (vendor extension when available), Night (vendor extension when available), HDR (vendor extension when available), and Pro.
- **Genuine Hardware-Gated Pro Controls**: ISO, shutter speed, exposure compensation (EV), white balance presets, manual focus distance, AE/AF lock, JPEG/PNG/HEIF/RAW+JPEG format detection based on real `CameraCharacteristics`.
- **Optical Viewfinder Tools**: Live **RGB • Y** histogram computed via ITU-R BT.601 YUV conversion, focus peaking edge overlay, zebra highlight clipping warnings, rule-of-thirds / square / golden-ratio grids, and accelerometer horizon level with auto-level highlight.
- **Video Recording**: Supported resolution detection (`SD`/`HD`/`FHD`/`UHD 4K`), video stabilization detection when supported by the sensor, recording timer and tally badge, pause/resume, optional audio recording, and flash/torch support.
- **Capture Extras**: Self-timer (`3s`/`5s`/`10s`), hold-shutter burst capture, aspect ratio switching with matching capture crop, genuine EXIF capture timestamps + timezone offsets, optional foreground GPS tagging (OFF by default), and hardware volume-button shutter/zoom.

### MIRA Smart AI (100% On-Device & Offline)
- **Zero Cloud, Zero Uploads, Zero Biometric Identity**: All scene analysis, face diagnostics, segmentation, and enhancement run locally using bundled ML Kit models and pure-Kotlin computational photography — no internet permission, no accounts, and no Play Services dynamic downloads required.
- **Hybrid Scene Recognition**: Combines bundled **ML Kit Image Labeling (`17.0.9`)**, face count, object detection, and real photometric statistics to distinguish **Human Portrait, Group Portrait, Pet / Animal, Nature & Landscape, Architecture, Food, Product / Object, Indoor, Night / Low-Light**, and **General** scenes.
- **Intelligent Portrait Enhancement**: Reuses bundled **ML Kit Face Detection (`16.1.7`)** for backlit/shadow/highlight recovery, gentle edge-preserving bilateral skin evening (retaining micro-texture), optional **Natural Blemish Cleanup** with eye/brow/lip exclusion and a freckle/mole preservation slider, and per-face selection in group photos. Never alters facial shape or identity.
- **Responsible Subject Segmentation & Bokeh**: Uses bundled **ML Kit Selfie Segmentation (`16.0.0-beta6`)** strictly for human subjects, and **ML Kit Object Detection (`17.0.2`)** + border-background color-likelihood matting refined with an `O(W·H)` **Fast Guided Filter** for pets/objects. Automatically skips blur on landscapes, architecture, wide groups, and low-confidence masks.
- **Scene-Aware Auto Lighting & Enhancement**: Restrained single-image engines for Auto Lighting, Nature (foliage/sky/haze), Architecture (realistic tones & crisp lines), Indoor/Food/Product, and Low-Light (chroma/luma denoising while preserving night mood).
- **Non-Blocking Post-Capture Workflow**: The shutter never waits for AI. Original `MIRA_*.jpg` is saved first; optional background processing saves an enhanced `MIRA_AI_*.jpg` copy alongside it with full EXIF preserved.
- **Dedicated Settings & Editor AI Tab**: Full controls (`Automatic`, `Natural`, `Subtle`, `Strong`, `Off`, `Fast`/`Balanced`/`High` quality, battery-saving mode) plus one-tap **AI Quick Actions** and sliders inside the non-destructive Photo Editor.

### Live Filter Engine (28 Presets, 10 Categories)
- Categories: **Natural, Warm, Cool, Film, Cinematic, Vintage, Soft, Black & White, Portrait, Artistic** (plus **All** and **Saved** favourites).
- Real-time GPU preview on Android 12+ via `RenderEffect.createColorFilterEffect` (with lightweight fallback tint on older APIs).
- Unified `FilterProcessor` matrix math shared between preview thumbnails, camera capture output, and the photo editor.
- Smooth snap-fling horizontal filter carousel, intensity slider, favourite filter saving, and custom preset creation.

### Built-in Gallery
- Local `MediaStore` timeline grouped by date (`Today`, `Yesterday`, month/year).
- Tabs: **All, Photos, Videos, Albums, Favourites, Recent, Edited**.
- Grid & Masonry layout toggle, pinch-to-change column density (2–5 cols), search, sort (`Newest`, `Oldest`, `Largest`, `Name`), and long-press multi-selection.
- Zero-permission **Android Photo Picker** import support alongside scoped Android 13/14+ media permissions.
- Full-screen viewer with `HorizontalPager` swipe, pinch-to-zoom, double-tap zoom, swipe-down dismiss, inline MP4 video playback, EXIF info bottom sheet, share, favourite, delete confirmation, and one-tap **Edit**.

### Non-Destructive Photo Editor
- **Crop & Transform**: Free / Original / `1:1` / `4:3` / `3:2` / `16:9` / `4:5` presets, 90° rotate, horizontal/vertical flip, and straighten slider.
- **Light**: Exposure, Brightness, Contrast, Highlights, Shadows, Whites, Blacks.
- **Color**: Saturation, Vibrance, Temperature, Tint, Hue, and per-channel **HSL** adjustments (8 color bands).
- **Tone Curve**: 5-point smooth spline curve editor with live curve visualization.
- **Effects**: Vignette, Film Grain, Sharpening, Fade, Clarity, and Shadow/Highlight split-tone color grading.
- **Integrated Filters**: Same 28 MIRA presets + saved custom presets + adjustable intensity.
- **Studio Workflow**: Undo/Redo stack, press-and-hold **Original** comparison, non-destructive Room recipe persistence, save custom preset, export copy with resolution/quality/format selection, optional GPS stripping, and share.

### Finger-Following Gesture System
- **Camera**: Pinch to zoom, tap to focus, long-press AE/AF lock, double-tap zoom reset, vertical drag exposure rail, vertical drag zoom strip, horizontal swipe mode switching, hold shutter for burst, swipe up on thumbnail to open Gallery.
- **Gallery**: Pinch to adjust grid density, swipe between photos, long-press multi-select, swipe down to dismiss viewer.
- **Editor**: Pinch to zoom & pan, double-tap reset, immediate slider feedback, press-and-hold before/after comparison.

---

## Architecture & Tech Stack
- **Language**: Kotlin
- **UI**: Jetpack Compose + Material 3 + custom dark graphite glassmorphism (`Space Grotesk`, `Plus Jakarta Sans`, `JetBrains Mono`)
- **Camera**: AndroidX CameraX `1.6.2` (`core`, `camera2`, `lifecycle`, `video`, `view`, `extensions`) + bundled ML Kit **Face Detection `16.1.7`**, **Selfie Segmentation `16.0.0-beta6`**, **Image Labeling `17.0.9`**, and **Object Detection `17.0.2`**
- **Storage**: Scoped `MediaStore`, `DataStore Preferences` (settings), `Room` (favourites, non-destructive edit recipes, custom presets)
- **Imaging**: `Coil` + `coil-video`, `AndroidX ExifInterface 1.4.2`, off-thread `ColorMatrix` / LUT / guided-filter / bilateral / bokeh processing
- **Location (Optional, OFF by default)**: Zero-bloat foreground Android `LocationManager` (`FUSED_PROVIDER` on API 31+, GPS, Network) — never background
- **Navigation**: Navigation Compose (`camera`, `gallery`, `viewer/{index}`, `editor?uri={uri}`, `settings`)

Packages under `app/src/main/java/com/example/`:
- `ai/` — Offline computational photography engine: `AIModels`, `ImageAnalysisMath` (guided filter, bilateral, bokeh, denoise), `SceneClassifier`, `SubjectSegmentationEngine`, `PortraitEnhancementEngine`, `BackgroundBlurEngine`, `SceneEnhancementEngines`, `MiraAIEngine`
- `core/` — Settings DataStore, haptics, scoped permissions, foreground `LocationHelper`, MediaStore export & verified EXIF timestamp/GPS helpers
- `data/` — Room database & MediaStore repository
- `filters/` — 28-preset catalog & unified `FilterProcessor`
- `camera/` — Hardware capability inspector, `CoordinateMapper` & `FaceBoxSmoother`, ML Kit + ITU-R BT.601 YUV telemetry analyzer, CameraX `UseCaseGroup`/`ViewPort` engine, Pro panel, Filter strip, live AI scene pill, Overlays
- `gallery/` — Timeline grid, albums, selection mode, full-screen viewer, verified EXIF/GPS sheet with Maps launcher & video player
- `editor/` — Non-destructive recipe model (with backward-compatible AI fields), processor, `EditorAiWorkbenchPanel`, undo/redo studio screen
- `settings/` — Persistent customization, MIRA Smart AI controls, bundled model status, & privacy controls
- `ui/theme/` — Centralized dark graphite & amber brass design tokens and glass components

---

## Compatibility, Permissions & Privacy
- **Target Compatibility**: Android 7.0+ (API 24+), designed with Android 8.0+ and **Android 13** (including entry/mid-range devices like **realme C31**) in mind. Note: automated verification runs on JVM unit tests, Robolectric, Android Lint, and APK builds — physical device verification has not been run inside this build environment.
- **100% On-Device & Offline**: No accounts, no cloud uploads, no analytics, no internet permission required. Face detection runs strictly offline via the bundled ML Kit model.
- **Minimal Permissions**: `CAMERA`, `RECORD_AUDIO` (requested only in Video mode), `VIBRATE`, optional foreground-only `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION` (requested only when the user enables *Save Photo Location*, default OFF; never background), and scoped media read permissions (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`).

---

## Downloading the Debug APK (GitHub Actions)
1. Push this repository to GitHub (the workflow runs automatically on `push`, `pull_request`, and manual `workflow_dispatch`).
2. Open the **Actions** tab → select the latest green **MIRA Camera Debug APK** run.
3. Scroll to **Artifacts** → download **`MIRA-Camera-Debug-APK-<run_number>`**.
4. Extract the ZIP to obtain the `.apk` file and `BUILD_INFO.txt`.
5. Transfer the `.apk` to your Android device and install it (enable *Install unknown apps* if prompted).

See [docs/BUILD_AND_INSTALL.md](docs/BUILD_AND_INSTALL.md) for full details.

---

## Local Build & Tests
```bash
chmod +x gradlew
./gradlew --no-daemon testDebugUnitTest lintDebug :app:assembleDebug
```
Generated Debug APK path: `app/build/outputs/apk/debug/app-debug.apk`.

---

## v1.3.0 Upgrade Highlights & Technical Decisions
- **Offline Document Scanner & PDF Suite (`com.example.documents`)**: Live CameraX page scanning with boundary detection, manual 4-corner perspective warp (`Matrix.setPolyToPoly`), 7 handwriting-safe filters, multi-page `PdfDocument` export (`Documents/MIRA`), built-in `PdfRenderer` viewer, single-page JPEG extraction, PDF merge, and Room v2 (`MIGRATION_1_2`) storage surfaced in **Gallery → Documents**.
- **Adaptive Hardware, Thermal & Memory Core**: Honest runtime inspection (`HardwareCapabilityInspector`), API 29+ thermal status + API 30+ rate-limited `getThermalHeadroom` (`≥ 3.5s`, `0.0=cool, 1.0=limit`), `onTrimMemory` Coil cache trimming (with `android:largeHeap="true"` removed), P0–P4 `AIScheduler`, and local-only `CrashDiagnostics` / `ApplicationExitInfo` diagnostics in Settings (11 categories).
- **Full Original Photo Quality**: Defaults to `jpegQuality = 100`, `ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY` with safe driver fallback, direct raw JPEG copy when untouched (`natural_pure` + no crop/mirror), and memory-bounded horizontal strip processing (`applyFullResStripsSync`) preserving exact `width × height`.

## Known Hardware Limitations
- Vendor CameraX Extensions (`Portrait/Bokeh`, `Night`, `HDR`) and manual Camera2 controls (`ISO`, `Shutter Speed`, `Manual Focus`, `RAW/DNG`) depend on what each device's camera HAL exposes. Unsupported options are detected dynamically and disabled gracefully so capture always remains reliable.
- Real-time GPU `RenderEffect` preview filtering requires Android 12 (API 31+); API 24–30 devices show a lightweight tint preview while still saving the exact full ColorMatrix filter result on capture.
- MIRA Smart AI uses **single-image** computational enhancement (not multi-frame RAW HDR stacking or cloud generative AI). Non-human pet/object bokeh uses bounding-box color-guided matting refined by a Fast Guided Filter and is automatically skipped when subject-background contrast is low.
- **Offline OCR is Latin script only** (`com.google.mlkit:text-recognition:16.0.1`). Bengali OCR is **not** bundled and requires an external script model if added in a future release.
- **JPEG is lossy even at quality 100**: untouched `natural_pure` shots bypass recompression by copying the camera-written JPEG bytes directly, but filtered/cropped/AI-enhanced exports re-encode via `Bitmap.compress(JPEG, 100)` (or lossless `PNG`).
- **Physical Android device testing** (including realme C31 / Android 13 thermal & HAL validation) has **not** been executed in this cloud build environment; automated verification covers Gradle APK compilation, JVM unit tests, and Robolectric tests.
