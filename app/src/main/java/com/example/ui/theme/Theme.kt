package com.example.ui.theme

import android.app.Activity
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val LocalShowLabels = compositionLocalOf { true }
val LocalSeeAllClick = compositionLocalOf<(String, List<com.example.data.model.Anime>) -> Unit> { { _, _ -> } }
val LocalThemeColor = compositionLocalOf { Color(0xFFFFFFFF) }
val LocalOnThemeColor = compositionLocalOf { Color(0xFF09090B) }
val LocalThemeContainerColor = compositionLocalOf { Color(0xFF26262B) }
val LocalThemeAccentGradient = compositionLocalOf { listOf(Color(0xFFFFFFFF), Color(0xFFCBD5E1)) }
val LocalThemeGlowColor = compositionLocalOf { Color(0x66FFFFFF) }
val LocalThemeName = compositionLocalOf { "WHITE" }
val LocalAmoledBlack = compositionLocalOf { true }
val LocalAppBackground = compositionLocalOf { PureBlack }
val LocalBlurTransparency = compositionLocalOf { false }
val LocalAnimSpeed = compositionLocalOf { "normal" }

enum class NavBarMode(val id: String, val title: String) {
    ADAPTIVE("ADAPTIVE", "Adaptive"),
    ALWAYS_EXPANDED("ALWAYS_EXPANDED", "Always Expanded"),
    ALWAYS_COMPACT("ALWAYS_COMPACT", "Always Compact"),
    CLASSIC("CLASSIC", "Classic")
}

val LocalNavBarMode = compositionLocalOf { NavBarMode.CLASSIC }
val LocalGlassGlow = compositionLocalOf { false }
val LocalMasterPreset = compositionLocalOf { "DEFAULT" }
val LocalCardDepth = compositionLocalOf { false }
val LocalAuroraMesh = compositionLocalOf { false }

object AppThemeConfig {
    val characterThemeState = mutableStateOf("WHITE")
    val showLabelsState = mutableStateOf(true)
    val amoledBlackState = mutableStateOf(true)
    val blurTransparencyState = mutableStateOf(false)
    val cardDepthState = mutableStateOf(false)
    val auroraMeshState = mutableStateOf(false)
    val animSpeedState = mutableStateOf("normal")
    val navBarModeState = mutableStateOf(NavBarMode.CLASSIC)
    val glassGlowState = mutableStateOf(false)
    val masterPresetState = mutableStateOf("DEFAULT")
    val isCompactScrolled = mutableStateOf(false)
    val isProfileSubScreenOpen = mutableStateOf(false)
    val requestedProfileSubScreen = mutableStateOf<String?>(null)
    val isFullscreenPlayerActive = mutableStateOf(false)

    fun applyImmersiveFullscreen(activity: Activity?, enabled: Boolean) {
        isFullscreenPlayerActive.value = enabled
        val act = activity ?: return
        val window = act.window ?: return
        val decorView = window.decorView ?: return
        val controller = WindowCompat.getInsetsController(window, decorView)
        if (enabled) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val lp = window.attributes
                if (lp.layoutInDisplayCutoutMode != android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                    lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    window.attributes = lp
                }
            }
            controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            @Suppress("DEPRECATION")
            decorView.systemUiVisibility = (
                android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
            )
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
            @Suppress("DEPRECATION")
            decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_VISIBLE
            controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    fun setCompactScrolled(scrolled: Boolean) {
        isCompactScrolled.value = scrolled
    }

    private var isInitialized = false

