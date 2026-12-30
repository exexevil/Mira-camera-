package com.example.settings

import androidx.compose.runtime.Composable
import com.example.core.AspectRatioOption
import com.example.core.MiraSettings

@Composable
internal fun CameraSettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsDetailScaffold(title = "Camera", onBack = onBack) {
        item {
            SettingsSection("FRAME & CAPTURE") {
                CycleSettingRow("Aspect Ratio", settings.aspectRatio.label) {
                    val all = AspectRatioOption.entries
                    onUpdate { it.copy(aspectRatio = all[(all.indexOf(settings.aspectRatio) + 1) % all.size]) }
                }
                SettingsDivider()
                CycleSettingRow("Default Timer", if (settings.timerSeconds == 0) "Off" else "${settings.timerSeconds}s") {
                    val opts = listOf(0, 3, 5, 10)
                    onUpdate { it.copy(timerSeconds = opts[(opts.indexOf(settings.timerSeconds) + 1) % opts.size]) }
                }
                SettingsDivider()
                ToggleSettingRow("Mirror Front Camera", "Save selfies matching the preview", settings.mirrorFrontCamera) { v ->
                    onUpdate { it.copy(mirrorFrontCamera = v) }
                }
                SettingsDivider()
                InfoSettingRow("Save Folder", settings.saveLocationFolder)
            }
        }
    }
}
