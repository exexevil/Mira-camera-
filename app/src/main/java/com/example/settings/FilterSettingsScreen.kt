package com.example.settings

import androidx.compose.runtime.Composable
import com.example.core.MiraSettings
import com.example.filters.MiraFilterCatalog
import kotlin.math.roundToInt

@Composable
internal fun FilterSettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsDetailScaffold(title = "Filters", onBack = onBack) {
        item {
            SettingsSection("DEFAULT LOOK") {
                val active = MiraFilterCatalog.byId(settings.defaultFilterId)
                CycleSettingRow("Default Filter", active.name) {
                    val list = MiraFilterCatalog.presets
                    val idx = list.indexOfFirst { it.id == settings.defaultFilterId }.coerceAtLeast(0)
                    onUpdate { it.copy(defaultFilterId = list[(idx + 1) % list.size].id) }
                }
                SettingsDivider()
                SliderSettingRow(
                    title = "Default Intensity",
                    valueLabel = "${(settings.defaultFilterIntensity * 100).roundToInt()}%",
                    value = settings.defaultFilterIntensity,
                    range = 0f..1f,
                ) { v ->
                    onUpdate { it.copy(defaultFilterIntensity = v) }
                }
            }
        }
    }
}
