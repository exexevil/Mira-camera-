package com.example.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.core.LocationHelper
import com.example.core.MiraSettings
import com.example.core.PermissionsHelper

@Composable
internal fun PrivacySettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var permissionRefreshTick by remember { mutableIntStateOf(0) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionRefreshTick++
        val granted = results.values.any { it }
        onUpdate { it.copy(savePhotoLocation = granted) }
    }

    val locationStatus = remember(settings.savePhotoLocation, permissionRefreshTick) {
        LocationHelper.inspectStatus(context, settings.savePhotoLocation)
    }

    SettingsDetailScaffold(title = "Privacy & Metadata", onBack = onBack) {
        item {
            SettingsSection("METADATA & LOCATION") {
                ToggleSettingRow(
                    title = "Save Photo Location",
                    subtitle = "Foreground-only GPS stored inside local EXIF tags. Shared only if you choose to upload or export.",
                    checked = settings.savePhotoLocation,
                ) { enable ->
                    if (!enable) {
                        onUpdate { it.copy(savePhotoLocation = false) }
                    } else if (PermissionsHelper.hasLocationPermission(context)) {
                        permissionRefreshTick++
                        onUpdate { it.copy(savePhotoLocation = true) }
                    } else {
                        locationPermissionLauncher.launch(PermissionsHelper.requiredLocationPermissions())
                    }
                }
                SettingsDivider()
                InfoSettingRow("Location Status", locationStatus.label)
                SettingsDivider()
                ToggleSettingRow("Preserve EXIF Metadata", "Keep capture date, time, camera, and ISO tags", settings.preserveExif) { v ->
                    onUpdate { it.copy(preserveExif = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Strip Location on Export", "Remove GPS tags when saving edited copies", settings.stripLocationOnExport) { v ->
                    onUpdate { it.copy(stripLocationOnExport = v) }
                }
                SettingsDivider()
                InfoSettingRow(
                    "Cloud Uploads",
                    if (settings.googlePhotosAutoUpload && settings.googlePhotosAccountConnected) {
                        "Opt-in Direct Upload ON"
                    } else {
                        "Off by default (opt-in)"
                    },
                )
            }
        }
    }
}
