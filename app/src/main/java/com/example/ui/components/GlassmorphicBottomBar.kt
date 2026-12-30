package com.example.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppHapticFeedback
import com.example.ui.theme.AppThemeConfig
import com.example.ui.theme.LocalAmoledBlack
import com.example.ui.theme.LocalBlurTransparency
import com.example.ui.theme.LocalGlassGlow
import com.example.ui.theme.LocalNavBarMode
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.NavBarMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class PlayerState(
    val animeId: Int? = null,
    val title: String,
    val coverImage: String = "",
    val bannerImage: String? = null,
    val episodeNumber: Int = 1,
    val seasonNumber: Int = 1,
    val episodeTitle: String = "Official Preview/Trailer",
    val progressSeconds: Int = 120,
    val totalSeconds: Int = 1440,
    val episodeInfo: String,
    val playerType: String = "",
    val anime: com.example.data.model.Anime? = null,
    val streamUrl: String? = null,
    val isCleanMode: Boolean = false
)

// =========================================================================
// NUVIOMOBILE EXACT JELLY SPRING, MOTION, DRAWING, GESTURES & GLASS SURFACE
// Ported 1:1 from NuvioMobile:
// - JellySpring.kt
// - JellyMotion.kt
// - JellyDrawing.kt
// - JellyTabs.kt
// - GlassBarSurface.kt
// - FloatingNavigationBar.android.kt
// =========================================================================

internal class JellySpring(
    var value: Double,
    private val stiffness: Double,
    private val dampingRatio: Double
) {
    var velocity = 0.0

    fun isAtRest(target: Double): Boolean =
        abs(value - target) < 0.0005 && abs(velocity) < 0.0005

    fun snapTo(target: Double) {
        value = target
        velocity = 0.0
    }

    fun advance(target: Double, seconds: Double) {
        if (isAtRest(target)) {
            snapTo(target)
            return
        }
        val displacement = value - target
        val frequency = sqrt(stiffness)
        if (dampingRatio >= 1.0) {
            val decay = exp(-frequency * seconds)
            val coefficient = velocity + frequency * displacement
            value = target + (displacement + coefficient * seconds) * decay
            velocity = (velocity - frequency * coefficient * seconds) * decay
        } else {
            val damping = dampingRatio * frequency
            val damped = frequency * sqrt(1.0 - dampingRatio * dampingRatio)
            val decay = exp(-damping * seconds)
            val cosine = cos(damped * seconds)
            val sine = sin(damped * seconds)
            val posCoeff = (velocity + damping * displacement) / damped
            val velCoeff = (damping * velocity + stiffness * displacement) / damped
            value = target + decay * (displacement * cosine + posCoeff * sine)
            velocity = decay * (velocity * cosine - velCoeff * sine)
        }
    }
}

internal data class JellyFrame(
    val position: Float = 0f,
    val pillScaleX: Float = 1f,
    val pillScaleY: Float = 1f,
    val panelShift: Float = 0f,
    val glowAlpha: Float = 0f
)

@Stable
internal class JellyMotion(initialIndex: Int) {
    private val positionSpring = JellySpring(initialIndex.toDouble(), 260.0, 1.0)
    private val dragScaleSpring = JellySpring(1.0, 260.0, 0.85)
    private val travelStretchSpring = JellySpring(1.0, 100.0, 0.42)
    private val panelShiftSpring = JellySpring(0.0, 220.0, 0.72)

    private var positionTarget = initialIndex.toDouble()
    private var dragScaleTarget = 1.0
    private var travelStretchTarget = 1.0
    private var panelShiftTarget = 0.0
    private var dragging = false
    private var initialized = false

    var frame by mutableStateOf(JellyFrame(position = initialIndex.toFloat()))
        private set

    var isRunning by mutableStateOf(false)
        private set

    fun syncSelected(index: Int, itemCount: Int) {
        if (itemCount <= 0) return
        val clamped = index.coerceIn(0, itemCount - 1).toDouble()
        if (!initialized) {
            initialized = true
            positionTarget = clamped
            positionSpring.snapTo(clamped)
            publish()
            return
        }
        if (dragging) return
        moveTo(clamped)
    }

