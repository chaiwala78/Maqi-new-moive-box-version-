package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.api.CuratedCollection
import com.example.data.model.Anime
import com.example.ui.theme.LocalOnThemeColor
import com.example.ui.theme.LocalThemeAccentGradient
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.LocalThemeGlowColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.rememberHapticFeedback

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CuratedCollectionScreen(
    collection: CuratedCollection?,
    items: List<Anime>,
    isLoading: Boolean,
    isLoadingMore: Boolean = false,
    hasMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    onAnimeClick: (Int) -> Unit,
    onBackClick: () -> Unit,
    onRetry: () -> Unit,
    onPlayMovieServer: ((Anime, Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = rememberHapticFeedback()
    val listState = rememberLazyListState()

    // Dynamic Theme logic integration
    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current
    val themeGradient = LocalThemeAccentGradient.current
    val themeGlow = LocalThemeGlowColor.current

    val rawCollectionTitle = collection?.title ?: "Top Ranked Titles"
    val displayHeaderTitle = remember(rawCollectionTitle) {
        val trimmed = rawCollectionTitle.trim()
        if (trimmed.isEmpty()) "Top Ranked Titles" else trimmed
    }

    val badgeText = remember(collection?.badge) {
        if (!collection?.badge.isNullOrBlank()) {
            collection!!.badge.uppercase()
        } else {
            "CURATED COLLECTION"
        }
    }

    val subtitleText = remember(collection?.subtitle, isLoading) {
        if (isLoading) {
            "Loading top ranked titles..."
        } else {
            val customSub = collection?.subtitle
            if (!customSub.isNullOrBlank() && !customSub.contains(Regex("\\d+"))) {
                customSub
            } else {
                "Top Ranked Blockbusters Streaming Now"
            }
        }
    }

    // Dynamic infinite scroll detection for lazy loading more items
    val shouldLoadMore by remember(items.size, isLoading, isLoadingMore, hasMore) {
        derivedStateOf {
            if (!hasMore || isLoading || isLoadingMore || items.isEmpty()) {
                false
            } else {
                val layoutInfo = listState.layoutInfo
                val totalItemCount = layoutInfo.totalItemsCount
                val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisibleIndex >= (totalItemCount - 4).coerceAtLeast(0)
            }
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadMore()
        }
    }

    // Dynamic scroll detection for sleek App Bar
    val isScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 45
        }
    }
    val appBarAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "appBarAlpha"
    )

    Scaffold(
        containerColor = Color(0xFF070709),
        topBar = {
            // Sleek Scroll-Reactive Glassmorphic App Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Color(0xFF070709).copy(alpha = (appBarAlpha * 0.94f).coerceIn(0f, 1f))
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                // Bottom hairline divider visible when scrolled
                if (appBarAlpha > 0.05f) {
                    HorizontalDivider(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .graphicsLayer { alpha = appBarAlpha },
                        thickness = 0.8.dp,
                        color = themeColor.copy(alpha = 0.22f * appBarAlpha)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Circular Back Button with subtle theme touch
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF141419))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                            .clickable {
                                haptic()
                                onBackClick()
                            }
                            .testTag("collection_back_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Scrolled title & subtitle smoothly fade in
                    if (appBarAlpha > 0.01f) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer { alpha = appBarAlpha }
                        ) {
                            Text(
                                text = displayHeaderTitle,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitleText,
                                color = Color(0xFF9E9EA8),
                                fontSize = 11.5.sp,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        },
        modifier = modifier
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (isLoading && items.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(
                            color = themeColor,
                            modifier = Modifier.size(42.dp),
                            strokeWidth = 3.dp
                        )
                        Text(
                            text = "Loading titles...",
                            color = Color(0xFF9E9EA8),
                            fontSize = 13.5.sp,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            } else if (items.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Text(
                            text = "No movies available right now",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Check your connection or try again",
                            color = Color(0xFF8E8E98),
                            fontSize = 13.sp,
                            fontFamily = MazzardFontFamily
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = {
                                haptic()
                                onRetry()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = themeColor, contentColor = onThemeColor),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Retry",
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Header Area matching reference image
                    item(key = "header_info") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            // Pill Badge: 🔥 SEASONAL RELEASES in vibrant magenta/purple
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF6B21A8).copy(alpha = 0.22f),
                                border = BorderStroke(1.2.dp, Color(0xFFA855F7).copy(alpha = 0.85f)),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocalFireDepartment,
                                        contentDescription = null,
                                        tint = Color(0xFFA855F7),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = badgeText,
                                        color = Color(0xFFA855F7),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = MazzardFontFamily,
                                        letterSpacing = 0.8.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Large Headline: e.g. SURVIVAL GAME, DARK FANTASY, etc.
                            Text(
                                text = displayHeaderTitle,
                                color = Color.White,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = MazzardFontFamily,
                                letterSpacing = (-0.4).sp,
                                lineHeight = 33.sp
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            // Subtitle: e.g. Win or Die / 10 Top Titles Streaming
                            Text(
                                text = subtitleText,
                                color = Color(0xFF9E9EA8),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Normal,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }

                    // Vertical list of ranked movie cards matching reference image
                    itemsIndexed(
                        items = items,
                        key = { index, anime -> "${anime.id}_$index" }
                    ) { index, movie ->
                        CollectionRankedCard(
                            rank = index + 1,
                            anime = movie,
                            onClick = {
                                haptic()
                                onAnimeClick(movie.id)
                            },
                            onPlayClick = {
                                haptic()
                                onAnimeClick(movie.id)
                            }
                        )
                    }

                    if (isLoadingMore) {
                        item(key = "loading_more_progress") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = themeColor,
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.5.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Loading more ranked titles...",
                                    color = Color.White.copy(alpha = 0.70f),
                                    fontSize = 13.sp,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    } else if (!hasMore && items.isNotEmpty() && items.size >= 10) {
                        item(key = "end_of_collection_marker") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 28.dp, height = 1.dp)
                                        .background(Color.White.copy(alpha = 0.18f))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "✦ End of Curated Collection ✦",
                                    color = Color.White.copy(alpha = 0.45f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = MazzardFontFamily,
                                    letterSpacing = 0.4.sp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier
                                        .size(width = 28.dp, height = 1.dp)
                                        .background(Color.White.copy(alpha = 0.18f))
                                )
                            }
                        }
                    }
                }
            }


        }
    }
}

