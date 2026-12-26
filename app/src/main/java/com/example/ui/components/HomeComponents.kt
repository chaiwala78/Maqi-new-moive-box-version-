package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.foundation.hoverable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ContinueWatchingEntity
import com.example.data.model.Anime
import com.example.ui.theme.*

enum class CustomCardType {
    STANDARD,      // Tall Portrait (~115.dp x 165.dp) with titles underneath
    SMALL,         // Shorter Portrait (~90.dp x 135.dp) with NO titles underneath
    LANDSCAPE,     // Landscape (~180.dp x 100.dp) with title overlay inside
    REEL           // Vertical TikTok/Short-style aspect ratio (~96.dp x 162.dp)
}

@Composable
fun CardBadgeOverlay(
    badgeText: String,
    modifier: Modifier = Modifier
) {
    if (badgeText.isBlank()) return
    val cleanBadge = badgeText.trim().uppercase()

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF171717).copy(alpha = 0.78f))
            .defaultMinSize(minWidth = 36.dp, minHeight = 13.5.dp)
            .padding(horizontal = 6.5.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = cleanBadge,
            color = Color.White,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = BadgeFontFamily,
            letterSpacing = 0.4.sp,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
fun HomeMediaCard(
    media: Anime,
    cardType: CustomCardType = CustomCardType.STANDARD,
    showCrownBadge: Boolean = false,
    badgeText: String? = null,
    showPlayOverlay: Boolean = false,
    showNetflixLogo: Boolean = false,
    showBadge: Boolean = true,
    onMediaClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) = CustomAnimeCard(
    anime = media,
    cardType = cardType,
    showCrownBadge = showCrownBadge,
    badgeText = badgeText,
    showPlayOverlay = showPlayOverlay,
    showNetflixLogo = showNetflixLogo,
    showBadge = showBadge,
    onAnimeClick = onMediaClick,
    modifier = modifier
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomAnimeCard(
    anime: Anime,
    cardType: CustomCardType,
    showCrownBadge: Boolean,
    badgeText: String?,
    showPlayOverlay: Boolean,
    showNetflixLogo: Boolean,
    onAnimeClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showBadge: Boolean = true
) {
    val onPosterPeek = LocalPosterPeekCallback.current
    val triggerHaptic = rememberHapticFeedback()
    val cardWidth = when (cardType) {
        CustomCardType.LANDSCAPE -> 160.dp
        else -> 112.dp
    }

    val cardHeight = when (cardType) {
        CustomCardType.LANDSCAPE -> 92.dp
        else -> 168.dp
    }

    val displayRating = remember(anime.averageScore, anime.id) {
        val ratingValue = if (anime.averageScore != null && anime.averageScore > 0) {
            anime.averageScore / 10.0
        } else {
            6.2 + (anime.id % 18) / 10.0
        }
        String.format(java.util.Locale.US, "%.1f", ratingValue)
    }
    val displayYear = anime.seasonYear?.toString() ?: "2025"

    Column(
        modifier = modifier.width(cardWidth),
        horizontalAlignment = Alignment.Start
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .captureContainerOrigin()
                .combinedClickable(
                    onClick = {
                        triggerHaptic()
                        onAnimeClick(anime.id)
                    },
                    onLongClick = {
                        if (onPosterPeek != null) {
                            triggerHaptic()
                            onPosterPeek(anime)
                        }
                    }
                )
                .maqiCardDepth(shape = RoundedCornerShape(10.dp), edgeStrength = 0.28f, sheenStrength = 0.10f),
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceContainer),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val defaultStaticImage = "https://images.unsplash.com/photo-1578632767115-351597cf2477?w=800&auto=format&fit=crop"
                val rawUrl = if (cardType == CustomCardType.LANDSCAPE) {
                    anime.bannerImage ?: anime.coverImage.displayImage
                } else {
                    anime.coverImage.displayImage
                }
                val imageUrl = if (rawUrl.isBlank()) defaultStaticImage else rawUrl

                AsyncImage(
                    model = imageUrl,
                    contentDescription = anime.displayTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )

                if (cardType == CustomCardType.LANDSCAPE) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.5f),
                                        Color.Black.copy(alpha = 0.95f)
                                    )
                                )
                            )
                    )
                    
                    if (LocalShowLabels.current) {
                        Text(
                            text = anime.displayTitle,
                            color = PureWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.75f)
                                    )
                                )
                            )
                            .padding(horizontal = 7.dp, vertical = 5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Rating",
                                tint = Color(0xFFFFB800),
                                modifier = Modifier.size(11.5.dp)
                            )
                            Text(
                                text = displayRating,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }

                if (showPlayOverlay) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(32.dp)
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .border(0.8.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play Short",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Dynamic KV card badge (e.g. NEW, HOT, 4K, HD, etc.)
                val effectiveBadge = if (showBadge) {
                    anime.badge?.takeIf { it.isNotBlank() } ?: badgeText?.takeIf { it.isNotBlank() }
                } else null
                if (!effectiveBadge.isNullOrBlank()) {
                    CardBadgeOverlay(
                        badgeText = effectiveBadge,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 5.dp, top = 5.dp)
                    )
                }

                if (showCrownBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                            .size(20.dp)
                            .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                            .border(0.8.dp, Color(0xFFFFD700).copy(alpha = 0.8f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Featured",
                            tint = Color(0xFFFFD700),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }

        if (cardType != CustomCardType.LANDSCAPE && LocalShowLabels.current) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = anime.displayTitle,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
            )
        }
    }
}

