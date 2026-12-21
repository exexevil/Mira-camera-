package com.example.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ImageFormatOption
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraAmberContainer
import com.example.ui.theme.MiraGlassBorder
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraOpticalSlider
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import java.util.Locale
import kotlin.math.roundToInt

private enum class ProControlTab(val label: String) {
    EV("EV"),
    ISO("ISO"),
    SHUTTER("SS"),
    WB("WB"),
    FOCUS("MF"),
    FORMAT("FMT"),
}

@Composable
fun CameraProPanel(
    state: CameraUiState,
    onEvChange: (Int) -> Unit,
    onIsoChange: (Int?) -> Unit,
    onShutterChange: (Long?) -> Unit,
    onWbChange: (WhiteBalancePreset) -> Unit,
    onFocusChange: (Float?) -> Unit,
    onFormatChange: (ImageFormatOption) -> Unit,
    onToggleAeLock: () -> Unit,
    onToggleAfLock: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val caps = state.capabilities
    var selectedTab by remember { mutableStateOf(ProControlTab.EV) }

    MiraGlassPanel(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = RoundedCornerShape(20.dp),
        backgroundColor = MiraGlassDark,
        borderColor = MiraGlassBorder,
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Parameter tabs with live hardware readouts
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProMetricChip(
                    label = "EV",
                    value = String.format(Locale.US, "%+.1f", state.evIndex * caps.evStep),
                    selected = selectedTab == ProControlTab.EV,
                    supported = caps.evRange != null,
                    onClick = { selectedTab = ProControlTab.EV },
                )
                ProMetricChip(
                    label = "ISO",
                    value = state.manualIso?.toString() ?: "AUTO",
                    selected = selectedTab == ProControlTab.ISO,
                    supported = caps.supportsManualSensor,
                    onClick = { selectedTab = ProControlTab.ISO },
                )
                ProMetricChip(
                    label = "SS",
                    value = state.manualShutterNs?.let { CameraCapabilityInspector.formatShutterSpeed(it) } ?: "AUTO",
                    selected = selectedTab == ProControlTab.SHUTTER,
                    supported = caps.supportsManualSensor,
                    onClick = { selectedTab = ProControlTab.SHUTTER },
                )
                ProMetricChip(
                    label = "WB",
                    value = state.wbPreset.label,
                    selected = selectedTab == ProControlTab.WB,
                    supported = caps.availableWbModes.size > 1,
                    onClick = { selectedTab = ProControlTab.WB },
                )
                ProMetricChip(
                    label = "MF",
                    value = state.manualFocusDistance?.let {
                        String.format(Locale.US, "%.1fD", it)
                    } ?: "AF",
                    selected = selectedTab == ProControlTab.FOCUS,
                    supported = caps.supportsManualFocus,
                    onClick = { selectedTab = ProControlTab.FOCUS },
                )
                ProMetricChip(
                    label = "FMT",
                    value = state.imageFormat.label,
                    selected = selectedTab == ProControlTab.FORMAT,
                    supported = true,
                    onClick = { selectedTab = ProControlTab.FORMAT },
                )
            }

            Spacer(Modifier.height(10.dp))

            // Active dial control
            when (selectedTab) {
                ProControlTab.EV -> {
                    val range = caps.evRange
                    if (range == null) {
                        UnsupportedControlNote("Exposure compensation is unavailable on this lens.")
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "EV",
                                style = MaterialTheme.typography.labelMedium,
                                color = MiraAmberBright,
                                modifier = Modifier.width(34.dp),
                            )
                            MiraOpticalSlider(
                                value = state.evIndex.toFloat(),
                                onValueChange = { onEvChange(it.roundToInt()) },
                                valueRange = range.lower.toFloat()..range.upper.toFloat(),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pro_ev_slider"),
                            )
                            Text(
                                text = String.format(Locale.US, "%+.1f", state.evIndex * caps.evStep),
                                style = MaterialTheme.typography.labelMedium,
                                color = MiraTextPrimary,
                                modifier = Modifier.width(46.dp),
                            )
                        }
                    }
                }
                ProControlTab.ISO -> {
                    val range = caps.isoRange
                    if (!caps.supportsManualSensor || range == null) {
                        UnsupportedControlNote("Manual ISO is not exposed by this camera hardware (${caps.hardwareLevelLabel}).")
                    } else {
                        val current = (state.manualIso ?: range.lower).toFloat()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AutoChip(active = state.manualIso == null) { onIsoChange(null) }
                            Spacer(Modifier.width(8.dp))
                            MiraOpticalSlider(
                                value = current,
                                onValueChange = { onIsoChange(it.roundToInt()) },
                                valueRange = range.lower.toFloat()..range.upper.coerceAtMost(6400).toFloat(),
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = state.manualIso?.toString() ?: "AUTO",
                                style = MaterialTheme.typography.labelMedium,
                                color = MiraAmberBright,
                                modifier = Modifier.width(46.dp),
                            )
                        }
                    }
                }
                ProControlTab.SHUTTER -> {
                    val range = caps.exposureTimeRangeNs
                    if (!caps.supportsManualSensor || range == null) {
                        UnsupportedControlNote("Manual shutter speed requires full Camera2 sensor access.")
                    } else {
                        val presets = remember(range) {
                            listOf(
                                1_000_000_000L / 2000,
                                1_000_000_000L / 1000,
                                1_000_000_000L / 500,
                                1_000_000_000L / 250,
                                1_000_000_000L / 125,
                                1_000_000_000L / 60,
                                1_000_000_000L / 30,
                                1_000_000_000L / 15,
                                1_000_000_000L / 4,
                                1_000_000_000L,
                            ).filter { it in range.lower..range.upper }
                                .ifEmpty { listOf(range.lower, range.upper) }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AutoChip(active = state.manualShutterNs == null) { onShutterChange(null) }
                            presets.forEach { ns ->
                                SelectableChip(
                                    label = CameraCapabilityInspector.formatShutterSpeed(ns),
                                    selected = state.manualShutterNs == ns,
                                ) { onShutterChange(ns) }
                            }
                        }
                    }
                }
                ProControlTab.WB -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        caps.availableWbModes.forEach { preset ->
                            SelectableChip(
                                label = preset.label,
                                selected = state.wbPreset == preset,
                            ) { onWbChange(preset) }
                        }
                    }
                }
                ProControlTab.FOCUS -> {
                    if (!caps.supportsManualFocus) {
                        UnsupportedControlNote("Manual focus distance is unavailable on this fixed/limited lens.")
                    } else {
                        val current = state.manualFocusDistance ?: 0f
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AutoChip(active = state.manualFocusDistance == null) { onFocusChange(null) }
                            Spacer(Modifier.width(8.dp))
                            MiraOpticalSlider(
                                value = current,
                                onValueChange = { onFocusChange(it) },
                                valueRange = 0f..caps.minFocusDistance,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (state.manualFocusDistance == null) "AF" else String.format(Locale.US, "%.1f", current),
                                style = MaterialTheme.typography.labelMedium,
                                color = MiraAmberBright,
                                modifier = Modifier.width(38.dp),
                            )
                        }
                    }
                }
                ProControlTab.FORMAT -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ImageFormatOption.entries.forEach { fmt ->
                            val supported = when (fmt) {
                                ImageFormatOption.RAW_JPEG -> caps.supportsRaw
                                ImageFormatOption.HEIF -> caps.supportsHeif
                                else -> true
                            }
                            SelectableChip(
                                label = if (supported) fmt.label else "${fmt.label} (N/A)",
                                selected = state.imageFormat == fmt,
                                enabled = supported,
                            ) { onFormatChange(fmt) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Footer utility row: AE Lock / AF Lock / Hardware badge / Reset
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SelectableChip("AE-L", state.aeLocked) { onToggleAeLock() }
                SelectableChip("AF-L", state.afLocked) { onToggleAfLock() }
                Spacer(Modifier.weight(1f))
                Text(
                    text = caps.hardwareLevelLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MiraTextMuted,
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onReset)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "RESET",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MiraAmberBright,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProMetricChip(
    label: String,
    value: String,
    selected: Boolean,
    supported: Boolean,
    onClick: () -> Unit,
) {
    val bg = when {
        selected -> MiraAmberContainer
        else -> MiraGlassDark
    }
    val border = when {
        selected -> MiraAmber
        !supported -> MiraGlassBorderSubtle.copy(alpha = 0.25f)
        else -> MiraGlassBorderSubtle
    }
    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(bg, RoundedCornerShape(10.dp))
            .border(0.75.dp, border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MiraAmberBright else MiraTextMuted,
        )
        Text(
            text = if (supported) value else "—",
            style = MaterialTheme.typography.labelMedium,
            color = if (supported) MiraTextPrimary else MiraTextMuted,
        )
    }
}

@Composable
private fun AutoChip(active: Boolean, onClick: () -> Unit) {
    SelectableChip(label = "AUTO", selected = active, onClick = onClick)
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(if (selected) MiraAmber.copy(alpha = 0.22f) else MiraGlassDark, shape)
            .border(
                0.75.dp,
                if (selected) MiraAmber else MiraGlassBorderSubtle,
                shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                !enabled -> MiraTextMuted.copy(alpha = 0.5f)
                selected -> MiraAmberBright
                else -> MiraTextSecondary
            },
        )
    }
}

@Composable
private fun UnsupportedControlNote(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MiraTextSecondary,
        )
    }
}
