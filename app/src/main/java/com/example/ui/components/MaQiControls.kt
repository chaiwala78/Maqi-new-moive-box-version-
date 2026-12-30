package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.rememberHapticFeedback
import kotlin.math.roundToInt

/**
 * Glass pill segmented selector with a draggable spring indicator.
 * Adapted from Mochy-Music's LookSegments.
 */
@Composable
fun MaQiSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    containerColor: Color = Color(0xFF15161D),
    indicatorColor: Color = Color.White,
    selectedTextColor: Color = Color(0xFF0A0A0D),
    unselectedTextColor: Color = Color(0xFFA1A6B3),
    borderColor: Color = Color.White.copy(alpha = 0.08f)
) {
    if (options.isEmpty()) return
    val haptic = rememberHapticFeedback()
    val safeSelected = selectedIndex.coerceIn(0, options.lastIndex)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(safeSelected.toFloat()) }

    val targetFraction = if (isDragging) dragFraction else safeSelected.toFloat()
    val animatedIndex by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (isDragging) {
            spring(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy)
        } else {
            spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.82f)
        },
        label = "segment_indicator"
    )

    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .border(0.75.dp, borderColor, RoundedCornerShape(50))
            .padding(3.dp)
            .pointerInput(options.size) {
                if (options.size < 2) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val slot = (size.width / options.size.toFloat()).coerceAtLeast(1f)
                        dragFraction = ((offset.x / slot) - 0.5f).coerceIn(0f, options.lastIndex.toFloat())
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val slot = (size.width / options.size.toFloat()).coerceAtLeast(1f)
                        dragFraction = ((change.position.x / slot) - 0.5f).coerceIn(0f, options.lastIndex.toFloat())
                    },
                    onDragEnd = {
                        val next = dragFraction.roundToInt().coerceIn(0, options.lastIndex)
                        isDragging = false
                        if (next != safeSelected) {
                            haptic()
                            onSelect(next)
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                    }
                )
            }
    ) {
        val segmentWidth = maxWidth / options.size
        val segmentWidthPx = constraints.maxWidth / options.size.toFloat()

        // Sliding pill indicator
        Box(
            modifier = Modifier
                .offset { IntOffset(x = (animatedIndex * segmentWidthPx).roundToInt(), y = 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(indicatorColor)
        )

        Row(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, label ->
                val active = index == safeSelected
                val blend = (1f - kotlin.math.abs(animatedIndex - index)).coerceIn(0f, 1f)
                val labelColor = lerpColor(unselectedTextColor, selectedTextColor, blend)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!active) {
                                haptic()
                                onSelect(index)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = labelColor,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Clean custom toggle switch inspired by Mochy-Music's AppSwitch.
 */
@Composable
fun MaQiSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    activeTrackColor: Color = Color.White,
    inactiveTrackColor: Color = Color(0xFF2B2D36),
    thumbActiveColor: Color = Color(0xFF0A0A0D),
    thumbInactiveColor: Color = Color(0xFFD1D5DB)
) {
    val haptic = rememberHapticFeedback()
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "maqi_switch"
    )
    val alpha = if (enabled) 1f else 0.4f

    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(CircleShape)
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Switch,
                        interactionSource = interactionSource,
                        indication = null,
                        onValueChange = { next ->
                            haptic()
                            onCheckedChange(next)
                        }
                    )
                } else {
                    Modifier
                }
            )
            .drawBehind {
                val trackColor = lerpColor(inactiveTrackColor, activeTrackColor, progress).copy(alpha = alpha)
                val borderCol = Color.White.copy(alpha = lerp(0.10f, 0f, progress) * alpha)
                val corner = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = trackColor, cornerRadius = corner, size = size)
                if (borderCol.alpha > 0.01f) {
                    drawRoundRect(
                        color = borderCol,
                        cornerRadius = corner,
                        size = size,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
                val thumbSize = size.height - 6.dp.toPx()
                val startX = 3.dp.toPx()
                val endX = size.width - thumbSize - 3.dp.toPx()
                val thumbX = lerp(startX, endX, progress)
                val thumbColor = lerpColor(thumbInactiveColor, thumbActiveColor, progress).copy(alpha = alpha)
                drawCircle(
                    color = thumbColor,
                    radius = thumbSize / 2f,
                    center = Offset(thumbX + thumbSize / 2f, size.height / 2f)
                )
            }
    )
}