    fun startDrag(x: Float, width: Float, itemCount: Int) {
        if (width <= 0f || itemCount <= 0) return
        dragging = true
        dragScaleTarget = 1.18
        updateDragPosition(x, width, itemCount, isInitialDown = true)
        isRunning = true
    }

    fun dragTo(x: Float, width: Float, itemCount: Int) {
        if (!dragging || width <= 0f || itemCount <= 0) return
        updateDragPosition(x, width, itemCount, isInitialDown = false)
        isRunning = true
    }

    fun finishDrag(commitSelection: Boolean, itemCount: Int): Int? {
        if (!dragging) return null
        dragging = false
        dragScaleTarget = 1.0
        panelShiftTarget = 0.0

        if (itemCount <= 0) {
            isRunning = true
            return null
        }

        val lastIndex = itemCount - 1
        val targetIndex = if (commitSelection) {
            positionTarget.roundToInt().coerceIn(0, lastIndex)
        } else {
            positionSpring.value.roundToInt().coerceIn(0, lastIndex)
        }
        moveTo(targetIndex.toDouble())
        return targetIndex.takeIf { commitSelection }
    }

    fun step(frameDeltaSeconds: Double) {
        val dt = frameDeltaSeconds.coerceIn(0.0, 0.05)

        if (dragging) {
            val smoothing = (dt * 28.0).coerceAtMost(1.0)
            val next = positionSpring.value + (positionTarget - positionSpring.value) * smoothing
            if (dt > 0.0) positionSpring.velocity = (next - positionSpring.value) / dt
            positionSpring.value = next
        } else {
            positionSpring.advance(positionTarget, dt)
        }

        dragScaleSpring.advance(dragScaleTarget, dt)
        travelStretchSpring.advance(travelStretchTarget, dt)
        panelShiftSpring.advance(panelShiftTarget, dt)

        if (abs(travelStretchTarget - 1.0) < 0.001 && travelStretchSpring.isAtRest(1.0)) {
            travelStretchSpring.snapTo(1.0)
        }

        publish()
        isRunning = dragging ||
            !positionSpring.isAtRest(positionTarget) ||
            !dragScaleSpring.isAtRest(dragScaleTarget) ||
            !travelStretchSpring.isAtRest(travelStretchTarget) ||
            !panelShiftSpring.isAtRest(panelShiftTarget)
    }

    private fun moveTo(target: Double) {
        val distance = abs(target - positionSpring.value)
        if (distance > 0.01) {
            val impulse = (distance * 6.0).coerceAtMost(12.0)
            travelStretchSpring.velocity = impulse
            travelStretchTarget = 1.0
        }
        positionTarget = target
        panelShiftTarget = 0.0
        isRunning = true
    }

    private fun updateDragPosition(
        x: Float,
        width: Float,
        itemCount: Int,
        isInitialDown: Boolean
    ) {
        val slotWidth = (width / itemCount).coerceAtLeast(1f)
        val rawIndex = (x / slotWidth) - 0.5f
        val maxIndex = (itemCount - 1).toFloat()
        val clamped = rawIndex.coerceIn(0f, maxIndex).toDouble()
        val overflow = (rawIndex - clamped.toFloat()) * slotWidth

        if (isInitialDown) {
            val jumpDistance = abs(clamped - positionSpring.value)
            if (jumpDistance > 0.1) {
                travelStretchSpring.velocity = (jumpDistance * 5.0).coerceAtMost(10.0)
                travelStretchTarget = 1.0
            }
        }

        positionTarget = clamped
        panelShiftTarget = rubberBand(overflow, slotWidth * 0.4f).toDouble()
    }

    private fun publish() {
        val dragScale = dragScaleSpring.value.toFloat()
        val stretch = travelStretchSpring.value.toFloat()
        val stretchDelta = stretch - 1f

        val rawScaleX = dragScale * (1f + stretchDelta)
        val rawScaleY = dragScale * (1f / sqrt(stretch.coerceAtLeast(0.6f)))

        frame = JellyFrame(
            position = positionSpring.value.toFloat(),
            pillScaleX = rawScaleX.coerceIn(0.8f, 1.55f),
            pillScaleY = rawScaleY.coerceIn(0.78f, 1.25f),
            panelShift = panelShiftSpring.value.toFloat(),
            glowAlpha = ((dragScale - 1f) / 0.18f).coerceIn(0f, 1f)
        )
    }
}

