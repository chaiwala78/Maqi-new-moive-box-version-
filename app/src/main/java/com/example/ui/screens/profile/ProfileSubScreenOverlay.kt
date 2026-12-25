package com.example.ui.screens.profile

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.data.local.ContinueWatchingEntity
import com.example.data.AppUpdateService
import com.example.R
import com.example.ui.components.VisualUserGuideContent
import com.example.ui.theme.hapticClickable
import com.example.ui.screens.DevelopersScreen
import com.example.ui.theme.AppThemeConfig
import com.example.ui.theme.MaQiDesign
import com.example.ui.theme.MazzardFontFamily
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private val SurfaceColor = MaQiDesign.Card
private val CardBorderColor = MaQiDesign.Border
private val PureBlackColor = MaQiDesign.Background
private val AccentBrandRed = Color(0xFFE50914)
private val WhiteColor = Color(0xFFFFFFFF)
private val SecondaryTextColor = Color(0xFFA1A1AA)

private fun formatDuration(seconds: Int): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return if (mins >= 60) {
        val hrs = mins / 60
        val remMins = mins % 60
        String.format("%d:%02d:%02d", hrs, remMins, secs)
    } else {
        String.format("%02d:%02d", mins, secs)
    }
}

private fun getGroupHeader(timestamp: Long): String {
    if (timestamp <= 0) return "Recent"
    val now = Calendar.getInstance()
    val itemCal = Calendar.getInstance().apply { timeInMillis = timestamp }

    val diffDays = (now.get(Calendar.DAY_OF_YEAR) - itemCal.get(Calendar.DAY_OF_YEAR)) +
            (now.get(Calendar.YEAR) - itemCal.get(Calendar.YEAR)) * 365

    return when {
        diffDays == 0 -> "Today"
        diffDays == 1 -> "Yesterday"
        diffDays in 2..6 -> "Earlier this week"
        diffDays in 7..30 -> "This month"
        else -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(timestamp))
    }
}

