# Changelog

All notable changes to **MIRA Camera** will be documented in this file.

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
