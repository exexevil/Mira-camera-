package com.example.camera

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.filters.FilterCategory
import com.example.filters.FilterProcessor
import com.example.filters.MiraFilter
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraGlassBorder
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraOpticalSlider
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import kotlin.math.roundToInt

@Composable
fun CameraFilterStrip(
    filters: List<MiraFilter>,
    selectedCategory: FilterCategory,
    selectedFilter: MiraFilter,
    intensity: Float,
    favouriteIds: Set<String>,
    referenceBitmap: Bitmap?,
    onCategorySelected: (FilterCategory) -> Unit,
    onFilterSelected: (MiraFilter) -> Unit,
    onIntensityChanged: (Float) -> Unit,
    onToggleFavourite: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fallbackRef = remember { FilterProcessor.createStudioReferenceBitmap(136).asImageBitmap() }
    val thumbImage = remember(referenceBitmap) {
        referenceBitmap?.asImageBitmap() ?: fallbackRef
    }
    val listState = rememberLazyListState()
    val fling = rememberSnapFlingBehavior(lazyListState = listState)

    LaunchedEffect(selectedFilter.id, selectedCategory) {
        val idx = filters.indexOfFirst { it.id == selectedFilter.id }
        if (idx >= 0) {
            listState.animateScrollToItem(idx)
        }
    }

    MiraGlassPanel(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = RoundedCornerShape(22.dp),
        backgroundColor = MiraGlassDark,
        borderColor = MiraGlassBorder,
        contentPadding = PaddingValues(vertical = 10.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Category pills
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(FilterCategory.entries, key = { it.name }) { category ->
                    val isSelected = category == selectedCategory
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isSelected) MiraAmber.copy(alpha = 0.24f) else MiraGlassDark,
                                RoundedCornerShape(50),
                            )
                            .border(
                                0.75.dp,
                                if (isSelected) MiraAmber else MiraGlassBorderSubtle,
                                RoundedCornerShape(50),
                            )
                            .clickable { onCategorySelected(category) }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = category.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) MiraAmberBright else MiraTextSecondary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Finger-following horizontal filter carousel with genuine ColorFilter previews
            LazyRow(
                state = listState,
                flingBehavior = fling,
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("filter_carousel"),
            ) {
                items(filters, key = { it.id }) { filter ->
                    val isSelected = filter.id == selectedFilter.id
                    val isFav = favouriteIds.contains(filter.id)
                    val borderColor by animateColorAsState(
                        targetValue = if (isSelected) MiraAmberBright else MiraGlassBorderSubtle,
                        label = "filter_border",
                    )
                    val composeColorFilter = remember(filter.id) {
                        FilterProcessor.toComposeColorFilter(filter, filter.defaultIntensity)
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(66.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onFilterSelected(filter) },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (isSelected) 2.dp else 0.75.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(12.dp),
                                ),
                        ) {
                            Image(
                                bitmap = thumbImage,
                                contentDescription = filter.name,
                                contentScale = ContentScale.Crop,
                                colorFilter = composeColorFilter,
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (isFav) {
                                Icon(
                                    imageVector = Icons.Filled.Favorite,
                                    contentDescription = "Favourite filter",
                                    tint = MiraAmberBright,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(12.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = filter.name,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isSelected) MiraAmberBright else MiraTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Intensity slider + favourite action for selected filter
            if (selectedFilter.id != "natural_pure") {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${(intensity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MiraAmberBright,
                        modifier = Modifier.width(38.dp),
                    )
                    MiraOpticalSlider(
                        value = intensity,
                        onValueChange = onIntensityChanged,
                        valueRange = 0f..1f,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("filter_intensity_slider"),
                    )
                    val isFav = favouriteIds.contains(selectedFilter.id)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { onToggleFavourite(selectedFilter.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (isFav) "Remove favourite" else "Favourite filter",
                            tint = if (isFav) MiraAmberBright else MiraTextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
