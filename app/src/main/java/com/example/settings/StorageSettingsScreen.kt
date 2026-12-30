package com.example.settings

import android.os.Build
import androidx.compose.runtime.Composable
import com.example.core.MiraSettings

@Composable
internal fun StorageSettingsScreen(
    settings: MiraSettings,
    onOpenGooglePhotos: () -> Unit = {},
    onBack: () -> Unit,
) {
    val trashSupport = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        "System Trash & Restore enabled"
    } else {
        "Direct delete confirmation (Android 10-)"
    }
    SettingsDetailScaffold(title = "Storage & Trash", onBack = onBack) {
        item {
            SettingsSection("MEDIA LOCATIONS") {
                InfoSettingRow("Photo & Video Folder", settings.saveLocationFolder)
                SettingsDivider()
                InfoSettingRow("Documents Folder", settings.docSaveFolder)
                SettingsDivider()
                InfoSettingRow("Original Protection", "Originals never overwritten")
            }
        }
        item {
            SettingsSection("BACKUP") {
                CycleSettingRow(
                    title = "Google Photos Backup",
                    value = if (settings.googlePhotosAutoUpload && settings.googlePhotosAccountConnected) "Auto ON" else "Open",
                    onClick = onOpenGooglePhotos,
                )
            }
        }
        item {
            SettingsSection("TRASH & CACHE") {
                InfoSettingRow("Trash Support", trashSupport)
                SettingsDivider()
                InfoSettingRow("Thumbnail Cache", "Managed automatically by Coil")
                SettingsDivider()
                InfoSettingRow("Duplicate Scan Limit", "Bounded & 100% offline")
            }
        }
    }
}
