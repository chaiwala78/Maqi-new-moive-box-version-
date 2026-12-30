package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.data.api.ResilientDns
import com.example.data.security.AppSecurityUtil
import com.example.ui.components.MaQiChangelogMarkdown
import com.example.ui.components.maqiEdgeBounce
import com.example.ui.components.maqiTouchLight
import com.example.ui.components.rememberDeviceTilt
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.rememberHapticFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SocialLink(
    val platform: String,
    val handle: String,
    val url: String
)

data class DeveloperProfile(
    val name: String,
    val role: String,
    val description: String,
    val avatarUrl: String,
    val fallbackDrawableRes: Int? = null,
    val links: List<SocialLink>
)

private data class MaQiPublicStats(
    val totalInstalls: Int,
    val activeToday: Int
)

private object MaQiPublicStatsLoader {
    private const val PREFS_NAME = "maqi_public_stats_cache"
    private const val KEY_TOTAL = "total_installs"
    private const val KEY_ACTIVE = "active_today"
    private const val KEY_FETCHED_AT = "fetched_at_ms"
    private const val CACHE_TTL_MS = 30L * 60L * 1000L

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ResilientDns)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    fun readCached(context: Context): MaQiPublicStats? = try {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val total = prefs.getInt(KEY_TOTAL, 0)
        if (total > 0) MaQiPublicStats(total, prefs.getInt(KEY_ACTIVE, 0)) else null
    } catch (_: Exception) {
        null
    }

    suspend fun fetchFreshIfStale(context: Context): MaQiPublicStats? = withContext(Dispatchers.IO) {
        try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cachedTotal = prefs.getInt(KEY_TOTAL, 0)
            val cachedActive = prefs.getInt(KEY_ACTIVE, 0)
            val fetchedAt = prefs.getLong(KEY_FETCHED_AT, 0L)
            if (cachedTotal > 0 && System.currentTimeMillis() - fetchedAt < CACHE_TTL_MS) {
                return@withContext MaQiPublicStats(cachedTotal, cachedActive)
            }

            val base = AppSecurityUtil.getTelemetryWorkerBaseUrl().trimEnd('/')
            val url = "$base/stats".toHttpUrlOrNull() ?: return@withContext readCached(context)
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext readCached(context)
                val body = resp.body?.string().orEmpty()
                if (!body.trim().startsWith("{")) return@withContext readCached(context)
                val obj = JSONObject(body)
                val total = obj.optInt("totalInstalls", 0)
                val active = obj.optInt("activeToday", 0)
                if (total > 0) {
                    prefs.edit()
                        .putInt(KEY_TOTAL, total)
                        .putInt(KEY_ACTIVE, active)
                        .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
                        .apply()
                    MaQiPublicStats(total, active)
                } else {
                    readCached(context)
                }
            }
        } catch (_: Exception) {
            readCached(context)
        }
    }
}