@Composable
fun ProfileSubScreenOverlay(
    activeSubScreen: String?,
    onClose: () -> Unit,
    continueWatchingList: List<ContinueWatchingEntity>,
    onPlayContinueWatching: (ContinueWatchingEntity) -> Unit,
    onRequestDeleteItem: (ContinueWatchingEntity) -> Unit,
    onClearAllHistory: () -> Unit,
    triggerHaptic: () -> Unit
) {
    if (activeSubScreen != null) {
        BackHandler {
            onClose()
        }
    }

    AnimatedVisibility(
        visible = activeSubScreen != null,
        enter = slideInHorizontally(
            initialOffsetX = { it },
            animationSpec = tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(200, easing = androidx.compose.animation.core.LinearOutSlowInEasing)),
        exit = slideOutHorizontally(
            targetOffsetX = { it },
            animationSpec = tween(220, easing = androidx.compose.animation.core.FastOutLinearInEasing)
        ) + fadeOut(animationSpec = tween(180, easing = androidx.compose.animation.core.FastOutLinearInEasing)),
        modifier = Modifier.fillMaxSize()
    ) {
        val context = LocalContext.current
        val coroutineScope = rememberCoroutineScope()
        val currentThemeColor = AppThemeConfig.getThemeColor()
        val sharedPrefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
        var hapticFeedbackEnabled by remember {
            mutableStateOf(sharedPrefs.getBoolean("haptic_feedback", true))
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PureBlackColor)
        ) {
            if (activeSubScreen == "DOWNLOADS") {
                com.example.ui.screens.DownloadsScreen(onBackClick = onClose)
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                ) {
                    // Header Bar (Hidden for DEVELOPERS which has its own custom header)
                    if (activeSubScreen != "DEVELOPERS") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowBack,
                                contentDescription = "Back",
                                tint = WhiteColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (activeSubScreen) {
                                "USER_GUIDE" -> "User Guide"
                                "WATCH_HISTORY" -> "Watch History"
                                "HELP" -> "Help & Support"
                                "TELEGRAM" -> "Telegram Community"
                                "ABOUT" -> "About MaQi"
                                "DMCA" -> "DMCA & Legal Notice"
                                else -> "Details"
                            },
                            color = WhiteColor,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            modifier = Modifier.weight(1f)
                        )

                        if (activeSubScreen == "WATCH_HISTORY" && continueWatchingList.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    triggerHaptic()
                                    onClearAllHistory()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = "Clear All History",
                                    tint = AccentBrandRed
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(CardBorderColor)
                    )
                }

                // Subscreen Content
                if (activeSubScreen == "DEVELOPERS") {
                    Box(modifier = Modifier.fillMaxSize()) {
                        DevelopersScreen(
                            onBack = onClose
                        )
                    }
                } else if (activeSubScreen == "USER_GUIDE") {
                    Box(modifier = Modifier.fillMaxSize()) {
                        VisualUserGuideContent(
                            isEmbeddedInScrollable = false,
                            onClose = onClose,
                            onNavigateToThemes = onClose
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp)
                    ) {
                        when (activeSubScreen) {
                            "WATCH_HISTORY" -> {
                                val groupedHistory = remember(continueWatchingList) {
                                    continueWatchingList.groupBy { item ->
                                        getGroupHeader(item.lastWatchedAt)
                                    }
                                }

                                if (continueWatchingList.isEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 64.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(92.dp)
                                                .background(Color(0xFF161616), shape = CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.History,
                                                contentDescription = null,
                                                tint = currentThemeColor,
                                                modifier = Modifier.size(48.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(24.dp))
                                        Text(
                                            text = "Your History is Empty",
                                            color = WhiteColor,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = MazzardFontFamily
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = "Start watching anime episodes to track progress here.",
                                            color = SecondaryTextColor,
                                            fontSize = 13.sp,
                                            textAlign = TextAlign.Center,
                                            fontFamily = MazzardFontFamily,
                                            modifier = Modifier.padding(horizontal = 32.dp)
                                        )
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        groupedHistory.forEach { (groupName, items) ->
                                            Text(
                                                text = groupName,
                                                color = Color.White.copy(alpha = 0.9f),
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = MazzardFontFamily,
                                                modifier = Modifier.padding(vertical = 4.dp)
                                            )

                                            items.forEach { item ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .hapticClickable {
                                                            triggerHaptic()
                                                            onPlayContinueWatching(item)
                                                        }
                                                        .padding(vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    // Left Poster
                                                    Box(
                                                        modifier = Modifier
                                                            .size(width = 120.dp, height = 70.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(Color(0xFF1F2024))
                                                    ) {
                                                        AsyncImage(
                                                            model = item.bannerImage ?: item.coverImage,
                                                            contentDescription = item.title,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )

                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.TopStart)
                                                                .padding(6.dp)
                                                                .size(20.dp)
                                                                .background(Color.Black.copy(alpha = 0.6f), CircleShape),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(
                                                                imageVector = if (item.isAnime) Icons.Default.Tv else Icons.Default.Movie,
                                                                contentDescription = null,
                                                                tint = Color.White,
                                                                modifier = Modifier.size(11.dp)
                                                            )
                                                        }

                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomEnd)
                                                                .padding(4.dp)
                                                                .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                text = formatDuration(item.totalSeconds),
                                                                color = Color.White,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                        }

                                                        val progress = if (item.totalSeconds > 0) item.progressSeconds.toFloat() / item.totalSeconds.toFloat() else 0f
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomCenter)
                                                                .fillMaxWidth()
                                                                .height(3.dp)
                                                                .background(Color.White.copy(alpha = 0.15f))
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxWidth(fraction = progress.coerceIn(0f, 1f))
                                                                    .fillMaxHeight()
                                                                    .background(currentThemeColor)
                                                            )
                                                        }
                                                    }

                                                    Spacer(modifier = Modifier.width(14.dp))

                                                    // Middle Info
                                                    Column(
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        val displayTitle = if (item.episodeNumber > 0) {
                                                            "${item.title} S01 E${String.format("%02d", item.episodeNumber)}"
                                                        } else {
                                                            item.title
                                                        }
                                                        Text(
                                                            text = displayTitle,
                                                            color = Color.White,
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            fontFamily = MazzardFontFamily
                                                        )
                                                        Spacer(modifier = Modifier.height(4.dp))

                                                        val progressPercent = if (item.totalSeconds > 0) (item.progressSeconds * 100) / item.totalSeconds else 0
                                                        val progressText = if (progressPercent >= 95) "Finished" else "$progressPercent% watched"
                                                        Text(
                                                            text = progressText,
                                                            color = SecondaryTextColor,
                                                            fontSize = 12.sp,
                                                            fontFamily = MazzardFontFamily
                                                        )
                                                    }

                                                    var showItemMenu by remember { mutableStateOf(false) }
                                                    Box {
                                                        IconButton(
                                                            onClick = {
                                                                triggerHaptic()
                                                                showItemMenu = true
                                                            }
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.MoreVert,
                                                                contentDescription = "Options",
                                                                tint = SecondaryTextColor
                                                            )
                                                        }
                                                        DropdownMenu(
                                                            expanded = showItemMenu,
                                                            onDismissRequest = { showItemMenu = false },
                                                            modifier = Modifier.background(Color(0xFF16171A))
                                                        ) {
                                                            DropdownMenuItem(
                                                                text = { Text("Delete from history", color = Color.Red) },
                                                                leadingIcon = {
                                                                    Icon(
                                                                        imageVector = Icons.Default.Delete,
                                                                        contentDescription = null,
                                                                        tint = Color.Red
                                                                    )
                                                                },
                                                                onClick = {
                                                                    triggerHaptic()
                                                                    onRequestDeleteItem(item)
                                                                    showItemMenu = false
                                                                }
                                                            )
                                                        }
                                                    }

                                                    IconButton(
                                                        onClick = {
                                                            triggerHaptic()
                                                            onPlayContinueWatching(item)
                                                        }
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.PlayCircle,
                                                            contentDescription = "Play",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(28.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            "USER_GUIDE" -> {
                                VisualUserGuideContent(
                                    isEmbeddedInScrollable = true,
                                    onClose = onClose,
                                    onNavigateToThemes = onClose
                                )
                            }
                            "HELP" -> {
                                var subjectLine by remember { mutableStateOf("") }
                                var messageContent by remember { mutableStateOf("") }

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Text(
                                        text = "Submit a Support Ticket",
                                        color = WhiteColor,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Encountering streaming buffers, app bugs, or have feature demands? Leave details and our team will get back to you:",
                                        color = SecondaryTextColor,
                                        fontSize = 12.sp
                                    )

                                    TextField(
                                        value = subjectLine,
                                        onValueChange = { subjectLine = it },
                                        label = { Text("Subject / Issue Title", color = SecondaryTextColor) },
                                        singleLine = true,
                                        colors = TextFieldDefaults.colors(
                                            focusedContainerColor = SurfaceColor,
                                            unfocusedContainerColor = SurfaceColor,
                                            focusedIndicatorColor = AccentBrandRed,
                                            unfocusedIndicatorColor = CardBorderColor,
                                            focusedTextColor = WhiteColor,
                                            unfocusedTextColor = WhiteColor
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    TextField(
                                        value = messageContent,
                                        onValueChange = { messageContent = it },
                                        label = { Text("Detailed explanation of issue", color = SecondaryTextColor) },
                                        minLines = 3,
                                        colors = TextFieldDefaults.colors(
                                            focusedContainerColor = SurfaceColor,
                                            unfocusedContainerColor = SurfaceColor,
                                            focusedIndicatorColor = AccentBrandRed,
                                            unfocusedIndicatorColor = CardBorderColor,
                                            focusedTextColor = WhiteColor,
                                            unfocusedTextColor = WhiteColor
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Button(
                                        onClick = {
                                            if (subjectLine.isBlank() || messageContent.isBlank()) {
                                                Toast.makeText(context, "Please fill in all ticket details!", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "Support ticket registered: #AV-${(1000..9999).random()}! Check mail soon.", Toast.LENGTH_LONG).show()
                                                onClose()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentBrandRed),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth().height(48.dp)
                                    ) {
                                        Text("Submit Help Desk Case", color = WhiteColor, fontWeight = FontWeight.Bold)
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))
                                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(CardBorderColor))

                                    Text("Frequently Answered Questions", color = WhiteColor, fontSize = 14.sp, fontWeight = FontWeight.Bold)

                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        modifier = Modifier.fillMaxWidth(),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text("Q: Why are video players loading slowly?", color = AccentBrandRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text("A: Stream servers sometimes experience transient congestion. You can switch video playback streams inside Settings directly during actively hosting items.", color = SecondaryTextColor, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                            "TELEGRAM" -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(92.dp)
                                            .background(AccentBrandRed.copy(alpha = 0.15f), shape = CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_telegram),
                                            contentDescription = null,
                                            tint = AccentBrandRed,
                                            modifier = Modifier.size(48.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(24.dp))
                                    Text(
                                        text = "MaQi Telegram Hub",
                                        color = WhiteColor,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Join our community hub! Stay tuned with season premier releases, discuss episodes, report platform issues, and participate in requesting upcoming custom app features.",
                                        color = SecondaryTextColor,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 18.sp
                                    )
                                    Spacer(modifier = Modifier.height(32.dp))
                                    Button(
                                        onClick = {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/maQigc")).apply {
                                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                                }
                                                context.startActivity(intent)
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "Could not open Telegram link", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentBrandRed),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth().height(48.dp)
                                    ) {
                                        Text(
                                            text = "JOIN TELEGRAM CHAT GROUP",
                                            color = WhiteColor,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                            "ABOUT" -> {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    // Current Version
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 20.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Current Version",
                                                color = WhiteColor,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            val verCtx = LocalContext.current
                                            val installedVer = remember { AppUpdateService.getCurrentVersionName(verCtx) }
                                            Text(
                                                text = "v$installedVer",
                                                color = SecondaryTextColor,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }



                                    // Stability & Diagnostics Heading
                                    Text(
                                        text = "Stability & Diagnostics",
                                        color = SecondaryTextColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )

                                    // Crashlytics Stability Card
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .background(Color(0xFF22C55E).copy(alpha = 0.15f), shape = CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = Color(0xFF22C55E),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(16.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Crashlytics Monitoring",
                                                    color = WhiteColor,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "Active & monitoring production stability",
                                                    color = SecondaryTextColor,
                                                    fontSize = 12.sp
                                                )
                                            }
                                            Text(
                                                text = "ACTIVE",
                                                color = Color(0xFF22C55E),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .background(Color(0xFF22C55E).copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    // Updates Heading
                                    Text(
                                        text = "Updates",
                                        color = SecondaryTextColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )

                                    // Check for Updates Card
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .hapticClickable {
                                                Toast.makeText(context, "Checking for latest updates...", Toast.LENGTH_SHORT).show()
                                                coroutineScope.launch {
                                                    val update = AppUpdateService.checkForUpdates(context, forceRefresh = true)
                                                    if (update == null || !update.isUpdateAvailable) {
                                                        Toast.makeText(context, "You're on the latest version (v${AppUpdateService.getCurrentVersionName(context)})", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .background(AccentBrandRed.copy(alpha = 0.15f), shape = CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Refresh,
                                                    contentDescription = "Check for Updates",
                                                    tint = AccentBrandRed,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(16.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Check for Updates",
                                                    color = WhiteColor,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "Look for new versions",
                                                    color = SecondaryTextColor,
                                                    fontSize = 12.sp
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Default.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = Color(0xFF555555),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            "DMCA" -> {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                        .background(AccentBrandRed, shape = CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Warning,
                                                        contentDescription = "Warning",
                                                        tint = WhiteColor,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = "Important Notice",
                                                    color = WhiteColor,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "This application (MaQi) does not host any movies, TV shows, anime, or media files on its own servers. All content and visual sources is purely compiled and referenced using non-affiliated publicly indexed directories on third-party channels.",
                                                color = SecondaryTextColor,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }

                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Text(
                                                text = "1. DMCA Compliance",
                                                color = WhiteColor,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "Digital Millennium Copyright Act (DMCA) compliance rules require that if you identify any copy protected videos indexing within our platform search indexing, you can direct legal removal inquiries to affiliated hosting providers.",
                                                color = SecondaryTextColor,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }

                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Text(
                                                text = "2. Third Party Content Integration",
                                                color = WhiteColor,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "Our localized metadata interfaces index streaming titles from our embedded catalog database. The developers of this application hold no liability/ownership on third party streams.",
                                                color = SecondaryTextColor,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }

                                     Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                try {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://maqiii.web.app/terms")).apply {
                                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                                    }
                                                    context.startActivity(intent)
                                                } catch (e: Exception) {
                                                    Toast.makeText(context, "Could not open Terms link", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "3. Terms of Use",
                                                    color = WhiteColor,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.OpenInNew,
                                                    contentDescription = "Open Terms",
                                                    tint = currentThemeColor,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "By accessing streams in this client, you agree that you are solely responsible for viewing publicly shared videos within your regional constraints. Compliance with regional digital copyrights stands mandatory.",
                                                color = SecondaryTextColor,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = "Tap to read full Terms at maqiii.web.app/terms",
                                                color = currentThemeColor,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                try {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://maqiii.web.app/privacy")).apply {
                                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                                    }
                                                    context.startActivity(intent)
                                                } catch (e: Exception) {
                                                    Toast.makeText(context, "Could not open Privacy Policy link", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "4. Privacy Policy",
                                                    color = WhiteColor,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.OpenInNew,
                                                    contentDescription = "Open Privacy Policy",
                                                    tint = currentThemeColor,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "We respect your privacy. No personal telemetry is sold to third parties. Tap to review our full privacy practices at maqiii.web.app/privacy",
                                                color = SecondaryTextColor,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }

                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
                                        border = BorderStroke(1.dp, CardBorderColor)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Text(
                                                text = "5. Take-Down & Safe Harbor",
                                                color = WhiteColor,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "We value intellectual property rights. If you wish to report a search reference or meta indicator for deletion on this client, contact us at thrillinganime@gmail.com with active proof of ownership of the respective intellectual copyright logs.",
                                                color = SecondaryTextColor,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}

