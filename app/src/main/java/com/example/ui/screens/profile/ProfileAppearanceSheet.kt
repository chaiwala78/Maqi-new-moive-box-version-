package com.example.ui.screens.profile

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.util.AppLocaleManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.components.CharacterTheme
import com.example.ui.theme.AppHapticFeedback
import com.example.ui.theme.AppThemeConfig
import com.example.ui.theme.HapticStrength
import com.example.ui.theme.NavBarMode
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.hapticClickable

private val SurfaceColor = Color(0xFF16171A)
private val CardBorderColor = Color(0xFF232427)
private val PureBlackColor = Color(0xFF0A0A0C)
private val WhiteColor = Color(0xFFFFFFFF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileAppearanceSheet(
    visible: Boolean,
    onClose: () -> Unit,
    themesList: List<CharacterTheme>,
    sharedPrefs: SharedPreferences
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        val context = LocalContext.current
        val activeTheme = AppThemeConfig.characterThemeState.value
        val showLabels = AppThemeConfig.showLabelsState.value
        val isAmoledBlack = AppThemeConfig.amoledBlackState.value
        val currentThemeColor = AppThemeConfig.getThemeColor()

        val currentLangCode = AppLocaleManager.currentLanguageCode.value

        var showLanguageDialog by remember { mutableStateOf(false) }
        var showNavBarSheet by remember { mutableStateOf(false) }

        val sheetBgColor = if (isAmoledBlack) Color(0xFF000000) else PureBlackColor
        val cardBgColor = if (isAmoledBlack) Color(0xFF0C0C0F) else SurfaceColor
        val cardBorder = if (isAmoledBlack) Color(0xFF1E1E24) else CardBorderColor

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(sheetBgColor)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Top Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("appearance_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Close Appearance",
                            tint = WhiteColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Appearance & Themes",
                        color = WhiteColor,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                }

                // Scrollable Content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 32.dp)
                ) {
                    // 1. THEMES & COLOR PALETTES
                    Text(
                        text = "SELECT THEME PALETTE",
                        color = Color(0xFFA1A1AA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 10.dp)
                    )

                    // Horizontal Theme Cards
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(165.dp)
                    ) {
                        items(themesList) { character ->
                            val isSelected = activeTheme.equals(character.id, ignoreCase = true)
                            val activeThemeColor = when (character.id.uppercase()) {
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

                            val localResId = remember(character.id) {
                                val lowercaseName = when (character.id.uppercase()) {
                                    "CRIMSON" -> "luffy"
                                    "NEBULA" -> "gojo"
                                    "JADE" -> "tanjiro"
                                    "PHOENIX" -> "naruto"
                                    "ROSE" -> "anya"
                                    "WHITE" -> ""
                                    else -> character.id.lowercase()
                                }
                                if (lowercaseName.isNotEmpty()) {
                                    var resId = context.resources.getIdentifier(
                                        "img_theme_$lowercaseName",
                                        "drawable",
                                        context.packageName
                                    )
                                    if (resId == 0) {
                                        resId = context.resources.getIdentifier(
                                            lowercaseName,
                                            "drawable",
                                            context.packageName
                                        )
                                    }
                                    resId
                                } else 0
                            }

                            Card(
                                modifier = Modifier
                                    .width(115.dp)
                                    .fillMaxHeight()
                                    .hapticClickable {
                                        AppThemeConfig.updateTheme(context, character.id)
                                        Toast.makeText(
                                            context,
                                            "${character.name} Theme Activated!",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) activeThemeColor else Color(0xFF22242B)
                                ),
                                colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            if (character.id.uppercase() == "WHITE") {
                                                Brush.verticalGradient(
                                                    listOf(Color(0xFFFFFFFF), Color(0xFF2B2D33))
                                                )
                                            } else {
                                                Brush.linearGradient(colors = character.colors)
                                            }
                                        )
                                ) {
                                    if (localResId != 0) {
                                        Image(
                                            painter = painterResource(id = localResId),
                                            contentDescription = character.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .fillMaxHeight(0.65f)
                                                .align(Alignment.BottomCenter)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                                    )
                                                )
                                        )
                                    } else if (character.imageUrl.isNotEmpty()) {
                                        val cardRequest = remember(character.imageUrl) {
                                            ImageRequest.Builder(context)
                                                .data(character.imageUrl)
                                                .crossfade(true)
                                                .build()
                                        }
                                        AsyncImage(
                                            model = cardRequest,
                                            contentDescription = character.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .fillMaxHeight(0.65f)
                                                .align(Alignment.BottomCenter)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                                    )
                                                )
                                        )
                                    } else {
                                        // Minimalist card representation for White and custom gradients
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(12.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = if (character.id.uppercase() == "WHITE") Color(0xFF1E2028) else Color.White,
                                                    modifier = Modifier.size(32.dp)
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = character.name,
                                                    color = if (character.id.uppercase() == "WHITE") Color(0xFF1E2028) else Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = MazzardFontFamily
                                                )
                                            }
                                        }
                                    }

                                    // Card Footer / Selection check badge
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .background(
                                                    color = if (isSelected) activeThemeColor else Color.Black.copy(alpha = 0.4f),
                                                    shape = CircleShape
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isSelected) Color.Transparent else Color.White.copy(alpha = 0.3f),
                                                    shape = CircleShape
                                                )
                                                .align(Alignment.TopEnd),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Selected",
                                                    tint = if (character.id.uppercase() == "WHITE") Color.Black else Color.White,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                        }

                                        // Theme label on bottom of card
                                        if (character.id.uppercase() != "WHITE") {
                                            Text(
                                                text = character.name,
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.align(Alignment.BottomStart)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // 2. DISPLAY SETTINGS
                    Text(
                        text = stringResource(R.string.display_preferences),
                        color = Color(0xFFA1A1AA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 6.dp)
                    )

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = cardBgColor),
                        border = BorderStroke(1.dp, cardBorder)
                    ) {
                        Column {
                            // Switch 1: AMOLED Black
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.amoled_black),
                                        color = WhiteColor,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.amoled_black_desc),
                                        color = Color(0xFF8E8E93),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                                Switch(
                                    checked = isAmoledBlack,
                                    onCheckedChange = {
                                        AppThemeConfig.updateAmoledBlack(context, it)
                                        AppHapticFeedback.performHaptic(context, force = true)
                                        Toast.makeText(
                                            context,
                                            if (it) "AMOLED Black Activated" else "Standard Theme",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    modifier = Modifier.testTag("amoled_black_switch"),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = if (activeTheme.uppercase() == "WHITE") Color(0xFF09090B) else Color.White,
                                        checkedTrackColor = currentThemeColor,
                                        uncheckedThumbColor = Color(0xFF94A3B8),
                                        uncheckedTrackColor = Color(0xFF1E293B),
                                        uncheckedBorderColor = Color(0xFF475569)
                                    )
                                )
                            }

                            HorizontalDivider(color = cardBorder, thickness = 1.dp)

                            // Row 2: App Language
                            val langSubtitle = if (currentLangCode == "hi") stringResource(R.string.lang_hindi) else stringResource(R.string.lang_english)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        AppHapticFeedback.performHaptic(context, force = true)
                                        showLanguageDialog = true
                                    }
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.app_language),
                                        color = WhiteColor,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = langSubtitle,
                                        color = Color(0xFF8E8E93),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                            }

                            HorizontalDivider(color = cardBorder, thickness = 1.dp)

                            // Row 3: Navigation Bar
                            val navBarMode = AppThemeConfig.navBarModeState.value
                            val glowText = if (AppThemeConfig.glassGlowState.value) stringResource(R.string.glow_on) else stringResource(R.string.glow_off)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        AppHapticFeedback.performHaptic(context, force = true)
                                        showNavBarSheet = true
                                    }
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.navigation_bar),
                                        color = WhiteColor,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${navBarMode.title} · $glowText",
                                        color = Color(0xFF8E8E93),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                            }

                            HorizontalDivider(color = cardBorder, thickness = 1.dp)

                            // Switch 4: Blur & Glass Effect
                            val isBlurEnabled = AppThemeConfig.blurTransparencyState.value
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Blur & Glass Effect",
                                        color = WhiteColor,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Blur backgrounds & glass bars",
                                        color = Color(0xFF8E8E93),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                                Switch(
                                    checked = isBlurEnabled,
                                    onCheckedChange = {
                                        AppThemeConfig.updateBlurTransparency(context, it)
                                        AppHapticFeedback.performHaptic(context, force = true)
                                        Toast.makeText(
                                            context,
                                            if (it) "Blur & Glass On" else "Blur Off",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    modifier = Modifier.testTag("blur_effects_switch"),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = if (activeTheme.uppercase() == "WHITE") Color(0xFF09090B) else Color.White,
                                        checkedTrackColor = currentThemeColor,
                                        uncheckedThumbColor = Color(0xFF94A3B8),
                                        uncheckedTrackColor = Color(0xFF1E293B),
                                        uncheckedBorderColor = Color(0xFF475569)
                                    )
                                )
                            }

                            HorizontalDivider(color = cardBorder, thickness = 1.dp)

                            // Switch 4b: 3D Card Depth
                            val isCardDepthEnabled = AppThemeConfig.cardDepthState.value
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "3D Card Depth",
                                        color = WhiteColor,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "3D shadow & shine on posters",
                                        color = Color(0xFF8E8E93),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                                Switch(
                                    checked = isCardDepthEnabled,
                                    onCheckedChange = {
                                        AppThemeConfig.updateCardDepth(context, it)
                                        AppHapticFeedback.performHaptic(context, force = true)
                                        Toast.makeText(
                                            context,
                                            if (it) "3D Cards On" else "Normal Cards On",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    modifier = Modifier.testTag("card_depth_switch"),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = if (activeTheme.uppercase() == "WHITE") Color(0xFF09090B) else Color.White,
                                        checkedTrackColor = currentThemeColor,
                                        uncheckedThumbColor = Color(0xFF94A3B8),
                                        uncheckedTrackColor = Color(0xFF1E293B),
                                        uncheckedBorderColor = Color(0xFF475569)
                                    )
                                )
                            }

                            HorizontalDivider(color = cardBorder, thickness = 1.dp)

                            // Switch 4c: Aurora Background
                            val isAuroraMeshEnabled = AppThemeConfig.auroraMeshState.value
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Aurora Background",
                                        color = WhiteColor,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Animated color glow in background",
                                        color = Color(0xFF8E8E93),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                                Switch(
                                    checked = isAuroraMeshEnabled,
                                    onCheckedChange = {
                                        AppThemeConfig.updateAuroraMesh(context, it)
                                        AppHapticFeedback.performHaptic(context, force = true)
                                        Toast.makeText(
                                            context,
                                            if (it) "Aurora Glow On" else "Aurora Glow Off",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    modifier = Modifier.testTag("aurora_mesh_switch"),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = if (activeTheme.uppercase() == "WHITE") Color(0xFF09090B) else Color.White,
                                        checkedTrackColor = currentThemeColor,
                                        uncheckedThumbColor = Color(0xFF94A3B8),
                                        uncheckedTrackColor = Color(0xFF1E293B),
                                        uncheckedBorderColor = Color(0xFF475569)
                                    )
                                )
                            }

                            HorizontalDivider(color = cardBorder, thickness = 1.dp)

                            // Switch 5: Show Labels
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.show_labels),
                                        color = WhiteColor,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Show titles on tabs & posters",
                                        color = Color(0xFF8E8E93),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                                Switch(
                                    checked = showLabels,
                                    onCheckedChange = {
                                        AppThemeConfig.updateShowLabels(context, it)
                                        AppHapticFeedback.performHaptic(context, force = true)
                                    },
                                    modifier = Modifier.testTag("show_labels_switch"),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = if (activeTheme.uppercase() == "WHITE") Color(0xFF09090B) else Color.White,
                                        checkedTrackColor = currentThemeColor,
                                        uncheckedThumbColor = Color(0xFF94A3B8),
                                        uncheckedTrackColor = Color(0xFF1E293B),
                                        uncheckedBorderColor = Color(0xFF475569)
                                    )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // 3. ANIMATION SPEED & TRANSITION STYLE
                    Text(
                        text = "MOTION & TRANSITIONS",
                        color = Color(0xFFA1A1AA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 6.dp)
                    )

                    val animSpeed = AppThemeConfig.animSpeedState.value
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = cardBgColor),
                        border = BorderStroke(1.dp, cardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp)
                        ) {
                            // Top Row: Icon + Title & Dynamic Subtitle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFF2C2D38)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Speed,
                                        contentDescription = "Animation speed",
                                        tint = WhiteColor,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Animation Speed",
                                        color = WhiteColor,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val subtitleText = when (animSpeed) {
                                        "off" -> "Instant screen switch"
                                        "fast" -> "Fast & snappy"
                                        "smooth" -> "Smooth & cinematic"
                                        else -> "Normal speed"
                                    }
                                    Text(
                                        text = subtitleText,
                                        color = Color(0xFF8E8E93),
                                        fontSize = 12.sp,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // 4-Way Segmented Capsule for Animation Speed
                            AnimationSpeedSegmentedControl(
                                currentSpeed = animSpeed,
                                onSpeedSelected = { newSpeed ->
                                    AppThemeConfig.updateAnimSpeed(context, newSpeed)
                                    AppHapticFeedback.performHaptic(context, force = true)
                                }
                            )
                        }
                    }


                }
            }

            // Language Selection Dialog
            if (showLanguageDialog) {
                Dialog(
                    onDismissRequest = { showLanguageDialog = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    Box(
                        modifier = Modifier
                            .wrapContentHeight()
                            .fillMaxWidth(0.88f)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF141519))
                            .border(1.dp, Color(0xFF272935), RoundedCornerShape(24.dp))
                            .padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.select_app_language),
                                color = WhiteColor,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )

                            val languageOptions = listOf(
                                "en" to stringResource(R.string.lang_english),
                                "hi" to stringResource(R.string.lang_hindi)
                            )
                            languageOptions.forEach { (code, displayName) ->
                                val isLangSelected = currentLangCode == code
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isLangSelected) currentThemeColor.copy(alpha = 0.15f) else Color.Transparent)
                                        .hapticClickable {
                                            AppLocaleManager.setLanguage(context, code)
                                            showLanguageDialog = false
                                        }
                                        .padding(vertical = 12.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = displayName,
                                        color = if (isLangSelected) currentThemeColor else WhiteColor,
                                        fontSize = 15.sp,
                                        fontWeight = if (isLangSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontFamily = MazzardFontFamily
                                    )
                                    if (isLangSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Checked",
                                            tint = currentThemeColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Navigation Mode BottomSheet
            if (showNavBarSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showNavBarSheet = false },
                    containerColor = if (isAmoledBlack) Color(0xFF0F0F12) else Color(0xFF16171B),
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    dragHandle = {
                        BottomSheetDefaults.DragHandle(
                            color = Color(0xFF3F3F46)
                        )
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                    ) {
                        val currentMode = AppThemeConfig.navBarModeState.value
                        NavBarMode.entries.forEach { mode ->
                            val isSelected = mode == currentMode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isSelected) currentThemeColor.copy(alpha = 0.14f) else Color.Transparent
                                    )
                                    .clickable {
                                        AppThemeConfig.updateNavBarMode(context, mode)
                                        AppHapticFeedback.performHaptic(context, force = true)
                                        showNavBarSheet = false
                                    }
                                    .padding(horizontal = 16.dp, vertical = 18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = mode.title,
                                    color = if (isSelected) WhiteColor else Color(0xFFECECEF),
                                    fontSize = 16.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontFamily = MazzardFontFamily
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = currentThemeColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimationSpeedSegmentedControl(
    currentSpeed: String,
    onSpeedSelected: (String) -> Unit
) {
    val options = listOf(
        "off" to "Off",
        "fast" to "Fast",
        "normal" to "Normal",
        "smooth" to "Smooth"
    )
    val selectedIndex = options.indexOfFirst { it.first == currentSpeed }.coerceAtLeast(0)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF181820))
            .border(1.dp, Color(0xFF2C2D38), RoundedCornerShape(50))
            .padding(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, (id, label) ->
                val isSelected = id == currentSpeed

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(if (isSelected) WhiteColor else Color.Transparent)
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() }
                        ) {
                            onSpeedSelected(id)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) Color(0xFF09090B) else Color(0xFFE2E2E8),
                        fontSize = 12.sp,
                        maxLines = 1,
                        letterSpacing = (-0.2).sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = MazzardFontFamily
                    )
                }

                // Divider between non-selected adjacent segments
                if (index < options.lastIndex) {
                    val nextIsSelected = (index + 1) == selectedIndex
                    val showDivider = !isSelected && !nextIsSelected
                    if (showDivider) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(18.dp)
                                .background(Color(0xFF2E2F3A))
                        )
                    }
                }
            }
        }
    }
}
