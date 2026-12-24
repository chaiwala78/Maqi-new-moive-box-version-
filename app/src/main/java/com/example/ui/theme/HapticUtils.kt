package com.example.ui.theme

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * Haptic feedback strength levels matching reference design.
 */
enum class HapticStrength(val id: String, val label: String, val subtitle: String) {
    OFF("off", "Off", "Haptics disabled"),
    SOFT("soft", "Soft", "Subtle, battery-friendly"),
    MEDIUM("medium", "Medium", "Balanced, like system apps"),
    STRONG("strong", "Strong", "Crisp and pronounced");

    companion object {
        fun fromId(id: String?): HapticStrength {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SOFT
        }
    }
}

/**
 * Provides refined tactile feedback for user interactions across the app.
 * Dynamically respects the user's chosen strength level (Off, Soft, Medium, Strong).
 */
object AppHapticFeedback {

    fun performHaptic(
        context: Context,
        view: View? = null,
        strengthOverride: String? = null,
        force: Boolean = false
    ) {
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        val strengthId = strengthOverride ?: sharedPrefs.getString("haptic_strength", "soft") ?: "soft"
        val strength = HapticStrength.fromId(strengthId)

        if (strength == HapticStrength.OFF) return

        val isGloballyEnabled = sharedPrefs.getBoolean("haptic_feedback", true)
        if (!isGloballyEnabled && !force && strengthOverride == null) return

        try {
            // 1. Hardware Vibrator API
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator ?: context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }

            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val effect: VibrationEffect? = when (strength) {
                        HapticStrength.SOFT -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                            } else {
                                VibrationEffect.createOneShot(10L, 70)
                            }
                        }
                        HapticStrength.MEDIUM -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                            } else {
                                VibrationEffect.createOneShot(18L, 160)
                            }
                        }
                        HapticStrength.STRONG -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
                            } else {
                                VibrationEffect.createOneShot(32L, 255)
                            }
                        }
                        HapticStrength.OFF -> null
                    }

                    if (effect != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
                            vibrator.vibrate(effect, attrs)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val attrs = VibrationAttributes.Builder()
                                .setUsage(VibrationAttributes.USAGE_TOUCH)
                                .build()
                            vibrator.vibrate(effect, attrs)
                        } else {
                            vibrator.vibrate(effect)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    when (strength) {
                        HapticStrength.SOFT -> vibrator.vibrate(10L)
                        HapticStrength.MEDIUM -> vibrator.vibrate(20L)
                        HapticStrength.STRONG -> vibrator.vibrate(35L)
                        HapticStrength.OFF -> {}
                    }
                }
            }

            // 2. Hardware View level haptic trigger as complementary feedback
            view?.let {
                val feedbackConstant = when (strength) {
                    HapticStrength.SOFT -> HapticFeedbackConstants.CLOCK_TICK
                    HapticStrength.MEDIUM -> HapticFeedbackConstants.KEYBOARD_TAP
                    HapticStrength.STRONG -> HapticFeedbackConstants.LONG_PRESS
                    HapticStrength.OFF -> -1
                }
                if (feedbackConstant != -1) {
                    it.performHapticFeedback(
                        feedbackConstant,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING or
                                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                    )
                }
            }
        } catch (_: Exception) {
            // Graceful fallback on non-vibrating or restricted devices
        }
    }

    fun performKeyAction(context: Context, view: View? = null) {
        performHaptic(context, view = view)
    }
}

/**
 * Clickable modifier that triggers tactile haptic feedback respecting the user's chosen strength.
 */
fun Modifier.hapticClickable(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: androidx.compose.ui.semantics.Role? = null,
    onClick: () -> Unit
): Modifier = composed {
    val context = LocalContext.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    this.clickable(
        interactionSource = interactionSource,
        indication = ripple(bounded = true, color = Color.White.copy(alpha = 0.12f)),
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = role,
        onClick = {
            AppHapticFeedback.performHaptic(context, view = view)
            onClick()
        }
    )
}

/**
 * Clickable modifier with custom interaction source and indication that fires haptic feedback.
 */
fun Modifier.hapticClickable(
    interactionSource: MutableInteractionSource,
    indication: androidx.compose.foundation.Indication?,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: androidx.compose.ui.semantics.Role? = null,
    onClick: () -> Unit
): Modifier = composed {
    val context = LocalContext.current
    val view = LocalView.current
    this.clickable(
        interactionSource = interactionSource,
        indication = indication,
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = role,
        onClick = {
            AppHapticFeedback.performHaptic(context, view = view)
            onClick()
        }
    )
}

/**
 * Ultra-smooth iOS & Apple TV+ spring-physics tactile clickable interaction.
 * Gives a responsive native bounce feeling when tapped with natural spring physics
 * and triggers tactile feedback according to user's haptic strength preference.
 */
fun Modifier.bouncyClickable(
    pressedScale: Float = 0.965f,
    enabled: Boolean = true,
    hapticTick: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val context = LocalContext.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bouncy_scale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true, color = Color.White.copy(alpha = 0.12f)),
            enabled = enabled,
            onClick = {
                if (hapticTick) {
                    AppHapticFeedback.performHaptic(context, view = view)
                }
                onClick()
            }
        )
}

/**
 * Spring-physics clickable supporting both tap and long-press with tactile feedback.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.bouncyCombinedClickable(
    pressedScale: Float = 0.965f,
    enabled: Boolean = true,
    hapticTick: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val context = LocalContext.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bouncy_combined_scale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .combinedClickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true, color = Color.White.copy(alpha = 0.12f)),
            enabled = enabled,
            onLongClick = onLongClick?.let { handler ->
                {
                    if (hapticTick) {
                        AppHapticFeedback.performHaptic(context, view = view)
                    }
                    handler()
                }
            },
            onClick = {
                if (hapticTick) {
                    AppHapticFeedback.performHaptic(context, view = view)
                }
                onClick()
            }
        )
}

/**
 * Explicit alias for Apple-style spring bouncy clicks
 */
fun Modifier.appleBouncyClickable(
    pressedScale: Float = 0.965f,
    enabled: Boolean = true,
    hapticTick: Boolean = true,
    onClick: () -> Unit
): Modifier = bouncyClickable(
    pressedScale = pressedScale,
    enabled = enabled,
    hapticTick = hapticTick,
    onClick = onClick
)

/**
 * Returns a tactile feedback trigger lambda configured to user's chosen strength.
 */
@Composable
fun rememberHapticFeedback(): () -> Unit {
    val context = LocalContext.current
    val view = LocalView.current
    return remember(context, view) {
        {
            AppHapticFeedback.performHaptic(context, view = view)
        }
    }
}

/**
 * Lightweight, fluid press scale micro-interaction.
 * Uses hardware layer scaling and spring dynamics for responsive tactile feel
 * without triggering recompositions or visual clutter.
 */
fun Modifier.pressScaleEffect(
    pressedScale: Float = 0.96f,
    interactionSource: MutableInteractionSource? = null
): Modifier = composed {
    val effectiveSource = interactionSource ?: remember { MutableInteractionSource() }
    val isPressed by effectiveSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "press_scale_spring"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(if (interactionSource == null) Modifier.hoverable(effectiveSource) else Modifier)
}
