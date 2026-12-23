package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.AppHapticFeedback
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MaQiToastType {
    INFO,
    SUCCESS,
    WARNING,
    ERROR
}

data class MaQiToastMessage(
    val id: Long = System.nanoTime(),
    val message: String,
    val type: MaQiToastType = MaQiToastType.INFO,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val durationMs: Long = 2600L
)

/**
 * Process-wide Dynamic Island-style toast dispatcher for MaQi.
 * Replaces raw Android system Toasts with a sleek, swipeable top-notch floating pill.
 */
object MaQiToaster {
    private val _current = MutableStateFlow<MaQiToastMessage?>(null)
    val current: StateFlow<MaQiToastMessage?> = _current.asStateFlow()

    fun show(
        message: String,
        type: MaQiToastType = MaQiToastType.INFO,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long = if (actionLabel != null) 3800L else 2600L
    ) {
        if (message.isBlank()) return
        _current.value = MaQiToastMessage(
            id = System.nanoTime(),
            message = message,
            type = type,
            actionLabel = actionLabel,
            onAction = onAction,
            durationMs = durationMs
        )
    }

    fun success(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long = if (actionLabel != null) 3800L else 2400L
    ) = show(message, MaQiToastType.SUCCESS, actionLabel, onAction, durationMs)

    fun info(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long = if (actionLabel != null) 3600L else 2400L
    ) = show(message, MaQiToastType.INFO, actionLabel, onAction, durationMs)

    fun warning(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long = 2900L
    ) = show(message, MaQiToastType.WARNING, actionLabel, onAction, durationMs)

    fun error(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long = 3200L
    ) = show(message, MaQiToastType.ERROR, actionLabel, onAction, durationMs)

    fun dismiss() {
        _current.value = null
    }
}

/**
 * Root-mounted Dynamic Island floating pill host.
 * Drops smoothly from beneath the status bar, supports optional action buttons (e.g. "Undo"),
 * and lets users flick upward to dismiss immediately.
 */
@Composable
fun MaQiTopToastHost(
    modifier: Modifier = Modifier
) {
    val activeToast by MaQiToaster.current.collectAsStateWithLifecycle()
    val themeColor = LocalThemeColor.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Keep last non-null toast cached during exit animation so content doesn't vanish mid-slide
    var renderedToast by remember { mutableStateOf<MaQiToastMessage?>(null) }
    if (activeToast != null) {
        renderedToast = activeToast
    }

    val dragOffsetY = remember { Animatable(0f) }

    LaunchedEffect(activeToast?.id) {
        dragOffsetY.snapTo(0f)
        val toast = activeToast ?: return@LaunchedEffect
        delay(toast.durationMs)
        if (MaQiToaster.current.value?.id == toast.id) {
            MaQiToaster.dismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 10.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = activeToast != null,
            enter = slideInVertically(
                initialOffsetY = { -it - 48 },
                animationSpec = MaQiMotion.springSpec(dampingRatio = 0.76f, stiffness = 420f)
            ) + fadeIn(
                animationSpec = MaQiMotion.tweenSpec(200)
            ) + scaleIn(
                initialScale = 0.86f,
                animationSpec = MaQiMotion.springSpec(dampingRatio = 0.78f, stiffness = 420f)
            ),
            exit = slideOutVertically(
                targetOffsetY = { -it - 36 },
                animationSpec = MaQiMotion.closeTweenSpec(220)
            ) + fadeOut(
                animationSpec = MaQiMotion.closeTweenSpec(180)
            ) + scaleOut(
                targetScale = 0.90f,
                animationSpec = MaQiMotion.closeTweenSpec(200)
            )
        ) {
            val toast = renderedToast ?: return@AnimatedVisibility
            val accentColor = when (toast.type) {
                MaQiToastType.SUCCESS -> Color(0xFF00E676)
                MaQiToastType.WARNING -> Color(0xFFFFB300)
                MaQiToastType.ERROR -> Color(0xFFFF5252)
                MaQiToastType.INFO -> themeColor
            }
            val iconVector = when (toast.type) {
                MaQiToastType.SUCCESS -> Icons.Default.Check
                MaQiToastType.WARNING -> Icons.Default.Warning
                MaQiToastType.ERROR -> Icons.Default.Close
                MaQiToastType.INFO -> Icons.Default.Info
            }

            val pillShape = RoundedCornerShape(50)
            val surfaceBrush = remember(accentColor) {
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xF51A1C26),
                        Color(0xF50E1016)
                    )
                )
            }
            val rimBrush = remember(accentColor) {
                Brush.horizontalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.55f),
                        Color.White.copy(alpha = 0.16f),
                        accentColor.copy(alpha = 0.30f)
                    )
                )
            }

            Row(
                modifier = Modifier
                    .widthIn(min = 160.dp, max = 380.dp)
                    .graphicsLayer {
                        translationY = dragOffsetY.value
                        val dismissAlpha = (1f + (dragOffsetY.value / 110f)).coerceIn(0.25f, 1f)
                        alpha = dismissAlpha
                    }
                    .shadow(
                        elevation = 16.dp,
                        shape = pillShape,
                        ambientColor = accentColor.copy(alpha = 0.35f),
                        spotColor = accentColor.copy(alpha = 0.45f)
                    )
                    .clip(pillShape)
                    .background(surfaceBrush)
                    .border(width = 1.dp, brush = rimBrush, shape = pillShape)
                    .pointerInput(toast.id) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                scope.launch {
                                    // Allow smooth upward flick and tiny rubber-band downward pull
                                    val next = (dragOffsetY.value + dragAmount).coerceIn(-120f, 18f)
                                    dragOffsetY.snapTo(next)
                                }
                            },
                            onDragEnd = {
                                if (dragOffsetY.value < -28f) {
                                    MaQiToaster.dismiss()
                                } else {
                                    scope.launch {
                                        dragOffsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = MaQiMotion.springSpec(
                                                dampingRatio = 0.72f,
                                                stiffness = 500f
                                            )
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    dragOffsetY.animateTo(0f)
                                }
                            }
                        )
                    }
                    .padding(
                        start = 10.dp,
                        end = if (toast.actionLabel != null) 8.dp else 16.dp,
                        top = 9.dp,
                        bottom = 9.dp
                    )
                    .testTag("maqi_top_toast_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                // Glowing Status Icon Pill
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.18f))
                        .border(0.8.dp, accentColor.copy(alpha = 0.50f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = toast.type.name,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = toast.message,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (!toast.actionLabel.isNullOrBlank() && toast.onAction != null) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accentColor.copy(alpha = 0.22f))
                            .border(0.8.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(50))
                            .clickable {
                                AppHapticFeedback.performHaptic(context)
                                toast.onAction.invoke()
                                MaQiToaster.dismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("maqi_top_toast_action"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = toast.actionLabel,
                            color = accentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