private fun rubberBand(overscroll: Float, limit: Float): Float {
    if (limit <= 0f || overscroll == 0f) return 0f
    val sign = if (overscroll < 0f) -1f else 1f
    val distance = abs(overscroll)
    return sign * limit * (1f - (1f / (1f + (distance / limit) * 0.55f)))
}

internal fun DrawScope.jellyPillPath(
    frame: JellyFrame,
    itemCount: Int,
    insetX: Float,
    insetY: Float = insetX
): Path {
    val rect = pillRect(frame, itemCount, insetX, insetY)
    val radius = CornerRadius(rect.height / 2f, rect.height / 2f)
    return Path().apply {
        addRoundRect(RoundRect(rect = rect, cornerRadius = radius))
    }
}

internal fun DrawScope.drawJellyPill(
    frame: JellyFrame,
    itemCount: Int,
    insetX: Float,
    color: Color,
    accentColor: Color = color,
    insetY: Float = insetX
) {
    val rect = pillRect(frame, itemCount, insetX, insetY)
    if (rect.width <= 0f || rect.height <= 0f) return
    val corner = CornerRadius(rect.height / 2f, rect.height / 2f)
    val liftBoost = frame.glowAlpha

    // Layered glossy liquid fill (brighter top sheen + deeper tinted bottom)
    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            color.copy(alpha = (color.alpha * (1.35f + 0.28f * liftBoost)).coerceAtMost(0.46f)),
            color.copy(alpha = (color.alpha * (0.85f + 0.18f * liftBoost)).coerceAtMost(0.32f))
        ),
        startY = rect.top,
        endY = rect.bottom
    )
    drawRoundRect(
        brush = fillBrush,
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = corner
    )

    // Subtle specular glass rim highlight (stronger when lifted/dragging)
    val rimBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.24f + 0.22f * liftBoost),
            accentColor.copy(alpha = 0.26f + 0.24f * liftBoost),
            Color.White.copy(alpha = 0.05f)
        ),
        startY = rect.top,
        endY = rect.bottom
    )
    drawRoundRect(
        brush = rimBrush,
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = corner,
        style = Stroke(width = 1.dp.toPx())
    )
}

internal fun DrawScope.drawDragGlow(
    frame: JellyFrame,
    itemCount: Int,
    glowColor: Color
) {
    if (frame.glowAlpha <= 0.001f || itemCount <= 0) return
    val slotWidth = size.width / itemCount
    val center = Offset(
        x = (frame.position + 0.5f) * slotWidth,
        y = size.height / 2f
    )
    val radius = slotWidth * 0.95f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                glowColor.copy(alpha = 0.32f * frame.glowAlpha),
                glowColor.copy(alpha = 0.12f * frame.glowAlpha),
                Color.Transparent
            ),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

private fun DrawScope.pillRect(
    frame: JellyFrame,
    itemCount: Int,
    insetX: Float,
    insetY: Float = insetX
): Rect {
    if (itemCount <= 0) return Rect.Zero
    val slotWidth = size.width / itemCount
    val baseWidth = (slotWidth - insetX * 2f).coerceAtLeast(0f)
    val baseHeight = (size.height - insetY * 2f).coerceAtLeast(0f)
    val width = baseWidth * frame.pillScaleX
    val height = baseHeight * frame.pillScaleY
    val centerX = (frame.position + 0.5f) * slotWidth
    // Mochy liquid lift: subtly lifts upward when finger presses/drags the pill
    val liftPx = -frame.glowAlpha * 2.dp.toPx()
    val centerY = (size.height / 2f) + liftPx
    return Rect(
        offset = Offset(centerX - width / 2f, centerY - height / 2f),
        size = Size(width, height)
    )
}