    fun initialize(context: Context) {
        if (isInitialized) return
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        if (!sharedPrefs.getBoolean("perf_defaults_v2_applied", false)) {
            sharedPrefs.edit()
                .putBoolean("blur_transparency_enabled", false)
                .putBoolean("maqi_card_depth_enabled", false)
                .putBoolean("maqi_aurora_mesh_enabled", false)
                .putString("nav_bar_mode", NavBarMode.CLASSIC.name)
                .putBoolean("glass_glow", false)
                .putBoolean("perf_defaults_v2_applied", true)
                .apply()
        }
        val savedTheme = sharedPrefs.getString("character_theme", "WHITE") ?: "WHITE"
        val normalized = when (savedTheme.uppercase()) {
            "DEFAULT", "DEFAULT_DARK" -> "WHITE"
            else -> savedTheme.uppercase()
        }
        characterThemeState.value = normalized
        showLabelsState.value = sharedPrefs.getBoolean("show_labels", true)
        amoledBlackState.value = sharedPrefs.getBoolean("amoled_black", true)
        blurTransparencyState.value = sharedPrefs.getBoolean("blur_transparency_enabled", false)
        cardDepthState.value = sharedPrefs.getBoolean("maqi_card_depth_enabled", false)
        auroraMeshState.value = sharedPrefs.getBoolean("maqi_aurora_mesh_enabled", false)
        animSpeedState.value = sharedPrefs.getString("anim_speed", "normal") ?: "normal"

        val savedMode = sharedPrefs.getString("nav_bar_mode", NavBarMode.CLASSIC.name) ?: NavBarMode.CLASSIC.name
        navBarModeState.value = try { NavBarMode.valueOf(savedMode) } catch (_: Exception) { NavBarMode.CLASSIC }
        glassGlowState.value = sharedPrefs.getBoolean("glass_glow", false)
        masterPresetState.value = sharedPrefs.getString("master_preset", "DEFAULT") ?: "DEFAULT"
        isInitialized = true
    }

    fun updateNavBarMode(context: Context, mode: NavBarMode) {
        navBarModeState.value = mode
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putString("nav_bar_mode", mode.name).apply()
    }

    fun updateGlassGlow(context: Context, enabled: Boolean) {
        glassGlowState.value = enabled
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putBoolean("glass_glow", enabled).apply()
    }

    fun updateMasterPreset(context: Context, preset: String) {
        masterPresetState.value = preset
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putString("master_preset", preset).apply()
    }

    fun updateAmoledBlack(context: Context, enabled: Boolean) {
        amoledBlackState.value = enabled
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putBoolean("amoled_black", enabled).apply()
    }

    fun updateBlurTransparency(context: Context, enabled: Boolean) {
        blurTransparencyState.value = enabled
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putBoolean("blur_transparency_enabled", enabled).apply()
    }

    fun updateCardDepth(context: Context, enabled: Boolean) {
        cardDepthState.value = enabled
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putBoolean("maqi_card_depth_enabled", enabled).apply()
    }

    fun updateAuroraMesh(context: Context, enabled: Boolean) {
        auroraMeshState.value = enabled
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putBoolean("maqi_aurora_mesh_enabled", enabled).apply()
    }

    fun updateAnimSpeed(context: Context, speed: String) {
        animSpeedState.value = speed
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putString("anim_speed", speed).apply()
    }

    fun getAnimationDuration(baseMs: Int = 300): Int {
        return when (animSpeedState.value) {
            "off" -> 0
            "fast" -> (baseMs * 0.55f).toInt().coerceAtLeast(80)
            "normal" -> baseMs
            "smooth" -> (baseMs * 1.5f).toInt()
            else -> baseMs
        }
    }

    fun getBackgroundColor(): Color {
        return if (amoledBlackState.value) Color(0xFF000000) else PureBlack
    }

    fun getSurfaceColor(): Color {
        return if (amoledBlackState.value) Color(0xFF08080A) else DeepGrey
    }

    fun getCardColor(): Color {
        return if (amoledBlackState.value) Color(0xFF0F0F13) else DarkCardGrey
    }

    fun updateTheme(context: Context, theme: String) {
        val finalTheme = when (theme.uppercase()) {
            "DEFAULT", "DEFAULT_DARK" -> "WHITE"
            else -> theme.uppercase()
        }
        characterThemeState.value = finalTheme
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putString("character_theme", finalTheme).commit()
        try {
            com.example.data.FirestoreUserDataSyncManager.onUserThemeChanged(finalTheme)
        } catch (e: Exception) {
            // Ignore if sync manager not initialized
        }
    }

    fun updateShowLabels(context: Context, show: Boolean) {
        showLabelsState.value = show
        val sharedPrefs = context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putBoolean("show_labels", show).apply()
    }

    fun getThemeColor(theme: String = characterThemeState.value): Color {
        return when (theme.uppercase()) {
            "WHITE" -> Color(0xFFFFFFFF)
            "CRIMSON", "LUFFY" -> Color(0xFFE50914)
            "NEBULA", "GOJO" -> Color(0xFFBD00FF)
            "JADE", "TANJIRO" -> Color(0xFF00C853)
            "AZURE", "SOLO" -> Color(0xFF00B0FF)
            "PHOENIX", "NARUTO" -> Color(0xFFFF5722)
            "GOLD", "SAITAMA" -> Color(0xFFFFD700)
            "ROSE", "ANYA" -> Color(0xFFFF7BB0)
            else -> Color(0xFFE50914)
        }
    }