/**
 * CollectionRankedCard:
 * Strictly matches the reference screenshot:
 * - Card: RoundedCornerShape(20.dp), background #111217, border #1C1D25, padding 14.dp
 * - Left: 102x150dp poster with rank badge:
 *         #01: Magenta / Theme (#B026FF or active theme)
 *         #02: Vibrant Orange (#F97316)
 *         #03: Vibrant Orange (#F97316)
 *         #04+: Vibrant Blue (#2563EB)
 * - Right:
 *   - Row 1: Title (White bold, 16sp) + Star Rating (★ 7.8 in gold #F59E0B)
 *   - Row 2: Metadata ("Sci-Fi • 1 Eps • 2026") in silver-grey #9CA3AF
 *   - Row 3: 2-line clean overview description in #9E9EA8
 *   - Row 4: Pill button "▶ Play" in vibrant purple (#A855F7 / theme)
 */
@Composable
fun CollectionRankedCard(
    rank: Int,
    anime: Anime,
    onClick: () -> Unit,
    onPlayClick: () -> Unit = onClick,
    modifier: Modifier = Modifier
) {
    val haptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current
    val rankFormatted = if (rank < 10) "#0$rank" else "#$rank"

    // Refined Theme-Reactive Rank Badge colors:
    // #01 is vibrant user theme accent / glowing violet
    // #02 is vibrant electric orange
    // #03 is vibrant warm amber/orange
    // #04+ is energetic electric blue or theme tone
    val rankBadgeBrush = when (rank) {
        1 -> Brush.horizontalGradient(listOf(themeColor, themeColor.copy(alpha = 0.85f)))
        2 -> Brush.horizontalGradient(listOf(Color(0xFFFF6A00), Color(0xFFF97316)))
        3 -> Brush.horizontalGradient(listOf(Color(0xFFF97316), Color(0xFFFB923C)))
        4 -> Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF3B82F6)))
        else -> Brush.horizontalGradient(listOf(themeColor.copy(alpha = 0.80f), themeColor.copy(alpha = 0.60f)))
    }

    // Genre extraction
    val genre = anime.genres?.firstOrNull() ?: anime.getCardBadges().contentType.ifBlank { "Action" }
    val isMovie = anime.isMovie
    val epsOrType = if (isMovie || anime.episodes == 1) {
        "1 Eps"
    } else if (anime.episodes != null && anime.episodes > 0) {
        "${anime.episodes} Eps"
    } else {
        "1 Eps"
    }
    val yearText = if (anime.seasonYear != null && anime.seasonYear > 0) "${anime.seasonYear}" else (anime.type ?: "Anime")
    val metaText = "$genre • $epsOrType • $yearText"

    // Overview Description (2 lines truncated)
    val desc = remember(anime.description, anime.displayTitle) {
        val raw = anime.description?.replace(Regex("<[^>]*>"), "")?.trim()
        if (!raw.isNullOrBlank()) {
            raw
        } else {
            "Experience the captivating story, breathtaking animation, and thrilling journey of ${anime.displayTitle}."
        }
    }

    // Score display (e.g. "7.8" or "8.0")
    val score = remember(anime.averageScore) {
        val avg = anime.averageScore ?: 0
        if (avg > 0) {
            if (avg > 10) String.format(java.util.Locale.US, "%.1f", avg / 10.0) else avg.toString()
        } else {
            "7.8"
        }
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101116)),
        border = BorderStroke(1.dp, Color(0xFF1D1F28)),
        modifier = modifier
            .fillMaxWidth()
            .clickable {
                haptic()
                onClick()
            }
            .testTag("collection_ranked_card_$rank")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Poster Box (76 x 112 dp) with top-left Rank Badge
            Box(
                modifier = Modifier
                    .width(76.dp)
                    .height(112.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF16171E))
            ) {
                AsyncImage(
                    model = anime.coverImage.displayImage,
                    contentDescription = anime.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Bottom subtle dark vignette
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.55f)
                                ),
                                startY = 60f
                            )
                        )
                )

                // Refined Rank Badge (#01, #02, #03, #04...) in top-left with gradient & border
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 5.dp, start = 5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(rankBadgeBrush)
                        .border(0.7.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = rankFormatted,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        fontFamily = MazzardFontFamily
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Right Details Column (Clean, compact, balanced)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(112.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Row: Title + Gold Star Rating
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = anime.displayTitle,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    // Star Rating: ★ 7.8
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(12.5.dp)
                        )
                        Text(
                            text = score,
                            color = Color(0xFFF59E0B),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                // Metadata Line: "Sci-Fi • 1 Eps • 2026"
                Text(
                    text = metaText,
                    color = Color(0xFF9E9EA8),
                    fontSize = 10.5.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Description (2 lines with ellipsis)
                Text(
                    text = desc,
                    color = Color(0xFF9E9EB0),
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = MazzardFontFamily
                )

                // Play Button: Capsule Pill Button reactive to Theme Color
                Surface(
                    shape = CircleShape,
                    color = themeColor,
                    modifier = Modifier
                        .clickable {
                            haptic()
                            onPlayClick()
                        }
                        .testTag("collection_ranked_play_$rank")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = onThemeColor,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Play",
                            color = onThemeColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }
    }
}