internal suspend fun PointerInputScope.detectJellyTabGestures(
    barWidthPx: () -> Float,
    itemCount: () -> Int,
    motion: JellyMotion,
    onHoverTabChange: ((Int) -> Unit)? = null,
    onSelectIndex: (Int) -> Unit
) {
    awaitEachGesture {
        val count = itemCount()
        if (count <= 0) return@awaitEachGesture

        val down = awaitFirstDown(requireUnconsumed = false)
        val width = barWidthPx().let { if (it > 0f) it else size.width.toFloat() }
        if (width <= 0f) return@awaitEachGesture

        motion.startDrag(down.position.x, width, count)
        var lastHoveredTab = ((down.position.x / (width / count)).toInt()).coerceIn(0, count - 1)
        var committed = false

        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                if (change == null || !change.pressed) {
                    committed = true
                    break
                }
                if (change.positionChange() != Offset.Zero) {
                    change.consume()
                }
                motion.dragTo(change.position.x, width, count)
                val hovered = ((change.position.x / (width / count)).toInt()).coerceIn(0, count - 1)
                if (hovered != lastHoveredTab) {
                    lastHoveredTab = hovered
                    onHoverTabChange?.invoke(hovered)
                }
            }
        } finally {
            val target = motion.finishDrag(commitSelection = committed, itemCount = count)
            if (target != null) onSelectIndex(target)
        }
    }
}

@Composable
internal fun GlassBarSurface(
    shape: Shape,
    baseColor: Color,
    isAmoled: Boolean = false,
    blurTransparency: Boolean = true,
    glowStrength: Float = 1f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val fillAlpha = if (isAmoled) 0.96f else if (blurTransparency) 0.88f else 0.96f
    val fill = if (isAmoled) {
        com.example.ui.theme.MaQiDesign.Background.copy(alpha = fillAlpha)
    } else {
        com.example.ui.theme.MaQiDesign.Surface.copy(alpha = fillAlpha)
    }

    val edgeBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                com.example.ui.theme.MaQiDesign.BorderStrong,
                com.example.ui.theme.MaQiDesign.Border
            )
        )
    }

    val topSheenBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.045f),
                Color.Transparent
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .then(
                if (blurTransparency && glowStrength > 0f) {
                    Modifier.background(topSheenBrush)
                } else Modifier
            )
            .border(
                width = 0.8.dp,
                brush = edgeBrush,
                shape = shape
            )
    ) {
        content()
    }
}

internal enum class MaQiBarLayerPass {
    NONE,
    INACTIVE,
    ACTIVE
}

internal val LocalMaQiBarLayerPass = staticCompositionLocalOf { MaQiBarLayerPass.NONE }
internal val LocalMaQiLabelFraction = staticCompositionLocalOf { 1f }
internal val LocalMaQiNavClickRegistry = staticCompositionLocalOf<MutableMap<Int, () -> Unit>?> { null }

/**
 * MaQi FloatingNavigationBar:
 * - Full-height capsule Jelly Pill (`inset = 4.dp`, `selectedSurface = accentColor.copy(alpha = 0.16f)`)
 * - Dual-layer `clipPath(pillPath, ClipOp.Difference)` + `clipPath(pillPath)` so active icon & label
 *   are crisp inside the sliding liquid pill while inactive items are clipped outside.
 * - Supports both tap and horizontal finger drag/scrubbing (`detectJellyTabGestures`) with rubber-band panel shift.
 * - Scroll-responsive `labelFraction` (`48.dp..64.dp` height, `58.dp..28.dp` horizontal padding).
 */
