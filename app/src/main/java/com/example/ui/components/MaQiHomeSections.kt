package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Anime
import com.example.data.moviebox.HomeCategoryTab
import com.example.data.moviebox.MobileFranchiseCollection
import com.example.data.moviebox.MovieBoxCastMember
import com.example.ui.theme.*
import java.util.Locale

/**
 * Clean MovieBox-style text-underline category tab bar.
 * Floats cleanly over the Hero Banner top gradient when at top (`backdropAlpha = 0f`),
 * and transitions smoothly to a muted pinned dark bar as the user scrolls down.
 */
@Composable
fun HomeHeroTextTabBar(
    selectedCategory: HomeCategoryTab,
    onSelectCategory: (HomeCategoryTab) -> Unit,
    isFloatingOverHero: Boolean = true,
    isCastleMode: Boolean = false,
    backdropAlpha: Float = if (isFloatingOverHero) 0f else 1f,
    modifier: Modifier = Modifier
) {
    val themeColor = LocalThemeColor.current
    val rowState = rememberLazyListState()
    val tabs = remember(isCastleMode) {
        if (isCastleMode) {
            listOf(HomeCategoryTab.ALL, HomeCategoryTab.MOVIES, HomeCategoryTab.SERIES)
        } else {
            HomeCategoryTab.entries.filter { it != HomeCategoryTab.SHORT_TV }
        }
    }
    val clampedAlpha = backdropAlpha.coerceIn(0f, 1f)

    LaunchedEffect(selectedCategory) {
        val idx = tabs.indexOf(selectedCategory)
        if (idx >= 0) {
            rowState.animateScrollToItem((idx - 1).coerceAtLeast(0))
        }
    }

    val topAlpha = if (!isFloatingOverHero) 1f else (0.48f + 0.52f * clampedAlpha).coerceIn(0f, 1f)
    val bottomAlpha = if (!isFloatingOverHero) 1f else clampedAlpha

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF000000).copy(alpha = topAlpha),
                        Color(0xFF000000).copy(alpha = bottomAlpha)
                    )
                )
            )
    ) {
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("home_category_pill_bar")
        ) {
            items(tabs, key = { it.name }) { tab ->
                val isSelected = tab == selectedCategory
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) PureWhite else PureWhite.copy(alpha = 0.62f),
                    animationSpec = tween(180),
                    label = "hero_tab_text_${tab.name}"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectCategory(tab) }
                        .padding(vertical = 4.dp)
                        .testTag("home_category_pill_${tab.name.lowercase()}")
                ) {
                    Text(
                        text = if (isCastleMode && tab == HomeCategoryTab.ALL) "Home" else tab.label,
                        color = textColor,
                        fontSize = if (isSelected) 15.5.sp else 14.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = PlusJakartaSansFontFamily,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = (0.55f * (1f - clampedAlpha * 0.6f)).coerceIn(0.15f, 0.55f)),
                                offset = Offset(0f, 1f),
                                blurRadius = 4f
                            )
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(if (isSelected) 18.dp else 0.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) themeColor.copy(alpha = 0.85f) else Color.Transparent)
                    )
                }
            }
        }
        if (clampedAlpha > 0.05f) {
            HorizontalDivider(
                color = Color.White.copy(alpha = 0.07f * clampedAlpha),
                thickness = 0.5.dp,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

private val MUST_WATCH_FOR_REGEX = Regex("^Must\\s+Watch\\s+(?:Anime|Movies|Series|Shows|Titles)?\\s*For\\s+(.+)$", RegexOption.IGNORE_CASE)

private fun formatShelfDisplayTitle(raw: String): String {
    val trimmed = raw.trim()
    val match = MUST_WATCH_FOR_REGEX.matchEntire(trimmed)
    if (match != null) {
        val target = match.groupValues[1].trim()
        if (target.isNotBlank()) return "Like $target"
    }
    return trimmed
}

/**
 * Clean MovieBox-style section header: crisp bold white title + optional "All >" on the right.
 */
@Composable
private fun MovieBoxSectionHeader(
    title: String,
    showAllButton: Boolean = true,
    onAllClick: () -> Unit = {}
) {
    val displayTitle = remember(title) { formatShelfDisplayTitle(title) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        MaQiAutoResizeText(
            text = displayTitle,
            fontSizeRange = MaQiFontSizeRange(min = 13.5.sp, max = 17.sp, step = 0.5.sp),
            color = PureWhite,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PlusJakartaSansFontFamily,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        )

        if (showAllButton) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .bouncyClickable(pressedScale = 0.92f) { onAllClick() }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "See all",
                    color = Color(0xFF8C90A0),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = MazzardFontFamily
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowRight,
                    contentDescription = "See all $displayTitle",
                    tint = Color(0xFF8C90A0),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Exact MovieBox clean portrait shelf row:
 * - Uniform 3-across peeking portrait cards (112dp x 160dp, rounded 10dp)
 * - ZERO noisy badges (ONLY subtle top-right "Hindi" tag when applicable)
 * - Crisp 1-line title underneath
 */
@Composable
fun MovieBoxCleanShelfRow(
    title: String,
    items: List<Anime>,
    onAnimeClick: (Int) -> Unit,
    onSeeAllClick: (String, List<Anime>) -> Unit,
    showAllButton: Boolean = true,
    useNetflixTop10: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val triggerHaptic = rememberHapticFeedback()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .maqiRevealOnAppear(key = "mb_shelf_$title", slideOffset = 10.dp)
            .padding(vertical = 13.dp)
            .testTag("mb_clean_shelf_${title.lowercase().replace(" ", "_")}")
    ) {
        MovieBoxSectionHeader(
            title = title,
            showAllButton = showAllButton,
            onAllClick = {
                triggerHaptic()
                onSeeAllClick(title, items)
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (useNetflixTop10) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .maqiFadingEdge(left = 10.dp, right = 18.dp)
            ) {
                itemsIndexed(
                    items = items.take(10),
                    key = { idx, item -> "top10_${title}_${idx}_${item.id}" }
                ) { index, anime ->
                    NetflixRankingCard(
                        index = index,
                        anime = anime,
                        onAnimeClick = onAnimeClick
                    )
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .maqiFadingEdge(left = 10.dp, right = 18.dp)
            ) {
                items(
                    items = items.take(15),
                    key = { "${title}_${it.id}" }
                ) { anime ->
                    MovieBoxCleanPosterCard(
                        anime = anime,
                        onClick = { onAnimeClick(anime.id) }
                    )
                }
            }
        }
    }
}

/**
 * Compact 16:9 mini-card shelf specifically crafted for landscape-thumbnail collections like
 * "Hindi, English and Numbers" — avoids awkward portrait cropping and keeps cards sleek & petite.
 */
@Composable
fun CompactMiniLandscapeShelfRow(
    title: String,
    items: List<Anime>,
    onAnimeClick: (Int) -> Unit,
    onSeeAllClick: (String, List<Anime>) -> Unit,
    showAllButton: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val triggerHaptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("mb_compact_shelf_${title.lowercase().replace(" ", "_")}")
    ) {
        MovieBoxSectionHeader(
            title = title,
            showAllButton = showAllButton,
            onAllClick = {
                triggerHaptic()
                onSeeAllClick(title, items)
            }
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(
                items = items.take(16),
                key = { "compact_${title}_${it.id}" }
            ) { anime ->
                val thumbUrl = remember(anime.bannerImage, anime.coverImage) {
                    anime.bannerImage?.takeIf { it.startsWith("http") } ?: anime.coverImage.displayImage
                }
                val cardShape = RoundedCornerShape(10.dp)

                Column(
                    modifier = Modifier
                        .width(148.dp)
                        .bouncyClickable(pressedScale = 0.95f) {
                            triggerHaptic()
                            onAnimeClick(anime.id)
                        }
                        .testTag("mb_compact_card_${anime.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .clip(cardShape)
                            .background(Color(0xFF15161D))
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), cardShape)
                    ) {
                        AsyncImage(
                            model = thumbUrl,
                            contentDescription = anime.displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                    )
                                )
                        )

                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC0D0E14))
                                .border(0.75.dp, themeColor.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play ${anime.displayTitle}",
                                tint = themeColor,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    if (LocalShowLabels.current) {
                        Spacer(modifier = Modifier.height(5.dp))

                        Text(
                            text = anime.displayTitle,
                            color = Color(0xFFEAEBF0),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = MazzardFontFamily,
                            lineHeight = 14.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieBoxCleanPosterCard(
    anime: Anime,
    onClick: () -> Unit
) {
    val hasHindiTag = remember(anime.id, anime.displayTitle, anime.isHindiDubbed, anime.originalLanguage) {
        anime.isHindiDubbed ||
            anime.originalLanguage.equals("hi", ignoreCase = true) ||
            anime.displayTitle.contains("hindi", ignoreCase = true)
    }

    val onPosterPeek = LocalPosterPeekCallback.current
    Column(
        modifier = Modifier
            .width(112.dp)
            .captureContainerOrigin()
            .bouncyCombinedClickable(
                pressedScale = 0.95f,
                onLongClick = onPosterPeek?.let { peek -> { peek(anime) } },
                onClick = onClick
            )
            .testTag("mb_poster_${anime.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF14151C))
        ) {
            AsyncImage(
                model = anime.coverImage.displayImage,
                contentDescription = anime.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            if (hasHindiTag) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 5.5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Hindi",
                        color = PureWhite.copy(alpha = 0.92f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily
                    )
                }
            }
        }

        if (LocalShowLabels.current) {
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = anime.displayTitle,
                color = Color(0xFFDCDDE6),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Exact MovieBox inline tabbed ranked shelf ("Trending Movies" & "Trending TV Series").
 * Clean top-left rank badge (1, 2, 3) + subtle top-right "Hindi" pill + clean 1-line title.
 */
@Composable
fun TabbedRankedShelfSection(
    sectionTitle: String,
    tabOrder: List<String>,
    tabItemsMap: Map<String, List<Anime>>,
    onSubTabSelected: (String) -> Unit,
    onAnimeClick: (Int) -> Unit,
    onSeeAllClick: (String, List<Anime>) -> Unit,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()

    var selectedTab by rememberSaveable(sectionTitle) { mutableStateOf(tabOrder.firstOrNull().orEmpty()) }
    val activeItems = remember(selectedTab, tabItemsMap) {
        tabItemsMap[selectedTab].orEmpty().ifEmpty {
            tabItemsMap.values.firstOrNull { it.isNotEmpty() }.orEmpty()
        }
    }

    if (tabOrder.isEmpty() || (activeItems.isEmpty() && tabItemsMap.values.all { it.isEmpty() })) return

    val listState = rememberLazyListState()
    var lastScrolledTab by rememberSaveable(sectionTitle) { mutableStateOf(selectedTab) }
    LaunchedEffect(selectedTab) {
        if (lastScrolledTab != selectedTab) {
            lastScrolledTab = selectedTab
            listState.scrollToItem(0)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp)
            .testTag("tabbed_shelf_${sectionTitle.lowercase().replace(" ", "_")}")
    ) {
        MovieBoxSectionHeader(
            title = sectionTitle,
            showAllButton = true,
            onAllClick = {
                triggerHaptic()
                val seeAllTitle = if (selectedTab.isNotBlank()) selectedTab else sectionTitle
                onSeeAllClick(seeAllTitle, activeItems)
            }
        )

        Spacer(modifier = Modifier.height(4.dp))

        // Minimal editorial text sub-tabs with subtle underline (removes boxy pill clutter)
        val accentColor = LocalThemeColor.current
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(tabOrder, key = { "${sectionTitle}_sub_$it" }) { tab ->
                val isSelected = tab == selectedTab
                val txtColor by animateColorAsState(
                    targetValue = if (isSelected) PureWhite else Color(0xFF7D8190),
                    animationSpec = tween(160),
                    label = "subtab_txt_$tab"
                )
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            triggerHaptic()
                            selectedTab = tab
                            onSubTabSelected(tab)
                        }
                        .padding(vertical = 4.dp)
                        .testTag("subtab_${sectionTitle.lowercase().replace(" ", "_")}_${tab.lowercase().replace(" ", "_")}")
                ) {
                    Text(
                        text = tab,
                        color = txtColor,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(if (isSelected) 16.dp else 0.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) accentColor else Color.Transparent)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = activeItems.take(10),
                key = { idx, item -> "${sectionTitle}_${selectedTab}_${idx}_${item.id}" }
            ) { index, anime ->
                NetflixRankingCard(
                    index = index,
                    anime = anime,
                    onAnimeClick = onAnimeClick
                )
            }
        }
    }
}

@Composable
private fun RankedPosterCard(
    rank: Int,
    anime: Anime,
    onClick: () -> Unit
) {
    val rankBg = remember(rank) {
        when (rank) {
            1 -> Color(0xFFFF6B81)
            2 -> Color(0xFFFF9F43)
            3 -> Color(0xFFFFCA3A)
            else -> Color(0xCC22242E)
        }
    }
    val hasHindiTag = remember(anime.id, anime.displayTitle, anime.isHindiDubbed, anime.originalLanguage) {
        anime.isHindiDubbed ||
            anime.originalLanguage.equals("hi", ignoreCase = true) ||
            anime.displayTitle.contains("hindi", ignoreCase = true)
    }

    val onPosterPeek = LocalPosterPeekCallback.current
    Column(
        modifier = Modifier
            .width(112.dp)
            .captureContainerOrigin()
            .bouncyCombinedClickable(
                pressedScale = 0.95f,
                onLongClick = onPosterPeek?.let { peek -> { peek(anime) } },
                onClick = onClick
            )
            .testTag("ranked_card_${rank}_${anime.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF15161C))
        ) {
            AsyncImage(
                model = anime.coverImage.displayImage,
                contentDescription = anime.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle translucent corner rank badge (cuts solid neon box clutter)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (rank <= 3) rankBg.copy(alpha = 0.88f) else Color.Black.copy(alpha = 0.62f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$rank",
                    color = if (rank == 3) Color.Black else PureWhite,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PlusJakartaSansFontFamily
                )
            }

            if (hasHindiTag) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Hindi",
                        color = PureWhite.copy(alpha = 0.90f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily
                    )
                }
            }
        }

        if (LocalShowLabels.current) {
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = anime.displayTitle,
                color = Color(0xFFDCDDE6),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class QuickCategoryItem(
    val label: String,
    val tint: Color,
    val targetTab: HomeCategoryTab? = null
)

/**
 * Clean MovieBox-style "Categories" quick-jump cards (muted dark tinted tiles, exact video feel).
 */
@Composable
fun HomeCategoriesQuickStrip(
    onCategoryTabSelect: (HomeCategoryTab) -> Unit,
    onQuickSeeAllClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()

    val items = remember {
        listOf(
            QuickCategoryItem("All Movies", Color(0xFF3A3063), HomeCategoryTab.MOVIES),
            QuickCategoryItem("All Dramas", Color(0xFF5D2641), HomeCategoryTab.SERIES),
            QuickCategoryItem("Indian", Color(0xFF5A3722), HomeCategoryTab.INDIAN),
            QuickCategoryItem("Hindi Dub", Color(0xFF1D4A49), HomeCategoryTab.HINDI),
            QuickCategoryItem("Tamil", Color(0xFF4F3E1E), HomeCategoryTab.TAMIL),
            QuickCategoryItem("Telugu", Color(0xFF582538), HomeCategoryTab.TELUGU),
            QuickCategoryItem("Kids", Color(0xFF28475C), HomeCategoryTab.KIDS),
            QuickCategoryItem("Comedy", Color(0xFF1E4832), null),
            QuickCategoryItem("Punjabi", Color(0xFF493D1A), null),
            QuickCategoryItem("Crime", Color(0xFF43233A), null),
            QuickCategoryItem("Action", Color(0xFF1F385C), null),
            QuickCategoryItem("Horror", Color(0xFF2B224C), null),
            QuickCategoryItem("Sci-Fi", Color(0xFF1A4057), null)
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("home_categories_quick_strip")
    ) {
        MovieBoxSectionHeader(title = "Categories", showAllButton = false)

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(items, key = { it.label }) { item ->
                val shape = RoundedCornerShape(50)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(38.dp)
                        .clip(shape)
                        .background(Color(0xFF14161E))
                        .border(0.6.dp, Color.White.copy(alpha = 0.08f), shape)
                        .bouncyClickable(pressedScale = 0.94f) {
                            triggerHaptic()
                            if (item.targetTab != null) {
                                onCategoryTabSelect(item.targetTab)
                            } else {
                                onQuickSeeAllClick(item.label)
                            }
                        }
                        .padding(horizontal = 14.dp)
                        .testTag("quick_cat_${item.label.lowercase().replace(" ", "_")}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(item.tint.copy(alpha = 0.95f))
                    )
                    Text(
                        text = item.label,
                        color = Color(0xFFE2E4EC),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Exact MovieBox "Coming Soon" shelf: top-left calendar date pill (Dec 14) + "+ Remind me" Watchlist button.
 */
@Composable
fun ComingSoonShelfSection(
    items: List<Anime>,
    watchlistIds: Set<Int>,
    onAnimeClick: (Int) -> Unit,
    onToggleRemind: ((Anime) -> Unit)?,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val themeColor = LocalThemeColor.current
    val triggerHaptic = rememberHapticFeedback()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("home_coming_soon_section")
    ) {
        MovieBoxSectionHeader(title = "Coming Soon", showAllButton = false)

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(items.take(14), key = { "coming_soon_${it.id}" }) { anime ->
                val isReminded = anime.id in watchlistIds
                val (monthLabel, dayLabel) = remember(anime.releaseDate) {
                    parseCalendarBadge(anime.releaseDate)
                }

                Column(
                    modifier = Modifier
                        .width(114.dp)
                        .testTag("coming_soon_card_${anime.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF15161C))
                            .bouncyClickable(pressedScale = 0.95f) { onAnimeClick(anime.id) }
                    ) {
                        AsyncImage(
                            model = anime.coverImage.displayImage,
                            contentDescription = anime.displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Top-left Calendar Date Pill (Dec / 14)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .clip(RoundedCornerShape(bottomEnd = 8.dp))
                                .background(Color(0xCC11131A))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = monthLabel,
                                color = Color(0xFF4ADE80),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                lineHeight = 10.sp
                            )
                            Text(
                                text = dayLabel,
                                color = PureWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = PlusJakartaSansFontFamily,
                                lineHeight = 13.sp
                            )
                        }
                    }

                    if (LocalShowLabels.current) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = anime.displayTitle,
                            color = Color(0xFFEAEBF0),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (onToggleRemind != null) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (isReminded) themeColor.copy(alpha = 0.20f) else Color(0xFF1C1E26))
                                .bouncyClickable(pressedScale = 0.93f) {
                                    triggerHaptic()
                                    onToggleRemind(anime)
                                }
                                .testTag("coming_soon_remind_${anime.id}")
                        ) {
                            Icon(
                                imageVector = if (isReminded) Icons.Default.Check else Icons.Default.NotificationsNone,
                                contentDescription = if (isReminded) "Reminded" else "Remind me",
                                tint = if (isReminded) themeColor else Color(0xFF4ADE80),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isReminded) "Reminded" else "Remind me",
                                color = if (isReminded) PureWhite else Color(0xFF4ADE80),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun parseCalendarBadge(rawDate: String?): Pair<String, String> {
    val clean = rawDate?.trim().orEmpty()
    val parts = clean.split("-")
    if (parts.size >= 3) {
        val monthIdx = parts[1].toIntOrNull()
        val day = parts[2].take(2).toIntOrNull()
        val monthShort = when (monthIdx) {
            1 -> "Jan"; 2 -> "Feb"; 3 -> "Mar"; 4 -> "Apr"
            5 -> "May"; 6 -> "Jun"; 7 -> "Jul"; 8 -> "Aug"
            9 -> "Sep"; 10 -> "Oct"; 11 -> "Nov"; 12 -> "Dec"
            else -> null
        }
        if (monthShort != null && day != null) {
            return monthShort to day.toString()
        }
    }
    val year = clean.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
    return if (year != null) "Soon" to year else "New" to "Soon"
}

/**
 * Exact MovieBox Star/Actor cutout portrait strip ("Indian Stars", "Hollywood Stars", "K-Stars").
 */
@Composable
fun IndianStarsStripSection(
    stars: List<MovieBoxCastMember>,
    onStarClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    StarsStripSection(
        title = "Indian Stars",
        stars = stars,
        onStarClick = { star -> onStarClick(star.name) },
        modifier = modifier
    )
}

@Composable
fun StarsStripSection(
    title: String,
    stars: List<MovieBoxCastMember>,
    onStarClick: (MovieBoxCastMember) -> Unit,
    modifier: Modifier = Modifier
) {
    if (stars.isEmpty()) return
    val triggerHaptic = rememberHapticFeedback()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("home_stars_section_${title.lowercase().replace(" ", "_")}")
    ) {
        MovieBoxSectionHeader(title = title, showAllButton = false)

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(
                items = stars,
                key = { idx, star -> "${title}_star_${star.staffId.ifBlank { star.name }}_$idx" }
            ) { _, star ->
                Box(
                    modifier = Modifier
                        .width(92.dp)
                        .height(114.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF1F2230), Color(0xFF13141B))
                            )
                        )
                        .bouncyClickable(pressedScale = 0.94f) {
                            triggerHaptic()
                            onStarClick(star)
                        }
                        .testTag("star_card_${star.name.lowercase().replace(" ", "_")}")
                ) {
                    AsyncImage(
                        model = star.avatarUrl,
                        contentDescription = star.name,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.72f),
                                        Color.Black.copy(alpha = 0.94f)
                                    )
                                )
                            )
                    )

                    Text(
                        text = star.name.uppercase(Locale.US),
                        color = PureWhite,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PlusJakartaSansFontFamily,
                        letterSpacing = 0.3.sp,
                        lineHeight = 12.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 5.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

private val MovieBoxPopOutChamferShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val r = w * 0.11f
    val slopeStartX = w * 0.62f
    val slopeEndY = h * 0.27f

    moveTo(0f, r)
    quadraticTo(0f, 0f, r, 0f)
    lineTo(slopeStartX - r * 0.6f, 0f)
    quadraticTo(slopeStartX + r * 0.35f, 0f, slopeStartX + r * 0.9f, slopeEndY * 0.28f)
    lineTo(w - r * 0.35f, slopeEndY - r * 0.35f)
    quadraticTo(w, slopeEndY, w, slopeEndY + r * 0.7f)
    lineTo(w, h - r)
    quadraticTo(w, h, w - r, h)
    lineTo(r, h)
    quadraticTo(0f, h, 0f, h - r)
    close()
}

private val POPOUT_FALLBACK_TINTS = listOf(
    Color(0xFF1F3448),
    Color(0xFF1A3A4E),
    Color(0xFF33362C),
    Color(0xFF20252E),
    Color(0xFF35243A)
)

/**
 * Exact MovieBox "✨Popular Movie and TV Series" pop-out cutout card strip:
 * - When MovieBox provides a transparent 315x402 CUSTOM cutout PNG (`anime.customCardImage`),
 *   renders it directly with zero background/clipping so character pop-outs & stylized logos
 *   render 100% identically to the official MovieBox app.
 * - Otherwise renders the matching chamfered-top-right tinted card silhouette cleanly.
 */
@Composable
fun PopularMixSquareRow(
    items: List<Anime>,
    onAnimeClick: (Int) -> Unit,
    title: String = "Top Picks",
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("home_popular_mix_row_${title.lowercase().replace(" ", "_")}")
    ) {
        Text(
            text = title,
            color = PureWhite,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PlusJakartaSansFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(
                items = items.take(15),
                key = { _, anime -> "pop_mix_${anime.id}" }
            ) { idx, anime ->
                val customArt = anime.customCardImage?.takeIf { it.isNotBlank() }
                if (customArt != null) {
                    Box(
                        modifier = Modifier
                            .width(78.dp)
                            .height(100.dp)
                            .bouncyClickable(pressedScale = 0.95f) { onAnimeClick(anime.id) }
                            .testTag("pop_mix_card_${anime.id}")
                    ) {
                        AsyncImage(
                            model = customArt,
                            contentDescription = anime.displayTitle,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    val cardTint = POPOUT_FALLBACK_TINTS[idx % POPOUT_FALLBACK_TINTS.size]
                    Box(
                        modifier = Modifier
                            .width(78.dp)
                            .height(100.dp)
                            .padding(top = 6.dp)
                            .clip(MovieBoxPopOutChamferShape)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        cardTint,
                                        Color(0xFF13151B)
                                    )
                                )
                            )
                            .bouncyClickable(pressedScale = 0.95f) { onAnimeClick(anime.id) }
                            .testTag("pop_mix_card_${anime.id}")
                    ) {
                        AsyncImage(
                            model = anime.coverImage.displayImage,
                            contentDescription = anime.displayTitle,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (LocalShowLabels.current) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .align(Alignment.BottomCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                cardTint.copy(alpha = 0.85f),
                                                Color(0xF00D0F14)
                                            )
                                        )
                                    )
                            )
                            Text(
                                text = anime.displayTitle.uppercase(Locale.US),
                                color = PureWhite,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = PlusJakartaSansFontFamily,
                                letterSpacing = 0.15.sp,
                                lineHeight = 11.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    shadow = Shadow(
                                        color = Color.Black.copy(alpha = 0.85f),
                                        offset = Offset(0f, 1.5f),
                                        blurRadius = 5f
                                    )
                                ),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Multi-tab clean portrait shelf (used for consolidated "Global Dramas": K-Drama | Pakistani | Turkish | C-Drama).
 * Cuts vertical scroll bloat while offering rich multi-region browsing inside one sleek row.
 */
@Composable
fun TabbedCleanShelfSection(
    sectionTitle: String,
    tabOrder: List<String>,
    tabItemsMap: Map<String, List<Anime>>,
    onAnimeClick: (Int) -> Unit,
    onSeeAllClick: (String, List<Anime>) -> Unit,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()
    val availableTabs = remember(tabOrder, tabItemsMap) {
        tabOrder.filter { tabItemsMap[it].orEmpty().isNotEmpty() }
            .ifEmpty { tabItemsMap.keys.filter { tabItemsMap[it].orEmpty().isNotEmpty() } }
    }
    if (availableTabs.isEmpty()) return

    var selectedTab by remember(sectionTitle, availableTabs) {
        mutableStateOf(availableTabs.firstOrNull().orEmpty())
    }
    if (selectedTab !in availableTabs) {
        selectedTab = availableTabs.first()
    }
    val activeItems = tabItemsMap[selectedTab].orEmpty()

    val listState = rememberLazyListState()
    LaunchedEffect(selectedTab) {
        listState.scrollToItem(0)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("tabbed_clean_shelf_${sectionTitle.lowercase().replace(" ", "_")}")
    ) {
        MovieBoxSectionHeader(
            title = sectionTitle,
            showAllButton = true,
            onAllClick = {
                triggerHaptic()
                val seeAllLabel = when {
                    selectedTab.equals("Korean", ignoreCase = true) -> "Korean Dramas"
                    selectedTab.equals("Pakistani", ignoreCase = true) -> "Pakistani Shows"
                    selectedTab.equals("Turkish", ignoreCase = true) -> "Turkish Series"
                    selectedTab.equals("Chinese", ignoreCase = true) -> "Chinese Dramas"
                    else -> selectedTab.ifBlank { sectionTitle }
                }
                onSeeAllClick(seeAllLabel, activeItems)
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(availableTabs, key = { "${sectionTitle}_ctab_$it" }) { tab ->
                val isSelected = tab == selectedTab
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) Color(0xFF282A34) else Color.Transparent,
                    animationSpec = tween(160),
                    label = "ctab_bg_$tab"
                )
                val txtColor by animateColorAsState(
                    targetValue = if (isSelected) PureWhite else Color(0xFF9A9DA8),
                    animationSpec = tween(160),
                    label = "ctab_txt_$tab"
                )
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(bgColor)
                        .clickable {
                            triggerHaptic()
                            selectedTab = tab
                        }
                        .padding(horizontal = 11.dp)
                        .testTag("ctab_${sectionTitle.lowercase().replace(" ", "_")}_${tab.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab,
                        color = txtColor,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(
                items = activeItems.take(15),
                key = { "${sectionTitle}_${selectedTab}_${it.id}" }
            ) { anime ->
                MovieBoxCleanPosterCard(
                    anime = anime,
                    onClick = { onAnimeClick(anime.id) }
                )
            }
        }
    }
}

/**
 * 3-Row Stacked Compact List Shelf (YouTube Music / Prime style):
 * Fits 9-12 titles inside one compact horizontal scroll band with crisp mini thumbnails & metadata.
 */
@Composable
fun StackedCompactShelfRow(
    title: String,
    items: List<Anime>,
    onAnimeClick: (Int) -> Unit,
    onSeeAllClick: (String, List<Anime>) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val triggerHaptic = rememberHapticFeedback()
    val columns = remember(items) { items.take(15).chunked(3) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("stacked_compact_${title.lowercase().replace(" ", "_")}")
    ) {
        MovieBoxSectionHeader(
            title = title,
            showAllButton = true,
            onAllClick = {
                triggerHaptic()
                onSeeAllClick(title, items)
            }
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = columns,
                key = { colIdx, col -> "stack_${title}_${colIdx}_${col.firstOrNull()?.id ?: 0}" }
            ) { _, colItems ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.width(268.dp)
                ) {
                    colItems.forEach { anime ->
                        val score = anime.imdbRating ?: anime.averageScore?.let { it / 10.0 }
                        val meta = buildList {
                            anime.seasonYear?.takeIf { it > 1900 }?.let { add(it.toString()) }
                            if (score != null && score > 0.0) {
                                add("★ ${String.format(Locale.US, "%.1f", score)}")
                            }
                            anime.genres?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }.joinToString(" · ")

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .bouncyClickable(pressedScale = 0.97f) { onAnimeClick(anime.id) }
                                .padding(vertical = 3.dp, horizontal = 2.dp)
                                .testTag("compact_stack_card_${anime.id}")
                        ) {
                            AsyncImage(
                                model = anime.coverImage.displayImage,
                                contentDescription = anime.displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 50.dp, height = 66.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF1D1F28))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = anime.displayTitle,
                                    color = PureWhite,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = PlusJakartaSansFontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (meta.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = meta,
                                        color = Color(0xFF9EA2AE),
                                        fontSize = 11.sp,
                                        fontFamily = MazzardFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (anime.isHindiDubbed || anime.displayTitle.contains("hindi", ignoreCase = true)) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0x2600C853))
                                            .padding(horizontal = 4.5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = "Hindi",
                                            color = Color(0xFF4ADE80),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = MazzardFontFamily
                                        )
                                    }
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowRight,
                                contentDescription = null,
                                tint = Color(0xFF6F7482),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * MovieBox Franchise / Collection shelf ("Movie Franchises", "Viewer Favorites", "World Hits", "Seasonal Picks")
 * rendered as compact Pop-Out cutout PNG cards or sleek compact 16:9 collection cards.
 */
@Composable
fun MovieBoxFranchiseShelfRow(
    title: String,
    items: List<MobileFranchiseCollection>,
    isPortraitPopOut: Boolean,
    onCollectionClick: (MobileFranchiseCollection) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val triggerHaptic = rememberHapticFeedback()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("mb_franchise_shelf_${title.lowercase().replace(" ", "_")}")
    ) {
        MovieBoxSectionHeader(title = title, showAllButton = false)

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(
                items = items.take(25),
                key = { idx, col -> "${title}_col_${col.id}_$idx" }
            ) { _, col ->
                if (isPortraitPopOut) {
                    Box(
                        modifier = Modifier
                            .width(106.dp)
                            .height(135.dp)
                            .bouncyClickable(pressedScale = 0.95f) {
                                triggerHaptic()
                                onCollectionClick(col)
                            }
                            .testTag("mb_franchise_card_${col.id}")
                    ) {
                        AsyncImage(
                            model = col.imageUrl,
                            contentDescription = col.title.ifBlank { title },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    val cardShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .width(196.dp)
                            .height(110.dp)
                            .clip(cardShape)
                            .background(Color(0xFF161822))
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), cardShape)
                            .bouncyClickable(pressedScale = 0.95f) {
                                triggerHaptic()
                                onCollectionClick(col)
                            }
                            .testTag("mb_franchise_banner_${col.id}")
                    ) {
                        AsyncImage(
                            model = col.imageUrl,
                            contentDescription = col.title.ifBlank { title },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (col.title.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .align(Alignment.BottomCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))
                                        )
                                    )
                            )
                            Text(
                                text = col.title,
                                color = PureWhite,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = PlusJakartaSansFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact Charts strip from `/wefeed-h5api-bff/ranking-list`.
 */
@Composable
fun IndiaRankingChartsStrip(
    charts: List<Pair<String, String>>,
    onChartClick: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (charts.isEmpty()) return
    val triggerHaptic = rememberHapticFeedback()
    val chartGradients = remember {
        listOf(
            listOf(Color(0xFF311B4E), Color(0xFF171323)),
            listOf(Color(0xFF163B4D), Color(0xFF101923)),
            listOf(Color(0xFF4A1D28), Color(0xFF1D1116)),
            listOf(Color(0xFF19422D), Color(0xFF101B16)),
            listOf(Color(0xFF433015), Color(0xFF1A1610))
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("india_ranking_charts_strip")
    ) {
        MovieBoxSectionHeader(title = "Top Charts", showAllButton = false)

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(
                items = charts,
                key = { _, pair -> "chart_${pair.first}" }
            ) { idx, (rankingId, chartName) ->
                val accent = chartGradients[idx % chartGradients.size].first()
                val cardShape = RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier
                        .width(132.dp)
                        .height(58.dp)
                        .clip(cardShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xFF161822), Color(0xFF101219))
                            )
                        )
                        .border(0.6.dp, Color.White.copy(alpha = 0.07f), cardShape)
                        .bouncyClickable(pressedScale = 0.94f) {
                            triggerHaptic()
                            onChartClick(rankingId, chartName)
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("india_chart_card_$rankingId")
                ) {
                    Text(
                        text = String.format(Locale.US, "%02d", idx + 1),
                        color = accent.copy(alpha = 0.95f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PlusJakartaSansFontFamily,
                        modifier = Modifier.align(Alignment.TopStart)
                    )
                    Text(
                        text = chartName,
                        color = Color(0xFFECEEF4),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = PlusJakartaSansFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart)
                    )
                }
            }
        }
    }
}


