package com.example.settings

import androidx.compose.runtime.Composable
import com.example.core.MiraSettings
import kotlin.math.roundToInt

@Composable
internal fun EditorSettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsDetailScaffold(title = "Editor", onBack = onBack) {
        item {
            SettingsSection("NON-DESTRUCTIVE EXPORT") {
                SliderSettingRow(
                    title = "Editor Export Scale",
                    valueLabel = "${settings.editorDefaultExportScale}%",
                    value = settings.editorDefaultExportScale.toFloat(),
                    range = 25f..100f,
                ) { v ->
                    onUpdate { it.copy(editorDefaultExportScale = v.roundToInt()) }
                }
                SettingsDivider()
                InfoSettingRow("Original Preservation", "Always saved as copy")
            }
        }
    }
}
