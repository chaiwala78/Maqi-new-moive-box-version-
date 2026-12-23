package com.example.ui.components

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.AppThemeConfig
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs

/**
 * Centralized motion specs for MaQi that automatically respect the user's
 * Animation Speed setting ("off", "fast", "normal", "smooth") in AppThemeConfig.
 */
object MaQiMotion {
    val ExpressiveEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val ContainerCloseEase = CubicBezierEasing(0.32f, 0.04f, 0.20f, 1f)

    fun duration(baseMs: Int): Int {
        return AppThemeConfig.getAnimationDuration(baseMs)
    }

    fun <T> tweenSpec(baseMs: Int = 340): FiniteAnimationSpec<T> {
        val ms = duration(baseMs)
        return tween(durationMillis = ms, easing = ExpressiveEase)
    }

    fun <T> closeTweenSpec(baseMs: Int = 300): FiniteAnimationSpec<T> {
        val ms = duration(baseMs)
        return tween(durationMillis = ms, easing = ContainerCloseEase)
    }

    fun <T> springSpec(
        dampingRatio: Float = 0.82f,
        stiffness: Float = 380f
    ): FiniteAnimationSpec<T> {
        return when (AppThemeConfig.animSpeedState.value) {
            "off" -> tween(durationMillis = 0)
            "fast" -> spring(dampingRatio = 0.88f, stiffness = stiffness * 1.65f)
            "smooth" -> spring(dampingRatio = 0.78f, stiffness = stiffness * 0.65f)
            else -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
        }
    }
}

/**
 * Tracks the exact window-space bounds of the last tapped poster card so
 * Details screens can expand directly out of that card (Container Transform)
 * and collapse smoothly back into it on back navigation.
 */
object MaQiContainerOriginTracker {
    @Volatile
    private var lastPivotX: Float = 0.5f

    @Volatile
    private var lastPivotY: Float = 0.45f

    @Volatile
    private var lastCapturedAtMs: Long = 0L

    fun recordTapBounds(bounds: Rect, screenWidthPx: Float, screenHeightPx: Float) {
        if (screenWidthPx <= 0f || screenHeightPx <= 0f) return
        lastPivotX = (bounds.center.x / screenWidthPx).coerceIn(0.08f, 0.92f)
        lastPivotY = (bounds.center.y / screenHeightPx).coerceIn(0.10f, 0.90f)
        lastCapturedAtMs = System.currentTimeMillis()
    }

    fun currentTransformOrigin(): TransformOrigin {
        val age = System.currentTimeMillis() - lastCapturedAtMs
        return if (age in 0L..120_000L) {
            TransformOrigin(lastPivotX, lastPivotY)
        } else {
            TransformOrigin.Center
        }
    }
}

/**
 * Captures a card's screen bounds on pointer-down (without consuming click events)
 * so navigating to a details screen morphs from the card's exact visual position.
 */
fun Modifier.captureContainerOrigin(): Modifier = composed {
    val context = LocalContext.current
    val metrics = remember(context) { context.resources.displayMetrics }
    var cardBounds by remember { androidx.compose.runtime.mutableStateOf(Rect.Zero) }

    this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                cardBounds = coords.boundsInWindow()
            }
        }
        .pointerInput(metrics.widthPixels, metrics.heightPixels) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.pressed && !it.previousPressed }) {
                        if (cardBounds.width > 0f && cardBounds.height > 0f) {
                            MaQiContainerOriginTracker.recordTapBounds(
                                bounds = cardBounds,
                                screenWidthPx = metrics.widthPixels.toFloat(),
                                screenHeightPx = metrics.heightPixels.toFloat()
                            )
                        }
                    }
                }
            }
        }
}

/**
 * Tactile 3D touch-tilt press physics inspired by Mochy-Music's Press3D.
 * Tilts the card toward the exact point touched and springs back cleanly on release.
 * Never consumes pointer events, so clickable / combinedClickable / scrolling work undisturbed.
 */
fun Modifier.press3D(
    maxTilt: Float = 7f,
    pressedScale: Float = 0.965f,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled || AppThemeConfig.animSpeedState.value == "off") return@composed this

    val scope = rememberCoroutineScope()
    val rotX = remember { Animatable(0f) }
    val rotY = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    var sizePx by remember { androidx.compose.runtime.mutableStateOf(IntSize.Zero) }

    val tiltSpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 420f
        )
    }

    this
        .onGloballyPositioned { sizePx = it.size }
        .pointerInput(maxTilt, pressedScale) {
            awaitPointerEventScope {
                while (true) {
                    val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                    val down = downEvent.changes.firstOrNull { it.pressed && !it.previousPressed }
                    if (down != null && sizePx.width > 0 && sizePx.height > 0) {
                        val nx = ((down.position.x / sizePx.width) * 2f - 1f).coerceIn(-1f, 1f)
                        val ny = ((down.position.y / sizePx.height) * 2f - 1f).coerceIn(-1f, 1f)
                        scope.launch {
                            launch { rotY.animateTo(nx * maxTilt, tiltSpring) }
                            launch { rotX.animateTo(-ny * maxTilt, tiltSpring) }
                            launch { scale.animateTo(pressedScale, tiltSpring) }
                        }

                        var movedTooFar = false
                        val startPos = down.position
                        while (true) {
                            val next = awaitPointerEvent(PointerEventPass.Initial)
                            val change = next.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) break
                            val dist = (change.position - startPos).getDistance()
                            if (dist > 28f) {
                                movedTooFar = true
                                break
                            }
                        }

                        val releaseSpring = if (movedTooFar) {
                            spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f)
                        } else {
                            spring<Float>(dampingRatio = 0.62f, stiffness = 360f)
                        }
                        scope.launch {
                            launch { rotX.animateTo(0f, releaseSpring) }
                            launch { rotY.animateTo(0f, releaseSpring) }
                            launch { scale.animateTo(1f, releaseSpring) }
                        }
                    }
                }
            }
        }
        .graphicsLayer {
            rotationX = rotX.value
            rotationY = rotY.value
            scaleX = scale.value
            scaleY = scale.value
            cameraDistance = 14f * density
            transformOrigin = TransformOrigin.Center
        }
}

