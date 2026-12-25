package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MaQiDesign

/**
 * Shared neutral dark shimmer brush aligned with MaQiDesign tokens.
 */
@Composable
fun rememberMaQiShimmerBrush(label: String = "maqi_shimmer"): Brush {
    val transition = rememberInfiniteTransition(label = label)
    val shift = transition.animateFloat(
        initialValue = 0f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "${label}_shift"
    )
    return Brush.linearGradient(
        colors = listOf(
            MaQiDesign.Card,
            MaQiDesign.CardElevated,
            MaQiDesign.Card
        ),
        start = Offset(shift.value - 300f, 0f),
        end = Offset(shift.value, 220f)
    )
}

/**
 * Shimmer skeleton matching ranked / curated list screens.
 */
@Composable
fun MaQiRankedListSkeleton(
    modifier: Modifier = Modifier,
    itemCount: Int = 5,
    showHeader: Boolean = true
) {
    val brush = rememberMaQiShimmerBrush("maqi_ranked_skeleton")
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaQiDesign.Background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        userScrollEnabled = false
    ) {
        if (showHeader) {
            item {
                Column(modifier = Modifier.padding(bottom = 6.dp)) {
                    Box(
                        modifier = Modifier
                            .width(150.dp)
                            .height(26.dp)
                            .clip(CircleShape)
                            .background(brush)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .width(220.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(brush)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(136.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(brush)
                    )
                }
            }
        }
        items(itemCount) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .clip(MaQiDesign.CardShape)
                    .background(MaQiDesign.Card)
                    .border(0.8.dp, MaQiDesign.Border, MaQiDesign.CardShape)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .fillMaxSize()
                        .clip(MaQiDesign.ControlShape)
                        .background(brush)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(56.dp)
                            .height(20.dp)
                            .clip(CircleShape)
                            .background(brush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(brush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(13.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(brush)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.95f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(brush)
                    )
                }
            }
        }
    }
}

/**
 * 3-column poster grid shimmer skeleton for OTT / SeeAll / Browse loading states.
 */
@Composable
fun MaQiPosterGridSkeleton(
    modifier: Modifier = Modifier,
    rows: Int = 4,
    columns: Int = 3
) {
    val brush = rememberMaQiShimmerBrush("maqi_grid_skeleton")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaQiDesign.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                repeat(columns) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.68f)
                                .clip(MaQiDesign.ControlShape)
                                .background(brush)
                                .border(0.6.dp, MaQiDesign.Border, MaQiDesign.ControlShape)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .height(11.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(brush)
                        )
                    }
                }
            }
        }
    }
}
