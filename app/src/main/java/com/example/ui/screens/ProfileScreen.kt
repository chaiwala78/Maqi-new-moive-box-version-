package com.example.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ProfileSyncManager
import com.example.data.local.AnimeEntity
import com.example.data.local.ContinueWatchingEntity
import com.example.ui.components.CharacterTheme
import com.example.ui.components.animeAvatars
import com.example.ui.components.getAvatarForString
import com.example.ui.screens.profile.*
import com.example.ui.theme.AppThemeConfig
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureBlack
import com.example.ui.theme.pressScaleEffect
import com.example.ui.theme.rememberHapticFeedback
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    watchlist: List<AnimeEntity>,
    continueWatchingList: List<ContinueWatchingEntity>,
    onPlayContinueWatching: (ContinueWatchingEntity) -> Unit,
    onAnimeClick: (Int) -> Unit,
    onClearAllData: () -> Unit,
    resetSubScreenTrigger: Int = 0,
    onNavigateToLogin: () -> Unit = {},
    onBack: () -> Unit = {},
    onDeleteContinueWatching: (Int) -> Unit = {},
    onClearContinueWatching: () -> Unit = {},
    onOpenWatchlist: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("aniflux_profile_prefs", Context.MODE_PRIVATE) }
    val appName = stringResource(id = R.string.app_name)
    val triggerHaptic = rememberHapticFeedback()
    val coroutineScope = rememberCoroutineScope()

    // Auth & User Profile State
    val isLoggedIn by ProfileSyncManager.isLoggedIn.collectAsState()
    val userName by ProfileSyncManager.displayName.collectAsState()
    val userBio by ProfileSyncManager.bioStatus.collectAsState()
    val avatarColorHex by ProfileSyncManager.avatarColor.collectAsState()
    val userEmail by ProfileSyncManager.currentUserEmail.collectAsState()
    val selectedAvatar = getAvatarForString(avatarColorHex)

    // Dialog & Sheet States
    var showEditDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var itemToDeleteFromHistory by remember { mutableStateOf<ContinueWatchingEntity?>(null) }
    var showLoginSheet by remember { mutableStateOf(false) }
    var showUserGuideDialog by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showShareMaQiSheet by remember { mutableStateOf(false) }
    var activeSubScreen by remember { mutableStateOf<String?>(AppThemeConfig.requestedProfileSubScreen.value) }

    val requestedSub by AppThemeConfig.requestedProfileSubScreen
    LaunchedEffect(requestedSub) {
        if (!requestedSub.isNullOrBlank()) {
            activeSubScreen = requestedSub
            AppThemeConfig.requestedProfileSubScreen.value = null
        }
    }

    LaunchedEffect(activeSubScreen, showAppearanceSheet) {
        AppThemeConfig.isProfileSubScreenOpen.value = (activeSubScreen != null || showAppearanceSheet)
    }

    DisposableEffect(Unit) {
        onDispose {
            AppThemeConfig.isProfileSubScreenOpen.value = false
        }
    }

    // App Preferences
    val activeTheme = AppThemeConfig.characterThemeState.value
    var hapticFeedbackEnabled by remember { mutableStateOf(sharedPrefs.getBoolean("haptic_feedback", true)) }

    LaunchedEffect(resetSubScreenTrigger) {
        if (resetSubScreenTrigger > 0) {
            activeSubScreen = null
            showAppearanceSheet = false
        }
    }

    if (activeSubScreen != null) {
        BackHandler {
            activeSubScreen = null
        }
    } else if (showAppearanceSheet) {
        BackHandler {
            showAppearanceSheet = false
        }
    }

    // Anime Character & Color Themes
    val themesList = remember {
        listOf(
            CharacterTheme("WHITE", "WHITE", "Ultra Instinct Frost White", listOf(Color(0xFFFFFFFF), Color(0xFF26262B)), ""),
            CharacterTheme("CRIMSON", "CRIMSON", "Gear 5 Blood Crimson", listOf(Color(0xFFE50914), Color(0xFF2C0005)), "https://static.wikia.nocookie.net/onepiece/images/f/fc/Monkey_D._Luffy_Anime_Post_Timeskip_Infobox.png"),
            CharacterTheme("NEBULA", "NEBULA", "Limitless Celestial Nebula", listOf(Color(0xFFBD00FF), Color(0xFF0C0721)), "https://static.wikia.nocookie.net/jujutsu-kaisen/images/b/be/Satoru_Gojo_%28Anime%29.png"),
            CharacterTheme("JADE", "JADE", "Jade Hinokami Aura", listOf(Color(0xFF00C853), Color(0xFF001F0D)), "https://static.wikia.nocookie.net/kimetsu-no-yaiba/images/8/89/Tanjiro_Kamado_Anime.png"),
            CharacterTheme("AZURE", "AZURE", "Shadow Monarch Azure", listOf(Color(0xFF00B0FF), Color(0xFF001B3A)), "https://images.unsplash.com/photo-1518709268805-4e9042af9f23?q=80&w=600&auto=format&fit=crop"),
            CharacterTheme("PHOENIX", "PHOENIX", "Blazing Phoenix Flame", listOf(Color(0xFFFF5722), Color(0xFF3D0900)), "https://static.wikia.nocookie.net/naruto/images/4/4c/Naruto_Uzumaki_%28Part_2%29.png"),
            CharacterTheme("GOLD", "GOLD", "One Punch Absolute", listOf(Color(0xFFFFD700), Color(0xFF4C3B00)), "https://static.wikia.nocookie.net/onepunchman/images/b/bd/Saitama_Anime_Profile.png"),
            CharacterTheme("ROSE", "ROSE", "Starlight Rose Pink", listOf(Color(0xFFFF7BB0), Color(0xFF3A1021)), "https://static.wikia.nocookie.net/spy-x-family/images/e/ec/Anya_Forger_Anime.png")
        )
    }

    val currentThemeColor = themesList.find { it.id == activeTheme }?.colors?.firstOrNull() ?: Color(0xFFE50914)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Animated Multi-Point Aurora Mesh Gradient Background
        com.example.ui.components.MaQiProfileMeshBackground(primaryColor = currentThemeColor)

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Scrollable Content
            Column(
                modifier = Modifier
                    .statusBarsPadding()
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Account Section Header with Top-Right QR/Scan Share Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Account",
                        color = currentThemeColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .pressScaleEffect(0.92f)
                            .clip(CircleShape)
                            .background(currentThemeColor.copy(alpha = 0.15f))
                            .border(1.dp, currentThemeColor.copy(alpha = 0.35f), CircleShape)
                            .clickable {
                                triggerHaptic()
                                showShareMaQiSheet = true
                            }
                            .testTag("share_maqi_qr_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode2,
                            contentDescription = "Share MaQi",
                            tint = currentThemeColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // 1. Account Header Card (Login / User Profile)
                ProfileAccountHeaderCard(
                    isLoggedIn = isLoggedIn,
                    userName = userName,
                    userBio = userBio,
                    userEmail = userEmail,
                    avatarColorHex = avatarColorHex,
                    selectedAvatar = selectedAvatar,
                    currentThemeColor = currentThemeColor,
                    activeTheme = activeTheme,
                    themesList = themesList,
                    onNavigateToLogin = onNavigateToLogin,
                    onOpenEditDialog = { showEditDialog = true },
                    triggerHaptic = triggerHaptic
                )

                // 2. Watch Stats Card
                ProfileStatsCard(
                    watchlist = watchlist,
                    currentThemeColor = currentThemeColor
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 3. Continue Watching / History Section
                ProfileContinueWatchingSection(
                    continueWatchingList = continueWatchingList,
                    currentThemeColor = currentThemeColor,
                    onSeeAllHistory = {
                        activeSubScreen = "WATCH_HISTORY"
                    },
                    onPlayItem = onPlayContinueWatching,
                    triggerHaptic = triggerHaptic
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 4. Settings & Support Navigation Group
                ProfileSettingsGroup(
                    context = context,
                    appName = appName,
                    activeTheme = activeTheme,
                    isLoggedIn = isLoggedIn,
                    hapticFeedbackEnabled = hapticFeedbackEnabled,
                    sharedPrefs = sharedPrefs,
                    onOpenAppearanceSheet = {
                        showAppearanceSheet = true
                    },
                    onOpenSubScreen = { screen ->
                        activeSubScreen = screen
                    },
                    onNavigateToLogin = {
                        onNavigateToLogin()
                    },
                    onOpenLogoutDialog = {
                        showLogoutDialog = true
                    },
                    onToggleHaptic = { newHaptic ->
                        hapticFeedbackEnabled = newHaptic
                    },
                    triggerHaptic = triggerHaptic,
                    watchlistCount = watchlist.size,
                    watchlistCompletedCount = watchlist.count { it.status == "COMPLETED" },
                    onOpenWatchlist = onOpenWatchlist
                )

                Spacer(modifier = Modifier.height(32.dp))

                // 5. Brand Footer
                ProfileBrandFooter()

                Spacer(modifier = Modifier.height(68.dp))
            }
        }

        // Appearance & Settings Full Sheet
        ProfileAppearanceSheet(
            visible = showAppearanceSheet,
            onClose = { showAppearanceSheet = false },
            themesList = themesList,
            sharedPrefs = sharedPrefs
        )

        // SubScreens Overlay (Downloads, Watch History, AnimPet, Guide, Telegram, DMCA, Developers, etc.)
        ProfileSubScreenOverlay(
            activeSubScreen = activeSubScreen,
            onClose = { activeSubScreen = null },
            continueWatchingList = continueWatchingList,
            onPlayContinueWatching = onPlayContinueWatching,
            onRequestDeleteItem = { item ->
                itemToDeleteFromHistory = item
            },
            onClearAllHistory = onClearContinueWatching,
            triggerHaptic = triggerHaptic
        )

        // Auth Bottom Sheet (Sign In / Register / Verify)
        ProfileAuthBottomSheet(
            visible = showLoginSheet,
            onDismiss = { showLoginSheet = false },
            onLoginSuccess = {
                showLoginSheet = false
                com.example.ui.components.MaQiToaster.success("Welcome back!")
            }
        )
    }

    // Modal Dialogs
    if (showUserGuideDialog) {
        ProfileUserGuideDialog(
            onDismiss = { showUserGuideDialog = false }
        )
    }

    if (showEditDialog) {
        ProfileEditDialog(
            context = context,
            initialName = userName,
            initialBio = userBio,
            initialColor = avatarColorHex,
            animeAvatars = animeAvatars,
            onDismiss = { showEditDialog = false },
            onSuccess = { showEditDialog = false }
        )
    }

    if (showLogoutDialog) {
        ProfileLogoutDialog(
            onDismiss = { showLogoutDialog = false },
            onConfirm = {
                showLogoutDialog = false
                ProfileSyncManager.logout(context)
                com.example.ui.components.MaQiToaster.info("Logged out successfully")
            }
        )
    }

    if (showResetDialog) {
        ProfileResetDialog(
            onDismiss = { showResetDialog = false },
            onConfirm = {
                showResetDialog = false
                onClearAllData()
                com.example.ui.components.MaQiToaster.warning("All local data reset")
            }
        )
    }

    itemToDeleteFromHistory?.let { item ->
        DeleteHistoryItemDialog(
            item = item,
            onDismiss = { itemToDeleteFromHistory = null },
            onConfirm = {
                onDeleteContinueWatching(item.animeId)
                itemToDeleteFromHistory = null
                com.example.ui.components.MaQiToaster.info("Removed from history")
            }
        )
    }

    if (showShareMaQiSheet) {
        ShareMaQiSheet(
            currentThemeColor = currentThemeColor,
            onDismiss = { showShareMaQiSheet = false }
        )
    }
}
