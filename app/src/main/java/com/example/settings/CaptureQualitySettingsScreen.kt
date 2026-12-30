package com.example.settings

import androidx.compose.runtime.Composable
import com.example.core.ImageFormatOption
import com.example.core.MiraSettings
import kotlin.math.roundToInt

@Composable
internal fun CaptureQualitySettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsDetailScaffold(title = "Capture & Quality", onBack = onBack) {
        item {
            SettingsSection("PHOTO OUTPUT") {
                CycleSettingRow("Image Format", settings.imageFormat.label) {
                    val all = ImageFormatOption.entries
                    onUpdate { it.copy(imageFormat = all[(all.indexOf(settings.imageFormat) + 1) % all.size]) }
                }
                SettingsDivider()
                SliderSettingRow("JPEG Quality", "${settings.jpegQuality}%", settings.jpegQuality.toFloat(), 60f..100f) { v ->
                    onUpdate { it.copy(jpegQuality = v.roundToInt()) }
                }
                SettingsDivider()
                ToggleSettingRow("High Quality Capture", "Highest sensor resolution & detail", settings.highQualityCapture) { v ->
                    onUpdate { it.copy(highQualityCapture = v) }
                }
                SettingsDivider()
                InfoSettingRow("Untouched Original Path", "Bypass JPEG recompression")
            }
        }
    }
}
