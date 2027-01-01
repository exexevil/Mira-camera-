# MIRA Camera — Complete Build, Release & Installation Guide

This handbook covers **one-tap direct APK installation**, how **automated GitHub Releases** work, fallback **Workflow Artifact downloads**, **local Gradle building & verification**, **troubleshooting**, and **privacy notes**.

---

## 1. One-Tap Direct Download (Recommended)

Every **Download APK** button on the [MIRA Camera Website](https://exexevil.github.io/Mira-camera-/) and README links directly to the latest published GitHub Release asset:

```text
https://github.com/exexevil/Mira-camera-/releases/latest/download/MIRA-Camera-latest.apk
```

### Installing on Android (7.0 / API 24 or newer)
1. Open the website or tap the direct link above from your Android browser.
2. The download starts immediately — **no GitHub sign-in, no extra page, and no ZIP extraction**.
3. When the download completes, tap the notification or open your **Files** app and select `MIRA-Camera-latest.apk`.
4. If Android prompts you, tap **Settings** → toggle **Allow from this source** for your browser or file manager.
5. Return and tap **Install**. Launch **MIRA Camera** once installed.

### Optional SHA-256 Integrity Check
Each release also includes `BUILD_INFO.txt` containing the exact commit SHA, branch, run number, UTC build timestamp, APK filename, file size, and SHA-256 hash. To verify locally on Linux/macOS:

```bash
sha256sum MIRA-Camera-latest.apk
# Compare output with "APK SHA-256" inside BUILD_INFO.txt
```

---

## 2. How Automated GitHub Releases Work

The workflow at `.github/workflows/android-debug.yml` runs on every `push`, `pull_request`, and manual `workflow_dispatch`:

1. Sets up **JDK 21 (Temurin)**, **Gradle**, and **Android SDK Platform 37**.
2. Restores or generates the consistent debug signing keystore so subsequent updates install cleanly over previous builds.
3. Executes unit tests (`testDebugUnitTest`), Android Lint (`lintDebug`), and APK assembly (`:app:assembleDebug`).
4. Stages:
   - `MIRA-Camera-latest.apk` *(stable direct-download filename)*
   - `MIRA-Camera-v<version>-debug.apk` *(versioned archive filename)*
   - `BUILD_INFO.txt` *(build provenance & SHA-256)*
5. Uploads the raw **Workflow Artifact** (`MIRA-Camera-Debug-APK-<run_number>`, kept 14 days).
6. On pushes to `main`/`master` or `v*` tags (never on pull requests), automatically creates or updates the **latest GitHub Release** using `gh release` so the website's one-tap download link stays current.

### Triggering a Release Manually
1. Open **GitHub → Actions → MIRA Camera Debug APK**.
2. Click **Run workflow** on `main`.
3. Once green, the latest GitHub Release and website download button automatically point to the new APK.

---

## 3. Fallback: Downloading a Workflow Artifact

If you want to test a pull-request build or an older CI run that was not promoted to a GitHub Release:

1. Open **GitHub → Actions → MIRA Camera Debug APK**.
2. Select the desired successful run (requires a GitHub account).
3. Scroll to **Artifacts** and download **`MIRA-Camera-Debug-APK-<run_number>`**.
4. Extract the ZIP archive to retrieve the `.apk` and `BUILD_INFO.txt`.
5. Transfer to your Android device and install.

---

## 4. Building & Testing Locally

### Requirements
- **JDK 21** (Temurin recommended)
- **Android SDK** with **Platform 37** and accepted licenses

### Full Verification Build
```bash
chmod +x gradlew
./gradlew --no-daemon testDebugUnitTest lintDebug :app:assembleDebug
```

Generated Debug APK output:
```text
app/build/outputs/apk/debug/app-debug.apk
```

### Useful Individual Tasks
```bash
# Run JVM & Robolectric unit tests only
./gradlew --no-daemon :app:testDebugUnitTest

# Run Android Lint only
./gradlew --no-daemon lintDebug

# Assemble Debug APK quickly
./gradlew --no-daemon :app:assembleDebug
```

---

## 5. Website Deployment (GitHub Pages)

The public website lives in `docs/` (`index.html`, `styles.css`, `script.js`, `favicon.svg`, `.nojekyll`, `assets/`) and auto-deploys via `.github/workflows/pages.yml` whenever files inside `docs/**` change on `main` or `master`.

To enable GitHub Pages on a fork or new repository:
1. Open **Repository Settings → Pages**.
2. Under **Build and deployment → Source**, select **GitHub Actions**.
3. Push to `main` (or run **Actions → Deploy MIRA Camera Website → Run workflow**).

---

## 6. Troubleshooting

| Issue | Likely Cause | Fix |
| :--- | :--- | :--- |
| **"App not installed" / signature conflict** | A different debug keystore signed an older installed build | Uninstall the previous MIRA Camera build once, then install the new APK |
| **Website button opens a 404 before first CI run** | No GitHub Release has been published yet | Run **Actions → MIRA Camera Debug APK** on `main` once to publish `MIRA-Camera-latest.apk` |
| **Pro ISO / Shutter / RAW disabled** | Phone's camera HAL does not expose manual Camera2 capabilities | Expected hardware-honest behavior; auto exposure & all software tools still work |
| **Night / Portrait / HDR extension absent** | Device vendor does not ship CameraX Vendor Extensions | Expected; software scene enhancement remains available in MIRA Smart AI |
| **Live filter looks simpler on Android 7–11** | GPU `RenderEffect` preview requires Android 12 (API 31+) | Preview uses lightweight tint while saved photos receive the full `ColorMatrix` filter |
| **Bengali text not recognized in OCR** | Bundled offline model is Latin-script only | Only Latin text is supported offline; Bengali OCR is not bundled |

---

## 7. Privacy & Verification Notes

- **Zero `INTERNET` permission** is declared in `AndroidManifest.xml`; core photography, AI processing, editing, gallery, and document scanning run 100% offline.
- Optional **Save Photo Location** defaults **OFF**, uses foreground-only Android `LocationManager` with the device GPS provider only (no network-based provider), and stores coordinates strictly inside local EXIF metadata.
- Automated verification covers Gradle compilation, JVM unit tests, Robolectric tests, and Android Lint. **Physical-device testing** (including thermal & vendor HAL behavior on budget Android 13 phones like the realme C31) is **not** executed inside cloud CI environments.
