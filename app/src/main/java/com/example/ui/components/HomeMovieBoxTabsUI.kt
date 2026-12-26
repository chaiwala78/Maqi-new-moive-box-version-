package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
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
import com.example.data.model.Anime
import com.example.data.moviebox.HomeCategoryTab
import com.example.data.moviebox.LanguageCatalogFilter
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.absoluteValue

/**
 * Per-tab MovieBox "Categories" strip for Movie, TV, and Indian hubs:
 * "All" tile with filter icon + official MovieBox artwork category tiles (Crime, Romance, Action, etc.).
 */
@Composable
fun TabCategoriesStrip(
    tabLabel: String,
    genres: List<String>,
    onGenreClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    officialFilterChips: List<com.example.data.moviebox.MobileCategoryFilterChip> = emptyList()
) {
    val displayChips = remember(genres, officialFilterChips) {
        if (officialFilterChips.isNotEmpty()) {
            val out = mutableListOf(com.example.data.moviebox.MobileCategoryFilterChip(title = "All"))
            officialFilterChips.forEach { chip ->
                if (!chip.title.equals("All", ignoreCase = true) &&
                    out.none { it.title.equals(chip.title, ignoreCase = true) }
                ) {
                    out.add(chip)
                }
            }
            out
        } else {
            genres.map { com.example.data.moviebox.MobileCategoryFilterChip(title = it) }
        }
    }
    if (displayChips.isEmpty()) return
    val triggerHaptic = rememberHapticFeedback()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("tab_categories_strip_${tabLabel.lowercase()}")
    ) {
        Text(
            text = "Categories",
            color = PureWhite,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PlusJakartaSansFontFamily,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(displayChips, key = { "${tabLabel}_cat_${it.title}" }) { chip ->
                val genre = chip.title
                val isAll = genre.equals("All", ignoreCase = true)
                val tint = remember(genre) {
                    when (genre.lowercase()) {
                        "all" -> Color(0xFF1F222C)
                        "action" -> Color(0xFF1D3E5E)
                        "romance" -> Color(0xFF1A4E4C)
                        "fantasy" -> Color(0xFF3E2960)
                        "crime" -> Color(0xFF56282A)
                        "comedy" -> Color(0xFF4F3E1E)
                        "thriller" -> Color(0xFF2E2A54)
                        "horror" -> Color(0xFF4B213A)
                        "sci-fi" -> Color(0xFF1A4057)
                        else -> Color(0xFF282D3C)
                    }
                }
                val shape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .width(if (isAll) 96.dp else 118.dp)
                        .height(50.dp)
                        .clip(shape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(tint.copy(alpha = 0.88f), Color(0xFF15171F))
                            )
                        )
                        .border(0.75.dp, Color.White.copy(alpha = 0.10f), shape)
                        .bouncyClickable(pressedScale = 0.94f) {
                            triggerHaptic()
                            val queryTitle = when {
                                isAll -> "All $tabLabel"
                                tabLabel.equals("Indian", ignoreCase = true) && !genre.contains("Indian", ignoreCase = true) -> "Indian $genre"
                                else -> genre
                            }
                            onGenreClick(queryTitle)
                        }
                        .testTag("tab_cat_chip_${tabLabel.lowercase()}_${genre.lowercase()}"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (!isAll && chip.imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = chip.imageUrl,
                            contentDescription = genre,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            tint.copy(alpha = 0.86f),
                                            tint.copy(alpha = 0.45f),
                                            Color.Black.copy(alpha = 0.18f)
                                        )
                                    )
                                )
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = genre,
                            color = PureWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isAll) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "All $tabLabel categories",
                                tint = Color(0xFFB5B7C2),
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
 * Exact MovieBox ShortTV centered vertical portrait hero carousel (with peeking side cards
 * and crisp green Play CTA button at bottom-right).
 */
