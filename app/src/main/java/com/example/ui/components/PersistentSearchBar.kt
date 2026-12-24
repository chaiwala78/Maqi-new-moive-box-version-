package com.example.ui.components

import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Anime
import com.example.ui.theme.*
import com.example.ui.theme.StarHighlight
import com.example.ui.theme.rememberHapticFeedback
import kotlinx.coroutines.delay

/**
 * Dynamic Scroll-Responsive Streaming Header (Netflix Style).
 * - Top of screen (scroll = 0): 100% Transparent, seamless integration with Hero Carousel poster.
 * - Scroll Down: Smoothly transitions into Frosted Glass Blur (blur(24.dp)) + Dark Gradient.
 * - On Search Screen: Always clean minimalist open search bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersistentSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isLoading: Boolean,
    onClearQuery: () -> Unit,
    showLogo: Boolean = true,
    currentRoute: String = "home",
    scrollOffset: Int = 0,
    onSearch: () -> Unit = {},
    onSearchBarClick: () -> Unit = {},
    onBackClick: () -> Unit = {},
    onShuffleClick: (() -> Unit)? = null,
    isFloatingOverHero: Boolean = false,
    ambientColor: Color = Color.Transparent,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current
    val isSearchScreen = currentRoute == "search"
    val onSeeAllClickLocal = LocalSeeAllClick.current

    val isAnimeMode = currentRoute == "anime"

    // Trending & Popular Webseries / Movies or Anime rotating suggestions
    val popularSuggestions = remember(isAnimeMode) {
        if (isAnimeMode) {
            listOf(
                "Solo Leveling",
                "Demon Slayer",
                "Jujutsu Kaisen",
                "Naruto Shippuden",
                "One Piece",
                "Attack on Titan",
                "Hindi Dubbed Anime",
                "Death Note",
                "Chainsaw Man",
                "Bleach"
            )
        } else {
            listOf(
                "Awarapan 2",
                "Off Campus",
                "Panchayat",
                "Mirzapur",
                "The Boys",
                "Squid Game",
                "Stree 2",
                "Pushpa 2",
                "Stranger Things"
            )
        }
    }
    var suggestionIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(2600)
            suggestionIndex = (suggestionIndex + 1) % popularSuggestions.size
        }
    }
    val currentSuggestion = popularSuggestions[suggestionIndex]

    // Smooth scroll transition: translucent glass scrim over Hero at top -> frosted dark header as user scrolls
    val scrollFraction = if (isFloatingOverHero) {
        (scrollOffset / 200f).coerceIn(0f, 1f)
    } else {
        1f
    }
    val glassAlpha = if (isFloatingOverHero) 0.45f + 0.55f * scrollFraction else 1f
    val containerBrush = if (isFloatingOverHero) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF0A0B10).copy(alpha = 0.55f + 0.40f * scrollFraction),
                if (ambientColor != Color.Transparent) {
                    ambientColor.copy(alpha = 0.10f * (1f - scrollFraction))
                } else {
                    Color(0xFF0A0B10).copy(alpha = 0.25f + 0.65f * scrollFraction)
                },
                Color(0xFF0A0B10).copy(alpha = 0.90f * scrollFraction)
            )
        )
    } else {
        Brush.verticalGradient(colors = listOf(AppleOledBlack, AppleOledBlack))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(containerBrush)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isSearchScreen) {
                // ==========================================
                // SEARCH SCREEN: MINIMALIST OPEN SEARCH BAR
                // ==========================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Back Button
                    IconButton(
                        onClick = {
                            triggerHaptic()
                            onBackClick()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("search_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = PureWhite,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    // Minimalist Borderless Text Input with animated suggestions
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            AnimatedContent(
                                targetState = currentSuggestion,
                                transitionSpec = {
                                    (slideInVertically { height -> height } + fadeIn()) togetherWith
                                    (slideOutVertically { height -> -height } + fadeOut())
                                },
                                label = "search_screen_placeholder"
                            ) { suggestion ->
                                Text(
                                    text = suggestion,
                                    color = Color(0xFFA0A0A8),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Normal,
                                    fontFamily = MazzardFontFamily,
                                    letterSpacing = 0.1.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        BasicTextField(
                            value = query,
                            onValueChange = { newVal ->
                                onQueryChange(newVal)
                            },
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontFamily = MazzardFontFamily,
                                color = PureWhite,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.1.sp
                            ),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Search
                            ),
                            keyboardActions = KeyboardActions(
                                onSearch = { 
                                    triggerHaptic()
                                    val targetQuery = if (query.isNotBlank()) query else currentSuggestion
                                    if (query.isBlank()) {
                                        onQueryChange(targetQuery)
                                    }
                                    onSearch() 
                                }
                            ),
                            cursorBrush = SolidColor(themeColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("global_search_bar")
                        )
                    }

                    // Clear query action
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                triggerHaptic()
                                onClearQuery()
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = LightGreyText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (isLoading) {
                        CircularProgressIndicator(
                            color = themeColor,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp),
                            strokeWidth = 2.dp
                        )
                    }

                    // Search Trigger Action Button
                    IconButton(
                        onClick = {
                            triggerHaptic()
                            val targetQuery = if (query.isNotBlank()) query else currentSuggestion
                            if (query.isBlank()) {
                                onQueryChange(targetQuery)
                            }
                            onSearch()
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("search_action_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = PureWhite,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Voice Search Microphone (Last icon in Search Screen)
                    val context = LocalContext.current
                    val voiceSearchLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.StartActivityForResult()
                    ) { result ->
                        if (result.resultCode == android.app.Activity.RESULT_OK) {
                            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                            if (!spokenText.isNullOrBlank()) {
                                onQueryChange(spokenText)
                                onSearch()
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            triggerHaptic()
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak now to search...")
                            }
                            try {
                                voiceSearchLauncher.launch(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Voice search not available", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("search_voice_mic_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "Voice Search",
                            tint = themeColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            } else {
                // ==========================================
                // HOME / ANIME SCREEN STREAMING APP HEADER
                // ==========================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: MaQi Wordmark Only (No Logo Emblem)
                    MaQiLogo(
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                triggerHaptic()
                            },
                        showEmblem = false,
                        showWordmark = true
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    // Center/Right: Integrated Sleek Search Bar Pill with Rotating Suggestions
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                color = if (isFloatingOverHero) {
                                    Color(0xFF0D0F16).copy(alpha = 0.58f + 0.28f * scrollFraction)
                                } else {
                                    Color.White.copy(alpha = 0.08f * (1f - glassAlpha) + 0.12f * glassAlpha)
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = if (isFloatingOverHero) {
                                    Color.White.copy(alpha = 0.22f - 0.06f * scrollFraction)
                                } else {
                                    Color.White.copy(alpha = 0.10f * (1f - glassAlpha) + 0.16f * glassAlpha)
                                },
                                shape = RoundedCornerShape(20.dp)
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = themeColor.copy(alpha = 0.2f))
                            ) {
                                triggerHaptic()
                                onSearchBarClick()
                            }
                            .padding(start = 12.dp, end = 5.dp)
                            .testTag("home_header_search_bar"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = PureWhite.copy(alpha = 0.85f),
                                modifier = Modifier.size(17.dp)
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            // Rotating popular webseries / movies title animation (Clean title only)
                            AnimatedContent(
                                targetState = currentSuggestion,
                                transitionSpec = {
                                    (slideInVertically { height -> height } + fadeIn()) togetherWith
                                    (slideOutVertically { height -> -height } + fadeOut())
                                },
                                label = "home_search_placeholder",
                                modifier = Modifier.weight(1f)
                            ) { suggestion ->
                                Text(
                                    text = suggestion,
                                    color = Color(0xFFA5A5B0),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Normal,
                                    fontFamily = MazzardFontFamily,
                                    letterSpacing = 0.1.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // One-Click "Search" Action Badge Button (Searches rotating suggestion in 1 click)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                themeColor,
                                                themeColor.copy(alpha = 0.85f)
                                            )
                                        )
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(color = PureWhite.copy(alpha = 0.3f))
                                    ) {
                                        triggerHaptic()
                                        onQueryChange(currentSuggestion)
                                        onSearchBarClick()
                                        onSearch()
                                    }
                                    .padding(horizontal = 11.dp, vertical = 5.5.dp)
                                    .testTag("home_header_search_action_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Search",
                                    fontFamily = MazzardFontFamily,
                                    color = com.example.ui.theme.LocalOnThemeColor.current,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.2.sp
                                )
                            }
                        }
                    }

                    // Nuvio Smart "Surprise Me / Shuffle" Button (ONLY for Anime Section - sourced from .json)
                    if (isAnimeMode && onShuffleClick != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(themeColor.copy(alpha = 0.16f))
                                .border(1.dp, themeColor.copy(alpha = 0.45f), CircleShape)
                                .clickable {
                                    triggerHaptic()
                                    onShuffleClick()
                                }
                                .testTag("anime_shuffle_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Casino,
                                contentDescription = "Surprise Me Anime",
                                tint = themeColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchBarDropdown(
    searchResults: List<Anime>,
    isLoading: Boolean,
    onAnimeClick: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = DeepGrey),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clickable(enabled = false, onClick = {})
        ) {
            if (isLoading && searchResults.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = PureWhite)
                }
            } else if (searchResults.isEmpty()) {
                LottieEmptyState(
                    assetName = "empty_search.json",
                    title = "No Matches Found",
                    message = "Try searching for another movie, series, or anime title.",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(searchResults) { anime ->
                        SearchDropdownItem(
                            anime = anime,
                            onClick = { onAnimeClick(anime.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SearchDropdownItem(
    anime: Anime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Transparent)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = anime.coverImage.displayImage,
            contentDescription = anime.displayTitle,
            modifier = Modifier
                .size(width = 46.dp, height = 66.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF262626)),
            contentScale = ContentScale.Crop
        )
        
        Spacer(modifier = Modifier.width(12.dp))
        
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = anime.displayTitle,
                fontFamily = MazzardFontFamily,
                color = PureWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            
            Spacer(modifier = Modifier.height(4.dp))
            
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (anime.seasonYear != null) {
                    Text(
                        text = anime.seasonYear.toString(),
                        fontFamily = MazzardFontFamily,
                        color = LightGreyText,
                        fontSize = 12.sp
                    )
                }
                
                if (anime.averageScore != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Rating",
                            tint = StarHighlight,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = String.format(java.util.Locale.US, "%.1f", anime.averageScore / 10.0),
                            fontFamily = MazzardFontFamily,
                            color = PureWhite,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                
                if (anime.genres != null && anime.genres.isNotEmpty()) {
                    Text(
                        text = anime.genres.first(),
                        fontFamily = MazzardFontFamily,
                        color = LightGreyText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        
        Icon(
            imageVector = Icons.Default.KeyboardArrowRight,
            contentDescription = "View Details",
            tint = LightGreyText,
            modifier = Modifier.size(20.dp)
        )
    }
}