/**
 * Live 60fps phone tilt state (degrees for graphicsLayer rotationX / rotationY)
 * using hardware gravity/accelerometer sensor with gentle auto-recentering.
 * Read tiltX / tiltY ONLY inside graphicsLayer or Canvas to avoid recomposition.
 */
@Stable
class DeviceTiltState {
    var tiltX by mutableFloatStateOf(0f)
        internal set
    var tiltY by mutableFloatStateOf(0f)
        internal set
}

@Composable
fun rememberDeviceTilt(
    maxDegrees: Float = 10f,
    enabled: Boolean = true
): DeviceTiltState {
    val state = remember { DeviceTiltState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(context, lifecycleOwner, enabled, maxDegrees) {
        if (!enabled) {
            state.tiltX = 0f
            state.tiltY = 0f
            return@DisposableEffect onDispose {}
        }

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        var baselineX = Float.NaN
        var baselineY = Float.NaN
        var registered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val gx = event.values.getOrNull(0) ?: return
                val gy = event.values.getOrNull(1) ?: return
                if (baselineX.isNaN()) {
                    baselineX = gx
                    baselineY = gy
                    return
                }
                // Gently recenter toward current holding angle so card feels alive without staying crooked
                baselineX += (gx - baselineX) * 0.015f
                baselineY += (gy - baselineY) * 0.015f

                val targetY = (-(gx - baselineX) * 2.6f).coerceIn(-maxDegrees, maxDegrees)
                val targetX = ((gy - baselineY) * 2.2f).coerceIn(-maxDegrees, maxDegrees)

                state.tiltY += (targetY - state.tiltY) * 0.20f
                state.tiltX += (targetX - state.tiltX) * 0.20f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        fun startSensor() {
            if (!registered) {
                registered = sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            }
        }

        fun stopSensor() {
            if (registered) {
                sensorManager.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> startSensor()
                Lifecycle.Event.ON_PAUSE -> stopSensor()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        startSensor()

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopSensor()
        }
    }

    return state
}

/**
 * Mochy-Music inspired Spinning Blurred Version Ring.
 * Renders a luminous rotating orbital badge with repeated version typography curved
 * along a circular path, reacting smoothly to scroll zoom and optional blur glow.
 */
@Composable
fun MaQiVersionRing(
    versionLabel: String,
    accentColor: Color,
    scrollProgress: Float = 0f,
    size: Dp = 124.dp,
    modifier: Modifier = Modifier,
    centerContent: @Composable () -> Unit = {}
) {
    val infiniteTransition = rememberInfiniteTransition(label = "maqi_version_ring")
    val spinDuration = when (AppThemeConfig.animSpeedState.value) {
        "off" -> 0
        "fast" -> 12_000
        "smooth" -> 28_000
        else -> 18_000
    }
    val rotationAngle by if (spinDuration > 0) {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = spinDuration, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "version_ring_rotation"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val clampedScroll = scrollProgress.coerceIn(0f, 1f)
    val dynamicScale = 1f + (clampedScroll * 0.34f)
    val dynamicBlurDp = (clampedScroll * 10f).dp
    val ringText = remember(versionLabel) {
        val clean = versionLabel.uppercase()
        "MAQI $clean  •  MAQI $clean  •  MAQI $clean  •  "
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = dynamicScale
                scaleY = dynamicScale
                alpha = (1f - clampedScroll * 0.45f).coerceIn(0.25f, 1f)
            },
        contentAlignment = Alignment.Center
    ) {
        // Outer ambient glowing halo (blurred on Android 12+, radial soft glow fallback below)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Modifier.blur(12.dp + dynamicBlurDp)
                    } else Modifier
                )
        ) {
            val r = this.size.minDimension * 0.44f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.42f),
                        accentColor.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = r * 1.25f
                ),
                radius = r * 1.25f,
                center = center
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.55f),
                radius = r,
                center = center,
                style = Stroke(width = 3.dp.toPx())
            )
        }

        // Rotating circular orbital ring with curved version typography
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = rotationAngle
                }
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dynamicBlurDp > 0.5.dp) {
                        Modifier.blur(dynamicBlurDp)
                    } else Modifier
                )
        ) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val outerR = this.size.minDimension * 0.46f
            val innerR = this.size.minDimension * 0.31f
            val textR = (outerR + innerR) / 2f

            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.32f),
                radius = innerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )

            drawIntoCanvas { canvas ->
                val path = Path().apply {
                    addCircle(cx, cy, textR, Path.Direction.CW)
                }
                val circumference = (2.0 * PI * textR).toFloat()
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accentColor.copy(alpha = 0.92f).toArgb()
                    textSize = (this@Canvas.size.minDimension * 0.088f).coerceIn(18f, 34f)
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    letterSpacing = 0.14f
                }
                val measured = textPaint.measureText(ringText)
                val hOffset = if (measured > 0f) (circumference - measured) / 2f else 0f
                val vOffset = (textPaint.textSize * 0.34f)
                canvas.nativeCanvas.drawTextOnPath(ringText, path, hOffset.coerceAtLeast(0f), vOffset, textPaint)
            }
        }

        // Crisp center badge content
        centerContent()
    }
}
