package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.api.FranchiseItem
import com.example.ui.theme.*

/**
 * Modern Cinematic Universe & Franchise Spotlight Hub.
 * Matches AniFlux OLED aesthetic: dark glassmorphic containers, subtle glowing ambient neon
 * halos, badge indicators, and dynamic franchise artwork.
 * Fully configurable via Cloudflare Worker JSON (Anime, TV Series, Cartoons, Movies).
 */
@Composable
fun FranchiseSpotlightSection(
    franchiseList: List<FranchiseItem>,
    onFranchiseClick: (FranchiseItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (franchiseList.isEmpty()) return

    val lazyListState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("franchise_spotlight_section")
    ) {
        // Section Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFFF5252), Color(0xFFFF7A00))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }

                Column {
                    Text(
                        text = "FRANCHISES & UNIVERSES",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = MazzardFontFamily,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = "Anime, TV Series, Cartoons & Cinematic Worlds",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Horizontal Carousel of Cinematic Universe Cards
        LazyRow(
            state = lazyListState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(
                items = franchiseList,
                key = { it.id.ifBlank { it.displayTitle } },
                contentType = { "franchise_card" }
            ) { item ->
                CinematicFranchiseCard(
                    item = item,
                    onClick = { onFranchiseClick(item) }
                )
            }
        }
    }
}

@Composable
fun CinematicFranchiseCard(
    item: FranchiseItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = remember(item.displayColor) {
        try {
            Color(android.graphics.Color.parseColor(item.displayColor))
        } catch (_: Exception) {
            Color(0xFFFF7A00)
        }
    }

    val imageModel = remember(item.id, item.displayImage) {
        val raw = item.displayImage.trim()
        when {
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            raw.isNotBlank() -> raw
            item.id.equals("naruto", ignoreCase = true) -> R.drawable.naruto
            item.id.equals("dragon_ball", ignoreCase = true) || item.id.contains("goku", ignoreCase = true) -> R.drawable.img_theme_tanjiro
            item.id.equals("one_piece", ignoreCase = true) || item.id.contains("luffy", ignoreCase = true) -> R.drawable.img_theme_luffy
            item.id.equals("jujutsu_kaisen", ignoreCase = true) || item.id.contains("gojo", ignoreCase = true) -> R.drawable.gojo
            else -> "https://images.unsplash.com/photo-1578632767115-351597cf2477?w=600&auto=format&fit=crop"
        }
    }

    val cardShape = RoundedCornerShape(16.dp)

    Card(
        modifier = modifier
            .width(192.dp)
            .height(118.dp)
            .bouncyClickable(pressedScale = 0.94f) { onClick() }
            .testTag("franchise_card_${item.id}"),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111116)),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.55f),
                    Color.White.copy(alpha = 0.10f)
                )
            )
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Dynamic subtle ambient glow behind the card
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            center = Offset(140f, 60f),
                            radius = 280f
                        )
                    )
            )

            // Right-aligned artwork / poster crop
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.CenterEnd
            ) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = item.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.78f)
                        .align(Alignment.CenterEnd)
                )
            }

            // High-legibility Multi-directional Vignette Gradients
            // 1. Horizontal dark-to-transparent scrim (ensures text on left is always ultra-clear)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF0C0C10),
                                Color(0xFF0C0C10).copy(alpha = 0.92f),
                                Color(0xFF0C0C10).copy(alpha = 0.40f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // 2. Vertical bottom dark scrim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF08080C).copy(alpha = 0.60f),
                                Color(0xFF08080C).copy(alpha = 0.96f)
                            )
                        )
                    )
            )

            // Content Overlay
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Row: Type/Badge pill + explore arrow
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val badgeLabel = item.badge?.takeIf { it.isNotBlank() }
                        ?: item.type?.takeIf { it.isNotBlank() && !it.equals("all", ignoreCase = true) }?.uppercase()
                        ?: "UNIVERSE"

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1A1A22).copy(alpha = 0.88f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Text(
                            text = badgeLabel.uppercase(),
                            color = Color.White.copy(alpha = 0.95f),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            letterSpacing = 0.3.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.15f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Open",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }

                // Bottom: Title & Explore link
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = item.displayTitle.uppercase(),
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        letterSpacing = 0.4.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Explore Saga",
                            color = accentColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(9.dp)
                        )
                    }
                }
            }
        }
    }
}