    /**
     * High-contrast content color (text & icons) that sits on top of the active theme background/buttons.
     * When WHITE or bright themes are selected, returns Pure Black (0xFF09090B).
     */
    fun getOnThemeColor(theme: String = characterThemeState.value): Color {
        return when (theme.uppercase()) {
            "WHITE", "GOLD", "SAITAMA" -> Color(0xFF09090B)
            else -> Color(0xFFFFFFFF)
        }
    }

    /**
     * Returns the 6-character hex code (without # by default) corresponding to the user's active theme.
     * Supports embedding dynamic colors into player web templates and query parameters.
     */
    fun getThemeHexColor(theme: String = characterThemeState.value, withHash: Boolean = false): String {
        val hex = when (theme.uppercase()) {
            "WHITE" -> "FFFFFF"
            "CRIMSON", "LUFFY" -> "E50914"
            "NEBULA", "GOJO" -> "BD00FF"
            "JADE", "TANJIRO" -> "00C853"
            "AZURE", "SOLO" -> "00B0FF"
            "PHOENIX", "NARUTO" -> "FF5722"
            "GOLD", "SAITAMA" -> "FFD700"
            "ROSE", "ANYA" -> "FF7BB0"
            else -> "E50914"
        }
        return if (withHash) "#$hex" else hex
    }

