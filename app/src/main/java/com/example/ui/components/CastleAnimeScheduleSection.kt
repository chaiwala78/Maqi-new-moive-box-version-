package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.castle.CastleCatalogBridge
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily

/**
 * Interactive day-tabbed "Anime Updated Schedule" section backed by Castle's native
 * `film-api/v2.1.1/category/home2` (`locationId=1069`, `type=14`, `contentsMap`) feed.
 */
@Composable
fun CastleAnimeScheduleSection(
    title: String,
    scheduleDays: List<CastleCatalogBridge.CastleScheduleDay>,
    onAnimeClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (scheduleDays.isEmpty()) return

    val accent = LocalThemeColor.current
    var selectedDayLabel by rememberSaveable(scheduleDays.map { it.dayLabel }) {
        mutableStateOf(scheduleDays.first().dayLabel)
    }
    val activeDay = scheduleDays.firstOrNull { it.dayLabel == selectedDayLabel } ?: scheduleDays.first()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("castle_anime_schedule_section")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DateRange,
                    contentDescription = "Anime update schedule",
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title.ifBlank { "Anime Updated Schedule" },
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "${activeDay.items.size} updates",
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                fontSize = 12.sp,
                fontFamily = MazzardFontFamily
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("castle_schedule_day_tabs")
        ) {
            items(scheduleDays, key = { it.dayLabel }) { day ->
                val isSelected = day.dayLabel == activeDay.dayLabel
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) accent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    label = "schedule_day_bg"
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    label = "schedule_day_text"
                )

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(20.dp))
                        .background(bgColor)
                        .clickable { selectedDayLabel = day.dayLabel }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("castle_schedule_day_${day.dayLabel.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = day.dayLabel,
                        color = textColor,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("castle_schedule_cards_row")
        ) {
            items(activeDay.items, key = { "${activeDay.dayLabel}_${it.anime.id}" }) { entry ->
                CastleSchedulePosterCard(
                    entry = entry,
                    accent = accent,
                    onClick = { onAnimeClick(entry.anime.id) }
                )
            }
        }
    }
}

@Composable
private fun CastleSchedulePosterCard(
    entry: CastleCatalogBridge.CastleScheduleItem,
    accent: Color,
    onClick: () -> Unit
) {
    val langBadge = remember(entry.languages) {
        when {
            entry.languages.size > 1 -> "MULTI"
            entry.languages.isNotEmpty() -> entry.languages.first().uppercase().take(8)
            else -> ""
        }
    }
    val subLine = remember(entry.seasonLabel, entry.updatedEpisode) {
        when {
            entry.updatedEpisode > 0 -> "Updated Ep ${entry.updatedEpisode}"
            entry.seasonLabel.isNotBlank() -> entry.seasonLabel
            else -> "New Update"
        }
    }

    Column(
        modifier = Modifier
            .width(122.dp)
            .clickable(onClick = onClick)
            .testTag("castle_schedule_item_${entry.anime.id}")
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = entry.anime.coverImage.displayImage,
                    contentDescription = entry.anime.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                )
                if (langBadge.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = 0.92f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = langBadge,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1
                        )
                    }
                }
                if (entry.seasonLabel.isNotBlank()) {
                    Text(
                        text = entry.seasonLabel,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 7.dp, vertical = 6.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = entry.anime.displayTitle,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = MazzardFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subLine,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            fontSize = 11.sp,
            fontFamily = MazzardFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