@Composable
fun ShortTvHeroCarousel(
    items: List<Anime>,
    onAnimeClick: (Int) -> Unit,
    onPlayClick: (Anime) -> Unit,
    onActiveHeroImageChanged: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val pagerState = rememberPagerState(
        initialPage = if (items.size > 1) 1 else 0,
        pageCount = { items.size }
    )
    val triggerHaptic = rememberHapticFeedback()

    LaunchedEffect(pagerState.currentPage, items) {
        val current = items.getOrNull(pagerState.currentPage)
        onActiveHeroImageChanged(current?.coverImage?.displayImage)
    }

    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(horizontal = 78.dp),
        pageSpacing = 12.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(312.dp)
            .testTag("short_tv_hero_carousel")
    ) { page ->
        val media = items[page]
        val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
        val scale = (1f - (pageOffset * 0.10f)).coerceIn(0.88f, 1f)
        val alpha = (1f - (pageOffset * 0.35f)).coerceIn(0.60f, 1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF15161C))
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .captureContainerOrigin()
                .clickable { onAnimeClick(media.id) }
                .testTag("short_tv_hero_card_${media.id}")
        ) {
            AsyncImage(
                model = media.coverImage.displayImage,
                contentDescription = media.displayTitle,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )

            // Bottom subtle readability scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = media.displayTitle,
                    color = PureWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PlusJakartaSansFontFamily,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 10.dp)
                )

                Surface(
                    onClick = {
                        triggerHaptic()
                        onPlayClick(media)
                    },
                    shape = CircleShape,
                    color = Color(0xFF00C853),
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("short_tv_hero_play_${media.id}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play ${media.displayTitle}",
                            tint = PureWhite,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Exact MovieBox ShortTV 3 quick chips below the vertical carousel: Latest | Hottest | All.
 */
@Composable
fun ShortTvQuickChipsBar(
    selectedSort: String,
    onSelectSort: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()
    val chips = remember { listOf("Latest", "Hottest", "All") }

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("short_tv_quick_chips")
    ) {
        chips.forEach { label ->
            val isSelected = selectedSort.equals(label, ignoreCase = true)
            val shape = RoundedCornerShape(10.dp)
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) Color(0xFF252836) else Color(0xFF171820),
                animationSpec = tween(160),
                label = "short_chip_bg_$label"
            )
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) Color(0xFF00C853).copy(alpha = 0.75f) else Color.White.copy(alpha = 0.08f),
                animationSpec = tween(160),
                label = "short_chip_border_$label"
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(if (label == "All") 0.65f else 1f)
                    .height(42.dp)
                    .clip(shape)
                    .background(bgColor)
                    .border(1.dp, borderColor, shape)
                    .bouncyClickable(pressedScale = 0.94f) {
                        triggerHaptic()
                        onSelectSort(label)
                    }
                    .testTag("short_tv_chip_${label.lowercase()}")
            ) {
                when (label) {
                    "Latest" -> {
                        Icon(
                            imageVector = Icons.Default.NewReleases,
                            contentDescription = null,
                            tint = Color(0xFF5C9DFF),
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    "Hottest" -> {
                        Icon(
                            imageVector = Icons.Default.LocalFireDepartment,
                            contentDescription = null,
                            tint = Color(0xFF00E676),
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                }
                Text(
                    text = label,
                    color = if (isSelected) PureWhite else Color(0xFFD5D7E0),
                    fontSize = 13.5.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    fontFamily = PlusJakartaSansFontFamily,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Exact MovieBox Language Catalog filter bar for Hindi, Tamil, and Telugu tabs:
 * - Row 1: Sub-type tabs (Movie | TV/Series | Anime)
 * - Row 2: Pill dropdowns (Genre v | Country v | Year v) + Clear button when filtered
 */
@Composable
fun LanguageCatalogFilterHeader(
    tab: HomeCategoryTab,
    filter: LanguageCatalogFilter,
    onFilterChange: (LanguageCatalogFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()
    val mediaTypes = remember(tab.supportsAnimeSubTab) {
        if (tab.supportsAnimeSubTab) listOf("Movie", "TV/Series", "Anime") else listOf("Movie", "TV/Series")
    }
    val genreOptions = remember {
        listOf("All", "Action", "Adventure", "Comedy", "Crime", "Drama", "Fantasy", "Horror", "Mystery", "Romance", "Sci-Fi", "Thriller", "Family")
    }
    val countryOptions = remember {
        listOf("All", "India", "United States", "Korea", "Japan", "China", "United Kingdom")
    }
    val yearOptions = remember {
        listOf("All", "2026", "2025", "2024", "2023", "2022", "2021", "2020", "2019", "2018")
    }

    val hasActiveFilter = !filter.genre.isNullOrBlank() || !filter.country.isNullOrBlank() || !filter.year.isNullOrBlank()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(PureBlack)
            .padding(bottom = 8.dp)
            .testTag("language_catalog_header_${tab.name.lowercase()}")
    ) {
        // Row 1: Movie | TV/Series | Anime
        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            mediaTypes.forEach { type ->
                val isSelected = filter.mediaType == type
                Text(
                    text = type,
                    color = if (isSelected) PureWhite else Color(0xFF8A8E9B),
                    fontSize = 14.5.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = PlusJakartaSansFontFamily,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable {
                            if (!isSelected) {
                                triggerHaptic()
                                onFilterChange(filter.copy(mediaType = type))
                            }
                        }
                        .padding(vertical = 4.dp)
                        .testTag("lang_subtab_${tab.name.lowercase()}_${type.lowercase().replace("/", "_")}")
                )
            }
        }

        // Row 2: Genre v | Country v | Year v (+ Reset chip when active)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            item(key = "filter_genre") {
                FilterDropdownPill(
                    defaultLabel = "Genre",
                    selectedValue = filter.genre,
                    options = genreOptions,
                    testTag = "lang_filter_genre",
                    onSelect = { chosen ->
                        triggerHaptic()
                        onFilterChange(filter.copy(genre = chosen))
                    }
                )
            }
            item(key = "filter_country") {
                FilterDropdownPill(
                    defaultLabel = "Country",
                    selectedValue = filter.country,
                    options = countryOptions,
                    testTag = "lang_filter_country",
                    onSelect = { chosen ->
                        triggerHaptic()
                        onFilterChange(filter.copy(country = chosen))
                    }
                )
            }
            item(key = "filter_year") {
                FilterDropdownPill(
                    defaultLabel = "Year",
                    selectedValue = filter.year,
                    options = yearOptions,
                    testTag = "lang_filter_year",
                    onSelect = { chosen ->
                        triggerHaptic()
                        onFilterChange(filter.copy(year = chosen))
                    }
                )
            }
            if (hasActiveFilter) {
                item(key = "filter_reset") {
                    Surface(
                        onClick = {
                            triggerHaptic()
                            onFilterChange(filter.copy(genre = null, country = null, year = null))
                        },
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF232530),
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("lang_filter_reset")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Reset filters",
                                tint = Color(0xFFB5B7C2),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Reset",
                                color = Color(0xFFD5D7E0),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterDropdownPill(
    defaultLabel: String,
    selectedValue: String?,
    options: List<String>,
    testTag: String,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val isActive = !selectedValue.isNullOrBlank()
    val themeColor = LocalThemeColor.current

    Box {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(50),
            color = if (isActive) themeColor.copy(alpha = 0.18f) else Color(0xFF15171F),
            border = BorderStroke(
                width = 1.dp,
                color = if (isActive) themeColor.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.22f)
            ),
            modifier = Modifier
                .height(34.dp)
                .testTag(testTag)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 13.dp, end = 8.dp)
            ) {
                Text(
                    text = selectedValue ?: defaultLabel,
                    color = if (isActive) PureWhite else Color(0xFFDDE0EA),
                    fontSize = 12.5.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Choose $defaultLabel",
                    tint = if (isActive) PureWhite else Color(0xFFB5B7C2),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Color(0xFF1A1C26),
            modifier = Modifier.heightIn(max = 320.dp)
        ) {
            options.forEach { option ->
                val optionValue = if (option == "All") null else option
                val isSelected = selectedValue == optionValue
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option,
                            color = if (isSelected) themeColor else PureWhite,
                            fontSize = 13.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontFamily = MazzardFontFamily
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(optionValue)
                    }
                )
            }
        }
    }
}

/**
 * Exact MovieBox Language Catalog 3-column poster card (Hindi / Tamil / Telugu):
 * - Top-right language pill ("Hindi" / "Tamil" / "Telugu")
 * - Bottom-right crisp yellow IMDb score over subtle gradient
 * - 1-line title + 1-line muted genre list underneath
 */
@Composable
fun LanguageCatalogPosterCard(
    anime: Anime,
    languageTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val genreLine = remember(anime.id, anime.genres) {
        anime.genres?.filter { it.isNotBlank() }?.take(2)?.joinToString(", ").orEmpty()
    }

    val onPosterPeek = LocalPosterPeekCallback.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .captureContainerOrigin()
            .bouncyCombinedClickable(
                pressedScale = 0.95f,
                onLongClick = onPosterPeek?.let { peek -> { peek(anime) } },
                onClick = onClick
            )
            .testTag("lang_card_${anime.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF15161C))
        ) {
            AsyncImage(
                model = anime.coverImage.displayImage,
                contentDescription = anime.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Top-right Language Pill (Hindi / Tamil / Telugu)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xBA0A0B0F))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = languageTag,
                    color = PureWhite,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = MazzardFontFamily
                )
            }

            // Bottom-right IMDb Rating over subtle bottom scrim
            anime.averageScore?.takeIf { it > 0 }?.let { score ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                )
                Text(
                    text = String.format(Locale.US, "%.1f", score / 10.0),
                    color = Color(0xFFFFC107),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = PlusJakartaSansFontFamily,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        if (LocalShowLabels.current) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = anime.displayTitle,
                color = PureWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (genreLine.isNotEmpty()) {
                Text(
                    text = genreLine,
                    color = Color(0xFF8A8E9B),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Normal,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Shared 3-column Endless Grid poster card used across both Home ("More to Watch")
 * and Anime ("All Animation") so card geometry, border, rating badge, and labels match 1:1.
 * Also preserves smooth poster-to-details origin capture and long-press peek modal.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MaQiEndlessGridCard(
    anime: Anime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "home_cat_card"
) {
    val onPosterPeek = LocalPosterPeekCallback.current
    val triggerHaptic = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 450f),
        label = "endless_card_scale"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .captureContainerOrigin()
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    triggerHaptic()
                    onClick()
                },
                onLongClick = {
                    if (onPosterPeek != null) {
                        triggerHaptic()
                        onPosterPeek(anime)
                    }
                }
            )
            .testTag("${testTagPrefix}_${anime.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF17171D))
                .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
        ) {
            AsyncImage(
                model = anime.coverImage.displayImage,
                contentDescription = anime.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            anime.averageScore?.takeIf { it > 0 }?.let { score ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                ) {
                    Text(
                        text = "★ ${String.format(Locale.US, "%.1f", score / 10.0)}",
                        color = Color(0xFFFFD54F),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }
        if (LocalShowLabels.current) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = anime.displayTitle,
                color = PureWhite,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MazzardFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