@Composable
fun GlassmorphicBottomBar(
    selectedIndex: Int = 0,
    itemsCount: Int = 4,
    onSelectIndex: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val navBarMode = LocalNavBarMode.current
    val glassGlow = LocalGlassGlow.current
    val activeColor = LocalThemeColor.current
    val isAmoled = LocalAmoledBlack.current
    val blurTransparency = LocalBlurTransparency.current
    val isCompactScrolled = AppThemeConfig.isCompactScrolled.value
    val showLabelsSetting = AppThemeConfig.showLabelsState.value

    val isCompact = when (navBarMode) {
        NavBarMode.ALWAYS_COMPACT -> true
        NavBarMode.ALWAYS_EXPANDED -> false
        NavBarMode.CLASSIC -> false
        NavBarMode.ADAPTIVE -> isCompactScrolled
    }

    val context = LocalContext.current
    val motion = remember { JellyMotion(selectedIndex.coerceAtLeast(0)) }
    LaunchedEffect(selectedIndex, itemsCount) {
        if (selectedIndex >= 0) {
            motion.syncSelected(selectedIndex, itemsCount)
        }
    }
    LaunchedEffect(motion.isRunning) {
        if (!motion.isRunning) return@LaunchedEffect
        var previousNanos = withFrameNanos { it }
        while (motion.isRunning) {
            withFrameNanos { now ->
                val dt = (now - previousNanos) / 1_000_000_000.0
                previousNanos = now
                motion.step(dt)
            }
        }
    }

    val clickRegistry = remember { mutableStateMapOf<Int, () -> Unit>() }
    val currentOnSelectIndex by rememberUpdatedState(onSelectIndex)
    val density = LocalDensity.current

    if (navBarMode == NavBarMode.CLASSIC) {
        var classicBarWidthPx by remember { mutableFloatStateOf(0f) }
        val classicInsetXPx = with(density) { 8.dp.toPx() }
        val classicInsetYPx = with(density) { 5.dp.toPx() }
        val classicSelectedSurface = activeColor.copy(alpha = 0.18f)
        val frame = motion.frame

        Box(modifier = modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(
                        if (blurTransparency && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(radius = 24.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                        } else Modifier
                    )
                    .background(
                        if (isAmoled) {
                            if (blurTransparency) com.example.ui.theme.MaQiDesign.Background.copy(alpha = 0.96f) else com.example.ui.theme.MaQiDesign.Background
                        } else {
                            if (blurTransparency) com.example.ui.theme.MaQiDesign.Surface.copy(alpha = 0.94f) else com.example.ui.theme.MaQiDesign.Surface
                        }
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.8.dp)
                        .background(com.example.ui.theme.MaQiDesign.Border)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(horizontal = 6.dp)
                        .maqiTouchLight(color = activeColor, strength = 0.11f, reach = 100.dp)
                        .onSizeChanged { classicBarWidthPx = it.width.toFloat() }
                        .pointerInput(itemsCount) {
                            detectJellyTabGestures(
                                barWidthPx = { classicBarWidthPx },
                                itemCount = { itemsCount },
                                motion = motion,
                                onHoverTabChange = { AppHapticFeedback.performHaptic(context) },
                                onSelectIndex = { idx ->
                                    val handler = currentOnSelectIndex
                                    if (handler != null) {
                                        handler(idx)
                                    } else {
                                        clickRegistry[idx]?.invoke()
                                    }
                                }
                            )
                        }
                ) {
                    CompositionLocalProvider(
                        LocalMaQiLabelFraction provides if (showLabelsSetting) 1f else 0f,
                        LocalMaQiNavClickRegistry provides clickRegistry
                    ) {
                        // Pass 1: Inactive Layer (clipped outside the draggable liquid pill)
                        CompositionLocalProvider(LocalMaQiBarLayerPass provides MaQiBarLayerPass.INACTIVE) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawWithContent {
                                        if (selectedIndex >= 0) {
                                            val pillPath = jellyPillPath(
                                                frame = frame,
                                                itemCount = itemsCount,
                                                insetX = classicInsetXPx,
                                                insetY = classicInsetYPx
                                            )
                                            clipPath(pillPath, ClipOp.Difference) {
                                                this@drawWithContent.drawContent()
                                            }
                                        } else {
                                            drawContent()
                                        }
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                content()
                            }
                        }

                        // Pass 2: Active Layer (Liquid Stretch Pill + Specular Rim + Drag Glow + Clipped Active Tab)
                        if (selectedIndex >= 0) {
                            CompositionLocalProvider(LocalMaQiBarLayerPass provides MaQiBarLayerPass.ACTIVE) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            if (glassGlow) {
                                                drawDragGlow(
                                                    frame = frame,
                                                    itemCount = itemsCount,
                                                    glowColor = activeColor
                                                )
                                            }
                                            drawJellyPill(
                                                frame = frame,
                                                itemCount = itemsCount,
                                                insetX = classicInsetXPx,
                                                insetY = classicInsetYPx,
                                                color = classicSelectedSurface,
                                                accentColor = activeColor
                                            )
                                            val pillPath = jellyPillPath(
                                                frame = frame,
                                                itemCount = itemsCount,
                                                insetX = classicInsetXPx,
                                                insetY = classicInsetYPx
                                            )
                                            clipPath(pillPath) {
                                                this@drawWithContent.drawContent()
                                            }
                                        },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    content()
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        val showLabels = showLabelsSetting && !isCompact
        val labelFraction by animateFloatAsState(
            targetValue = if (showLabels) 1f else 0f,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            label = "maqi_label_fraction"
        )

        val barShape = RoundedCornerShape(50)
        val baseSurfaceColor = com.example.ui.theme.MaQiDesign.Surface.copy(alpha = 0.88f)
        val selectedSurface = activeColor.copy(alpha = 0.16f)
        val insetPx = with(density) { 4.dp.toPx() }
        var barWidthPx by remember { mutableFloatStateOf(0f) }

        val barHeight = lerp(48.dp, 64.dp, labelFraction)
        val horizontalPadding = lerp(58.dp, 28.dp, labelFraction)

        Box(
            modifier = modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = horizontalPadding)
                .padding(bottom = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            val frame = motion.frame
            GlassBarSurface(
                shape = barShape,
                baseColor = baseSurfaceColor,
                isAmoled = isAmoled,
                blurTransparency = blurTransparency,
                glowStrength = if (glassGlow) 1f else 0f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .onSizeChanged { barWidthPx = it.width.toFloat() }
                    .graphicsLayer { translationX = frame.panelShift }
                    .pointerInput(itemsCount) {
                        detectJellyTabGestures(
                            barWidthPx = { barWidthPx },
                            itemCount = { itemsCount },
                            motion = motion,
                            onHoverTabChange = { AppHapticFeedback.performHaptic(context) },
                            onSelectIndex = { idx ->
                                val handler = currentOnSelectIndex
                                if (handler != null) {
                                    handler(idx)
                                } else {
                                    clickRegistry[idx]?.invoke()
                                }
                            }
                        )
                    }
            ) {
                CompositionLocalProvider(
                    LocalMaQiLabelFraction provides labelFraction,
                    LocalMaQiNavClickRegistry provides clickRegistry
                ) {
                    // Pass 1: Inactive Layer (clipped outside the Jelly Pill)
                    CompositionLocalProvider(LocalMaQiBarLayerPass provides MaQiBarLayerPass.INACTIVE) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    if (selectedIndex >= 0) {
                                        val pillPath = jellyPillPath(frame, itemsCount, insetPx)
                                        clipPath(pillPath, ClipOp.Difference) {
                                            this@drawWithContent.drawContent()
                                        }
                                    } else {
                                        drawContent()
                                    }
                                }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            content()
                        }
                    }

                    // Pass 2: Active Layer (draws the Jelly Pill + Drag Glow, and clips active content inside the pill)
                    if (selectedIndex >= 0) {
                        CompositionLocalProvider(LocalMaQiBarLayerPass provides MaQiBarLayerPass.ACTIVE) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawWithContent {
                                        if (glassGlow) {
                                            drawDragGlow(
                                                frame = frame,
                                                itemCount = itemsCount,
                                                glowColor = activeColor
                                            )
                                        }
                                        drawJellyPill(
                                            frame = frame,
                                            itemCount = itemsCount,
                                            insetX = insetPx,
                                            color = selectedSurface,
                                            accentColor = activeColor
                                        )
                                        val pillPath = jellyPillPath(frame, itemsCount, insetPx)
                                        clipPath(pillPath) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                content()
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Navigation Item matching NuvioMobile's TabSlotsRow (FloatingNavigationBar.android.kt):
 * - In Floating Jelly Bar mode: renders in dual passes (INACTIVE pass with muted grey `#8E8E93`
 *   and ACTIVE pass with theme accent color + bold label clipped inside the sliding Jelly Pill).
 * - In Classic mode: standard interactive tab with pill indicator.
 */
@Composable
fun RowScope.GlassmorphicNavItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    val layerPass = LocalMaQiBarLayerPass.current
    val labelFraction = LocalMaQiLabelFraction.current
    val clickRegistry = LocalMaQiNavClickRegistry.current
    val activeColor = LocalThemeColor.current
    val inactiveColor = Color(0xFF8E8E93)

    // Register click handler by tab slot order for detectJellyTabGestures fallback
    val currentOnClick by rememberUpdatedState(onClick)
    val tabIndex = remember(label) {
        when (label.lowercase()) {
            "home" -> 0
            "anime" -> 1
            "watchlist", "library", "downloads", "download" -> 2
            "profile", "settings" -> 3
            else -> -1
        }
    }
    DisposableEffect(clickRegistry, tabIndex) {
        if (clickRegistry != null && tabIndex >= 0) {
            clickRegistry[tabIndex] = { currentOnClick() }
        }
        onDispose { }
    }

    if (layerPass != MaQiBarLayerPass.NONE) {
        val isActivePass = layerPass == MaQiBarLayerPass.ACTIVE
        val tintColor = if (isActivePass) activeColor else inactiveColor
        val fontWeight = if (isActivePass) FontWeight.Bold else FontWeight.Medium
        val labelSlotHeight = 18.dp * labelFraction

        Column(
            modifier = (if (isActivePass) Modifier else modifier)
                .weight(1f)
                .fillMaxHeight()
                .then(
                    if (!isActivePass) {
                        Modifier.semantics {
                            role = Role.Tab
                            this.selected = selected
                            this.contentDescription = label
                        }
                    } else Modifier
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CompositionLocalProvider(LocalContentColor provides tintColor) {
                Box(
                    modifier = Modifier.size(22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    icon()
                }
                if (labelFraction > 0.01f) {
                    Box(
                        modifier = Modifier
                            .height(labelSlotHeight)
                            .graphicsLayer {
                                alpha = labelFraction
                                scaleX = 0.85f + 0.15f * labelFraction
                                scaleY = 0.85f + 0.15f * labelFraction
                            },
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Text(
                            text = label,
                            color = tintColor,
                            fontSize = 11.sp,
                            fontWeight = fontWeight,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    } else {
        // Classic Mode
        val interactionSource = remember { MutableInteractionSource() }
        val contentColor by animateColorAsState(
            targetValue = if (selected) activeColor else inactiveColor,
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            label = "classic_nav_item_color"
        )

        Box(
            modifier = modifier
                .weight(1f)
                .fillMaxHeight()
                .minimumInteractiveComponentSize()
                .semantics {
                    role = Role.Tab
                    this.selected = selected
                    this.contentDescription = label
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(
                        bounded = false,
                        radius = 24.dp,
                        color = activeColor.copy(alpha = 0.20f)
                    ),
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                CompositionLocalProvider(LocalContentColor provides contentColor) {
                    Box(
                        modifier = Modifier.size(22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        icon()
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = label,
                        color = contentColor,
                        fontSize = 10.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun AnimatedNavIcon(
    selected: Boolean,
    filledIcon: ImageVector,
    outlinedIcon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 22.dp
) {
    val layerPass = LocalMaQiBarLayerPass.current
    if (layerPass != MaQiBarLayerPass.NONE) {
        val isActivePass = layerPass == MaQiBarLayerPass.ACTIVE
        Icon(
            imageVector = if (isActivePass) filledIcon else outlinedIcon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = modifier.size(size)
        )
    } else {
        val fillAlpha by animateFloatAsState(
            targetValue = if (selected) 1f else 0f,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "nav_icon_fill_alpha"
        )
        val outlineAlpha by animateFloatAsState(
            targetValue = if (selected) 0f else 1f,
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            label = "nav_icon_outline_alpha"
        )
        val popScale by animateFloatAsState(
            targetValue = if (selected) 1.0f else 0.95f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "nav_icon_pop_scale"
        )

        Box(
            modifier = modifier
                .size(size)
                .graphicsLayer {
                    scaleX = popScale
                    scaleY = popScale
                },
            contentAlignment = Alignment.Center
        ) {
            if (outlineAlpha > 0.01f) {
                Icon(
                    imageVector = outlinedIcon,
                    contentDescription = contentDescription,
                    tint = tint.copy(alpha = tint.alpha * outlineAlpha),
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (fillAlpha > 0.01f) {
                Icon(
                    imageVector = filledIcon,
                    contentDescription = contentDescription,
                    tint = tint.copy(alpha = tint.alpha * fillAlpha),
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
