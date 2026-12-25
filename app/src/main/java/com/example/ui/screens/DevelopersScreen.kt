package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.rememberHapticFeedback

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevelopersScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val triggerHaptic = rememberHapticFeedback()

    val developers = listOf(
        DeveloperProfile(
            name = "ig.aamir__",
            role = "Founder & Lead Developer",
            description = "Solely engineered MaQi, overseeing full-stack development, backend systems, API integrations, infrastructure, and core architecture.",
            avatarUrl = "",
            fallbackDrawableRes = R.drawable.aamir_avatar,
            links = listOf(
                SocialLink(
                    platform = "Instagram",
                    handle = "ig.aamir__",
                    url = "https://www.instagram.com/ig.aamir__?bqrl=eDg3YjZ1d3cyZTU1"
                )
            )
        )
    )

    fun openUrl(url: String) {
        triggerHaptic()
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Could not open link: $url", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Developers",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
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
        val themeColor = com.example.ui.theme.LocalThemeColor.current

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Mochy-style Spinning Blurred Version Ring Hero
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 4.dp)
            ) {
                com.example.ui.components.MaQiVersionRing(
                    versionLabel = "v${com.example.BuildConfig.VERSION_NAME}",
                    accentColor = themeColor,
                    scrollProgress = ringScrollProgress,
                    size = 132.dp
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "MaQi",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = MazzardFontFamily
                        )
                        Text(
                            text = "v${com.example.BuildConfig.VERSION_NAME}",
                            color = themeColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }

            developers.forEach { dev ->
                DeveloperCard(
                    developer = dev,
                    onLinkClick = { openUrl(it) }
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun DeveloperCard(
    developer: DeveloperProfile,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = com.example.ui.theme.MaQiDesign.Card),
        border = BorderStroke(1.dp, Color(0xFF222326))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 6.dp)
        ) {
            // Profile Info Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Avatar
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF222326))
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

                Spacer(modifier = Modifier.width(16.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = developer.name,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = developer.role,
                        color = Color(0xFFD1D1D6),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = developer.description,
                        color = Color(0xFF8E8E93),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontFamily = MazzardFontFamily
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Links Section
            developer.links.forEach { link ->
                HorizontalDivider(
                    color = Color(0xFF222326),
                    thickness = 1.dp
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
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = MazzardFontFamily
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = link.handle,
                            color = Color(0xFF8E8E93),
                            fontSize = 14.sp,
                            fontFamily = MazzardFontFamily
                        )
                        Icon(
                            imageVector = Icons.Default.NorthEast,
                            contentDescription = "Open ${link.platform}",
                            tint = Color(0xFF8E8E93),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}