@Composable
fun CustomCategoryRow(
    title: String,
    animeList: List<Anime>,
    cardType: CustomCardType,
    badgeText: String? = null,
    showCrownBadge: Boolean = false,
    badgeColor: String? = null,
    showBadges: Boolean = true,
    onAnimeClick: (Int) -> Unit,
    watchlist: List<com.example.data.local.AnimeEntity> = emptyList(),
    modifier: Modifier = Modifier
) {
    val onSeeAllClick = LocalSeeAllClick.current
    val SecondaryTextColor = Color(0xFFA3A3A3)
    val WhiteColor = Color(0xFFFFFFFF)

    val isTop10Ranking = title.contains("Top 10", ignoreCase = true) ||
                         (title.contains("Highest Rated", ignoreCase = true) && !title.contains("All-Time", ignoreCase = true)) ||
                         title.equals("Top 10 Highest Rated Movies", ignoreCase = true) ||
                         title.equals("Top 10 Highest Rated Web Series", ignoreCase = true) ||
                         title.equals("Top 10 Highest Rated TV Shows", ignoreCase = true) ||
                         title.equals("Top 10 Web Series", ignoreCase = true) ||
                         title == "Top 20 Movies"

    // Hide "All >" for fixed/preview rows (Top 10 & Coming Soon); allow on Landscape, Standard, Small & Reel
    val isComingSoon = title.contains("Coming Soon", ignoreCase = true)
    val showAllButton = !isTop10Ranking && !isComingSoon
    val showPlayOverlay = title.contains("Shorts")
    val showNetflixLogo = title.contains("Western TV") || title.contains("Trending Indian") || title.contains("Super Hero") || title.contains("Sci-Fi")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(16.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(LocalThemeColor.current)
                )
                Text(
                    text = title,
                    color = WhiteColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PlusJakartaSansFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (showAllButton) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .bouncyClickable(pressedScale = 0.92f) { onSeeAllClick(title, animeList) }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "All",
                        color = MediumContrastText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowRight,
                        contentDescription = "See all $title",
                        tint = MediumContrastText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val carouselState = rememberLazyListState()
        val displayedList = remember(animeList, isTop10Ranking) {
            if (isTop10Ranking) animeList.take(10) else animeList.take(12)
        }

        LazyRow(
            state = carouselState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isTop10Ranking) 12.dp else 16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = displayedList,
                key = { index, anime ->
                    if (isTop10Ranking) {
                        "top10_rank_${index}_${anime.id}"
                    } else {
                        DuplicateSafeLazyKeys.safeKey("custom_row", anime.id, index)
                    }
                },
                contentType = { _, _ -> if (isTop10Ranking) "netflix_ranking_card" else "custom_anime_card" }
            ) { index, anime ->
                Box(modifier = Modifier) {
                    if (isTop10Ranking) {
                        NetflixRankingCard(
                            index = index,
                            anime = anime,
                            badgeText = if (showBadges) (anime.badge ?: badgeText) else null,
                            onAnimeClick = onAnimeClick
                        )
                    } else {
                        CustomAnimeCard(
                            anime = anime,
                            cardType = cardType,
                            showCrownBadge = showCrownBadge && (index % 3 == 0 || index % 4 == 1),
                            badgeText = if (showBadges) badgeText else null,
                            showPlayOverlay = showPlayOverlay,
                            showNetflixLogo = showNetflixLogo && (index % 3 == 2),
                            onAnimeClick = onAnimeClick,
                            showBadge = showBadges
                        )
                    }
                }
            }
        }
    }
}

// Cached static styles for Netflix 3D Ranking Numbers to prevent re-allocating TextStyles & Strokes on every frame
private val RankShadowStyle = TextStyle(
    fontSize = 104.sp,
    fontWeight = FontWeight.Black,
    fontFamily = MazzardFontFamily,
    color = Color.Black.copy(alpha = 0.92f),
    letterSpacing = (-5).sp
)

private val RankMetallicStrokeStyle = TextStyle(
    fontSize = 104.sp,
    fontWeight = FontWeight.Black,
    fontFamily = MazzardFontFamily,
    color = Color(0xFF656C7A),
    letterSpacing = (-5).sp,
    drawStyle = Stroke(
        width = 7.5f,
        miter = 8f,
        join = StrokeJoin.Round
    )
)

private val RankGunmetalCoreStyle = TextStyle(
    fontSize = 104.sp,
    fontWeight = FontWeight.Black,
    fontFamily = MazzardFontFamily,
    color = Color(0xFF13151A),
    letterSpacing = (-5).sp
)

private val RankTitaniumHighlightStyle = TextStyle(
    fontSize = 104.sp,
    fontWeight = FontWeight.Black,
    fontFamily = MazzardFontFamily,
    color = Color(0xFFAEB5C4),
    letterSpacing = (-5).sp,
    drawStyle = Stroke(
        width = 2f,
        miter = 8f,
        join = StrokeJoin.Round
    )
)

/**
 * Sleek Netflix-Style Ranking Card for the Top 10 Highest Rated Movies section.
 * Features a large stylized 3D/Outlined number (1 to 10) positioned behind and beside the poster,
 * with multi-layered depth, metallic strokes, obsidian core, and top-tier polish.
 */
