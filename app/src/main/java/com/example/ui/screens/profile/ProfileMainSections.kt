package com.example.ui.screens.profile

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.R
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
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
import com.example.data.AppShareConfig
import com.example.data.local.AnimeEntity
import com.example.data.local.ContinueWatchingEntity
import com.example.ui.components.AnimeAvatar
import com.example.ui.components.CharacterTheme
import com.example.ui.components.ProfileRowWithIconAndText
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.ui.theme.DarkCardGrey
import com.example.ui.theme.BorderGrey
import com.example.ui.theme.DeepGrey
import com.example.ui.theme.HapticStrength
import com.example.ui.theme.AppHapticFeedback
import com.example.ui.theme.MaQiDesign
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.hapticClickable
import com.example.data.local.AppCacheManager
import com.example.data.castle.ContentSourceManager
import com.example.data.castle.ContentSourceMode
import kotlinx.coroutines.launch

private val SurfaceColor = MaQiDesign.Card
private val CardBorderColor = MaQiDesign.Border

@Composable
fun ProfileAccountHeaderCard(
    isLoggedIn: Boolean,
    userName: String,
    userBio: String,
    userEmail: String?,
    avatarColorHex: String,
    selectedAvatar: AnimeAvatar,
    currentThemeColor: Color,
    activeTheme: String,
    themesList: List<CharacterTheme>,
    onNavigateToLogin: () -> Unit,
    onOpenEditDialog: () -> Unit,
    triggerHaptic: () -> Unit
) {
    if (!isLoggedIn) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceColor),
            border = BorderStroke(1.dp, CardBorderColor)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Text(
                    text = "Login to unlock more features",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Sync your watchlist, favorites, and history across devices",
                    color = Color(0xFFA1A2AA),
                    fontSize = 13.sp,
                    fontFamily = MazzardFontFamily,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(20.dp))
                val onThemeColor = if (activeTheme.uppercase() in listOf("WHITE", "GOLD", "SAITAMA")) Color(0xFF09090B) else Color.White
                Button(
                    onClick = {
                        triggerHaptic()
                        onNavigateToLogin()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("login_register_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = currentThemeColor,
                        contentColor = onThemeColor
                    )
                ) {
                    Text(
                        text = "Login / Register",
                        color = onThemeColor,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                }


            }
        }
    } else {
        val isWhiteTheme = activeTheme.uppercase() == "WHITE"
        val profileGradientColors = if (isWhiteTheme) {
            listOf(Color(0xFFFFFFFF), Color(0xFFE2E8F0))
        } else if (activeTheme == "DEFAULT" || activeTheme == "DEFAULT_DARK") {
            listOf(Color(0xFF6B21A8), Color(0xFF3B0764))
        } else {
            themesList.find { it.id == activeTheme }?.colors ?: listOf(currentThemeColor, Color(0xFF121212))
        }
        val profileGradientBrush = Brush.linearGradient(
            colors = if (profileGradientColors.size >= 2) profileGradientColors else listOf(profileGradientColors.first(), profileGradientColors.first().copy(alpha = 0.5f))
        )
        val profileTitleColor = if (isWhiteTheme) Color(0xFF09090B) else Color.White
        val profileSubtitleColor = if (isWhiteTheme) Color(0xFF334155) else Color.White.copy(alpha = 0.85f)
        val profileIconTint = if (isWhiteTheme) Color(0xFF09090B) else Color.White
        val cameraIconTint = if (isWhiteTheme) Color(0xFF09090B) else currentThemeColor
        val cameraBgColor = if (isWhiteTheme) Color(0xFFF1F5F9) else Color.White

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clickable {
                    triggerHaptic()
                    onOpenEditDialog()
                },
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = BorderStroke(1.dp, if (isWhiteTheme) Color(0xFFCBD5E1) else Color.White.copy(alpha = 0.05f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(profileGradientBrush)
                    .padding(horizontal = 20.dp, vertical = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(80.dp),
                        contentAlignment = Alignment.BottomEnd
                    ) {
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .border(2.dp, if (isWhiteTheme) Color(0xFF09090B) else Color.White, CircleShape)
                                .clip(CircleShape)
                        ) {
                            AsyncImage(
                                model = selectedAvatar.imageUrl,
                                contentDescription = selectedAvatar.name,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Box(
                            modifier = Modifier
                                .offset(x = 4.dp, y = 4.dp)
                                .size(26.dp)
                                .background(cameraBgColor, CircleShape)
                                .border(1.dp, Color.LightGray.copy(alpha = 0.3f), CircleShape)
                                .clickable {
                                    triggerHaptic()
                                    onOpenEditDialog()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoCamera,
                                contentDescription = "Change Avatar",
                                tint = cameraIconTint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(20.dp))

                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                triggerHaptic()
                                onOpenEditDialog()
                            }
                        ) {
                            Text(
                                text = userName,
                                color = profileTitleColor,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("profile_username")
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit Profile",
                                tint = profileIconTint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (!userEmail.isNullOrEmpty()) userEmail else "opg45502@gmail.com",
                            color = profileSubtitleColor,
                            fontSize = 14.sp,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("profile_email")
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileStatsCard(
    watchlist: List<AnimeEntity>,
    currentThemeColor: Color
) {
    val totalEpisodesWatched = watchlist.sumOf { it.episodeProgress }
    val totalHoursWatchedDouble = (totalEpisodesWatched * 24.0) / 60.0
    val formattedHours = String.format(java.util.Locale.US, "%.1f", totalHoursWatchedDouble)
    val animeCount = watchlist.size

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
        border = BorderStroke(1.dp, CardBorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.BarChart,
                    contentDescription = null,
                    tint = currentThemeColor,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Your Watch Stats",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(DeepGrey, RoundedCornerShape(12.dp))
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = animeCount.toString(),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Anime",
                        color = Color(0xFFA1A2AA),
                        fontSize = 11.sp,
                        fontFamily = MazzardFontFamily
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(DeepGrey, RoundedCornerShape(12.dp))
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = totalEpisodesWatched.toString(),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Episodes",
                        color = Color(0xFFA1A2AA),
                        fontSize = 11.sp,
                        fontFamily = MazzardFontFamily
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1.2f)
                        .background(DeepGrey, RoundedCornerShape(12.dp))
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = formattedHours,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Hours Watched",
                        color = Color(0xFFA1A2AA),
                        fontSize = 11.sp,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun ProfileContinueWatchingSection(
    continueWatchingList: List<ContinueWatchingEntity>,
    currentThemeColor: Color,
    onSeeAllHistory: () -> Unit,
    onPlayItem: (ContinueWatchingEntity) -> Unit,
    triggerHaptic: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hapticClickable {
                triggerHaptic()
                onSeeAllHistory()
            }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.History,
            contentDescription = null,
            tint = currentThemeColor,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "Watch History",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = MazzardFontFamily,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = "See All History",
            tint = Color(0xFFA1A2AA),
            modifier = Modifier.size(24.dp)
        )
    }

    Spacer(modifier = Modifier.height(8.dp))

    if (continueWatchingList.isEmpty()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF16171A)),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = Color(0xFFA1A2AA),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "No watch history yet",
                    color = Color(0xFFA1A2AA),
                    fontSize = 13.sp,
                    fontFamily = MazzardFontFamily
                )
            }
        }
    } else {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(continueWatchingList.take(8)) { item ->
                Column(
                    modifier = Modifier
                        .width(160.dp)
                        .hapticClickable {
                            triggerHaptic()
                            onPlayItem(item)
                        }
                ) {
                    val isMb = com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(item.animeId)
                    val mbResolved = if (isMb) com.example.data.moviebox.MovieBoxCatalogBridge.resolve(item.animeId) else null
                    val isMovie = when {
                        mbResolved != null -> !mbResolved.isSeries
                        item.episodeTitle.contains("Movie", ignoreCase = true) ||
                            item.episodeTitle.contains("Film", ignoreCase = true) -> true
                        isMb -> false
                        else -> item.animeId >= 10_000_000
                    }
                    val remainingSeconds = (item.totalSeconds - item.progressSeconds).coerceAtLeast(0)
                    val timeLeftText = if (item.totalSeconds <= 0) "Resume" else if (remainingSeconds >= 3600) "${remainingSeconds / 3600}h left" else "${(remainingSeconds / 60).coerceAtLeast(1)}m left"

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(95.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF141419))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                    ) {
                        AsyncImage(
                            model = if (!item.bannerImage.isNullOrBlank()) item.bannerImage else item.coverImage,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.45f),
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.85f)
                                        )
                                    )
                                )
                        )

                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = Color.Black.copy(alpha = 0.70f),
                            border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                        ) {
                            Text(
                                text = if (isMovie) "MOVIE" else "EP ${item.episodeNumber}",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily,
                                letterSpacing = 0.3.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp)
                            )
                        }

                        Text(
                            text = timeLeftText,
                            color = Color.White.copy(alpha = 0.95f),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(5.dp))
                                .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(5.dp))
                                .padding(horizontal = 5.dp, vertical = 2.5.dp)
                        )

                        // Center Play Button
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(32.dp)
                                .background(Color.Black.copy(alpha = 0.50f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Play",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        val progress = if (item.totalSeconds > 0) item.progressSeconds.toFloat() / item.totalSeconds.toFloat() else 0f
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Color.White.copy(alpha = 0.18f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction = progress.coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .background(currentThemeColor, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ProfileSettingsGroup(
    context: Context,
    appName: String,
    activeTheme: String,
    isLoggedIn: Boolean,
    hapticFeedbackEnabled: Boolean,
    sharedPrefs: SharedPreferences,
    onOpenAppearanceSheet: () -> Unit,
    onOpenSubScreen: (String) -> Unit,
    onNavigateToLogin: () -> Unit,
    onOpenLogoutDialog: () -> Unit,
    onToggleHaptic: (Boolean) -> Unit,
    triggerHaptic: () -> Unit,
    watchlistCount: Int = 0,
    watchlistCompletedCount: Int = 0,
    onOpenWatchlist: () -> Unit = {}
) {
    // App Section
    Text(
        text = stringResource(R.string.section_app),
        color = Color(0xFF8E8E93),
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = MazzardFontFamily,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
        border = BorderStroke(1.dp, CardBorderColor)
    ) {
        Column {
            val watchlistSubtitle = when {
                watchlistCount > 0 && watchlistCompletedCount > 0 ->
                    "$watchlistCount saved • $watchlistCompletedCount completed"
                watchlistCount > 0 ->
                    "$watchlistCount ${if (watchlistCount == 1) "title" else "titles"} saved"
                else -> "Save movies, series & anime to watch later"
            }
            ProfileRowWithIconAndText(
                title = stringResource(R.string.my_watchlist),
                subtitle = watchlistSubtitle,
                icon = Icons.Outlined.BookmarkBorder,
                onClick = {
                    triggerHaptic()
                    onOpenWatchlist()
                },
                rightContent = if (watchlistCount > 0) {
                    {
                        Box(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaQiDesign.CardElevated)
                                .border(0.7.dp, MaQiDesign.Border, RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 2.5.dp)
                        ) {
                            Text(
                                text = "$watchlistCount",
                                color = Color(0xFFD1D5DB),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                } else null
            )

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            ProfileRowWithIconAndText(
                title = "Offline Downloads",
                subtitle = "Manage downloaded anime episodes",
                icon = Icons.Default.FileDownload,
                onClick = {
                    triggerHaptic()
                    onOpenSubScreen("DOWNLOADS")
                }
            )

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            var selectedStorageKey by remember {
                mutableStateOf(com.example.data.downloader.DownloadStorage.getSelectedLocationKey(context))
            }
            var showDownloadLocationDialog by remember { mutableStateOf(false) }
            val currentStorageOption = remember(context, selectedStorageKey) {
                com.example.data.downloader.DownloadStorage.getSelectedOption(context)
            }

            ProfileRowWithIconAndText(
                title = "Download Location",
                subtitle = "${currentStorageOption.label} • ${com.example.data.downloader.DownloadStorage.formatFreeGb(currentStorageOption.availableBytes)}",
                icon = Icons.Default.Dns,
                onClick = {
                    triggerHaptic()
                    showDownloadLocationDialog = true
                }
            )

            if (showDownloadLocationDialog) {
                com.example.ui.components.DownloadStorageLocationDialog(
                    selectedKey = selectedStorageKey,
                    onSelect = { option ->
                        com.example.data.downloader.DownloadStorage.setSelectedLocationKey(context, option.key)
                        selectedStorageKey = option.key
                        showDownloadLocationDialog = false
                    },
                    onDismiss = { showDownloadLocationDialog = false }
                )
            }

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            val cacheScope = rememberCoroutineScope()
            var cacheSizeBytes by remember { mutableLongStateOf(0L) }
            var isCacheSizeLoaded by remember { mutableStateOf(false) }
            var isClearingCache by remember { mutableStateOf(false) }
            var showClearCacheDialog by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                cacheSizeBytes = AppCacheManager.getTempCacheSizeBytes(context)
                isCacheSizeLoaded = true
            }

            val formattedCacheSize = remember(cacheSizeBytes) {
                AppCacheManager.formatSize(cacheSizeBytes)
            }
            val cacheSubtitle = when {
                isClearingCache -> stringResource(R.string.clear_cache_clearing)
                !isCacheSizeLoaded -> stringResource(R.string.subtitle_clear_cache_desc)
                else -> stringResource(R.string.subtitle_clear_cache_size, formattedCacheSize)
            }

            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_clear_cache),
                subtitle = cacheSubtitle,
                icon = Icons.Default.DeleteSweep,
                showChevron = false,
                modifier = Modifier.testTag("clear_cache_row"),
                rightContent = if (isClearingCache) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFFA1A2AA)
                        )
                    }
                } else {
                    {
                        Text(
                            text = if (isCacheSizeLoaded) formattedCacheSize else "",
                            color = Color(0xFF8E8E93),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                },
                onClick = {
                    if (!isClearingCache) {
                        triggerHaptic()
                        showClearCacheDialog = true
                    }
                }
            )

            if (showClearCacheDialog) {
                AlertDialog(
                    onDismissRequest = { showClearCacheDialog = false },
                    containerColor = SurfaceColor,
                    titleContentColor = Color.White,
                    textContentColor = Color(0xFFA1A2AA),
                    title = {
                        Text(
                            text = stringResource(R.string.clear_cache_confirm_title),
                            fontFamily = MazzardFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = stringResource(R.string.clear_cache_confirm_body, formattedCacheSize),
                            fontFamily = MazzardFontFamily,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showClearCacheDialog = false
                                isClearingCache = true
                                cacheScope.launch {
                                    val freedBytes = AppCacheManager.clearTempCaches(context)
                                    cacheSizeBytes = AppCacheManager.getTempCacheSizeBytes(context)
                                    isClearingCache = false
                                    Toast.makeText(
                                        context,
                                        context.getString(
                                            R.string.clear_cache_done,
                                            AppCacheManager.formatSize(freedBytes)
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier.testTag("confirm_clear_cache_button")
                        ) {
                            Text(
                                text = stringResource(R.string.btn_clear),
                                color = Color(0xFFEF4444),
                                fontFamily = MazzardFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showClearCacheDialog = false }) {
                            Text(
                                text = stringResource(R.string.btn_cancel),
                                color = Color(0xFFA1A2AA),
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                )
            }

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            val activeContentSource by ContentSourceManager.mode.collectAsState()
            var showContentSourceDialog by remember { mutableStateOf(false) }

            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_content_source),
                subtitle = activeContentSource.label,
                icon = Icons.Default.Dns,
                modifier = Modifier.testTag("content_source_row"),
                onClick = {
                    triggerHaptic()
                    showContentSourceDialog = true
                }
            )

            if (showContentSourceDialog) {
                AlertDialog(
                    onDismissRequest = { showContentSourceDialog = false },
                    containerColor = SurfaceColor,
                    titleContentColor = Color.White,
                    textContentColor = Color(0xFFA1A2AA),
                    title = {
                        Text(
                            text = stringResource(R.string.title_content_source),
                            fontFamily = MazzardFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ContentSourceMode.entries.forEach { modeOption ->
                                val isSelected = modeOption == activeContentSource
                                Surface(
                                    onClick = {
                                        triggerHaptic()
                                        ContentSourceManager.setMode(context, modeOption)
                                        showContentSourceDialog = false
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.content_source_switched, modeOption.label),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) Color(0xFF27272A) else Color.Transparent,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("content_source_option_${modeOption.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = modeOption.label,
                                                color = Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = MazzardFontFamily
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = modeOption.shortDescription,
                                                color = Color(0xFFA1A2AA),
                                                fontSize = 12.sp,
                                                fontFamily = MazzardFontFamily
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showContentSourceDialog = false }) {
                            Text(
                                text = stringResource(R.string.btn_cancel),
                                color = Color(0xFFA1A2AA),
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                )
            }

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_appearance),
                subtitle = if (activeTheme == "DEFAULT") "System" else activeTheme.lowercase().replaceFirstChar { it.uppercase() },
                icon = Icons.Default.Contrast,
                onClick = {
                    triggerHaptic()
                    onOpenAppearanceSheet()
                }
            )

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            var selectedStrength by remember {
                val savedStr = sharedPrefs.getString("haptic_strength", "soft") ?: "soft"
                mutableStateOf(HapticStrength.fromId(savedStr))
            }

            val hapticSubtitle = when (selectedStrength) {
                HapticStrength.OFF -> stringResource(R.string.haptic_off)
                HapticStrength.SOFT -> stringResource(R.string.haptic_soft)
                HapticStrength.MEDIUM -> stringResource(R.string.haptic_medium)
                HapticStrength.STRONG -> stringResource(R.string.haptic_strong)
            }

            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_haptics),
                subtitle = hapticSubtitle,
                icon = Icons.Default.Vibration,
                showChevron = true,
                onClick = {
                    val nextStrength = when (selectedStrength) {
                        HapticStrength.OFF -> HapticStrength.SOFT
                        HapticStrength.SOFT -> HapticStrength.MEDIUM
                        HapticStrength.MEDIUM -> HapticStrength.STRONG
                        HapticStrength.STRONG -> HapticStrength.OFF
                    }
                    selectedStrength = nextStrength
                    val isEnabled = nextStrength != HapticStrength.OFF
                    onToggleHaptic(isEnabled)
                    sharedPrefs.edit()
                        .putString("haptic_strength", nextStrength.id)
                        .putBoolean("haptic_feedback", isEnabled)
                        .apply()
                    AppHapticFeedback.performHaptic(
                        context = context,
                        strengthOverride = nextStrength.id,
                        force = true
                    )
                }
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // Support & Community Section
    Text(
        text = stringResource(R.string.section_support_community),
        color = Color(0xFF8E8E93),
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = MazzardFontFamily,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
        border = BorderStroke(1.dp, CardBorderColor)
    ) {
        Column {
            var showRequestDialog by remember { mutableStateOf(false) }

            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_request_content),
                subtitle = stringResource(R.string.subtitle_request_content),
                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                onClick = {
                    triggerHaptic()
                    showRequestDialog = true
                }
            )

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_user_guide),
                subtitle = stringResource(R.string.subtitle_user_guide),
                icon = Icons.Default.Book,
                onClick = {
                    triggerHaptic()
                    onOpenSubScreen("USER_GUIDE")
                }
            )

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_join_telegram),
                subtitle = stringResource(R.string.subtitle_join_telegram),
                icon = Icons.Default.Send,
                onClick = {
                    triggerHaptic()
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/maQigc")).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        Toast.makeText(context, "Could not open Telegram link", Toast.LENGTH_SHORT).show()
                    }
                }
            )

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_developers),
                subtitle = stringResource(R.string.subtitle_developers),
                icon = Icons.Default.Groups,
                onClick = {
                    triggerHaptic()
                    onOpenSubScreen("DEVELOPERS")
                }
            )

            if (showRequestDialog) {
                com.example.ui.components.ReportRequestDialog(
                    initialKind = "request",
                    onDismiss = { showRequestDialog = false },
                    onSubmitted = { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // Policies Card
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
        border = BorderStroke(1.dp, CardBorderColor)
    ) {
        Column {
            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_terms),
                subtitle = null,
                icon = Icons.Default.Assignment,
                onClick = {
                    triggerHaptic()
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://maqiii.web.app/terms")).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        Toast.makeText(context, "Could not open Terms of Use", Toast.LENGTH_SHORT).show()
                    }
                }
            )

            HorizontalDivider(color = Color(0xFF232427), thickness = 1.dp)

            ProfileRowWithIconAndText(
                title = stringResource(R.string.title_privacy),
                subtitle = null,
                icon = Icons.Default.Lock,
                onClick = {
                    triggerHaptic()
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://maqiii.web.app/privacy")).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        Toast.makeText(context, "Could not open Privacy Policy", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // Sign out / Sign in Action Card
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF16171A)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f))
    ) {
        ProfileRowWithIconAndText(
            title = if (isLoggedIn) stringResource(R.string.title_sign_out) else stringResource(R.string.title_sign_in),
            subtitle = null,
            icon = Icons.Default.ExitToApp,
            iconTint = Color(0xFFEF4444),
            onClick = {
                triggerHaptic()
                if (isLoggedIn) {
                    onOpenLogoutDialog()
                } else {
                    onNavigateToLogin()
                }
            }
        )
    }
}

@Composable
fun ProfileBrandFooter() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val versionName = remember { com.example.data.AppUpdateService.getCurrentVersionName(context) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.maqi_logo),
            contentDescription = "MaQi Logo",
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
        )
        Spacer(modifier = Modifier.height(10.dp))
        com.example.ui.components.MaQiLogo(showEmblem = false, showWordmark = true)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "v$versionName-release",
            color = Color(0xFF6B7280),
            fontSize = 13.sp,
            fontFamily = MazzardFontFamily,
            fontWeight = FontWeight.Medium
        )
    }
}

