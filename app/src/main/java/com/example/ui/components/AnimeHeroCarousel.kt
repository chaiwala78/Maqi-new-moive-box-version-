package com.example.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.R
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun AnimeHeroCarousel(
    featuredList: List<Anime>,
    onAnimeClick: (Int) -> Unit,
    onPlayDemo: (Anime) -> Unit,
    isHomeScreen: Boolean = false,
    onPromoClick: (String) -> Unit = {},
    sections: List<DynamicHomeSection> = emptyList(),
    animeCategories: Map<String, List<Anime>> = emptyMap(),
    onSeeAllClick: (String, List<Anime>) -> Unit = { _, _ -> }
) {
    if (featuredList.isEmpty()) return

    val context = LocalContext.current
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
                android.util.Log.w("AnimeHeroCarousel", "Safe promo click: Could not open URL $url", e)
            }
        }
        onPromoClick(url ?: "")
    }

    val pageCount = Int.MAX_VALUE
    val initialPage = pageCount / 2 - (pageCount / 2 % featuredList.size)
    
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { pageCount }
    )

    LaunchedEffect(featuredList) {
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
            .fillMaxWidth()
            .aspectRatio(16f / 11.5f)
    ) {
        // 1. Edge-to-edge Background Image with original smooth Crossfade
        val currentActualPage by remember {
            derivedStateOf { pagerState.currentPage % featuredList.size }
        }
        Crossfade(
            targetState = currentActualPage,
            animationSpec = tween(durationMillis = 450, easing = LinearOutSlowInEasing),
            modifier = Modifier.fillMaxSize(),
            label = "anime_hero_backdrop_crossfade"
        ) { pageIndex ->
            val anime = featuredList.getOrNull(pageIndex)
            if (anime != null) {
                val imageUrl = if (!anime.bannerImage.isNullOrBlank()) anime.bannerImage else anime.coverImage.displayImage
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable {
                            if (anime.isPromo) {
                                handlePromoClick(anime.promoClickUrl)
                            } else {
                                onAnimeClick(anime.id)
                            }
                        }
                ) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = if (anime.isPromo) "Promo Banner" else anime.displayTitle,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.Center
                    )
                }
            }
        }

        // 2. Subtle top edge gradient overlay for seamless blending into top background and text readability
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

        // Reference-style horizontally scrolling muted-text tabs from Cloudflare KV endpoints
        if (sections.isNotEmpty()) {
            HeroDynamicHeaderTabs(
                sections = sections,
                homeCategories = animeCategories,
                onSeeAllClick = onSeeAllClick,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }

        // 3. Cinematic soft bottom gradient overlay for seamless blending into app's black background
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            PureBlack.copy(alpha = 0.12f),
                            PureBlack.copy(alpha = 0.35f),
                            PureBlack.copy(alpha = 0.70f),
                            PureBlack.copy(alpha = 0.95f),
                            PureBlack
                        )
                    )
                )
        )

        // Single Pager: Synced horizontal information cards overlay peeking on the right
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 72.dp),
            pageSpacing = 12.dp
        ) { page ->
            val actualPage = page % featuredList.size
            val anime = featuredList[actualPage]

            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).let { abs(it) }
            val cardScale = (1f - (pageOffset * 0.05f)).coerceIn(0.92f, 1f)
            val cardAlpha = (1f - (pageOffset * 0.25f)).coerceIn(0.70f, 1f)

            if (anime.isPromo) {
                val promoTitle = anime.title.english?.takeIf { it.isNotBlank() }
                if (promoTitle != null) {
                    val isTelegram = promoTitle.contains("telegram", ignoreCase = true) ||
                                     promoTitle.contains("telearam", ignoreCase = true) ||
                                     anime.promoClickUrl?.contains("t.me", ignoreCase = true) == true ||
                                     anime.promoClickUrl?.contains("telegram", ignoreCase = true) == true

                    val hasCustomImage = !anime.coverImage.displayImage.isBlank() &&
                                         anime.coverImage.displayImage.startsWith("http") &&
                                         !anime.coverImage.displayImage.contains("default")

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(86.dp)
                            .graphicsLayer {
                                scaleX = cardScale
                                scaleY = cardScale
                                alpha = cardAlpha
                            }
                            .clickable { handlePromoClick(anime.promoClickUrl) }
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
                                model = anime.coverImage.displayImage,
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
                                    if (!anime.description.isNullOrBlank()) {
                                        Text(
                                            text = anime.description,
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
                    // Promo item without title: pure visual banner with click action
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(86.dp)
                            .clickable { handlePromoClick(anime.promoClickUrl) }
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
                    // 1. Card background (aligned to bottom)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .align(Alignment.BottomCenter)
                            .background(Color(0xE6141416), shape = RoundedCornerShape(12.dp))
                            .border(0.8.dp, Color.White.copy(alpha = 0.10f), shape = RoundedCornerShape(12.dp))
                            .bouncyClickable(pressedScale = 0.96f) { onAnimeClick(anime.id) }
                    )

                    // 2. Poster / Thumbnail sticking out at the top
                    AsyncImage(
                        model = anime.coverImage.displayImage,
                        contentDescription = "Thumb",
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 6.dp)
                            .size(width = 54.dp, height = 76.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                            .bouncyClickable(pressedScale = 0.93f) { onAnimeClick(anime.id) },
                        contentScale = ContentScale.Crop
                    )

                    // 3. Information and play button aligned to the card background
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
                                text = anime.displayTitle,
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
                                val metadataYearOrType = if (anime.seasonYear != null && anime.seasonYear > 0) "${anime.seasonYear}" else (anime.type ?: "Anime")
                                Text(
                                    text = metadataYearOrType,
                                    fontFamily = MazzardFontFamily,
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                val displayGenre = anime.genres?.firstOrNull() ?: "Entertainment"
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
                                .bouncyClickable(pressedScale = 0.88f) { onPlayDemo(anime) },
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