@Composable
fun NetflixRankingCard(
    index: Int,
    anime: Anime,
    badgeText: String? = null,
    onAnimeClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val rankNumber = index + 1
    val isDoubleDigit = rankNumber >= 10

    Column(
        modifier = modifier
            .width(if (isDoubleDigit) 156.dp else 148.dp)
            .bouncyClickable(pressedScale = 0.94f) { onAnimeClick(anime.id) }
            .testTag("ranking_card_${anime.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
        ) {
            // ========================================================
            // STYLIZED 3D / OUTLINED NETFLIX RANKING NUMBER
            // Positioned at BottomStart, tucking partially behind the poster
            // ========================================================
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-4).dp, y = 8.dp)
            ) {
                // Layer 1: Deep 3D Drop Shadow / Extrusion
                Text(
                    text = "$rankNumber",
                    style = RankShadowStyle,
                    modifier = Modifier.offset(x = 3.dp, y = 3.dp)
                )

                // Layer 2: Stylized Crisp Chrome/Slate Metallic Outer Stroke
                Text(
                    text = "$rankNumber",
                    style = RankMetallicStrokeStyle
                )

                // Layer 3: Solid Dark Gunmetal Core Fill
                Text(
                    text = "$rankNumber",
                    style = RankGunmetalCoreStyle
                )

                // Layer 4: Top Specular Edge Highlight Stroke
                Text(
                    text = "$rankNumber",
                    style = RankTitaniumHighlightStyle,
                    modifier = Modifier.offset(x = (-0.5).dp, y = (-0.5).dp)
                )
            }

            // ========================================================
            // MOVIE POSTER (Overlapping the number on the right side)
            // ========================================================
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(108.dp)
                    .height(158.dp)
                    
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF181A20))
                    .border(
                        width = 0.8.dp,
                        color = Color.White.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp)
                    )
            ) {
                AsyncImage(
                    model = anime.coverImage.displayImage,
                    contentDescription = anime.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Dynamic KV card badge (e.g. NEW, HOT, 4K, HD, etc.)
                val effectiveBadge = anime.badge?.takeIf { it.isNotBlank() } ?: badgeText?.takeIf { it.isNotBlank() }
                if (!effectiveBadge.isNullOrBlank()) {
                    CardBadgeOverlay(
                        badgeText = effectiveBadge,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                    )
                }

                // Subtle top gradient for cinematic contrast
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                            )
                        )
                )

                // Rating Badge Pill at Bottom-Right
                val scoreText = if (anime.averageScore != null && anime.averageScore > 0) {
                    String.format(java.util.Locale.US, "%.1f", anime.averageScore / 10.0)
                } else {
                    "8.6"
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = StarHighlight,
                            modifier = Modifier.size(9.dp)
                        )
                        Text(
                            text = scoreText,
                            color = Color.White,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (LocalShowLabels.current) {
            Spacer(modifier = Modifier.height(6.dp))

            // Title aligned symmetrically with the poster
            Text(
                text = anime.displayTitle,
                color = PureWhite,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (isDoubleDigit) 44.dp else 38.dp, end = 2.dp)
            )

            // Subtitle: Year • Movie
            val yearText = if (anime.seasonYear != null && anime.seasonYear > 0) "${anime.seasonYear}" else "2024"
            Text(
                text = "$yearText • Movie",
                color = Color(0xFF8E8E93),
                fontSize = 10.sp,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (isDoubleDigit) 44.dp else 38.dp, end = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AnimeCard(
    anime: Anime,
    index: Int,
    onAnimeClick: (Int) -> Unit,
    showNewBadge: Boolean,
    modifier: Modifier = Modifier,
    showLabels: Boolean = LocalShowLabels.current,
    watchingProgress: Float? = null,
    watchingEpisode: Int? = null
) {
    val onPosterPeek = LocalPosterPeekCallback.current
    val triggerHaptic = rememberHapticFeedback()
    val SurfaceColor = DeepGrey
    val CardBorderColor = BorderGrey

    val ratingValue = if (anime.averageScore != null && anime.averageScore > 0) {
        anime.averageScore / 10.0
    } else {
        8.2 + (anime.id % 16) / 10.0
    }
    val displayRating = String.format(java.util.Locale.US, "%.1f", ratingValue)
    val displayYear = anime.seasonYear?.toString() ?: "2026"

    val badges = anime.getCardBadges()
    val badgeText = if (badges.language == "HINDI") "HINDI" else badges.contentType

    val badgeBgColor = when (badgeText) {
        "18+" -> Color(0xE6E50914)
        "HINDI" -> Color(0xFFE65100)
        "MOVIE" -> Color(0xE6FF9100)
        "K-DRAMA" -> Color(0xFFC2185B)
        "K-MOVIE" -> Color(0xFF7B1FA2)
        "SPECIAL" -> Color(0xE67C4DFF)
        "CARTOON" -> Color(0xFF0284C7)
        "ANIME" -> Color(0xFF0D9488)
        else -> Color(0xCC000000)
    }

    val badgeBorderColor = when (badgeText) {
        "18+" -> Color(0xFFFF1744).copy(alpha = 0.5f)
        "HINDI" -> Color(0xFFFF9100).copy(alpha = 0.5f)
        "MOVIE" -> Color(0xFFFF9100).copy(alpha = 0.5f)
        "K-DRAMA" -> Color(0xFFF48FB1).copy(alpha = 0.5f)
        "K-MOVIE" -> Color(0xFFCE93D8).copy(alpha = 0.5f)
        "SPECIAL" -> Color(0xFF7C4DFF).copy(alpha = 0.5f)
        "CARTOON" -> Color(0xFF38BDF8).copy(alpha = 0.5f)
        "ANIME" -> Color(0xFF2DD4BF).copy(alpha = 0.5f)
        else -> Color.White.copy(alpha = 0.22f)
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else if (isHovered) 1.05f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "card_scale"
    )

    val elevation by animateDpAsState(
        targetValue = if (isHovered) 8.dp else 2.dp,
        animationSpec = tween(durationMillis = 200),
        label = "card_elevation"
    )

    val animatedBorderColor by animateColorAsState(
        targetValue = if (isHovered) MaterialTheme.colorScheme.primary else CardBorderColor.copy(alpha = 0.35f),
        animationSpec = tween(durationMillis = 200),
        label = "card_border"
    )

    Column(
        modifier = if (modifier == Modifier) Modifier.width(112.dp) else modifier,
        horizontalAlignment = Alignment.Start
    ) {
        Card(
            modifier = Modifier
                .width(112.dp)
                .height(168.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .hoverable(interactionSource)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    onClick = {
                        triggerHaptic()
                        onAnimeClick(anime.id)
                    },
                    onLongClick = {
                        if (onPosterPeek != null) {
                            triggerHaptic()
                            onPosterPeek(anime)
                        }
                    }
                )
                .maqiCardDepth(shape = RoundedCornerShape(8.dp), edgeStrength = 0.28f, sheenStrength = 0.10f)
                .testTag("anime_card_${anime.id}"),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF141418)),
            border = if (isHovered) {
                BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
            } else {
                null
            },
            elevation = CardDefaults.cardElevation(defaultElevation = elevation)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = anime.coverImage.displayImage,
                    contentDescription = anime.displayTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )

                if (watchingProgress != null) {
                    val animatedProgress by animateFloatAsState(
                        targetValue = watchingProgress,
                        animationSpec = tween(durationMillis = 1000, easing = LinearOutSlowInEasing),
                        label = "watching_progress"
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(34.dp)
                            .background(
                                color = Color.Black.copy(alpha = 0.75f),
                                shape = CircleShape
                            )
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.15f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        GradientGlowCircularProgress(
                            progress = animatedProgress,
                            modifier = Modifier.fillMaxSize().padding(2.dp),
                            strokeWidth = 2.dp,
                            glowStrokeExtra = 1.5.dp,
                            trackColor = Color.White.copy(alpha = 0.18f),
                            animate = false
                        )
                        
                        if (watchingEpisode != null) {
                            Text(
                                text = "$watchingEpisode",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = "${(watchingProgress * 100).toInt()}%",
                                color = Color.White,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Bottom Gradient with Rating only (Clean layout)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.75f)
                                )
                            )
                        )
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Rating",
                            tint = Color(0xFFFFB800),
                            modifier = Modifier.size(11.5.dp)
                        )
                        Text(
                            text = displayRating,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }
        if (showLabels) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = anime.displayTitle,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
            )
        }
    }
}

