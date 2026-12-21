# Build and Installation Guide — MIRA Camera

## Download the Debug APK from GitHub Actions

1. Open your repository on **GitHub**.
2. Click the **Actions** tab near the top.
3. Select the **MIRA Camera Debug APK** workflow from the left sidebar.
4. Click the latest successful (green checkmark) workflow run.
5. Scroll down to the **Artifacts** section.
6. Click **`MIRA-Camera-Debug-APK-<run_number>`** to download the archive.
7. Unzip the downloaded file to find:
   - The installable Debug `.apk` file (e.g., `app-debug.apk`)
   - `BUILD_INFO.txt` with version, commit SHA, branch, run number, and UTC timestamp

## Installing on Android

1. Copy the `.apk` file to your Android 8.0+ phone (or download it directly on the phone).
2. Open your **Files** app and tap the `.apk`.
3. If prompted, tap **Settings** → enable **Allow from this source** for your file manager or browser.
4. Tap **Install**, wait for completion, and open **MIRA Camera**.

## Triggering a Manual Build

- Go to **Actions → MIRA Camera Debug APK → Run workflow** and click **Run workflow**.

## Building Locally

Requirements: JDK 21 and Android SDK (API 37).

```bash
chmod +x gradlew
./gradlew --no-daemon testDebugUnitTest lintDebug :app:assembleDebug
```

The Debug APK will be generated at:
`app/build/outputs/apk/debug/app-debug.apk`

## Privacy & Verification Notes

- Face detection runs offline using the bundled ML Kit model (`com.google.mlkit:face-detection:16.1.7`).
- Optional **Save Photo Location** defaults **OFF**, uses foreground-only Android `LocationManager`, and stores coordinates solely inside local photo EXIF metadata.
- Automated checks run unit tests, Robolectric tests, Android Lint, and APK assembly; physical-device testing is not performed by CI.
