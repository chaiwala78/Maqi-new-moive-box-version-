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
                        .clip(RoundedCornerShape(16.dp))
                        .background(bgColor)
                        .clickable { selectedDayLabel = day.dayLabel }
                        .padding(horizontal = 13.dp, vertical = 6.dp)
                        .testTag("castle_schedule_day_${day.dayLabel.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = day.dayLabel,
                        color = textColor,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
            entry.updatedEpisode > 0 -> "Ep ${entry.updatedEpisode} updated"
            entry.seasonLabel.isNotBlank() -> entry.seasonLabel
            else -> "New update"
        }
    }

    Surface(
        modifier = Modifier
            .width(220.dp)
            .height(84.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("castle_schedule_item_${entry.anime.id}"),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF14151D),
        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(60.dp)
                    .fillMaxHeight()
                    .background(Color(0xFF1E202B))
            ) {
                AsyncImage(
                    model = entry.anime.coverImage.displayImage,
                    contentDescription = entry.anime.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(18.dp)
                        .align(Alignment.CenterEnd)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color(0xFF14151D).copy(alpha = 0.55f))
                            )
                        )
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (langBadge.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(accent.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = langBadge,
                                color = accent,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                    if (entry.seasonLabel.isNotBlank()) {
                        Text(
                            text = entry.seasonLabel,
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Text(
                    text = entry.anime.displayTitle,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF22C55E))
                    )
                    Text(
                        text = subLine,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