@Composable
fun BackdropAnimeCard(
    anime: Anime,
    index: Int,
    onAnimeClick: (Int) -> Unit,
    showNewBadge: Boolean,
    modifier: Modifier = Modifier,
    showLabels: Boolean = LocalShowLabels.current,
    watchingProgress: Float? = null,
    watchingEpisode: Int? = null
) {
    val SurfaceColor = DeepGrey
    val CardBorderColor = BorderGrey

    val ratingValue = if (anime.averageScore != null && anime.averageScore > 0) {
        anime.averageScore / 10.0
    } else {
        8.2 + (anime.id % 16) / 10.0
    }
    val displayRating = String.format(java.util.Locale.US, "%.1f", ratingValue)

    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else if (isHovered) 1.05f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "backdrop_scale"
    )

    val elevation by animateDpAsState(
        targetValue = if (isHovered) 8.dp else 2.dp,
        animationSpec = tween(durationMillis = 200),
        label = "backdrop_elevation"
    )

    val animatedBorderColor by animateColorAsState(
        targetValue = if (isHovered) MaterialTheme.colorScheme.primary else CardBorderColor.copy(alpha = 0.35f),
        animationSpec = tween(durationMillis = 200),
        label = "backdrop_border"
    )

    Column(
        modifier = modifier.width(180.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(105.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .hoverable(interactionSource)
                .hapticClickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    onClick = { onAnimeClick(anime.id) }
                )
                .testTag("backdrop_card_${anime.id}"),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF141418)),
            border = if (isHovered) {
                BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
            } else {
                BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
            },
            elevation = CardDefaults.cardElevation(defaultElevation = elevation)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = anime.bannerImage ?: anime.coverImage.displayImage,
                    contentDescription = anime.displayTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.82f)
                                )
                            )
                        )
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Rating",
                                tint = Color(0xFFFFB800),
                                modifier = Modifier.size(11.5.dp)
                            )
                            Text(
                                text = displayRating,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }

                if (showNewBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(Color(0xE6E50914), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "NEW",
                            color = Color.White,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        if (showLabels) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = anime.displayTitle,
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 1.dp)
            )
        }
    }
}

