<div align="center">

<img src="docs/assets/screenshots/readme-hero.jpg" alt="MIRA Camera — editorial mountain landscape banner" width="100%">

# MIRA Camera

### A more considered way to capture.

A privacy-first Android photography workspace for capture, on-device intelligence, creative editing, gallery management and document scanning.

[**Open the website ↗**](https://exexevil.github.io/Mira-camera-/) · [**Explore Android builds ↗**](https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml) · [**Browse the source ↗**](https://github.com/exexevil/Mira-camera-)

[![MIRA Camera Debug APK](https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml/badge.svg)](https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml)
[![Website](https://img.shields.io/badge/Website-Live%20preview-31483a?style=flat-square)](https://exexevil.github.io/Mira-camera-/)
[![Version](https://img.shields.io/badge/Version-1.3.0-c8a778?style=flat-square)](https://github.com/exexevil/Mira-camera-/blob/main/CHANGELOG.md)
[![Minimum SDK](https://img.shields.io/badge/Minimum%20SDK-24-77836f?style=flat-square)](https://github.com/exexevil/Mira-camera-/blob/main/app/build.gradle.kts)

</div>

> **Image authenticity:** App-interface images in the sections below are genuine MIRA Camera screenshots from this repository. Scenic and editorial photography assets are illustrative visuals for the project's public presentation; they are not claimed as photographs captured by MIRA or as camera test results.

---

## The application

MIRA brings the capture-to-finish workflow into one Android application. Its camera engine is built around CameraX and Camera2 interoperability, while the surrounding workspace includes local AI tools, filters, an image editor, a media library and a document scanner.

| Camera · Photo | Pro controls | Night mode |
|:--:|:--:|:--:|
| <img src="docs/assets/screenshots/mira-camera-photo.png" alt="Genuine MIRA Camera photo mode interface" width="190"> | <img src="docs/assets/screenshots/mira-camera-pro.png" alt="Genuine MIRA Camera Pro controls interface" width="190"> | <img src="docs/assets/screenshots/mira-camera-night.png" alt="Genuine MIRA Camera night mode interface" width="190"> |

| Filter library | Gallery | AI editor |
|:--:|:--:|:--:|
| <img src="docs/assets/screenshots/mira-camera-filters.png" alt="Genuine MIRA Camera filter selection interface" width="190"> | <img src="docs/assets/screenshots/mira-gallery-grid.png" alt="Genuine MIRA Camera gallery grid" width="190"> | <img src="docs/assets/screenshots/mira-editor-ai.png" alt="Genuine MIRA Camera editor AI workbench" width="190"> |

[View the complete interface gallery on the website ↗](https://exexevil.github.io/Mira-camera-/#screenshots)

## Photography moodboard

These images provide visual context for the website's editorial presentation. They are illustrative photography assets, separate from the genuine application screenshots above.

| Landscape | Coast | Botanical |
|:--:|:--:|:--:|
| <img src="docs/assets/screenshots/misty-mountain-valley.jpg" alt="Illustrative misty mountain valley" width="260"> | <img src="docs/assets/screenshots/coastal-cliffs.jpg" alt="Illustrative coastal cliffs above open water" width="260"> | <img src="docs/assets/screenshots/botanical-bloom.jpg" alt="Illustrative botanical flowers" width="260"> |

| Waterfall | City at night | Macro nature |
|:--:|:--:|:--:|
| <img src="docs/assets/screenshots/dramatic-waterfall.jpg" alt="Illustrative waterfall in a green gorge" width="260"> | <img src="docs/assets/screenshots/urban-night-rain.jpg" alt="Illustrative rainy city street at night" width="260"> | <img src="docs/assets/screenshots/macro-fern-dew.jpg" alt="Illustrative fern leaf with dew" width="260"> |

---

## Features

### Camera engine
- CameraX **1.6.2** with Camera2 interoperability, UseCaseGroup and ViewPort framing.
- Photo and video capture, front/rear camera switching, zoom, exposure compensation, flash/torch, aspect ratios, self-timer and burst capture.
- Hardware-aware Pro settings: ISO, shutter speed, white balance, manual focus, AE/AF lock and supported output formats.
- Camera overlays and tools including luminance histogram, focus peaking, zebra exposure warnings, composition grids and horizon level.
- Vendor Portrait/Bokeh, Night and HDR extensions appear only when the device exposes support.

### MIRA Smart AI
- Bundled, on-device ML Kit models for face detection, segmentation, image labelling and object detection.
- Scene-aware image analysis for portraits, groups, pets, nature, architecture, food, indoor scenes and low-light images.
- Portrait enhancement, optional natural blemish cleanup, subject segmentation, background blur and restrained scene-aware lighting adjustments.
- AI processing is local; it is not a cloud generative-image service.

### Creative filters and photo editor
- **28 filter presets** across **10 categories**, with adjustable intensity and a consistent preview/export pipeline.
- Non-destructive editor with crop, rotate, flip, straighten, exposure, brightness, contrast, highlights, shadows, colour, 8-channel HSL, tone curves and effects.
- Undo/redo, original-image comparison, saved edit recipes and export options.

### Gallery and documents
- MediaStore-based photo and video library with date grouping, grid/masonry layouts, albums, favourites, search, sort and multi-selection.
- Full-screen media viewer with swipe navigation, pinch/double-tap zoom, EXIF details, sharing and editing entry points.
- Built-in document scanner with page-boundary detection, manual corner adjustment, perspective correction and seven document filters.
- Multi-page PDF export, PDF viewing and merging, page-to-image extraction, and bundled offline **Latin-script OCR**.

### Gestures and settings
- Touch-driven camera zoom/focus/exposure controls, gallery density and viewer gestures, and editor zoom/pan.
- Persistent settings for camera, overlays, filters, gallery, editor, AI, gestures, haptics, privacy and diagnostics.

## Privacy and compatibility

- No account is required for the core camera workflow.
- The bundled AI models are designed to process images on-device.
- Photo-location metadata is optional and disabled by default; location is foreground-only when enabled.
- The declared minimum Android version is **Android 7.0 / API 24**. Camera controls and vendor extensions vary by device hardware.
- The bundled OCR model recognises **Latin script**. Bengali OCR is not included.
- Physical-device testing is not claimed by the cloud build workflow. Validate camera HAL behaviour and thermals on the target phone before relying on device-specific controls.

## Technology

| Area | Implementation |
|---|---|
| Language / UI | Kotlin, Jetpack Compose, Material 3 |
| Camera | AndroidX CameraX 1.6.2, Camera2Interop |
| On-device ML | ML Kit Face Detection, Selfie Segmentation, Image Labelling, Object Detection |
| Persistence | Room, DataStore Preferences |
| Media | MediaStore, Coil, ExifInterface |
| Documents | CameraX capture, perspective correction, PdfDocument, PdfRenderer, ML Kit Latin OCR |
| Navigation | Navigation Compose |

## Build and install

1. Open the [MIRA Camera Debug APK workflow](https://github.com/exexevil/Mira-camera-/actions/workflows/android-debug.yml).
2. Select the latest successful run on main.
3. In its **Artifacts** section, download the MIRA-Camera-Debug-APK artifact.
4. Extract the archive to find the APK and BUILD_INFO.txt.
5. Install the APK on an Android device. Debug builds are distributed as workflow artifacts, not as permanent direct-download URLs.

Full guide: [docs/BUILD_AND_INSTALL.md](docs/BUILD_AND_INSTALL.md)

### Build locally

~~~bash
chmod +x gradlew
./gradlew --no-daemon testDebugUnitTest lintDebug :app:assembleDebug
~~~

Debug APK output: app/build/outputs/apk/debug/app-debug.apk.

## Project structure

~~~text
app/src/main/java/com/example/
├── ai/          # Offline scene analysis and image enhancement
├── camera/      # CameraX engine, capabilities, controls and overlays
├── core/        # Settings, permissions, haptics and helpers
├── data/        # Room database and MediaStore repository
├── documents/   # Scanner, PDF workflow and OCR
├── editor/      # Non-destructive editor and AI workbench
├── filters/     # 28-preset catalogue and processing
├── gallery/     # Media library and full-screen viewer
├── settings/    # Persistent preferences and diagnostics
└── ui/theme/    # Compose design tokens and components

docs/
├── index.html
├── styles.css
├── script.js
└── assets/screenshots/
~~~

## Known device-dependent behaviour

- Manual camera controls and RAW/HEIF formats are available only when exposed by the device's camera HAL.
- Vendor Night, HDR and Portrait/Bokeh modes depend on vendor extension support.
- Real-time preview effects vary with Android version and graphics capabilities.
- JPEG remains a lossy format, even at quality 100. Untouched captures can bypass unnecessary re-encoding; edited exports are encoded according to the selected output format.
- The current bundled OCR language is Latin only; Bengali OCR is not bundled.

## Project links

- [Website](https://exexevil.github.io/Mira-camera-/)
- [Source code](https://github.com/exexevil/Mira-camera-)
- [Actions and debug builds](https://github.com/exexevil/Mira-camera-/actions)
- [Releases](https://github.com/exexevil/Mira-camera-/releases)
- [Changelog](CHANGELOG.md)
- [Build and install guide](docs/BUILD_AND_INSTALL.md)
