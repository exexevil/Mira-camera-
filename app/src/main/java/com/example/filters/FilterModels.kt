package com.example.filters

import androidx.compose.ui.graphics.Color

enum class FilterCategory(val label: String) {
    ALL("All"),
    FAVOURITES("Saved"),
    NATURAL("Natural"),
    WARM("Warm"),
    COOL("Cool"),
    FILM("Film"),
    CINEMATIC("Cinematic"),
    VINTAGE("Vintage"),
    SOFT("Soft"),
    BLACK_AND_WHITE("B&W"),
    PORTRAIT("Portrait"),
    ARTISTIC("Artistic"),
}

/**
 * Defines an optically tuned color look shared identically between
 * live viewfinder preview, thumbnail generation, photo capture, and the editor.
 */
data class MiraFilter(
    val id: String,
    val name: String,
    val category: FilterCategory,
    val defaultIntensity: Float = 0.85f,
    val badgeColor: Color = Color(0xFFF59E0B),
    val exposure: Float = 0f,       // -1f..1f
    val contrast: Float = 1f,       // 0.5f..1.8f
    val saturation: Float = 1f,     // 0f..2f
    val temperature: Float = 0f,    // -1f (cool) .. 1f (warm)
    val tint: Float = 0f,           // -1f (green) .. 1f (magenta)
    val fade: Float = 0f,           // 0f..0.45f black-level lift
    val redScale: Float = 1f,
    val greenScale: Float = 1f,
    val blueScale: Float = 1f,
    val redOffset: Float = 0f,      // -60..60
    val greenOffset: Float = 0f,
    val blueOffset: Float = 0f,
    val vignette: Float = 0f,       // 0f..0.75f
    val grain: Float = 0f,          // 0f..0.4f
    val monochrome: Boolean = false,
    val sepiaAmount: Float = 0f,    // 0f..1f
)
