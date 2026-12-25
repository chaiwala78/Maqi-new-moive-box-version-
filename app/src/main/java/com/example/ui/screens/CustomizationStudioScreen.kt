package com.example.ui.screens

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

private val LayoutCanvasColor = com.example.ui.theme.MaQiDesign.Background
private val SurfaceCardColor = com.example.ui.theme.MaQiDesign.Card
private val BorderLineColor = Color(0xFF282B38)
private val MutedTextColor = Color(0xFF8E93A2)

/**
 * Layout & Navigation Bar Customization Screen (As seen in video attachment):
 * - Live interactive preview of the adaptive floating navigation bar.
 * - Options: Adaptive, Always Expanded, Always Compact, Classic.
 * - Glass Glow toggle: Adds soft light around the floating bar.
 * - 1-Tap Master Themes & Accent Colors.
 * - Done action button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizationStudioScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val triggerHaptic = rememberHapticFeedback()

    val currentNavBarMode = LocalNavBarMode.current
    val isGlassGlow = LocalGlassGlow.current
    val currentActiveColor = LocalThemeColor.current
    val currentMasterPreset = LocalMasterPreset.current
    val showLabels = LocalShowLabels.current

    // Local toggle state for the interactive preview box
    var isPreviewCompact by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Layout",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        color = Color.White
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("layout_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = LayoutCanvasColor)
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Button(
                    onClick = {
                        triggerHaptic()
                        onBackClick()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("layout_done_button"),
                    shape = RoundedCornerShape(26.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = currentActiveColor,
                        contentColor = LocalOnThemeColor.current
                    )
                ) {
                    Text(
                        text = "Done",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                }
            }
        },
        containerColor = LayoutCanvasColor,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 18.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item(key = "section_header_nav") {
                Text(
                    text = "Navigation Bar",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    color = Color.White,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )
            }

            // Interactive Video Mockup Preview
            item(key = "video_mockup_preview") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF14151D))
                        .border(1.dp, BorderLineColor, RoundedCornerShape(24.dp))
                        .padding(14.dp)
                ) {
                    // Wine/Crimson Mockup Content Cards (Exact look from video)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 60.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        repeat(2) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                repeat(3) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(
                                                        Color(0xFF4A1428),
                                                        Color(0xFF2E0C18)
                                                    )
                                                )
                                            )
                                    )
                                }
                            }
                        }
                    }

                    // Floating Interactive Navigation Bar inside preview
                    val previewEffectiveCompact = when (currentNavBarMode) {
                        NavBarMode.ALWAYS_COMPACT -> true
                        NavBarMode.ALWAYS_EXPANDED -> false
                        NavBarMode.CLASSIC -> false
                        NavBarMode.ADAPTIVE -> isPreviewCompact
                    }

                    val previewHeight by animateDpAsState(
                        targetValue = if (previewEffectiveCompact) 46.dp else 58.dp,
                        animationSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMediumLow),
                        label = "preview_height"
                    )

                    val previewPadding by animateDpAsState(
                        targetValue = if (previewEffectiveCompact) 32.dp else 12.dp,
                        animationSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMediumLow),
                        label = "preview_padding"
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = previewPadding)
                            .height(previewHeight)
                            .then(
                                if (isGlassGlow && currentNavBarMode != NavBarMode.CLASSIC) {
                                    Modifier.shadow(
                                        elevation = 16.dp,
                                        shape = RoundedCornerShape(28.dp),
                                        spotColor = currentActiveColor.copy(alpha = 0.5f),
                                        ambientColor = Color.Black
                                    )
                                } else {
                                    Modifier.shadow(
                                        elevation = 6.dp,
                                        shape = RoundedCornerShape(28.dp),
                                        ambientColor = Color.Black
                                    )
                                }
                            )
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color(0xF01A1B24))
                            .border(
                                1.dp,
                                if (isGlassGlow) currentActiveColor.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.12f),
                                RoundedCornerShape(28.dp)
                            )
                            .clickable {
                                triggerHaptic()
                                isPreviewCompact = !isPreviewCompact
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            // Home Tab (Active Pill)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(currentActiveColor.copy(alpha = 0.22f))
                                        .border(1.dp, currentActiveColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                        .padding(horizontal = 12.dp, vertical = 3.5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Home,
                                        contentDescription = null,
                                        tint = currentActiveColor,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                if (!previewEffectiveCompact) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Home",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = currentActiveColor
                                    )
                                }
                            }

                            // Search Tab
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = MutedTextColor,
                                    modifier = Modifier.size(19.dp)
                                )
                                if (!previewEffectiveCompact) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Search",
                                        fontSize = 9.sp,
                                        color = MutedTextColor
                                    )
                                }
                            }

                            // Library Tab
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BookmarkBorder,
                                    contentDescription = null,
                                    tint = MutedTextColor,
                                    modifier = Modifier.size(19.dp)
                                )
                                if (!previewEffectiveCompact) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Library",
                                        fontSize = 9.sp,
                                        color = MutedTextColor
                                    )
                                }
                            }

                            // Profile Tab
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PersonOutline,
                                    contentDescription = null,
                                    tint = MutedTextColor,
                                    modifier = Modifier.size(19.dp)
                                )
                                if (!previewEffectiveCompact) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Profile",
                                        fontSize = 9.sp,
                                        color = MutedTextColor
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tap the bar to try it. Scroll the preview to try adaptive sizing.",
                    fontSize = 12.sp,
                    color = MutedTextColor,
                    fontFamily = MazzardFontFamily,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(18.dp))
            }

            // Radio Options: Adaptive, Always Expanded, Always Compact, Classic
            items(NavBarMode.entries) { mode ->
                val isSelected = (mode == currentNavBarMode)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            triggerHaptic()
                            AppThemeConfig.updateNavBarMode(context, mode)
                        }
                        .padding(vertical = 14.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mode.title,
                            fontSize = 15.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = MazzardFontFamily,
                            color = Color.White
                        )
                    }

                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = currentActiveColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                HorizontalDivider(color = Color(0xFF1C1E28), thickness = 0.8.dp)
            }

            // Glass Glow Toggle Section (As in video)
            item(key = "glass_glow_row") {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Glass glow",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Adds soft light around the floating bar.",
                            fontSize = 12.sp,
                            color = MutedTextColor,
                            fontFamily = MazzardFontFamily
                        )
                    }

                    Switch(
                        checked = isGlassGlow,
                        onCheckedChange = { checked ->
                            triggerHaptic()
                            AppThemeConfig.updateGlassGlow(context, checked)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = LocalOnThemeColor.current,
                            checkedTrackColor = currentActiveColor
                        )
                    )
                }
                HorizontalDivider(color = Color(0xFF1C1E28), thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(18.dp))
            }

            // Animation Speed Selector (Off / Fast / Normal / Cinematic)
            item(key = "animation_speed_section") {
                val currentAnimSpeed = LocalAnimSpeed.current
                val speedOptions = remember {
                    listOf(
                        Triple("off", "Off", "Instant"),
                        Triple("fast", "Fast", "Snappy"),
                        Triple("normal", "Normal", "Balanced"),
                        Triple("smooth", "Cinematic", "Lush")
                    )
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Animation Speed",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Tune Container Morph, Hero Blur-Wipe & Card physics speed.",
                        fontSize = 12.sp,
                        color = MutedTextColor,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        speedOptions.forEach { (key, title, sub) ->
                            val selected = currentAnimSpeed == key
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        triggerHaptic()
                                        AppThemeConfig.updateAnimSpeed(context, key)
                                    }
                                    .testTag("anim_speed_$key"),
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) currentActiveColor.copy(alpha = 0.18f) else SurfaceCardColor,
                                border = BorderStroke(
                                    width = if (selected) 1.3.dp else 1.dp,
                                    color = if (selected) currentActiveColor else BorderLineColor
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = title,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        fontFamily = MazzardFontFamily,
                                        color = if (selected) currentActiveColor else Color.White,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = sub,
                                        fontSize = 9.5.sp,
                                        fontFamily = MazzardFontFamily,
                                        color = MutedTextColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
                HorizontalDivider(color = Color(0xFF1C1E28), thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(20.dp))
            }

            // Accent Color Chooser (To change the pill & glow color)
            item(key = "accent_color_section") {
                Text(
                    text = "Color Palette",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    color = Color.White,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                val availableColors = listOf(
                    Triple("CRIMSON", Color(0xFFE50914), "Ruby Red"),
                    Triple("ROSE", Color(0xFFFF2B66), "Neon Magenta"),
                    Triple("AZURE", Color(0xFF00A8E1), "Electric Cyan"),
                    Triple("NEBULA", Color(0xFFBD00FF), "Neon Purple"),
                    Triple("PHOENIX", Color(0xFFFF640A), "Anime Orange"),
                    Triple("JADE", Color(0xFF00C853), "Emerald Green"),
                    Triple("GOLD", Color(0xFFFFD700), "Cyber Gold"),
                    Triple("WHITE", Color(0xFFFFFFFF), "Pure Minimal")
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(availableColors) { (key, color, label) ->
                        val isColorSelected = (color == currentActiveColor)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable {
                                triggerHaptic()
                                AppThemeConfig.updateTheme(context, key)
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .then(
                                        if (isColorSelected) {
                                            Modifier.border(2.5.dp, Color.White, CircleShape)
                                        } else {
                                            Modifier.border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isColorSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = if (color == Color.White || color == Color(0xFFFFD700)) Color.Black else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = label,
                                fontSize = 10.sp,
                                color = if (isColorSelected) Color.White else MutedTextColor
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }
}