private data class FeatureHighlight(
    val icon: ImageVector,
    val title: String,
    val subtitle: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevelopersScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val triggerHaptic = rememberHapticFeedback()
    val themeColor = LocalThemeColor.current

    var publicStats by remember { mutableStateOf(MaQiPublicStatsLoader.readCached(context)) }
    LaunchedEffect(Unit) {
        val fetched = MaQiPublicStatsLoader.fetchFreshIfStale(context)
        if (fetched != null) {
            publicStats = fetched
        }
    }

    val developers = remember {
        listOf(
            DeveloperProfile(
                name = "ig.aamir__",
                role = "Founder & Solo Developer",
                description = "Solo creator & developer of MaQi.",
                avatarUrl = "",
                fallbackDrawableRes = R.drawable.aamir_avatar,
                links = listOf(
                    SocialLink(
                        platform = "Instagram",
                        handle = "@ig.aamir__",
                        url = "https://www.instagram.com/ig.aamir__?bqrl=eDg3YjZ1d3cyZTU1"
                    )
                )
            )
        )
    }

    val features = remember {
        listOf(
            FeatureHighlight(Icons.Default.PlayArrow, "Dual Source HD", "Smart failover playback"),
            FeatureHighlight(Icons.Default.Download, "Offline Vault", "Fast parallel downloads"),
            FeatureHighlight(Icons.Default.Public, "Multi-Audio", "Hindi, Eng & Sub tracks"),
            FeatureHighlight(Icons.Default.Tune, "Gesture Player", "Swipe seek, vol & bright")
        )
    }

    fun openUrl(url: String) {
        triggerHaptic()
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Could not open link", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Developer",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PlusJakartaSansFontFamily
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            triggerHaptic()
                            onBack()
                        },
                        modifier = Modifier.testTag("developers_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        },
        containerColor = Color.Black,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        val scrollState = rememberScrollState()
        val ringScrollProgress = (scrollState.value / 240f).coerceIn(0f, 1f)
        var showChangelogSheet by remember { mutableStateOf(false) }
        var versionTapCount by remember { mutableIntStateOf(0) }

        if (showChangelogSheet) {
            ModalBottomSheet(
                onDismissRequest = { showChangelogSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = Color(0xFF0E1016),
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = 12.dp, bottom = 6.dp)
                            .size(width = 38.dp, height = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.22f))
                    )
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "What's New in v${BuildConfig.VERSION_NAME}",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PlusJakartaSansFontFamily
                    )
                    MaQiChangelogMarkdown(
                        markdown = """
                            ## Highlights
                            - **Smart / Mochi / Kuro** — fresh server switcher across Player & Downloads
                            - **Smooth Motion** — 90/120Hz display mode, edge bounce & soft fading shelves
                            - **Watch Recap** — tap Your Watch Stats in Profile for animated charts
                            - **Swipe Actions** — quick pause, resume & remove in Downloads & Watchlist
                            - **Touch Light & Privacy** — subtle glass glow + optional Screen Protection toggle
                        """.trimIndent(),
                        accentColor = themeColor
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .maqiEdgeBounce()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. MaQi Spinning Version Ring Hero + Ambient Spotlight + Tagline
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(188.dp)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        themeColor.copy(alpha = 0.20f),
                                        themeColor.copy(alpha = 0.05f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                triggerHaptic()
                                versionTapCount++
                                if (versionTapCount >= 5) {
                                    versionTapCount = 0
                                    Toast.makeText(
                                        context,
                                        "Crafted with ☕ by Aamir",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                    ) {
                        com.example.ui.components.MaQiVersionRing(
                            versionLabel = "v${BuildConfig.VERSION_NAME}",
                            accentColor = themeColor,
                            scrollProgress = ringScrollProgress,
                            size = 116.dp
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "MaQi",
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = PlusJakartaSansFontFamily
                                )
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    color = themeColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Movies, series & anime — fast and offline-ready.",
                    color = Color(0xFF9EA2B0),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    fontFamily = MazzardFontFamily,
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    onClick = {
                        triggerHaptic()
                        showChangelogSheet = true
                    },
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF14161F),
                    border = BorderStroke(0.8.dp, themeColor.copy(alpha = 0.28f))
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} Changelog  ›",
                        color = themeColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // 2. Live Community Counter (Cloudflare D1 aggregate via public cached /stats)
            val stats = publicStats
            if (stats != null && stats.totalInstalls > 0) {
                LiveCommunityCounterCard(
                    totalInstalls = stats.totalInstalls,
                    activeToday = stats.activeToday,
                    accentColor = themeColor
                )
            }

            // 3. 2×2 Matte Glass Feature Highlights Bento
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                features.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { feature ->
                            FeatureBentoTile(
                                feature = feature,
                                accentColor = themeColor,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 4. Solo Founder Card
            developers.forEach { dev ->
                DeveloperCard(
                    developer = dev,
                    accentColor = themeColor,
                    onLinkClick = { openUrl(it) }
                )
            }

            Text(
                text = "Crafted independently • MaQi v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                color = Color(0xFF565A66),
                fontSize = 11.sp,
                fontFamily = MazzardFontFamily,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp, bottom = 22.dp)
            )
        }
    }
}

@Composable
private fun LiveCommunityCounterCard(
    totalInstalls: Int,
    activeToday: Int,
    accentColor: Color
) {
    var displayTarget by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(totalInstalls) {
        kotlinx.coroutines.delay(120)
        displayTarget = totalInstalls
    }
    val formattedFinal = remember(totalInstalls) {
        NumberFormat.getNumberInstance(Locale.US).format(totalInstalls)
    }
    val formattedCount = remember(displayTarget, formattedFinal) {
        if (displayTarget == null) {
            formattedFinal.replace(Regex("\\d"), "0")
        } else {
            NumberFormat.getNumberInstance(Locale.US).format(displayTarget!!)
        }
    }
    val formattedActive = remember(activeToday) {
        when {
            activeToday >= 1000 -> String.format(Locale.US, "%.1fk", activeToday / 1000f)
            else -> "$activeToday"
        }
    }
    val pulseTransition = rememberInfiniteTransition(label = "live_dot")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF13151E),
                        accentColor.copy(alpha = 0.08f),
                        Color(0xFF101219)
                    )
                )
            )
            .border(
                width = 0.8.dp,
                color = accentColor.copy(alpha = 0.22f),
                shape = RoundedCornerShape(20.dp)
            )
            .maqiTouchLight(color = accentColor, strength = 0.16f, reach = 120.dp)
            .padding(horizontal = 20.dp, vertical = 18.dp)
            .testTag("developer_live_stats_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            com.example.ui.components.MaQiOdometerText(
                value = formattedCount,
                color = Color.White,
                fontSize = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
                fontFamily = PlusJakartaSansFontFamily,
                animationDurationMs = 700
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .alpha(dotAlpha)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E))
                    )
                    Text(
                        text = "installed devices",
                        color = Color(0xFFB4B8C5),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily
                    )
                }
                if (activeToday > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.07f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "$formattedActive active today",
                            color = accentColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureBentoTile(
    feature: FeatureHighlight,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(16.dp))
            .maqiTouchLight(color = accentColor, strength = 0.14f, reach = 92.dp),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF12131A),
        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.07f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = feature.icon,
                    contentDescription = feature.title,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column {
                Text(
                    text = feature.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = PlusJakartaSansFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = feature.subtitle,
                    color = Color(0xFF8C90A0),
                    fontSize = 10.5.sp,
                    fontFamily = MazzardFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun DeveloperCard(
    developer: DeveloperProfile,
    accentColor: Color = LocalThemeColor.current,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tilt = rememberDeviceTilt(maxDegrees = 4.5f, enabled = true)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                rotationX = -tilt.tiltY * 0.45f
                rotationY = tilt.tiltX * 0.45f
                cameraDistance = 14f * density
            }
            .clip(RoundedCornerShape(20.dp))
            .maqiTouchLight(color = accentColor, strength = 0.13f, reach = 135.dp),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF12131A),
        border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.18f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentColor.copy(alpha = 0.07f),
                            Color.Transparent
                        ),
                        start = Offset(x = tilt.tiltX * 45f, y = 0f),
                        end = Offset(x = 420f + tilt.tiltX * 60f, y = 260f + tilt.tiltY * 40f)
                    )
                )
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = 0.35f),
                                        Color.Transparent
                                    )
                                ),
                                CircleShape
                            )
                    )
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, accentColor.copy(alpha = 0.65f), CircleShape)
                            .background(Color(0xFF1E202B))
                    ) {
                        val imageModel: Any = if (developer.avatarUrl.isNotBlank()) {
                            developer.avatarUrl
                        } else {
                            developer.fallbackDrawableRes ?: ""
                        }

                        AsyncImage(
                            model = imageModel,
                            contentDescription = "${developer.name} Avatar",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            error = developer.fallbackDrawableRes?.let { painterResource(id = it) },
                            fallback = developer.fallbackDrawableRes?.let { painterResource(id = it) }
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = developer.name,
                            color = Color.White,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PlusJakartaSansFontFamily
                        )
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Verified Developer",
                            tint = accentColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = developer.role,
                            color = accentColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = developer.description,
                color = Color(0xFF9EA2B0),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontFamily = MazzardFontFamily,
                modifier = Modifier.padding(horizontal = 18.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            developer.links.forEach { link ->
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.06f),
                    thickness = 0.7.dp
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLinkClick(link.url) }
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = link.platform,
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = link.handle,
                            color = Color(0xFF9EA2B0),
                            fontSize = 13.sp,
                            fontFamily = MazzardFontFamily
                        )
                        Icon(
                            imageVector = Icons.Default.NorthEast,
                            contentDescription = "Open ${link.platform}",
                            tint = accentColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
        }
    }
}
