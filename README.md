<div align="center">

<img src="docs/assets/branding/readme-hero-banner.jpg" alt="MIRA Camera v1.3.0 — Privacy-First Android Computational Photography" width="100%" />

# MIRA Camera

### *Crafted for the quiet moment.*

A privacy-first, darkroom-inspired **Android computational photography workspace** built natively in **Kotlin** and **Jetpack Compose** — uniting a hardware-aware **CameraX 1.6.2 + Camera2Interop** camera engine, **100% on-device Smart AI**, **28 real-time optical presets across 10 collections**, a **MediaStore Gallery**, a **non-destructive Photo Editor**, and an **offline Document Scanner & PDF Suite**.

<br />

<a href="https://github.com/exexevil/Mira-camera-/releases/latest/download/MIRA-Camera-latest.apk">
  <img src="https://img.shields.io/badge/Download_APK-Direct_Latest-E8B059?style=for-the-badge&logo=android&logoColor=07080A" alt="Download Latest APK Directly" />
</a>
&nbsp;
<a href="https://exexevil.github.io/Mira-camera-/">
  <img src="https://img.shields.io/badge/Website-Live_Showcase-14171D?style=for-the-badge&logo=googlechrome&logoColor=E8B059" alt="Visit MIRA Camera Website" />
</a>

<br /><br />

<a href="https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml">
  <img src="https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml/badge.svg" alt="MIRA Camera Debug APK Workflow" />
</a>
<a href="https://github.com/exexevil/Mira-camera-/actions/workflows/pages.yml">
  <img src="https://github.com/exexevil/Mira-camera-/actions/workflows/pages.yml/badge.svg" alt="Website Deployment" />
</a>
<a href="CHANGELOG.md">
  <img src="https://img.shields.io/badge/Version-1.3.0-E8B059?style=flat-square" alt="Version 1.3.0" />
</a>
<img src="https://img.shields.io/badge/Android-7.0+_(API_24+)-2B313B?style=flat-square" alt="Minimum SDK 24" />
<img src="https://img.shields.io/badge/Privacy-Local_AI_·_Opt--in_Backup-1F3A2F?style=flat-square" alt="On-device AI with opt-in Google Photos backup" />

<br />