@Composable
fun PremiumAnimeRow(
    title: String,
    animeList: List<Anime>,
    onAnimeClick: (Int) -> Unit,
    showNewBadgeOnIndex: (Int) -> Boolean = { false },
    hasTopBadge: Boolean = false,
    watchlist: List<com.example.data.local.AnimeEntity> = emptyList(),
    modifier: Modifier = Modifier
) {
    val onSeeAllClick = LocalSeeAllClick.current
    val SecondaryTextColor = Color(0xFFA3A3A3)
    val WhiteColor = Color(0xFFFFFFFF)

    val isBackdropStyle = title.contains("Netflix") || title.contains("Prime")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    color = WhiteColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                if (hasTopBadge) {
                    Box(
                        modifier = Modifier
                            .background(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(4.dp)
                            )
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TrendingUp,
                                contentDescription = null,
                                tint = LocalOnThemeColor.current,
                                modifier = Modifier.size(10.dp)
                            )
                            Text(
                                text = "TOP",
                                color = LocalOnThemeColor.current,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.bouncyClickable(pressedScale = 0.94f) { onSeeAllClick(title, animeList) }
            ) {
                Text(
                    text = "More",
                    color = SecondaryTextColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Default.KeyboardArrowRight,
                    contentDescription = null,
                    tint = SecondaryTextColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val showLabels = LocalShowLabels.current

        val carouselState = rememberLazyListState()

        LazyRow(
            state = carouselState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = animeList,
                key = { index, anime -> DuplicateSafeLazyKeys.safeKey("premium_row", anime.id, index) },
                contentType = { _, _ -> "premium_anime_card" }
            ) { index, anime ->
                val watchlistItem = watchlist.firstOrNull { it.id == anime.id }
                val isWatching = watchlistItem?.status == "WATCHING"
                val progressFraction = if (isWatching) {
                    val progress = watchlistItem?.episodeProgress ?: 0
                    val total = watchlistItem?.totalEpisodes ?: 12
                    progress.toFloat() / if (total > 0) total.toFloat() else 12.0f
                } else null

                val watchingEpisode = if (isWatching) {
                    watchlistItem?.episodeProgress
                } else null

                if (isBackdropStyle) {
                    BackdropAnimeCard(
                        anime = anime,
                        index = index,
                        onAnimeClick = onAnimeClick,
                        showNewBadge = showNewBadgeOnIndex(index),
                        showLabels = showLabels,
                        watchingProgress = progressFraction,
                        watchingEpisode = watchingEpisode
                    )
                } else {
                    AnimeCard(
                        anime = anime,
                        index = index,
                        onAnimeClick = onAnimeClick,
                        showNewBadge = showNewBadgeOnIndex(index),
                        showLabels = showLabels,
                        watchingProgress = progressFraction,
                        watchingEpisode = watchingEpisode
                    )
                }
            }
        }
    }
}

@Composable
fun TopRatedSeriesRow(
    title: String,
    animeList: List<Anime>,
    onAnimeClick: (Int) -> Unit,
    watchlist: List<com.example.data.local.AnimeEntity> = emptyList(),
    modifier: Modifier = Modifier
) {
    val onSeeAllClick = LocalSeeAllClick.current
    val AccentBrandRed = MaterialTheme.colorScheme.primary
    val WhiteColor = Color(0xFFFFFFFF)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = WhiteColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.bouncyClickable(pressedScale = 0.94f) { onSeeAllClick(title, animeList) }
            ) {
                Text(
                    text = "More",
                    color = AccentBrandRed,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(3.dp))
                Icon(
                    imageVector = Icons.Default.KeyboardArrowRight,
                    contentDescription = null,
                    tint = AccentBrandRed,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val carouselState = rememberLazyListState()

        LazyRow(
            state = carouselState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = animeList.take(10),
                key = { index, anime -> DuplicateSafeLazyKeys.safeKey("top_rated", anime.id, index) },
                contentType = { _, _ -> "top_rated_item" }
            ) { index, anime ->
                val displayIndex = index + 1
                val ratingValue = if (anime.averageScore != null && anime.averageScore > 0) {
                    anime.averageScore / 10.0
                } else {
                    8.2 + (anime.id % 16) / 10.0
                }
                val displayRating = String.format(java.util.Locale.US, "%.1f", ratingValue)
                val displayYear = anime.seasonYear?.toString() ?: "2026"

                val badges = anime.getCardBadges()
                val badgeText = if (badges.language == "HINDI") "HINDI" else badges.contentType

                val badgeBgColor = when (badgeText) {
                    "18+" -> Color(0xE6E50914)
                    "HINDI" -> Color(0xFFE65100)
                    "MOVIE" -> Color(0xE6FF9100)
                    "SPECIAL" -> Color(0xE67C4DFF)
                    "CARTOON" -> Color(0xFF0284C7)
                    "ANIME" -> Color(0xFF0D9488)
                    else -> Color(0xCC000000)
                }

                val badgeBorderColor = when (badgeText) {
                    "18+" -> Color(0xFFFF1744).copy(alpha = 0.5f)
                    "HINDI" -> Color(0xFFFF9100).copy(alpha = 0.5f)
                    "MOVIE" -> Color(0xFFFF9100).copy(alpha = 0.5f)
                    "SPECIAL" -> Color(0xFF7C4DFF).copy(alpha = 0.5f)
                    "CARTOON" -> Color(0xFF38BDF8).copy(alpha = 0.5f)
                    "ANIME" -> Color(0xFF2DD4BF).copy(alpha = 0.5f)
                    else -> Color.White.copy(alpha = 0.22f)
                }

                val watchlistItem = watchlist.firstOrNull { it.id == anime.id }
                val isWatching = watchlistItem?.status == "WATCHING"
                val progressFraction = if (isWatching) {
                    val progress = watchlistItem?.episodeProgress ?: 0
                    val total = watchlistItem?.totalEpisodes ?: 12
                    progress.toFloat() / if (total > 0) total.toFloat() else 12.0f
                } else null

                val watchingEpisode = if (isWatching) {
                    watchlistItem?.episodeProgress
                } else null

                Box(
                    modifier = Modifier
                        .width(142.dp)
                        .height(188.dp)
                        .bouncyClickable(pressedScale = 0.94f) { onAnimeClick(anime.id) }
                        .testTag("top_rated_item_$displayIndex"),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Text(
                        text = displayIndex.toString(),
                        color = Color.White.copy(alpha = 0.18f),
                        fontSize = 72.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = MazzardFontFamily,
                        letterSpacing = (-2).sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(
                                includeFontPadding = false
                            )
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .offset(x = (-2).dp, y = 6.dp)
                    )

                    Column(
                        modifier = Modifier
                            .width(112.dp)
                            .align(Alignment.BottomEnd)
                    ) {
                        Card(
                            modifier = Modifier
                                .width(112.dp)
                                .height(168.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = DeepGrey),
                            border = BorderStroke(1.dp, BorderGrey.copy(alpha = 0.3f))
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                AsyncImage(
                                    model = anime.coverImage.displayImage,
                                    contentDescription = anime.displayTitle,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )

                                if (progressFraction != null) {
                                    val animatedProgress by animateFloatAsState(
                                        targetValue = progressFraction,
                                        animationSpec = tween(durationMillis = 1000, easing = LinearOutSlowInEasing),
                                        label = "watching_progress"
                                    )

                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(28.dp)
                                            .background(
                                                color = Color.Black.copy(alpha = 0.75f),
                                                shape = CircleShape
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = Color.White.copy(alpha = 0.15f),
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        GradientGlowCircularProgress(
                                            progress = animatedProgress,
                                            modifier = Modifier.fillMaxSize().padding(2.dp),
                                            strokeWidth = 2.dp,
                                            glowStrokeExtra = 1.5.dp,
                                            trackColor = Color.White.copy(alpha = 0.18f),
                                            animate = false
                                        )
                                        if (watchingEpisode != null) {
                                            Text(
                                                text = "$watchingEpisode",
                                                color = Color.White,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                if (badgeText == "MOVIE" || badgeText == "K-MOVIE") {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(4.dp)
                                            .background(
                                                color = badgeBgColor,
                                                shape = RoundedCornerShape(4.dp)
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = badgeBorderColor,
                                                shape = RoundedCornerShape(4.dp)
                                            )
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = badgeText,
                                            color = Color.White,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Black,
                                            letterSpacing = 0.5.sp
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.BottomCenter)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color.Black.copy(alpha = 0.85f)
                                                )
                                            )
                                        )
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = "Rating",
                                            tint = Color(0xFFFFB300),
                                            modifier = Modifier.size(9.dp)
                                        )
                                        Text(
                                            text = displayRating,
                                            color = Color.White,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "$displayIndex. ${anime.displayTitle}",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ContinueWatchingCard(
    cw: ContinueWatchingEntity,
    onPlayClick: (ContinueWatchingEntity) -> Unit,
    onDeleteClick: (ContinueWatchingEntity) -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: ((ContinueWatchingEntity) -> Unit)? = null,
    accentColor: Color = LocalThemeColor.current
) {
    val isMovie = remember(cw.animeId, cw.episodeTitle) {
        val isMb = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(cw.animeId)
        val mbResolved = if (isMb) com.example.data.moviebox.MovieBoxCatalogBridge.resolve(cw.animeId) else null
        when {
            mbResolved != null -> !mbResolved.isSeries
            cw.episodeTitle.contains("Movie", ignoreCase = true) ||
                cw.episodeTitle.contains("Film", ignoreCase = true) -> true
            isMb -> false
            else -> cw.animeId >= 10_000_000
        }
    }

    val remainingSeconds = (cw.totalSeconds - cw.progressSeconds).coerceAtLeast(0)
    val timeLeftText = remember(remainingSeconds, cw.totalSeconds) {
        if (cw.totalSeconds <= 0) {
            "Resume"
        } else if (remainingSeconds >= 3600) {
            val hours = remainingSeconds / 3600
            val mins = (remainingSeconds % 3600) / 60
            if (mins > 0) "${hours}h ${mins}m left" else "${hours}h left"
        } else {
            val mins = (remainingSeconds / 60).coerceAtLeast(1)
            "${mins}m left"
        }
    }

    val progressRatio = remember(cw.progressSeconds, cw.totalSeconds) {
        if (cw.totalSeconds > 0) {
            (cw.progressSeconds.toFloat() / cw.totalSeconds.toFloat()).coerceIn(0.04f, 1f)
        } else {
            0.04f
        }
    }

    // 2. Season / Episode info: "S1 E15" for TV shows, or "Movie" for movies
    val seasonEpisodeText = remember(cw.episodeNumber, cw.episodeTitle, isMovie) {
        if (isMovie) {
            "Movie"
        } else {
            val seasonMatch = Regex("S(\\d+)", RegexOption.IGNORE_CASE).find(cw.episodeTitle)
                ?: Regex("Season\\s*(\\d+)", RegexOption.IGNORE_CASE).find(cw.episodeTitle)
            val season = seasonMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1

            val epMatch = Regex("E(\\d+)", RegexOption.IGNORE_CASE).find(cw.episodeTitle)
                ?: Regex("Ep(?:isode)?\\s*(\\d+)", RegexOption.IGNORE_CASE).find(cw.episodeTitle)
            val ep = epMatch?.groupValues?.get(1)?.toIntOrNull() ?: cw.episodeNumber.coerceAtLeast(1)

            "S$season E$ep"
        }
    }

    // 3. Episode name: "Special Operations Squad" (only for TV series when distinct)
    val episodeNameText = remember(cw.episodeNumber, cw.episodeTitle, isMovie) {
        if (isMovie) {
            null
        } else {
            val raw = cw.episodeTitle.trim()
            val ep = cw.episodeNumber.coerceAtLeast(1)
            if (raw.isBlank() ||
                raw.equals("Episode $ep", ignoreCase = true) ||
                raw.equals("EP $ep", ignoreCase = true) ||
                raw.equals("Ep $ep", ignoreCase = true) ||
                raw.equals("Movie", ignoreCase = true) ||
                raw.equals("Full Movie", ignoreCase = true)
            ) {
                null
            } else {
                val cleaned = raw
                    .replace(Regex("^(?:S\\d+\\s*)?(?:E|Ep|Episode)\\s*\\d+\\s*[:\\-–—|]\\s*", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (cleaned.isNotBlank() && !cleaned.equals("Episode $ep", ignoreCase = true)) {
                    cleaned
                } else {
                    null
                }
            }
        }
    }

    var isDisintegrating by remember(cw.animeId) { mutableStateOf(false) }

    MaQiAshDisintegrationBox(
        isDisintegrating = isDisintegrating,
        onDisintegrated = { onDeleteClick(cw) },
        accentColor = accentColor,
        modifier = modifier
    ) {
        Card(
            modifier = Modifier
                .width(185.dp)
                .height(112.dp)
                .bouncyCombinedClickable(
                    pressedScale = 0.97f,
                    onLongClick = onLongClick?.let { handler -> { handler(cw) } },
                    onClick = { onPlayClick(cw) }
                )
                .maqiCardDepth(shape = RoundedCornerShape(14.dp), edgeStrength = 0.30f, sheenStrength = 0.10f)
                .testTag("continue_watching_item_${cw.animeId}"),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF141419)),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Media Backdrop / Thumbnail
                AsyncImage(
                    model = if (!cw.bannerImage.isNullOrBlank()) cw.bannerImage else cw.coverImage,
                    contentDescription = cw.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Cinematic Gradient Scrim
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.50f),
                                    0.28f to Color.Transparent,
                                    0.48f to Color.Black.copy(alpha = 0.35f),
                                    0.72f to Color.Black.copy(alpha = 0.82f),
                                    1.0f to Color.Black.copy(alpha = 0.98f)
                                )
                            )
                        )
                )

                // Top Bar: Time Left Pill Badge & Circular Close Button
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Time Left Pill Badge: "🕒 12m left"
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.60f),
                        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.18f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.5.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_schedule),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(9.5.dp)
                            )
                            Text(
                                text = timeLeftText,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily,
                                letterSpacing = 0.2.sp
                            )
                        }
                    }

                    // Delete / Dismiss Button: "✕" (Triggers Nuvio Ash Disintegration Particle Swarm)
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .background(Color.Black.copy(alpha = 0.60f), CircleShape)
                            .border(0.6.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .bouncyClickable(pressedScale = 0.88f) {
                                isDisintegrating = true
                            }
                            .testTag("continue_watching_delete_${cw.animeId}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove from Continue Watching",
                            tint = Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }

                // Bottom Content Column:
                // 2. Muted text: "S1 E15" (TV) or "Movie" (Movie)
                // 1. Title ("Attack on Titan")
                // 3. Episode name ("Special Operations Squad", if present)
                // Progress Bar (full width themed accent bar)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 7.dp)
                ) {
                    // 2. Muted text: "S1 E15" or "Movie"
                    if (!seasonEpisodeText.isNullOrBlank()) {
                        Text(
                            text = seasonEpisodeText,
                            color = Color(0xFFA0A5B5),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily,
                            letterSpacing = 0.2.sp
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                    }

                    // 1. Title
                    Text(
                        text = cw.title,
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    // 3. Episode name (only for TV show when present and not duplicate)
                    if (!isMovie && !episodeNameText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = episodeNameText,
                            color = Color(0xFFA0A5B5),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Normal,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(5.dp))

                    // Premium Progress Bar: Dynamic active theme gradient with neon bloom & glow spark
                    GradientGlowLinearProgressBar(
                        progress = progressRatio,
                        modifier = Modifier.fillMaxWidth(),
                        height = 2.5.dp,
                        glowRadius = 2.dp,
                        trackColor = Color.White.copy(alpha = 0.16f)
                    )
                }
            }
        }
    }
}