    /**
     * Returns standard color names (e.g. red, purple, blue, green, orange, yellow, pink, white)
     * for embed servers that prefer named color keywords over hex codes.
     */
    fun getThemeColorName(theme: String = characterThemeState.value): String {
        return when (theme.uppercase()) {
            "WHITE" -> "white"
            "CRIMSON", "LUFFY" -> "red"
            "NEBULA", "GOJO" -> "purple"
            "JADE", "TANJIRO" -> "green"
            "AZURE", "SOLO" -> "blue"
            "PHOENIX", "NARUTO" -> "orange"
            "GOLD", "SAITAMA" -> "yellow"
            "ROSE", "ANYA" -> "pink"
            else -> "red"
        }
    }
}

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    AppThemeConfig.initialize(context)

    val characterTheme = AppThemeConfig.characterThemeState.value
    val showLabels = AppThemeConfig.showLabelsState.value
    val isAmoled = AppThemeConfig.amoledBlackState.value

    val currentBackground = if (isAmoled) Color(0xFF000000) else PureBlack
    val currentSurface = if (isAmoled) Color(0xFF08080A) else DeepGrey
    val currentCard = if (isAmoled) Color(0xFF0F0F13) else DarkCardGrey

    // Dynamic character and color themes
    val primaryColor = when (characterTheme.uppercase()) {
        "WHITE" -> Color(0xFFFFFFFF) // Frost / Pure Minimalist White
        "CRIMSON", "LUFFY" -> Color(0xFFE50914) // Blood Crimson Red
        "NEBULA", "GOJO" -> Color(0xFFBD00FF) // Celestial Nebula Purple
        "JADE", "TANJIRO" -> Color(0xFF00C853) // Jade Hinokami Green
        "AZURE", "SOLO" -> Color(0xFF00B0FF) // Shadow Monarch Azure Blue
        "PHOENIX", "NARUTO" -> Color(0xFFFF5722) // Blazing Phoenix Flame Orange
        "GOLD", "SAITAMA" -> Color(0xFFFFD700) // One Punch Absolute Gold
        "ROSE", "ANYA" -> Color(0xFFFF7BB0) // Starlight Rose Pink
        else -> Color(0xFFE50914)
    }

    val activeTabColor = when (characterTheme.uppercase()) {
        "WHITE" -> Color(0xFF26262B)
        "CRIMSON", "LUFFY" -> Color(0xFF3B080A)
        "NEBULA", "GOJO" -> Color(0xFF1E0733)
        "JADE", "TANJIRO" -> Color(0xFF0A2B15)
        "AZURE", "SOLO" -> Color(0xFF051C33)
        "PHOENIX", "NARUTO" -> Color(0xFF33140A)
        "GOLD", "SAITAMA" -> Color(0xFF3B3205)
        "ROSE", "ANYA" -> Color(0xFF331522)
        else -> Color(0xFF3B080A)
    }

    val accentGradient = when (characterTheme.uppercase()) {
        "WHITE" -> listOf(Color(0xFFFFFFFF), Color(0xFFCBD5E1))
        "CRIMSON", "LUFFY" -> listOf(Color(0xFFE50914), Color(0xFFFF2E3D))
        "NEBULA", "GOJO" -> listOf(Color(0xFFBD00FF), Color(0xFFE056FD))
        "JADE", "TANJIRO" -> listOf(Color(0xFF00C853), Color(0xFF69F0AE))
        "AZURE", "SOLO" -> listOf(Color(0xFF00B0FF), Color(0xFF40C4FF))
        "PHOENIX", "NARUTO" -> listOf(Color(0xFFFF5722), Color(0xFFFF9100))
        "GOLD", "SAITAMA" -> listOf(Color(0xFFFFD700), Color(0xFFFFAB00))
        "ROSE", "ANYA" -> listOf(Color(0xFFFF7BB0), Color(0xFFFF4081))
        else -> listOf(Color(0xFFE50914), Color(0xFFFF2E3D))
    }

    val glowColor = if (characterTheme.uppercase() == "WHITE") Color(0x66FFFFFF) else primaryColor.copy(alpha = 0.4f)

    val onPrimaryColor = when (characterTheme.uppercase()) {
        "WHITE", "GOLD", "SAITAMA" -> Color(0xFF09090B)
        else -> PureWhite
    }

    val liveColorScheme = darkColorScheme(
        primary = primaryColor,
        secondary = MaQiDesign.Card,
        background = currentBackground,
        surface = MaQiDesign.Surface,
        surfaceVariant = MaQiDesign.Card,
        surfaceContainerLowest = MaQiDesign.Background,
        surfaceContainerLow = Color(0xFF0A0A0D),
        surfaceContainer = MaQiDesign.Surface,
        surfaceContainerHigh = MaQiDesign.Card,
        surfaceContainerHighest = MaQiDesign.CardElevated,
        primaryContainer = activeTabColor,
        onPrimary = onPrimaryColor,
        onBackground = PureWhite,
        onSurface = PureWhite,
        onSurfaceVariant = LightGreyText,
        outline = MaQiDesign.BorderStrong,
        outlineVariant = MaQiDesign.Border,
        error = MaQiDesign.Danger
    )

    val isFullscreenPlayer = AppThemeConfig.isFullscreenPlayerActive.value
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity
            val window = activity?.window
            if (window != null) {
                if (isFullscreenPlayer) {
                    AppThemeConfig.applyImmersiveFullscreen(activity, true)
                } else {
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = false
                        isAppearanceLightNavigationBars = false
                    }
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalShowLabels provides showLabels,
        LocalThemeColor provides primaryColor,
        LocalOnThemeColor provides onPrimaryColor,
        LocalThemeContainerColor provides activeTabColor,
        LocalThemeAccentGradient provides accentGradient,
        LocalThemeGlowColor provides glowColor,
        LocalThemeName provides characterTheme,
        LocalAmoledBlack provides isAmoled,
        LocalAppBackground provides currentBackground,
        LocalBlurTransparency provides AppThemeConfig.blurTransparencyState.value,
        LocalCardDepth provides AppThemeConfig.cardDepthState.value,
        LocalAuroraMesh provides AppThemeConfig.auroraMeshState.value,
        LocalAnimSpeed provides AppThemeConfig.animSpeedState.value,
        LocalNavBarMode provides AppThemeConfig.navBarModeState.value,
        LocalGlassGlow provides AppThemeConfig.glassGlowState.value,
        LocalMasterPreset provides AppThemeConfig.masterPresetState.value
    ) {
        MaterialTheme(
            colorScheme = liveColorScheme,
            shapes = MaQiShapes,
            typography = Typography,
            content = content
        )
    }
}

// Custom Extension function to easily apply a premium glassmorphism effect to any Composable
fun Modifier.premiumGlass(
    shape: Shape,
    backgroundColor: Color = GlassCardBackground,
    borderColor: Color = PremiumGlassBorder,
    borderWidth: Dp = 1.dp
): Modifier = this
    .clip(shape)
    .background(
        if (AppThemeConfig.blurTransparencyState.value) backgroundColor
        else if (AppThemeConfig.amoledBlackState.value) Color(0xFF0C0C10)
        else Color(0xFF16161D)
    )
    .border(borderWidth, borderColor, shape)