[Overview](#-philosophy--overview) ·
[Download](#-one-tap-download--installation) ·
[Interface](#-genuine-application-interface) ·
[Camera Engine](#-01--camera-engine--pro-controls) ·
[Smart AI](#-02--mira-smart-ai-100-on-device) ·
[28 Filters](#-03--complete-28-preset-optical-catalog) ·
[Gallery & Editor](#-04--gallery--non-destructive-editor) ·
[Documents & OCR](#-05--offline-document-scanner--pdf-suite) ·
[Gestures](#-06--finger-following-gesture-system) ·
[Privacy](#-08--permissions--privacy-audit) ·
[Architecture](#-09--architecture--tech-stack) ·
[Limits](#-10--honest-hardware-limitations)

</div>

---

> **Image Authenticity Notice:** All **7 interface screenshots** in [Genuine Application Interface](#-genuine-application-interface) are **original, unmodified captures of the MIRA Camera Android application** from this repository. All scenic, botanical, coastal, night-sky, architectural, and macro lens photographs used in the website showcase and moodboard below are **illustrative visual photography** created strictly to establish aesthetic atmosphere — they are **never** claimed as sample captures or benchmark test results from MIRA Camera.

---

## ✦ Philosophy & Overview

Modern smartphone camera software has grown loud, opaque, and heavily cloud-dependent — burying real photographic controls beneath aggressive over-sharpening, forced accounts, and silent background uploads.

**MIRA Camera** takes the opposite stance:

1. **Pure Local Optics:** Capture untouched full-quality sensor data whenever you want. When `Original` is active without cropping or mirroring, MIRA copies the camera-written JPEG bytes directly without an extra recompression pass.
2. **Hardware Honesty:** Rather than showing fake ISO sliders or simulated lenses that do nothing, `HardwareCapabilityInspector` queries real `CameraCharacteristics` and vendor extensions at runtime. Controls enable only when your device's camera HAL genuinely supports them.
3. **Calm, Restrained Intelligence:** MIRA Smart AI runs entirely on-device using bundled offline ML Kit models and pure-Kotlin computational photography. It never uploads your photos, never performs facial identity recognition, never warps facial geometry, and never blocks your shutter button.
4. **One Cohesive Darkroom Workspace:** From framing the shot and previewing film grades, to reviewing EXIF metadata in your timeline, editing non-destructively with HSL and tone curves, or scanning multi-page PDF documents — every tool lives inside one unified obsidian-and-brass Material 3 interface.
5. **Respect for Entry & Mid-Range Phones:** Engineered targeting **Android 7.0+ (API 24+)** and mindful of **Android 13 budget/mid-range devices** (such as the realme C31) through bounded memory caches, horizontal full-resolution strip processing, `onTrimMemory` hooks, and thermal-aware task scheduling.

---

## ⬇ One-Tap Download & Installation

The website and repository connect directly to **GitHub Releases** so users can download and install MIRA Camera in a single tap — **no login, no redirects, and no ZIP extraction needed.**

| Method | Direct Link | Best For |
| :--- | :--- | :--- |
| **One-Tap Direct Release APK** | [**`MIRA-Camera-latest.apk`**](https://github.com/exexevil/Mira-camera-/releases/latest/download/MIRA-Camera-latest.apk) | Fast direct install on any Android 7.0+ phone |
| **Live Showcase Website** | [**`exexevil.github.io/Mira-camera-`**](https://exexevil.github.io/Mira-camera-/) | Interactive preview, release size check & direct download |
| **All Releases & Checksums** | [**GitHub Releases**](https://github.com/exexevil/Mira-camera-/releases) | Versioned APKs, release notes & SHA-256 verification |
| **Workflow Artifacts (Fallback)** | [**GitHub Actions Runs**](https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml) | Downloading a raw zipped CI artifact from any branch/PR |

> **Note:** After pushing `.github/workflows/android-debug.yml` to `main`/`master` (or pushing a `v*` tag), GitHub Actions automatically builds, verifies, tests, lints, and publishes `MIRA-Camera-latest.apk` and `MIRA-Camera-v1.3.0-debug.apk` to **Releases**.

### Installing on Android (3 Steps)
1. Tap [**`MIRA-Camera-latest.apk`**](https://github.com/exexevil/Mira-camera-/releases/latest/download/MIRA-Camera-latest.apk) directly from your Android browser (or the website's **Download APK** button).
2. Open the downloaded file from notifications or your **Files** app. If prompted, enable **Allow from this source** for your browser or file manager.
3. Tap **Install**, then launch **MIRA Camera**.

For complete CI/CD details, local Gradle building, SHA-256 verification, and troubleshooting, read [**`docs/BUILD_AND_INSTALL.md`**](docs/BUILD_AND_INSTALL.md).

---

## ◻ Genuine Application Interface

Every frame below is an **unmodified, real MIRA Camera Android screenshot** (`720 × 1600`) stored in `docs/assets/screenshots/`.

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/mira-camera-photo.png" alt="MIRA Camera Photo Mode with live viewfinder, AI Auto indicator, and zoom pills" width="195" /><br />
      <sub><b>01 · Photo Mode</b><br />Live CameraX viewfinder, AI Auto scene indicator, horizon line &amp; 1×/2×/3× pills.</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/mira-camera-pro.png" alt="MIRA Camera Pro manual controls drawer with EV slider and ISO/SS/WB/MF tiles" width="195" /><br />
      <sub><b>02 · Pro Controls</b><br />Translucent overlay drawer exposing EV, ISO, Shutter, WB, MF, Format &amp; AE/AF Lock.</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/mira-camera-night.png" alt="MIRA Camera Night AI low-light interface" width="195" /><br />
      <sub><b>03 · Night Mode</b><br />Low-light capture profile with ambient scene badge and vendor extension support.</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/mira-camera-filters.png" alt="MIRA Camera live horizontal filter carousel" width="195" /><br />
      <sub><b>04 · Filter Strip</b><br />Snap-fling live thumbnail strip across 28 presets in 10 optical collections.</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/mira-gallery-grid.png" alt="MIRA Camera Gallery grid timeline with tabs including Documents" width="195" /><br />
      <sub><b>05 · Gallery Grid</b><br />Scoped MediaStore timeline with All, Photos, Videos, Documents, Albums &amp; Favourites.</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/mira-gallery-viewer.png" alt="MIRA Camera full-screen media viewer" width="195" /><br />
      <sub><b>06 · Media Viewer</b><br />Pinch-to-zoom full-screen viewer with Info (EXIF), Favourite, Edit &amp; Share actions.</sub>
    </td>
    <td align="center" width="50%" colspan="2">
      <img src="docs/assets/screenshots/mira-editor-ai.png" alt="MIRA Camera non-destructive Photo Editor and offline AI Workbench" width="205" /><br />
      <sub><b>07 · AI Editor Workbench</b><br />Non-destructive studio combining offline AI quick actions, blur strength chips (Off / Natural / Subtle / Medium / Strong), <i>Hold to compare</i>, undo/redo, Crop, Light, Color, HSL &amp; 5-point Tone Curve.</sub>
    </td>
  </tr>
</table>

<p align="center">
  <a href="https://exexevil.github.io/Mira-camera-/#interface"><b>Inspect all 7 screenshots in full-screen blackout viewer on the website ↗</b></a>
</p>

---

## ◈ Deep-Dive Feature Monograph

### 01 · Camera Engine & Pro Controls

Built on **AndroidX CameraX `1.6.2`** (`core`, `camera2`, `lifecycle`, `video`, `view`, `extensions`) with **`Camera2Interop`** bridges for direct hardware control:

- **True Letterboxed Aspect Framing (`UseCaseGroup` + `ViewPort`):** Switch smoothly between **`4:3`**, **`16:9`**, **`1:1`**, and sensor-native **`Full`**. Unused margins render in pure OLED `#000000`, and `Modifier.clipToBounds()` guarantees every overlay (grid, horizon, focus peaking, zebras, face boxes, focus reticle, shutter flash) stays strictly inside the live preview rectangle. Saved images are center-cropped to match the exact framed composition.
- **Hardware-Gated Pro Panel:** Opens as a floating glass drawer over the bottom edge without resizing `PreviewView`. Exposes real sensor-supported ranges for **ISO**, **Shutter Speed**, **Exposure Compensation (EV)**, **White Balance presets**, **Manual Focus Distance**, **AE-L / AF-L lock**, and output format detection (`JPEG`, `PNG`, `HEIF`, `RAW+JPEG`). Unsupported capabilities remain disabled gracefully with clear hardware-level status (`LIMITED`, etc.).
- **Optical Viewfinder Telemetry:**
  - **Live RGB • Y Histogram** calculated from `YUV_420_888` image buffers via true **ITU-R BT.601 integer math** (zero wasteful 1×1 bitmap allocations).
  - **Focus Peaking Overlay** highlighting crisp high-contrast edges aligned through `CoordinateMapper`.
  - **Zebra Exposure Warnings** flagging blown highlight regions directly inside the frame.
  - **Composition Guides:** Rule-of-thirds, square, and golden-ratio grids.
  - **Accelerometer Horizon Level:** Reads display rotation cleanly via `DisplayManager` for accurate axis remapping across API 24–37+ with visual auto-level lock highlight.
- **Real-Time Offline Face Tracking:** Bundled **ML Kit Face Detection `16.1.7`** (`PERFORMANCE_MODE_FAST`, tracking IDs, atomic backpressure, throttled ~110 ms) draws delicate amber rounded rectangles with transparent interiors using `CoordinateMapper` (handling `cropRect`, rotation, front-camera mirroring, and `FILL_CENTER` scaling) plus `FaceBoxSmoother` (adaptive EMA smoothing and 380 ms stale expiration). Includes optional throttled **Face-Priority Focus** (default OFF).
- **Shooting Modes:** **Photo**, **Video**, **Portrait / Bokeh** (vendor extension when exposed), **Night** (vendor extension when exposed), **HDR** (vendor extension when exposed), and **Pro**.
- **Video Recording:** Runtime detection of `SD`, `HD`, `FHD`, and `UHD 4K` profiles, optical/electronic stabilization flags when supported by the sensor, recording timer and tally badge, pause/resume controls, runtime microphone request (Video mode only), and flash/torch toggle.
- **Capture Extras & Verified Metadata:** Self-timer (`3s`, `5s`, `10s`), hold-shutter burst capture, hardware volume-button shutter or zoom, `jpegQuality = 100` defaults with `ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY` (plus safe driver fallback), direct raw JPEG byte pass-through for untouched `Original` shots, verified EXIF timestamps + timezone offsets (`DateTimeOriginal`, `OffsetTimeOriginal`, etc.), and optional foreground-only GPS tagging (default **OFF**).

---

### 02 · MIRA Smart AI (100% On-Device)

**MIRA Smart AI** lives in `com.example.ai` and runs **strictly offline** inside your phone's memory — zero cloud servers, zero API keys, zero Play Services dynamic downloads, and zero biometric identity storage.

#### Bundled Offline ML Kit Models
| Model | Maven Artifact & Version | Role in MIRA |
| :--- | :--- | :--- |
| **Face Detection** | `com.google.mlkit:face-detection:16.1.7` | Live viewfinder outlines, face-aware exposure/backlit recovery & eye/brow/lip exclusion masks |
| **Selfie Segmentation** | `com.google.mlkit:segmentation-selfie:16.0.0-beta6` | High-precision human subject alpha masks for portrait bokeh |
| **Image Labeling** | `com.google.mlkit:image-labeling:17.0.9` | Hybrid semantic scene classification alongside photometric statistics |
| **Object Detection** | `com.google.mlkit:object-detection:17.0.2` | Pet/object bounding boxes paired with border-background color matting |
| **Text Recognition** | `com.google.mlkit:text-recognition:16.0.1` | Offline **Latin-script** document OCR *(Bengali OCR not bundled)* |

#### Pure-Kotlin Computational Photography Engines
- **Hybrid `SceneClassifier`:** Combines bundled labels, face count, object bounds, and luminance/color/noise/edge statistics to recognize **Human Portrait**, **Group Portrait**, **Pet / Animal**, **Nature & Landscape**, **Architecture**, **Food**, **Product / Object**, **Indoor**, **Night / Low-Light**, and **General** scenes. Surfaces a subtle live AI scene pill inside the viewfinder.
- **`PortraitEnhancementEngine`:** Face-aware backlit/shadow/highlight recovery, gentle edge-preserving **bilateral skin evening** (preserving pores and micro-texture), optional **Natural Blemish Cleanup** with eye/brow/lip protection and a freckle/mole preservation slider, and per-face selection chips for group photos. **Never alters facial shape, proportions, or identity.**
- **`SubjectSegmentationEngine` & `BackgroundBlurEngine`:** Strictly uses Selfie Segmentation for human subjects, and Object Detection + border-background color-likelihood matting refined with an **`O(W·H)` Fast Guided Filter** for pets/objects. Automatically **skips** artificial bokeh on landscapes, architecture, wide groups, and low-confidence masks to prevent ugly cutout halos.
- **`SceneEnhancementEngines`:** Restrained single-image tuning engines for **Auto Lighting**, **Nature** (foliage/sky/haze balance), **Architecture** (crisp structural tone), **Food / Product** (clean color fidelity), **Indoor** (mixed-light warmth control), and **Low-Light** (chroma/luma denoising preserving authentic night ambiance).
- **Non-Blocking Capture Pipeline:** Your shutter **never** waits for AI. The untouched original `MIRA_*.jpg` is always saved first (`P0` priority). Optional background processing runs on `P3` via `AIScheduler` and saves an enhanced `MIRA_AI_*.jpg` copy alongside it with full EXIF preserved. When memory is tight (e.g., 2–3 GB RAM devices), `applyFullResStripsSync(...)` processes horizontal strips preserving exact original `width × height`.
- **Full User Control:** Choose `Automatic`, `Natural`, `Subtle`, `Strong`, or `Off` processing, `Fast` / `Balanced` / `High` quality, and a battery-saving mode inside Settings — or trigger one-tap AI Quick Actions inside the Photo Editor.

---

### 03 · Complete 28-Preset Optical Catalog

Every preset in `MiraFilterCatalog.kt` uses a **unified `ColorMatrix` pipeline** shared across viewfinder thumbnails, live GPU `RenderEffect` preview (Android 12+), captured photos, and the non-destructive editor — plus **intensity control**, **favourites**, and **custom preset saving** in Room.

| # | Collection | Presets Included | Visual Character |
| :---: | :--- | :--- | :--- |
| 01 | **Natural** *(3)* | `Original` · `Alpine` · `Botanical` | Untouched pass-through, crisp mountain clarity, clean organic greens |
| 02 | **Warm** *(3)* | `Solstice` · `Sienna` · `Amber Mist` | Golden late-afternoon warmth, sunlit earth tones, gentle highlight roll-off |
| 03 | **Cool** *(3)* | `Fjord` · `Cobalt` · `Monsoon` | Brisk Nordic slate, deep blue-hour shadows, atmospheric storm mood |
| 04 | **Film** *(3)* | `Kino 400` · `Verdant 200` · `Chroma 50` | Analog color emulsion warmth, cinema shadow density, balanced punch |
| 05 | **Cinematic** *(3)* | `Teal & Amber` · `Night Tokyo` · `Anamorphic` | Split warm-cool contrast, moody nocturnal glow, wide-screen drama |
| 06 | **Vintage** *(3)* | `Instant 77` · `Heirloom` · `Lomo Dust` | Soft faded blacks, nostalgic archival tint, subtle cross-processed edge |
| 07 | **Soft** *(2)* | `Silk Haze` · `Cloud` | Ethereal pastel lift, airy diffused mid-tones, delicate contrast |
| 08 | **Black & White** *(3)* | `Silver Halide` · `Noir` · `Graphite` | Classic chemical silver tonality, deep noir blacks, smooth pencil greys |
| 09 | **Portrait** *(2)* | `Lumière` · `Studio Raw` | Flattering warm skin luminosity, neutral editorial clarity |
| 10 | **Artistic** *(3)* | `Prism` · `Bronze` · `Ruby IR` | Bold color shifts, burnished metallic sepia, infrared-inspired reds |

> On Android 12 (API 31+), the live viewfinder renders filter matrices in real time on the GPU via `RenderEffect.createColorFilterEffect`. Android 7–11 (API 24–30) devices display a lightweight tint preview while still saving the exact full `ColorMatrix` filter output at capture.

---

### 04 · Gallery & Non-Destructive Editor

#### Built-In MediaStore Gallery (`com.example.gallery`)
- **Chronological Timeline & Destinations:** Bottom navigation across **Timeline**, **Albums** (custom albums CRUD + folder albums + smart collections), **Documents**, and **Trash** (Android 11+ system Trash/Restore/Delete via `createTrashRequest`/`createDeleteRequest`), with incremental paged loading, `ContentObserver` auto-refresh, and API 34+ partial media access banner.
- **Flexible Layouts & Batch Actions:** Switch between **Grid** and **Masonry**, pinch to resize **2–5 columns**, search by name/date/tag/advisory, persisted sort order (`Newest`, `Oldest`, `Largest`, `Name`), multi-selection batch favourite/album/share (`ACTION_SEND_MULTIPLE`)/trash, and bounded on-device exact + `dHash` similar-photo duplicate review.
- **Original + AI Edited Version Workflow (`Room v3`, `PostCaptureAiQueue`):** Sequential non-dropping FIFO AI queue registers every original immediately so it appears before AI completes. Managed capture pairs collapse into one timeline item showing the selected Final version (auto-selecting AI when `autoUseAiAsFinal` is ON, default ON) while always preserving originals.
- **Full-Screen Media Viewer:** URI-keyed `HorizontalPager` swipe, pinch-to-zoom, double-tap zoom reset, pull-down dismiss, lifecycle-safe inline `VideoView` MP4 playback, **before/after slider & side-by-side version comparison**, explicit **Use as Final** pills, AI processing/retry banners, edit version chooser, safe pair deletion, quality advisories/tags, and **verified EXIF bottom sheet**.

#### Non-Destructive Photo Editor (`com.example.editor`)
- **Crop & Transform:** `Free`, `Original`, `1:1`, `4:3`, `3:2`, `16:9`, and `4:5` presets; 90° rotate, horizontal/vertical flip, and fine straighten slider.
- **Light:** Exposure, Brightness, Contrast, Highlights, Shadows, Whites, Blacks.
- **Color & HSL:** Saturation, Vibrance, Temperature, Tint, Hue, and **8-channel per-band HSL** controls.
- **Tone Curve:** Interactive **5-point smooth spline curve editor** with live curve graph.
- **Effects & Grading:** Vignette, Film Grain, Sharpening, Fade, Clarity, and Shadow/Highlight **split-tone grading**.
- **Integrated AI Workbench & Filters:** One-tap AI Quick Actions, per-face selection chips, blur presets (`Off` / `Natural` / `Subtle` / `Medium` / `Strong`), plus all 28 filter presets and your saved custom recipes.
- **Studio Workflow:** Full Undo/Redo history, **Hold to compare** original preview, backward-compatible JSON edit recipes persisted in **Room**, custom preset saver, export copy dialog (resolution / format / quality + optional **EXIF GPS stripping**), and native share sheet.

---

### 05 · Offline Document Scanner & PDF Suite

Located in `com.example.documents` and surfaced directly under **Gallery → Documents**:

- **Live CameraX Scanning:** Real-time page boundary detection, stability-gated auto-capture, manual shutter option, and zero-permission Photo Picker import.
- **Manual 4-Corner Perspective Warp:** Drag corners smoothly to straighten skewed pages via `Matrix.setPolyToPoly`.
- **7 Ink & Handwriting-Safe Document Filters:**
  `Original` · `Auto Clean` · `Magic Color` · `B&W Crisp` · `Grayscale` · `De-Shadow` · `Sharp Text`
- **Full PDF Workflow:** Export multi-page PDFs to `Documents/MIRA` via `PdfDocument`, choose page size (`A4`, `Letter`, `Fit Image`), view natively via `PdfRenderer`, extract individual pages as JPEGs, merge existing PDFs via zero-permission SAF (`OpenMultipleDocuments`), search, rename, favourite, share, and delete — stored in **Room v2** (`MIGRATION_1_2` with CASCADE foreign keys).
- **Offline Text Recognition (OCR):** Powered by bundled ML Kit `text-recognition:16.0.1` — **Latin script only.** *(Bengali OCR is not bundled.)*

---

### 06 · Finger-Following Gesture System

| Workspace | Gesture | Action |
| :--- | :--- | :--- |
| **Camera** | Pinch in / out | Smooth optical/digital zoom |
| **Camera** | Tap viewfinder | Spot focus & exposure metering reticle |
| **Camera** | Long-press viewfinder | Lock **AE/AF** exposure & focus |
| **Camera** | Double-tap viewfinder | Reset zoom cleanly to `1.0×` |
| **Camera** | Vertical drag on EV rail | Fine exposure compensation adjustment |
| **Camera** | Vertical drag on zoom strip | Continuous tactile zoom glide |
| **Camera** | Horizontal swipe | Switch shooting modes (`Photo` / `Video` / `Portrait` / `Night` / `HDR` / `Pro`) |
| **Camera** | Press & hold shutter | Continuous burst capture |
| **Camera** | Swipe up on thumbnail | Jump straight into Gallery |
| **Camera** | Hardware volume buttons | Configurable shutter or zoom |
| **Gallery** | Pinch grid | Resize timeline density (`2–5` columns) |
| **Gallery** | Horizontal swipe in viewer | Browse previous / next photo or video |
| **Gallery** | Swipe down in viewer | Dismiss back to timeline |
| **Gallery** | Long-press thumbnail | Enter multi-selection batch mode |
| **Editor** | Pinch & pan / Double-tap | Inspect fine detail & reset zoom |
| **Editor** | Press & hold image | Instant before/after **Original** comparison |

---

### 07 · Adaptive Hardware, Thermal & Memory Core

- **`HardwareCapabilityInspector`:** Honest runtime readout of ABI, CPU cores, RAM/heap budget, GLES/Vulkan flags, and Camera2 capabilities (no guessed chipset labels).
- **`ThermalAndMemoryMonitor`:** API 29+ thermal status listener, API 30+ rate-limited `getThermalHeadroom` (`≥ 3.5s` interval using official `0.0 = cool, 1.0 = limit` semantics), Battery Saver receiver, and `ComponentCallbacks2.onTrimMemory` Coil trimming (`android:largeHeap="true"` deliberately removed; Coil bounded to `18%` heap / `64 MB` disk cache).
- **Bounded `AIScheduler` (P0–P4 Priority):** Keeps critical shutter saving (`P0`) completely unblocked by heavy background AI (`P3`) and PDF/export tasks (`P4`), always rethrowing `CancellationException`.
- **Modular Searchable Settings Hub & Local Diagnostics:** Split into a searchable hub and 13 focused category files under `com.example.settings`, backed by persistent `DataStore Preferences` (including `autoUseAiAsFinal`, `galleryDefaultSort`, `autoShowComparisonInViewer`, and `galleryEnableBackgroundIndex`), plus local-only `CrashDiagnostics` ring buffer + API 30+ `ApplicationExitInfo` viewer.

---

## ⊘ 08 · Permissions & Privacy Audit

MIRA Camera requests **zero `INTERNET` permission** — the app physically cannot transmit your photographs, face vectors, or document scans to any remote server.

| Permission | Scope | Purpose |
| :--- | :--- | :--- |
| `CAMERA` | Runtime | Live viewfinder, photo/video capture & document scanning |
| `RECORD_AUDIO` | Runtime (Video only) | Optional audio track when recording videos |
| `VIBRATE` | Install-time | Subtle tactile shutter & control dial haptics |
| `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION` | Optional runtime (OFF by default) | Foreground-only GPS coordinates embedded inside local photo EXIF when **Save Photo Location** is enabled — **never background** |
| `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` | Android 13+ scoped | Displaying local photos & videos in Gallery |
| `READ_MEDIA_VISUAL_USER_SELECTED` | Android 14+ partial | Partial user-selected media access support |
| `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` | `maxSdkVersion="32"` | Legacy compatibility for Android 7–12 |
| ~~`INTERNET`~~ | **Not declared** | Zero cloud uploads, zero telemetry, zero ads, zero accounts |

---

## ⌘ 09 · Architecture & Tech Stack

| Layer | Technology & Version |
| :--- | :--- |
| **Language & UI** | Kotlin, Jetpack Compose BOM `2026.06.01`, Material 3, custom darkroom design system (`Space Grotesk`, `Plus Jakarta Sans`, `JetBrains Mono`) |
| **Camera** | AndroidX CameraX `1.6.2` (`core`, `camera2`, `lifecycle`, `video`, `view`, `extensions`) + `Camera2Interop` |
| **On-Device ML** | Bundled ML Kit: `face-detection:16.1.7`, `segmentation-selfie:16.0.0-beta6`, `image-labeling:17.0.9`, `object-detection:17.0.2`, `text-recognition:16.0.1` (Latin) |
| **Storage** | Scoped `MediaStore`, `Room 2.7.0` (Schema v2 + `MIGRATION_1_2`), `DataStore Preferences 1.1.7` |
| **Imaging & Media** | `Coil 2.7.0` + `coil-video`, `AndroidX ExifInterface 1.4.2`, pure-Kotlin ColorMatrix / Fast Guided Filter / bilateral / strip engines |
| **Documents** | `Matrix.setPolyToPoly` warp, native `PdfDocument` & `PdfRenderer`, SAF `OpenMultipleDocuments` |
| **Navigation & Tests** | Navigation Compose, `JUnit 4.13.2`, `Robolectric 4.16.1`, `kotlinx-coroutines-test`, Android Lint |

```text
app/src/main/java/com/example/
├── ai/          # SceneClassifier, Portrait/Background/Scene engines, ImageAnalysisMath, MiraAIEngine
├── camera/      # CameraEngine, HardwareCapabilityInspector, CoordinateMapper, FaceBoxSmoother, Pro & Filter UI
├── core/        # Settings DataStore, Permissions, LocationHelper, Exif/MediaStore export, Thermal/AIScheduler
├── data/        # Room v2 Database, DAOs, migrations & MediaStore repository
├── documents/   # DocumentProcessor (warp, 7 filters, PDF export/merge/viewer, Latin OCR) & Scanner UI
├── editor/      # Non-destructive EditRecipe, processor, AI workbench panel & undo/redo studio screen
├── filters/     # MiraFilterCatalog (28 presets / 10 categories) & unified FilterProcessor
├── gallery/     # Timeline grid, masonry, Albums, Documents tab, MediaViewer & EXIF bottom sheet
├── settings/    # 11-category persistent settings, bundled model status & local crash diagnostics
└── ui/theme/    # Centralized darkroom obsidian, graphite & warm brass tokens and glass components

docs/
├── index.html              # Darkroom editorial product website (GitHub Pages)
├── styles.css              # Design system, film grain, reticle, responsive exhibition grid
├── script.js               # Direct GitHub Release APK resolver, split slider, hero switcher & lightbox
├── BUILD_AND_INSTALL.md    # Extended installation, CI/CD, troubleshooting & verification handbook
├── sitemap.xml / robots.txt
└── assets/
    ├── branding/           # App icon, favicon, README hero banner & OG social preview
    └── screenshots/        # 7 genuine unmodified Android screenshots + illustrative photography library
```

---

## △ 10 · Honest Hardware Limitations & Verification

- **Camera HAL Dependency:** Manual ISO, shutter speed, focus distance, RAW/DNG, HEIF, and vendor CameraX Extensions (`Portrait/Bokeh`, `Night`, `HDR`) appear strictly when the device's camera HAL exposes them.
- **GPU Live Preview Floor:** `RenderEffect` live preview filtering requires Android 12 (API 31+); Android 7–11 devices display a lightweight tint preview while still saving the exact `ColorMatrix` filter on capture.
- **Single-Image AI:** MIRA Smart AI performs restrained single-image enhancement — not multi-frame RAW burst stacking or cloud generative AI. Non-human bokeh uses color-guided matting refined by a Fast Guided Filter and automatically skips low-contrast scenes.
- **OCR Script Scope:** Bundled offline text recognition supports **Latin script only**. Bengali OCR is **not** included.
- **Lossy JPEG Physics:** Even at `jpegQuality = 100`, JPEG is lossy. Untouched `Original` shots bypass recompression by copying the raw camera-written JPEG bytes directly, whereas filtered/cropped/AI-enhanced exports re-encode to JPEG 100 (or lossless PNG).
- **Automated Verification Scope:** Cloud CI builds run Gradle compilation, JVM unit tests, Robolectric tests, and Android Lint. **Physical Android device testing** (including realme C31 / Android 13 thermal and vendor HAL validation) has **not** been executed inside this cloud build container.

---

## ◐ Illustrative Photography Moodboard

> The frames below are **illustrative editorial photography** used to set the visual tone of the website and repository — **not** images captured with MIRA Camera.

<table>
  <tr>
    <td width="33%" align="center">
      <img src="docs/assets/screenshots/camera-lens-product.jpg" alt="Macro anodized camera lens with brass accent ring" width="100%" /><br />
      <sub><b>Optical Craft</b> — Anodized &amp; Brass</sub>
    </td>
    <td width="33%" align="center">
      <img src="docs/assets/screenshots/starry-night-valley.jpg" alt="Milky Way over mountain lake" width="100%" /><br />
      <sub><b>Starry Basin</b> — Night Sky</sub>
    </td>
    <td width="33%" align="center">
      <img src="docs/assets/screenshots/desert-dunes-sunset.jpg" alt="Golden desert dunes at sunset" width="100%" /><br />
      <sub><b>Dunes at Dusk</b> — Landscape</sub>
    </td>
  </tr>
  <tr>
    <td width="33%" align="center">
      <img src="docs/assets/screenshots/stormy-sea-horizon.jpg" alt="Sunbeams over stormy coastal sea" width="100%" /><br />
      <sub><b>Breaking Storm</b> — Coastal</sub>
    </td>
    <td width="33%" align="center">
      <img src="docs/assets/screenshots/misty-forest.jpg" alt="Golden sunbeams through misty forest" width="100%" /><br />
      <sub><b>Cathedral Forest</b> — Nature</sub>
    </td>
    <td width="33%" align="center">
      <img src="docs/assets/screenshots/urban-night-rain.jpg" alt="Rain-wet city alley at night" width="100%" /><br />
      <sub><b>Lantern Rain</b> — Urban Night</sub>
    </td>
  </tr>
</table>

---

## ◷ Release History

- **`v1.3.0`** — Offline Document Scanner & PDF Suite (Room v2 + Latin OCR), adaptive thermal/memory/P0–P4 `AIScheduler`, bounded Coil cache, `jpegQuality = 100` raw pass-through, `applyFullResStripsSync`, 11-category Settings, and redesigned darkroom website with direct one-tap Release APK download.
- **`v1.2.0`** — MIRA Smart AI (4 bundled ML Kit models, hybrid scene recognition, bilateral portrait enhancement, Fast Guided Filter bokeh, non-blocking background worker, Editor AI Workbench).
- **`v1.1.0`** — Real-time offline face tracking, true `#000000` `UseCaseGroup`/`ViewPort` framing, ITU-R BT.601 RGB•Y histogram, verified EXIF timestamps + timezone offsets, and foreground-only optional GPS.
- **`v1.0.0`** — Initial foundation: darkroom glassmorphic Material 3 UI, CameraX 1.6.2 engine, 28 optical filters, MediaStore Gallery, non-destructive Photo Editor, and GitHub Actions CI.

Full release notes live in [**`CHANGELOG.md`**](CHANGELOG.md).

---

## ◇ Local Build & Verification

```bash
chmod +x gradlew
./gradlew --no-daemon testDebugUnitTest lintDebug :app:assembleDebug
```

Generated Debug APK path: `app/build/outputs/apk/debug/app-debug.apk`.

---

<div align="center">

[**Live Website ↗**](https://exexevil.github.io/Mira-camera-/) ·
[**Direct Download APK ↗**](https://github.com/exexevil/Mira-camera-/releases/latest/download/MIRA-Camera-latest.apk) ·
[**All Releases ↗**](https://github.com/exexevil/Mira-camera-/releases) ·
[**Build Guide**](docs/BUILD_AND_INSTALL.md) ·
[**Changelog**](CHANGELOG.md)

<br />

<sub><b>MIRA Camera</b> · Built for photographers who value craft, honesty, and privacy.</sub>

</div>
