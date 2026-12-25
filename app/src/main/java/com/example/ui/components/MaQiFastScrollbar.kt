package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.rememberHapticFeedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Sleek draggable right-side fast scrollbar overlay for long LazyColumn episode lists.
 * Auto-fades when idle and displays a live floating pill label (e.g. "Ep 142") while scrubbing.
 */
@Composable
fun BoxScope.MaQiFastScrollbar(
    listState: LazyListState,
    itemCount: Int,
    modifier: Modifier = Modifier,
    minItemsToShow: Int = 20,
    thumbColor: Color = LocalThemeColor.current,
    labelForIndex: ((Int) -> String)? = null
) {
    if (itemCount < minItemsToShow) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val triggerHaptic = rememberHapticFeedback()

    var trackHeightPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var isVisible by remember { mutableStateOf(false) }
    var lastHapticIndex by remember { mutableIntStateOf(-1) }

    val thumbHeightDp = 44.dp
    val thumbHeightPx = with(density) { thumbHeightDp.toPx() }

    val scrollFraction by remember(itemCount) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleCount = layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
            val maxFirst = (itemCount - visibleCount).coerceAtLeast(1)
            (listState.firstVisibleItemIndex.toFloat() / maxFirst.toFloat()).coerceIn(0f, 1f)
        }
    }

    val isScrolling by remember { derivedStateOf { listState.isScrollInProgress } }

    LaunchedEffect(isScrolling, isDragging) {
        if (isScrolling || isDragging) {
            isVisible = true
        } else {
            delay(1300L)
            isVisible = false
        }
    }

    val barAlpha by animateFloatAsState(
        targetValue = if (isVisible || isDragging) 1f else 0f,
        animationSpec = tween(durationMillis = if (isVisible || isDragging) 150 else 320),
        label = "fast_scrollbar_alpha"
    )

    val activeFraction = if (isDragging) dragFraction else scrollFraction
    val usableHeight = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
    val thumbOffsetY = (activeFraction * usableHeight).roundToInt()

    val currentTargetIndex = remember(activeFraction, itemCount) {
        (activeFraction * (itemCount - 1).coerceAtLeast(0)).roundToInt().coerceIn(0, (itemCount - 1).coerceAtLeast(0))
    }

    Box(
        modifier = modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(vertical = 8.dp)
            .width(34.dp)
            .alpha(barAlpha)
            .onSizeChanged { trackHeightPx = it.height }
            .pointerInput(itemCount, trackHeightPx) {
                if (trackHeightPx <= 0 || itemCount <= 1) return@pointerInput
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val maxTravel = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
                        val frac = ((offset.y - thumbHeightPx / 2f) / maxTravel).coerceIn(0f, 1f)
                        dragFraction = frac
                        val idx = (frac * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                        lastHapticIndex = idx
                        triggerHaptic()
                        scope.launch { listState.scrollToItem(idx) }
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val maxTravel = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
                        val frac = ((change.position.y - thumbHeightPx / 2f) / maxTravel).coerceIn(0f, 1f)
                        dragFraction = frac
                        val idx = (frac * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                        if (idx != lastHapticIndex && kotlin.math.abs(idx - lastHapticIndex) >= 10) {
                            lastHapticIndex = idx
                            triggerHaptic()
                        }
                        scope.launch { listState.scrollToItem(idx) }
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        // Subtle vertical track
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .width(3.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
        )

        // Draggable thumb
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 4.dp)
                .offset { IntOffset(0, thumbOffsetY) }
                .width(if (isDragging) 6.dp else 4.5.dp)
                .height(thumbHeightDp)
                .clip(CircleShape)
                .background(if (isDragging) thumbColor else thumbColor.copy(alpha = 0.80f))
        )

        // Floating pill bubble while dragging
        if (labelForIndex != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 22.dp)
                    .offset { IntOffset(0, (thumbOffsetY + (thumbHeightPx / 2f).roundToInt() - with(density) { 16.dp.roundToPx() }).coerceAtLeast(0)) }
            ) {
                AnimatedVisibility(
                    visible = isDragging,
                    enter = fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.85f),
                    exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.85f)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xE614141E))
                            .border(1.dp, thumbColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = labelForIndex(currentTargetIndex),
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
