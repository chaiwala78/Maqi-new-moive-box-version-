package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.ContinueWatchingEntity
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite

/**
 * Long-press quick action sheet for Continue Watching cards.
 * Offers Resume Watching, View Details, Mark as Watched, and Remove from Continue Watching.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContinueWatchingActionSheet(
    item: ContinueWatchingEntity,
    onDismiss: () -> Unit,
    onResumeClick: (ContinueWatchingEntity) -> Unit,
    onViewDetailsClick: (ContinueWatchingEntity) -> Unit,
    onMarkWatchedClick: (ContinueWatchingEntity) -> Unit,
    onRemoveClick: (ContinueWatchingEntity) -> Unit,
    accentColor: Color = LocalThemeColor.current
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val subtitleText = remember(item.episodeNumber, item.episodeTitle, item.progressSeconds, item.totalSeconds) {
        val epLabel = if (item.episodeTitle.contains("Movie", ignoreCase = true) ||
            item.episodeTitle.contains("Film", ignoreCase = true)
        ) {
            "Movie"
        } else {
            val cleaned = item.episodeTitle.trim()
            if (cleaned.isNotBlank() && !cleaned.equals("Episode ${item.episodeNumber}", ignoreCase = true)) {
                "EP ${item.episodeNumber} • $cleaned"
            } else {
                "Episode ${item.episodeNumber.coerceAtLeast(1)}"
            }
        }
        if (item.totalSeconds > 0) {
            val remaining = (item.totalSeconds - item.progressSeconds).coerceAtLeast(0)
            val timeStr = if (remaining >= 3600) {
                val h = remaining / 3600
                val m = (remaining % 3600) / 60
                if (m > 0) "${h}h ${m}m left" else "${h}h left"
            } else {
                "${(remaining / 60).coerceAtLeast(1)}m left"
            }
            "$epLabel • $timeStr"
        } else {
            epLabel
        }
    }

    val progressRatio = remember(item.progressSeconds, item.totalSeconds) {
        if (item.totalSeconds > 0) {
            (item.progressSeconds.toFloat() / item.totalSeconds.toFloat()).coerceIn(0.04f, 1f)
        } else 0.04f
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF12131C),
        scrimColor = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.22f))
            )
        },
        modifier = Modifier.testTag("cw_action_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            // Compact Header with thumbnail, title, progress bar, and close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(58.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1F2030))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                ) {
                    AsyncImage(
                        model = if (!item.bannerImage.isNullOrBlank()) item.bannerImage else item.coverImage,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.Black.copy(alpha = 0.45f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressRatio)
                                .height(3.dp)
                                .background(accentColor)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        color = PureWhite,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = subtitleText,
                        color = Color(0xFF9EA0B4),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cw_action_close")
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(Color.White.copy(alpha = 0.08f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = PureWhite.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.07f), thickness = 0.8.dp)
            Spacer(modifier = Modifier.height(10.dp))

            // Primary Action: Resume Watching
            ContinueWatchingActionRow(
                icon = Icons.Filled.PlayArrow,
                label = "Resume Watching",
                subtitle = "Jump straight back to where you paused",
                tint = accentColor,
                highlightBackground = accentColor.copy(alpha = 0.14f),
                highlightBorder = accentColor.copy(alpha = 0.32f),
                testTag = "cw_action_resume",
                onClick = {
                    onDismiss()
                    onResumeClick(item)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            ContinueWatchingActionRow(
                icon = Icons.Filled.Info,
                label = "View Details",
                subtitle = "Episodes, cast, downloads & more",
                tint = PureWhite,
                testTag = "cw_action_details",
                onClick = {
                    onDismiss()
                    onViewDetailsClick(item)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            ContinueWatchingActionRow(
                icon = Icons.Filled.CheckCircle,
                label = "Mark as Watched",
                subtitle = "Save as completed and clear from this row",
                tint = Color(0xFF4ADE80),
                testTag = "cw_action_mark_watched",
                onClick = {
                    onDismiss()
                    onMarkWatchedClick(item)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            ContinueWatchingActionRow(
                icon = Icons.Filled.DeleteOutline,
                label = "Remove from Continue Watching",
                subtitle = "Hide from this row without deleting watchlist",
                tint = Color(0xFFFF6B6B),
                testTag = "cw_action_remove",
                onClick = {
                    onDismiss()
                    onRemoveClick(item)
                }
            )
        }
    }
}

@Composable
private fun ContinueWatchingActionRow(
    icon: ImageVector,
    label: String,
    subtitle: String,
    tint: Color,
    testTag: String,
    highlightBackground: Color = Color(0xFF191B28),
    highlightBorder: Color = Color.White.copy(alpha = 0.06f),
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = highlightBackground,
        border = BorderStroke(0.9.dp, highlightBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(tint.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    color = if (tint == Color(0xFFFF6B6B)) tint else PureWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = Color(0xFF8E90A4),
                    fontSize = 11.5.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
