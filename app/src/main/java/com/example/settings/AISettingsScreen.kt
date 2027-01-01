package com.example.settings

import androidx.compose.runtime.Composable
import com.example.ai.AIStrengthMode
import com.example.ai.BlurPreset
import com.example.core.MiraSettings

@Composable
internal fun AISettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsDetailScaffold(title = "Smart AI (On-Device)", onBack = onBack) {
        item {
            SettingsSection("VERSION WORKFLOW") {
                CycleSettingRow("Manual AI Strength", settings.aiMasterMode.label) {
                    val all = AIStrengthMode.entries
                    onUpdate { it.copy(aiMasterMode = all[(all.indexOf(settings.aiMasterMode) + 1) % all.size]) }
                }
                SettingsDivider()
                ToggleSettingRow(
                    title = "Automatically use AI edits as Final",
                    subtitle = "Applied only after you press Run AI on a MIRA capture in Gallery; the Original is always kept intact.",
                    checked = settings.autoUseAiAsFinal,
                ) { v ->
                    onUpdate { it.copy(autoUseAiAsFinal = v) }
                }
            }
        }
        item {
            SettingsSection("ENHANCEMENT MODULES") {
                ToggleSettingRow("Scene Recognition", "Hybrid ML + photometric scene classification", settings.aiSceneRecognition) { v ->
                    onUpdate { it.copy(aiSceneRecognition = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Auto Lighting", "Balanced single-frame exposure, shadows & WB", settings.aiAutoLighting) { v ->
                    onUpdate { it.copy(aiAutoLighting = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Face-Aware Enhancement", "Natural portrait lighting & tone evening", settings.aiFaceEnhancement) { v ->
                    onUpdate { it.copy(aiFaceEnhancement = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Natural Blemish Cleanup", "Optional texture- & freckle-safe spot cleanup", settings.aiBlemishCleanup) { v ->
                    onUpdate { it.copy(aiBlemishCleanup = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Smart Background Blur", "Auto bokeh when a clear subject is detected", settings.aiSmartBackgroundBlur) { v ->
                    onUpdate { it.copy(aiSmartBackgroundBlur = v) }
                }
                SettingsDivider()
                CycleSettingRow("Blur Preset", settings.aiBlurPreset.label) {
                    val all = BlurPreset.entries
                    onUpdate { it.copy(aiBlurPreset = all[(all.indexOf(settings.aiBlurPreset) + 1) % all.size]) }
                }
                SettingsDivider()
                ToggleSettingRow("Nature Enhancement", "Balanced foliage, sky depth & haze control", settings.aiNatureEnhancement) { v ->
                    onUpdate { it.copy(aiNatureEnhancement = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Architecture Enhancement", "Realistic tones & crisp detail", settings.aiArchitectureEnhancement) { v ->
                    onUpdate { it.copy(aiArchitectureEnhancement = v) }
                }
                SettingsDivider()
                ToggleSettingRow(
                    "Low-Light Recovery (Manual Only)",
                    "Never runs automatically. Apply it explicitly with the Low-Light action in MIRA Editor.",
                    settings.aiLowLightEnhancement,
                ) { v ->
                    onUpdate { it.copy(aiLowLightEnhancement = v) }
                }
            }
        }
    }
}
