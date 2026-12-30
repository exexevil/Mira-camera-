package com.example.settings

import androidx.compose.runtime.Composable
import com.example.core.MiraSettings
import com.example.documents.DocFilter
import com.example.documents.PdfPageSize

@Composable
internal fun DocumentsSettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsDetailScaffold(title = "Document Scanner & PDF", onBack = onBack) {
        item {
            SettingsSection("SCANNING & EXPORT") {
                ToggleSettingRow("Page Edge Detection", "Highlight detected paper borders live", settings.docPageDetection) { v ->
                    onUpdate { it.copy(docPageDetection = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Auto-Capture Steady Page", "Capture automatically once corners stabilize", settings.docAutoCapture) { v ->
                    onUpdate { it.copy(docAutoCapture = v) }
                }
                SettingsDivider()
                CycleSettingRow("Default Scan Filter", DocFilter.fromId(settings.docDefaultFilter).label) {
                    val all = DocFilter.entries
                    val curr = DocFilter.fromId(settings.docDefaultFilter)
                    val next = all[(all.indexOf(curr) + 1) % all.size]
                    onUpdate { it.copy(docDefaultFilter = next.id) }
                }
                SettingsDivider()
                CycleSettingRow("PDF Page Size", PdfPageSize.fromId(settings.docPdfPageSize).label) {
                    val all = PdfPageSize.entries
                    val curr = PdfPageSize.fromId(settings.docPdfPageSize)
                    val next = all[(all.indexOf(curr) + 1) % all.size]
                    onUpdate { it.copy(docPdfPageSize = next.id) }
                }
                SettingsDivider()
                InfoSettingRow("Save Folder", settings.docSaveFolder)
                SettingsDivider()
                InfoSettingRow("Offline OCR Script", "Latin only (Bengali not bundled)")
            }
        }
    }
}
