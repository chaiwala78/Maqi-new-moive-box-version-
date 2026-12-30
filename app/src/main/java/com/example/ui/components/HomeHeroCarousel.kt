package com.example.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import coil.compose.AsyncImage
import com.example.data.api.DynamicHomeSection
import com.example.data.model.Anime
import com.example.ui.theme.*
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Dp
import com.example.R
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Dedicated Hero Carousel specifically for the Home Screen.
 * Renders Movies, Series, and Dynamic Promotional Banners with edge-to-edge parallax,
 * elastic overscroll stretch, quick watchlist bookmarking, and ambient color emission.
 */
@Composable
fun HomeHeroCarousel(
    featuredList: List<Anime>,
    onMediaClick: (Int) -> Unit,
    onPlayDemo: (Anime) -> Unit,
    onPromoClick: (String) -> Unit = {},
    categoryMap: Map<Int, Pair<String, List<Anime>>> = emptyMap(),
    onSeeAllClick: (String, List<Anime>) -> Unit = { _, _ -> },
    sections: List<DynamicHomeSection> = emptyList(),
    homeCategories: Map<String, List<Anime>> = emptyMap(),
    verticalParallaxOffsetPx: Float = 0f,
    overscrollStretchScale: Float = 1f,
    tabsTopInsetPadding: Dp = 8.dp,
    watchlistIds: Set<Int> = emptySet(),
    onToggleWatchlist: ((Anime) -> Unit)? = null,
    onActiveHeroImageChanged: ((String?) -> Unit)? = null,
    showOverlayTabs: Boolean = true
) {
    if (featuredList.isEmpty()) return

    val context = LocalContext.current
    val triggerHaptic = rememberHapticFeedback()
    val handlePromoClick: (String?) -> Unit = { rawUrl ->
        val url = rawUrl?.trim()
        if (!url.isNullOrBlank()) {
            try {
                val uri = Uri.parse(url)
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                android.util.Log.w("HomeHeroCarousel", "Safe promo click: Could not open URL $url", e)
            }
        }
        onPromoClick(url ?: "")
    }

    val displayList = remember(featuredList) {
        val hasRemoteTelegram = featuredList.any { item ->
            item.isPromo && (
                item.title.english?.contains("telegram", ignoreCase = true) == true ||
                    item.promoClickUrl?.contains("t.me", ignoreCase = true) == true
                )
        }
        if (hasRemoteTelegram) {
            featuredList
        } else {
            featuredList + Anime(
                id = -909001,
                title = com.example.data.model.AnimeTitle(
                    romaji = "Join Our Telegram",
                    english = "Join Our Telegram"
                ),
                coverImage = com.example.data.model.CoverImage(),
                bannerImage = null,
                description = "Requests & instant updates",
                seasonYear = null,
                episodes = null,
                duration = null,
                averageScore = null,
                genres = emptyList(),
                status = "PROMO",
                isPromo = true,
                promoClickUrl = com.example.data.AppShareConfig.telegramUrl.ifBlank { "https://t.me/maQigc" }
            )
        }
    }

    val pageCount = Int.MAX_VALUE
    val initialPage = pageCount / 2 - (pageCount / 2 % displayList.size)

    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { pageCount }
    )

    LaunchedEffect(displayList) {
        while (true) {
            delay(4500)
            if (!pagerState.isScrollInProgress) {
                val nextPage = pagerState.currentPage + 1
                pagerState.animateScrollToPage(nextPage)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        // Edge-to-edge Background Image with smooth Crossfade + Parallax + Elastic Stretch
        val currentActualPage by remember {
            derivedStateOf { pagerState.currentPage % displayList.size }
        }
        val isLocalTelegramSlide = displayList.getOrNull(currentActualPage)?.id == -909001

        val activeHeroImageUrl = remember(currentActualPage, displayList) {
            val media = displayList.getOrNull(currentActualPage)
            when {
                media == null -> null
                media.id == -909001 -> null
                !media.bannerImage.isNullOrBlank() -> media.bannerImage
                else -> media.coverImage.displayImage.takeIf { it.isNotBlank() }
            }
        }
        LaunchedEffect(activeHeroImageUrl) {
            onActiveHeroImageChanged?.invoke(activeHeroImageUrl)
        }

        val backdropScrollAlpha = (1f - (verticalParallaxOffsetPx / 760f)).coerceIn(0.32f, 1f)
        val clampedStretch = overscrollStretchScale.coerceIn(1f, 1.32f)

        Crossfade(
            targetState = currentActualPage,
            animationSpec = tween(durationMillis = 450, easing = LinearOutSlowInEasing),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = (verticalParallaxOffsetPx * 0.34f).coerceIn(0f, 160f)
                    scaleX = clampedStretch
                    scaleY = clampedStretch
                    transformOrigin = TransformOrigin(0.5f, 0.15f)
                    alpha = backdropScrollAlpha
                },
            label = "home_hero_backdrop_crossfade"
        ) { pageIndex ->
            val media = displayList.getOrNull(pageIndex)
            if (media != null) {
                val imageUrl = if (!media.bannerImage.isNullOrBlank()) media.bannerImage else media.coverImage.displayImage
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable {
                            if (media.isPromo) {
                                handlePromoClick(media.promoClickUrl)
                            } else {
                                onMediaClick(media.id)
                            }
                        }
                ) {
                    if (media.id == -909001) {
                        androidx.compose.foundation.Image(
                            painter = painterResource(id = R.drawable.maqi_telegram_hero_banner),
                            contentDescription = "Join Our Telegram Channel",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.Center
                        )
                    } else {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = if (media.isPromo) "Promo Banner" else media.displayTitle,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.Center
                        )
                    }
                }
            }
        }

        // Subtle top edge gradient overlay for seamless blending into top background and text readability
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0.00f to PureBlack,
                        0.22f to PureBlack.copy(alpha = 0.82f),
                        0.50f to PureBlack.copy(alpha = 0.42f),
                        0.78f to PureBlack.copy(alpha = 0.12f),
                        1.00f to Color.Transparent
                    )
                )
        )

        // Horizontally scrolling muted-text tabs positioned cleanly at top edge
        if (showOverlayTabs && sections.isNotEmpty()) {
            HeroDynamicHeaderTabs(
                sections = sections,
                homeCategories = homeCategories,
                onSeeAllClick = onSeeAllClick,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(top = tabsTopInsetPadding)
            )
        }

        // Cinematic soft bottom gradient overlay (lighter on local Telegram poster so JOIN NOW stays bright)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isLocalTelegramSlide) 64.dp else 120.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = if (isLocalTelegramSlide) {
                            listOf(
                                Color.Transparent,
                                PureBlack.copy(alpha = 0.42f),
                                PureBlack
                            )
                        } else {
                            listOf(
                                Color.Transparent,
                                PureBlack.copy(alpha = 0.12f),
                                PureBlack.copy(alpha = 0.35f),
                                PureBlack.copy(alpha = 0.70f),
                                PureBlack.copy(alpha = 0.95f),
                                PureBlack
                            )
                        }
                    )
                )
        )

        // Horizontal card carousel overlay
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 72.dp),
            pageSpacing = 12.dp
        ) { page ->
            val actualPage = page % displayList.size
            val media = displayList[actualPage]

            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).let { abs(it) }
            val cardScale = (1f - (pageOffset * 0.05f)).coerceIn(0.92f, 1f)
            val cardAlpha = (1f - (pageOffset * 0.25f)).coerceIn(0.70f, 1f)

            if (media.id == -909001) {
                // Keep the custom Telegram poster clean — show just a subtle swipe indicator pill at the bottom
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .graphicsLayer {
                            scaleX = cardScale
                            scaleY = cardScale
                            alpha = cardAlpha
                        }
                        .clickable { handlePromoClick(media.promoClickUrl) },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Text(
                        text = "${actualPage + 1} / ${displayList.size}  •  Tap banner to join",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            } else if (media.isPromo) {
                val promoTitle = media.title.english?.takeIf { it.isNotBlank() }
                if (promoTitle != null) {
                    val isTelegram = promoTitle.contains("telegram", ignoreCase = true) ||
                                     promoTitle.contains("telearam", ignoreCase = true) ||
                                     media.promoClickUrl?.contains("t.me", ignoreCase = true) == true ||
                                     media.promoClickUrl?.contains("telegram", ignoreCase = true) == true

                    val hasCustomImage = !media.coverImage.displayImage.isBlank() &&
                                         media.coverImage.displayImage.startsWith("http") &&
                                         !media.coverImage.displayImage.contains("default")

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(86.dp)
                            .graphicsLayer {
                                scaleX = cardScale
                                scaleY = cardScale
                                alpha = cardAlpha
                            }
                            .clickable { handlePromoClick(media.promoClickUrl) }
                    ) {
                        // Card background matching other cards in carousel
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                                .align(Alignment.BottomCenter)
                                .background(AppleCardGlass, shape = RoundedCornerShape(16.dp))
                                .border(
                                    1.dp,
                                    if (isTelegram) Color(0xFF2AABEE).copy(alpha = 0.35f) else AppleHairlineBorder,
                                    shape = RoundedCornerShape(16.dp)
                                )
                        )

                        // Left Thumbnail matching 54x76dp poster height
                        if (hasCustomImage) {
                            AsyncImage(
                                model = media.coverImage.displayImage,
                                contentDescription = "Thumb",
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 10.dp, bottom = 6.dp)
                                    .size(width = 54.dp, height = 76.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, AppleHairlineHighlight, RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 10.dp, bottom = 6.dp)
                                    .size(width = 54.dp, height = 76.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        brush = if (isTelegram) {
                                            Brush.verticalGradient(
                                                listOf(Color(0xFF2AABEE), Color(0xFF1E88E5))
                                            )
                                        } else {
                                            Brush.verticalGradient(
                                                listOf(Color(0xFFE50914), Color(0xFF8B0000))
                                            )
                                        }
                                    )
                                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_telegram),
                                    contentDescription = "Promo Icon",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        // Information row & action button
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                                .align(Alignment.BottomCenter)
                                .padding(start = 74.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = promoTitle,
                                    fontFamily = MazzardFontFamily,
                                    color = PureWhite,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (isTelegram) Color(0xFF2AABEE).copy(alpha = 0.20f) else Color.White.copy(alpha = 0.12f),
                                        border = BorderStroke(0.5.dp, if (isTelegram) Color(0xFF2AABEE).copy(alpha = 0.50f) else Color.White.copy(alpha = 0.20f))
                                    ) {
                                        Text(
                                            text = if (isTelegram) "TELEGRAM" else "PROMO",
                                            fontFamily = BadgeFontFamily,
                                            fontSize = 7.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isTelegram) Color(0xFF2AABEE) else Color.White.copy(alpha = 0.90f),
                                            letterSpacing = 0.4.sp,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                        )
                                    }
                                    if (!media.description.isNullOrBlank()) {
                                        Text(
                                            text = media.description,
                                            fontFamily = MazzardFontFamily,
                                            color = Color.White.copy(alpha = 0.70f),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            if (isTelegram) {
                                Box(
                                    modifier = Modifier
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(15.dp))
                                        .background(Color(0xFF2AABEE))
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_telegram),
                                            contentDescription = "Join Telegram",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "JOIN",
                                            fontFamily = BadgeFontFamily,
                                            color = Color.White,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.4.sp
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(MaterialTheme.colorScheme.primary, shape = CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = "Open Promo",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(86.dp)
                            .clickable { handlePromoClick(media.promoClickUrl) }
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(86.dp)
                        .graphicsLayer {
                            scaleX = cardScale
                            scaleY = cardScale
                            alpha = cardAlpha
                        }
                ) {
                    // Card background
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .align(Alignment.BottomCenter)
                            .background(Color(0xE6141416), shape = RoundedCornerShape(12.dp))
                            .border(0.8.dp, Color.White.copy(alpha = 0.10f), shape = RoundedCornerShape(12.dp))
                            .bouncyClickable(pressedScale = 0.96f) { onMediaClick(media.id) }
                    )

                    // Poster thumbnail
                    AsyncImage(
                        model = media.coverImage.displayImage,
                        contentDescription = "Thumb",
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 6.dp)
                            .size(width = 54.dp, height = 76.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                            .bouncyClickable(pressedScale = 0.93f) { onMediaClick(media.id) },
                        contentScale = ContentScale.Crop
                    )

                    // Information row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .align(Alignment.BottomCenter)
                            .padding(start = 74.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = media.displayTitle,
                                fontFamily = MazzardFontFamily,
                                color = PureWhite,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "|",
                                    color = Color.White.copy(alpha = 0.35f),
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "${media.seasonYear ?: 2024}",
                                    fontFamily = MazzardFontFamily,
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                val displayGenre = media.genres?.firstOrNull() ?: "Entertainment"
                                Text(
                                    text = "|",
                                    color = Color.White.copy(alpha = 0.35f),
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = displayGenre,
                                    fontFamily = MazzardFontFamily,
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(MaterialTheme.colorScheme.primary, shape = CircleShape)
                                .bouncyClickable(pressedScale = 0.88f) { onPlayDemo(media) }
                                .testTag("hero_play_btn_${media.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Horizontally scrolling muted-text tabs directly on top of the Hero Banner.
 * Dynamically populated from Cloudflare KV home endpoints.
 * Clicking a tab opens the existing SeeAllScreen without making extra network calls.
 */
@Composable
fun HeroDynamicHeaderTabs(
    sections: List<DynamicHomeSection>,
    homeCategories: Map<String, List<Anime>>,
    onSeeAllClick: (String, List<Anime>) -> Unit,
    modifier: Modifier = Modifier
) {
    val enabledSections = remember(sections) {
        sections.filter { it.enabled && it.show_in_tabs }
    }
    if (enabledSections.isEmpty()) return

    val triggerHaptic = rememberHapticFeedback()
    val tabsListState = rememberLazyListState()

    LazyRow(
        state = tabsListState,
        modifier = modifier
            .fillMaxWidth()
            .testTag("hero_dynamic_tabs_row"),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(
            items = enabledSections,
            key = { sec -> "hero_tab_${sec.id.ifBlank { sec.title }}" }
        ) { section ->
            val tabTitle = section.displayTabName
            if (tabTitle.isNotBlank()) {
                Text(
                    text = tabTitle,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = MazzardFontFamily,
                    letterSpacing = 0.2.sp,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.85f),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 6f
                        )
                    ),
                    maxLines = 1,
                    modifier = Modifier
                        .bouncyClickable(pressedScale = 0.90f) {
                            triggerHaptic()
                            val existingList = homeCategories[section.title]
                                ?: homeCategories[section.id]
                                ?: homeCategories.entries.firstOrNull {
                                    it.key.contains(section.title, ignoreCase = true) ||
                                    section.title.contains(it.key, ignoreCase = true) ||
                                    (section.tab_name != null && it.key.contains(section.tab_name, ignoreCase = true))
                                }?.value
                                ?: emptyList()
                            onSeeAllClick(section.title, existingList)
                        }
                        .padding(vertical = 4.dp)
                        .testTag("hero_tab_${section.id.ifBlank { section.title }}")
                )
            }
        }
    }
}
