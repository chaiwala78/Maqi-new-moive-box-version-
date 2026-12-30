package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AnimeEntity
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily
import java.util.Locale

private data class DonutSlice(
    val label: String,
    val count: Int,
    val color: Color
)

/**
 * Watch Stats & Recap bottom sheet adapted from Mochy-Music's StatsCharts & RewrapCard.
 * Powered exclusively by real local watchlist/progress data (zero fabricated stats).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaQiWatchStatsSheet(
    watchlist: List<AnimeEntity>,
    accentColor: Color,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val totalTitles = watchlist.size
    val totalEpisodes = remember(watchlist) { watchlist.sumOf { it.episodeProgress } }
    val estimatedHours = remember(totalEpisodes) { (totalEpisodes * 24.0) / 60.0 }
    val formattedHours = remember(estimatedHours) { String.format(Locale.US, "%.1f", estimatedHours) }

    val slices = remember(watchlist, accentColor) {
        val watching = watchlist.count { it.status.equals("Watching", ignoreCase = true) || (it.episodeProgress > 0 && !it.status.equals("Completed", ignoreCase = true)) }
        val completed = watchlist.count { it.status.equals("Completed", ignoreCase = true) }
        val saved = (watchlist.size - watching - completed).coerceAtLeast(0)
        listOf(
            DonutSlice("Watching", watching, accentColor),
            DonutSlice("Completed", completed, Color(0xFF22C55E)),
            DonutSlice("Plan to Watch", saved, Color(0xFF64748B))
        )
    }

    val topProgress = remember(watchlist) {
        watchlist
            .filter { it.episodeProgress > 0 }
            .sortedByDescending { it.episodeProgress }
            .take(5)
    }

    val sweepProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        sweepProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing)
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0E1016),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.22f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Your Watch Recap",
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = PlusJakartaSansFontFamily
            )

            // Share-style Recap Hero Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.18f),
                                Color(0xFF151822),
                                Color(0xFF101219)
                            )
                        )
                    )
                    .border(0.9.dp, accentColor.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                    .maqiTouchLight(color = accentColor, strength = 0.18f, reach = 125.dp)
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "EST. WATCH TIME",
                            color = accentColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp,
                            fontFamily = MazzardFontFamily
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            MaQiOdometerText(
                                value = formattedHours,
                                fontSize = 36.sp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "hrs",
                                color = Color(0xFF9CA3AF),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RecapMiniMetric("$totalTitles", "titles")
                        RecapMiniMetric("$totalEpisodes", "episodes")
                    }
                }
            }

            // Status Donut Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF14161F),
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.07f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Box(
                        modifier = Modifier.size(104.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(104.dp)) {
                            val strokeWidth = 12.dp.toPx()
                            val inset = strokeWidth / 2f
                            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                            val total = slices.sumOf { it.count }.coerceAtLeast(1)
                            if (totalTitles == 0) {
                                drawArc(
                                    color = Color.White.copy(alpha = 0.1f),
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                )
                            } else {
                                var startAngle = -90f
                                slices.filter { it.count > 0 }.forEach { slice ->
                                    val sweep = (slice.count.toFloat() / total) * 360f * sweepProgress.value
                                    drawArc(
                                        color = slice.color,
                                        startAngle = startAngle,
                                        sweepAngle = (sweep - 3f).coerceAtLeast(1f),
                                        useCenter = false,
                                        topLeft = Offset(inset, inset),
                                        size = arcSize,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                    )
                                    startAngle += sweep
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$totalTitles",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = PlusJakartaSansFontFamily
                            )
                            Text(
                                text = "saved",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        slices.forEach { slice ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(slice.color)
                                    )
                                    Text(
                                        text = slice.label,
                                        color = Color(0xFFD1D5DB),
                                        fontSize = 12.5.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                                Text(
                                    text = "${slice.count}",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = PlusJakartaSansFontFamily
                                )
                            }
                        }
                    }
                }
            }

            // Top Watched Canvas Bar Chart
            if (topProgress.isNotEmpty()) {
                val maxEp = topProgress.maxOf { it.episodeProgress }.coerceAtLeast(1)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF14161F),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.07f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Most Watched",
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PlusJakartaSansFontFamily
                        )
                        topProgress.forEachIndexed { idx, item ->
                            val frac = (item.episodeProgress.toFloat() / maxEp) * sweepProgress.value
                            val barColor = if (idx == 0) accentColor else Color.White.copy(alpha = 0.35f)
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.title,
                                        color = Color(0xFFE5E7EB),
                                        fontSize = 12.5.sp,
                                        fontFamily = MazzardFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 10.dp)
                                    )
                                    Text(
                                        text = "${item.episodeProgress} ep",
                                        color = if (idx == 0) accentColor else Color(0xFF9CA3AF),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = PlusJakartaSansFontFamily
                                    )
                                }
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                ) {
                                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                                    drawRoundRect(
                                        color = Color.White.copy(alpha = 0.07f),
                                        cornerRadius = radius,
                                        size = size
                                    )
                                    drawRoundRect(
                                        color = barColor,
                                        cornerRadius = radius,
                                        size = Size(size.width * frac.coerceIn(0.03f, 1f), size.height)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF14161F),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.07f))
                ) {
                    Text(
                        text = "Watch episodes to unlock your progress chart.",
                        color = Color(0xFF9CA3AF),
                        fontSize = 12.5.sp,
                        fontFamily = MazzardFontFamily,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecapMiniMetric(value: String, label: String) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = value,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PlusJakartaSansFontFamily
        )
        Text(
            text = label,
            color = Color(0xFF9CA3AF),
            fontSize = 11.5.sp,
            fontFamily = MazzardFontFamily,
            modifier = Modifier.padding(bottom = 1.dp)
        )
    }
}