@Composable
fun ContinueWatchingSection(
    continueWatchingList: List<ContinueWatchingEntity>,
    onPlayClick: (ContinueWatchingEntity) -> Unit,
    onDeleteClick: (ContinueWatchingEntity) -> Unit,
    modifier: Modifier = Modifier,
    onViewDetailsClick: ((ContinueWatchingEntity) -> Unit)? = null,
    onMarkWatchedClick: ((ContinueWatchingEntity) -> Unit)? = null
) {
    val themeColor = LocalThemeColor.current
    val WhiteColor = Color(0xFFFFFFFF)
    var actionSheetItem by remember { mutableStateOf<ContinueWatchingEntity?>(null) }

    // Ensure list has no duplicate items by animeId
    val uniqueList = remember(continueWatchingList) {
        continueWatchingList.distinctBySafeKey { it.animeId }
    }

    if (uniqueList.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            text = "Continue Watching",
            color = WhiteColor,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PlusJakartaSansFontFamily,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        val carouselState = rememberLazyListState()

        LazyRow(
            state = carouselState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(
                items = uniqueList,
                key = { it.animeId },
                contentType = { "continue_watching_card" }
            ) { cw ->
                ContinueWatchingCard(
                    cw = cw,
                    onPlayClick = onPlayClick,
                    onDeleteClick = onDeleteClick,
                    onLongClick = { selected -> actionSheetItem = selected },
                    accentColor = themeColor,
                    modifier = Modifier.animateItem()
                )
            }
        }
    }

    actionSheetItem?.let { item ->
        ContinueWatchingActionSheet(
            item = item,
            accentColor = themeColor,
            onDismiss = { actionSheetItem = null },
            onResumeClick = { target -> onPlayClick(target) },
            onViewDetailsClick = { target ->
                if (onViewDetailsClick != null) {
                    onViewDetailsClick(target)
                } else {
                    onPlayClick(target)
                }
            },
            onMarkWatchedClick = { target ->
                if (onMarkWatchedClick != null) {
                    onMarkWatchedClick(target)
                } else {
                    onDeleteClick(target)
                }
                MaQiToaster.info("Marked '${target.title}' as watched")
            },
            onRemoveClick = { target ->
                onDeleteClick(target)
                MaQiToaster.info("Removed '${target.title}' from Continue Watching")
            }
        )
    }
}

