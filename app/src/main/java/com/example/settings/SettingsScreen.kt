package com.example.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassIconButton
import com.example.ui.theme.MiraGraphite
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import com.example.ui.theme.MiraMotion
import java.util.Locale

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var activeCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val openCategory = activeCategory
    if (openCategory != null) {
        val backToHub = { activeCategory = null }
        when (openCategory) {
            SettingsCategory.CAMERA -> CameraSettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.CAPTURE_QUALITY -> CaptureQualitySettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.PRO_TOOLS -> ProToolsSettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.SMART_AI -> AISettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.PERFORMANCE -> PerformanceSettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.GALLERY -> GallerySettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.EDITOR -> EditorSettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.DOCUMENTS -> DocumentsSettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.FILTERS -> FilterSettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.GESTURES -> GestureSettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.PRIVACY -> PrivacySettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.GOOGLE_PHOTOS -> GooglePhotosBackupSettingsScreen(settings, viewModel::update, backToHub)
            SettingsCategory.STORAGE -> StorageSettingsScreen(
                settings = settings,
                onOpenGooglePhotos = { activeCategory = SettingsCategory.GOOGLE_PHOTOS },
                onBack = backToHub,
            )
            SettingsCategory.DIAGNOSTICS -> DiagnosticsSettingsScreen(backToHub)
        }
        return
    }

    BackHandler(onBack = onBack)

    val filteredCategories = remember(searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            SettingsCategory.entries
        } else {
            SettingsCategory.entries.filter {
                it.title.lowercase(Locale.US).contains(q) ||
                    it.subtitle.lowercase(Locale.US).contains(q) ||
                    it.keywords.lowercase(Locale.US).contains(q)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraGraphite)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiraGlassIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tag = "settings_back_button",
                onClick = onBack,
            )
            Spacer(Modifier.width(10.dp))
            Text("Settings", style = MaterialTheme.typography.headlineSmall, color = MiraTextPrimary)
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            singleLine = true,
            placeholder = { Text("Search settings…", color = MiraTextMuted) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = MiraTextSecondary) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = MiraTextSecondary)
                    }
                }
            },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MiraAmberBright,
                unfocusedBorderColor = MiraGlassBorderSubtle,
                focusedContainerColor = MiraCardSurface,
                unfocusedContainerColor = MiraCardSurface,
                focusedTextColor = MiraTextPrimary,
                unfocusedTextColor = MiraTextPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .testTag("settings_search_input"),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(filteredCategories, key = { it.name }) { cat ->
                Box(
                    modifier = Modifier.animateItem(
                        fadeInSpec = MiraMotion.itemFadeIn,
                        fadeOutSpec = MiraMotion.itemFadeOut,
                        placementSpec = MiraMotion.itemPlacement,
                    )
                ) {
                    SettingsCategoryCard(
                        category = cat,
                        onClick = { activeCategory = cat },
                    )
                }
            }
            if (filteredCategories.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No matching settings for \"$searchQuery\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MiraTextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    category: SettingsCategory,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MiraCardSurface)
            .border(0.75.dp, MiraGlassBorderSubtle, RoundedCornerShape(18.dp))
            .testTag("settings_cat_${category.name.lowercase(Locale.US)}")
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MiraAmber.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = MiraAmberBright,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(category.title, style = MaterialTheme.typography.titleSmall, color = MiraTextPrimary)
            Text(category.subtitle, style = MaterialTheme.typography.bodySmall, color = MiraTextSecondary, maxLines = 1)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MiraTextMuted,
        )
    }
}
