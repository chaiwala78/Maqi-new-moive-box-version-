package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.rememberHapticFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class MaQiSwipeAction(
    val label: String,
    val icon: ImageVector,
    val backgroundColor: Color,
    val contentColor: Color = Color.White,
    val onAction: () -> Unit
)

@Stable
class MaQiSwipeRowState internal constructor(
    private val scope: CoroutineScope
) {
    internal val offsetX = Animatable(0f)
    internal var isOpen by mutableStateOf(false)

    fun close() {
        isOpen = false
        scope.launch {
            offsetX.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
            )
        }
    }

    internal fun openTo(targetPx: Float) {
        isOpen = true
        MaQiOpenSwipeTracker.opened(this)
        scope.launch {
            offsetX.animateTo(
                targetValue = targetPx,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
            )
        }
    }
}

/**
 * Tracks the single currently-open swipe row so opening another row closes the previous one.
 * Adapted from Mochy-Music's OpenSwipeRow.
 */
object MaQiOpenSwipeTracker {
    private var active: MaQiSwipeRowState? = null

    fun opened(next: MaQiSwipeRowState) {
        if (active !== next) active?.close()
        active = next
    }

    fun gone(state: MaQiSwipeRowState) {
        if (active === state) active = null
    }

    fun closeActive() {
        active?.close()
        active = null
    }
}

/**
 * Left-swipe action row adapted from Mochy-Music's SwipeActionsBox.
 * A short swipe reveals trailing action pills; a full swipe triggers the last (outer) action.
 */
@Composable
fun MaQiSwipeActionsBox(
    actions: List<MaQiSwipeAction>,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    actionWidth: Dp = 74.dp,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    if (actions.isEmpty() || !enabled) {
        Box(modifier = modifier, content = content)
        return
    }

    val scope = rememberCoroutineScope()
    val haptic = rememberHapticFeedback()
    val density = LocalDensity.current
    val state = remember(scope) { MaQiSwipeRowState(scope) }

    val totalRevealPx = with(density) { (actionWidth * actions.size + 6.dp).toPx() }
    var rowWidthPx by remember { mutableStateOf(0f) }
    val fullTriggerPx = remember(rowWidthPx, totalRevealPx) {
        if (rowWidthPx > 0f) maxOf(totalRevealPx * 1.45f, rowWidthPx * 0.52f) else totalRevealPx * 1.6f
    }
    var crossedFullThreshold by remember { mutableStateOf(false) }

    DisposableEffect(state) {
        onDispose { MaQiOpenSwipeTracker.gone(state) }
    }

    val dragState = rememberDraggableState { delta ->
        val raw = state.offsetX.value + delta
        val clamped = raw.coerceIn(-maxOf(fullTriggerPx * 1.15f, totalRevealPx * 1.6f), 0f)
        scope.launch { state.offsetX.snapTo(clamped) }
        val over = abs(clamped) >= fullTriggerPx
        if (over && !crossedFullThreshold) {
            crossedFullThreshold = true
            haptic()
        } else if (!over && crossedFullThreshold) {
            crossedFullThreshold = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .onGloballyPositioned { coords -> rowWidthPx = coords.size.width.toFloat() }
    ) {
        val currentOffset = state.offsetX.value
        if (currentOffset < -1f) {
            Row(
                modifier = Modifier
                    .matchParentSize()
                    .padding(start = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                actions.forEachIndexed { idx, action ->
                    val isOuter = idx == actions.lastIndex
                    val expandFull = isOuter && abs(currentOffset) >= fullTriggerPx
                    Box(
                        modifier = Modifier
                            .then(
                                if (expandFull) Modifier.weight(1f) else Modifier.width(actionWidth)
                            )
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .background(action.backgroundColor)
                            .clickable {
                                haptic()
                                state.close()
                                action.onAction()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = action.icon,
                                contentDescription = action.label,
                                tint = action.contentColor,
                                modifier = Modifier.size(19.dp)
                            )
                            Text(
                                text = action.label,
                                color = action.contentColor,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(x = state.offsetX.value.roundToInt(), y = 0) }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStarted = {
                        crossedFullThreshold = false
                        MaQiOpenSwipeTracker.opened(state)
                    },
                    onDragStopped = { velocity ->
                        val cur = state.offsetX.value
                        val outer = actions.last()
                        when {
                            abs(cur) >= fullTriggerPx -> {
                                state.close()
                                outer.onAction()
                            }
                            velocity < -650f || abs(cur) >= totalRevealPx * 0.45f -> {
                                state.openTo(-totalRevealPx)
                            }
                            else -> {
                                state.close()
                            }
                        }
                        crossedFullThreshold = false
                    }
                ),
            content = content
        )
    }
}