@Composable
fun HomeScreenSkeleton(
    modifier: Modifier = Modifier
) {
    val brush = shimmerBrush()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
            .verticalScroll(rememberScrollState())
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .background(brush)
        )

        Spacer(modifier = Modifier.height(16.dp))

        repeat(2) {
            Column(modifier = Modifier.padding(vertical = 12.dp)) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .width(180.dp)
                        .height(20.dp)
                        .background(brush, shape = RoundedCornerShape(4.dp))
                )
                Spacer(modifier = Modifier.height(16.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(4) {
                        Box(
                            modifier = Modifier
                                .width(112.dp)
                                .height(168.dp)
                                .background(brush, shape = RoundedCornerShape(8.dp))
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun shimmerBrush(
    showShimmer: Boolean = true,
    targetValue: Float = 1200f
): Brush {
    return if (showShimmer) {
        val shimmerColors = listOf(
            Color(0xFF0F0F0F),
            Color(0xFF222222),
            Color(0xFF0F0F0F),
        )

        val transition = rememberInfiniteTransition(label = "shimmer_transition")
        val translateAnimation = transition.animateFloat(
            initialValue = 0f,
            targetValue = targetValue,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1300)
            ),
            label = "shimmer_animation"
        )

        Brush.linearGradient(
            colors = shimmerColors,
            start = Offset.Zero,
            end = Offset(x = translateAnimation.value, y = translateAnimation.value)
        )
    } else {
        Brush.linearGradient(
            colors = listOf(Color.Transparent, Color.Transparent),
            start = Offset.Zero,
            end = Offset.Zero
        )
    }
}

@Composable
fun OttPlatformsSection(
    onPlatformClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    isCastleMode: Boolean = false
) {
    val WhiteColor = Color(0xFFFFFFFF)
    val LightGreyText = Color(0xFFA3A3A3)
    val showLabels = com.example.ui.theme.AppThemeConfig.showLabelsState.value

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Text(
            text = "Streaming Platforms",
            color = WhiteColor,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PlusJakartaSansFontFamily,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        val carouselState = rememberLazyListState()

        LazyRow(
            state = carouselState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.bouncyClickable(pressedScale = 0.90f) { onPlatformClick("Netflix") }
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.netflix),
                        contentDescription = "Netflix",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    if (showLabels) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Netflix", color = LightGreyText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.bouncyClickable(pressedScale = 0.90f) { onPlatformClick("Prime Video") }
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.prime),
                        contentDescription = "Prime Video",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    if (showLabels) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Prime Video", color = LightGreyText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.bouncyClickable(pressedScale = 0.90f) { onPlatformClick("Crunchyroll") }
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.crunchyroll),
                        contentDescription = "Crunchyroll",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    if (showLabels) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Crunchyroll", color = LightGreyText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.bouncyClickable(pressedScale = 0.90f) { onPlatformClick("Jio Hotstar") }
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.jio),
                        contentDescription = "Jio Hotstar",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    if (showLabels) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Jio Hotstar", color = LightGreyText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            if (!isCastleMode) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.bouncyClickable(pressedScale = 0.90f) { onPlatformClick("Sony LIV") }
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.sony),
                            contentDescription = "Sony LIV",
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        if (showLabels) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Sony LIV", color = LightGreyText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.bouncyClickable(pressedScale = 0.90f) { onPlatformClick("MX Player") }
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.mx),
                        contentDescription = "MX Player",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    if (showLabels) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("MX Player", color = LightGreyText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.bouncyClickable(pressedScale = 0.90f) { onPlatformClick("Zee5") }
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.zee5),
                        contentDescription = "Zee5",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    if (showLabels) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Zee5", color = LightGreyText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
