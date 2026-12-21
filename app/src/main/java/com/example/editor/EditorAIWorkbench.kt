package com.example.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.ai.AIAnalysisResult
import com.example.ai.BlurPreset
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraOpticalSlider
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import java.util.Locale

/**
 * Dedicated on-device MIRA Smart AI workbench panel inside the non-destructive Photo Editor.
 */
@Composable
fun EditorAiWorkbenchPanel(
    analysis: AIAnalysisResult?,
    isAnalyzing: Boolean,
    recipe: EditRecipe,
    onAutoEnhance: () -> Unit,
    onAutoLight: () -> Unit,
    onPortrait: () -> Unit,
    onBlemish: () -> Unit,
    onBlurPreset: (BlurPreset) -> Unit,
    onNature: () -> Unit,
    onArchitecture: () -> Unit,
    onPet: () -> Unit,
    onLowLight: () -> Unit,
    onSelectFace: (Int) -> Unit,
    onUpdateSlider: ((EditRecipe) -> EditRecipe) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Honest on-device analysis status badge row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (isAnalyzing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = MiraAmberBright,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Analyzing photo offline...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MiraTextSecondary,
                    )
                }
            } else if (analysis != null) {
                val facePart = if (analysis.faces.isNotEmpty()) " • ${analysis.faces.size} face${if (analysis.faces.size > 1) "s" else ""}" else ""
                Text(
                    text = "${analysis.sceneType.label}$facePart • ${analysis.inferenceMs} ms",
                    style = MaterialTheme.typography.labelMedium,
                    color = MiraAmberBright,
                )
                Text(
                    text = if (analysis.hasUsableMask) "Mask ready" else analysis.blurSkipReason ?: "No blur mask",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiraTextMuted,
                )
            } else {
                Text(
                    text = "Offline AI ready",
                    style = MaterialTheme.typography.labelMedium,
                    color = MiraTextSecondary,
                )
            }
        }

        // One-tap AI Quick Actions row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AiActionChip("AI Enhance", recipe.aiAutoEnhance > 0.05f, onAutoEnhance)
            AiActionChip("Auto Light", recipe.aiAutoLight > 0.05f, onAutoLight)
            AiActionChip("Portrait", recipe.aiPortraitEnhance > 0.05f, onPortrait)
            AiActionChip("Blemish", recipe.aiBlemishCleanup > 0.05f, onBlemish)
            AiActionChip("Nature", recipe.aiNatureEnhance > 0.05f, onNature)
            AiActionChip("Arch", recipe.aiArchitectureEnhance > 0.05f, onArchitecture)
            AiActionChip("Pet/Obj", recipe.aiPetEnhance > 0.05f, onPet)
            AiActionChip("Low-Light", recipe.aiLowLightRecovery > 0.05f, onLowLight)
        }

        // Group portrait per-face selector when multiple faces are present
        if (analysis != null && analysis.faces.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Target:", style = MaterialTheme.typography.labelSmall, color = MiraTextMuted)
                AiActionChip("All Faces", recipe.aiSelectedFaceIndex < 0) { onSelectFace(-1) }
                analysis.faces.forEach { face ->
                    AiActionChip("Face ${face.index + 1}", recipe.aiSelectedFaceIndex == face.index) {
                        onSelectFace(face.index)
                    }
                }
            }
        }

        // Background Blur Presets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Blur:", style = MaterialTheme.typography.labelSmall, color = MiraTextMuted)
            BlurPreset.entries.forEach { preset ->
                AiActionChip(preset.label, recipe.aiBlurPreset == preset) { onBlurPreset(preset) }
            }
        }

        // Adjustable sliders
        AiSliderRow("AI Enhance", recipe.aiAutoEnhance) { v -> onUpdateSlider { it.copy(aiAutoEnhance = v) } }
        AiSliderRow("Auto Light", recipe.aiAutoLight) { v -> onUpdateSlider { it.copy(aiAutoLight = v) } }
        if (analysis?.hasFaces == true || recipe.aiPortraitEnhance > 0.01f) {
            AiSliderRow("Portrait", recipe.aiPortraitEnhance) { v -> onUpdateSlider { it.copy(aiPortraitEnhance = v) } }
            AiSliderRow("Blemish", recipe.aiBlemishCleanup) { v -> onUpdateSlider { it.copy(aiBlemishCleanup = v) } }
            if (recipe.aiBlemishCleanup > 0.01f) {
                AiSliderRow("Keep Marks", recipe.aiPreserveMarks) { v -> onUpdateSlider { it.copy(aiPreserveMarks = v) } }
            }
        }
        if (recipe.aiBlurPreset != BlurPreset.OFF) {
            AiSliderRow("Blur Depth", recipe.aiBlurIntensity) { v -> onUpdateSlider { it.copy(aiBlurIntensity = v) } }
        }
        AiSliderRow("Nature", recipe.aiNatureEnhance) { v -> onUpdateSlider { it.copy(aiNatureEnhance = v) } }
        AiSliderRow("Architecture", recipe.aiArchitectureEnhance) { v -> onUpdateSlider { it.copy(aiArchitectureEnhance = v) } }
        AiSliderRow("Pet / Object", recipe.aiPetEnhance) { v -> onUpdateSlider { it.copy(aiPetEnhance = v) } }
        AiSliderRow("Low-Light", recipe.aiLowLightRecovery) { v -> onUpdateSlider { it.copy(aiLowLightRecovery = v) } }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun AiActionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(if (selected) MiraAmber.copy(alpha = 0.24f) else MiraCardSurface)
            .border(
                width = 0.75.dp,
                color = if (selected) MiraAmberBright else MiraGlassBorderSubtle,
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MiraAmberBright else MiraTextPrimary,
        )
    }
}

@Composable
private fun AiSliderRow(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MiraTextSecondary,
            modifier = Modifier.width(82.dp),
            maxLines = 1,
        )
        MiraOpticalSlider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = String.format(Locale.US, "%d%%", (value * 100f).toInt()),
            style = MaterialTheme.typography.labelSmall,
            color = MiraAmberBright,
            modifier = Modifier.width(44.dp),
        )
    }
}
