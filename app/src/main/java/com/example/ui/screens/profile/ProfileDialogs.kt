package com.example.ui.screens.profile

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.local.ContinueWatchingEntity
import com.example.data.ProfileSyncManager
import com.example.ui.components.AnimeAvatar
import com.example.ui.components.VisualUserGuideContent
import com.example.ui.theme.hapticClickable
import com.example.ui.theme.AppThemeConfig
import com.example.ui.theme.MaQiDesign
import com.example.ui.theme.MazzardFontFamily

private val SurfaceColor = MaQiDesign.Surface
private val CardBorderColor = MaQiDesign.Border
private val PureBlackColor = MaQiDesign.Background
private val AccentBrandRed = Color(0xFFE50914)
private val WhiteColor = Color(0xFFFFFFFF)
private val SecondaryTextColor = Color(0xFFA1A1AA)

@Composable
fun ProfileUserGuideDialog(
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.85f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF0D0E15))
                .border(1.dp, Color(0xFF262938), RoundedCornerShape(20.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp)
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
                    text = "User Guide",
                    color = WhiteColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    modifier = Modifier.weight(1f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(CardBorderColor)
            )
            Box(modifier = Modifier.fillMaxSize()) {
                VisualUserGuideContent(
                    isEmbeddedInScrollable = false,
                    onClose = onDismiss,
                    onNavigateToThemes = onDismiss
                )
            }
        }
    }
}

@Composable
fun ProfileEditDialog(
    context: Context,
    initialName: String,
    initialBio: String,
    initialColor: String,
    animeAvatars: List<AnimeAvatar>,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    var tempName by remember { mutableStateOf(initialName) }
    var tempBio by remember { mutableStateOf(initialBio) }
    var tempColor by remember { mutableStateOf(initialColor) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(24.dp),
            color = SurfaceColor,
            border = BorderStroke(1.dp, CardBorderColor)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Change Avatar & Profile",
                        color = WhiteColor,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = SecondaryTextColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Display Name input
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "DISPLAY NAME",
                        color = SecondaryTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TextField(
                        value = tempName,
                        onValueChange = { tempName = it },
                        placeholder = { Text("Enter display name", color = SecondaryTextColor) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = PureBlackColor,
                            unfocusedContainerColor = PureBlackColor,
                            focusedIndicatorColor = AccentBrandRed,
                            unfocusedIndicatorColor = CardBorderColor,
                            focusedTextColor = WhiteColor,
                            unfocusedTextColor = WhiteColor
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("edit_name_input")
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Choose Anime Avatar section
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "CHOOSE AVATAR",
                        color = SecondaryTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(animeAvatars) { avatar ->
                            val isSelected = tempColor.equals(avatar.id, ignoreCase = true) || tempColor.equals(avatar.colorHex, ignoreCase = true)
                            val avatarThemeColor = remember(avatar) {
                                try { Color(android.graphics.Color.parseColor(avatar.colorHex)) } catch (e: Exception) { Color(0xFFE50914) }
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .hapticClickable { tempColor = avatar.id }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .background(
                                            color = avatarThemeColor.copy(alpha = 0.2f),
                                            shape = CircleShape
                                        )
                                        .border(
                                            width = if (isSelected) 2.5.dp else 1.dp,
                                            color = if (isSelected) avatarThemeColor else Color(0xFF333333),
                                            shape = CircleShape
                                        )
                                        .clip(CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = avatar.imageUrl,
                                        contentDescription = avatar.name,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.35f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = WhiteColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = avatar.name.split(" ").first(),
                                    color = if (isSelected) WhiteColor else SecondaryTextColor,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CardBorderColor),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = WhiteColor)
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            ProfileSyncManager.saveProfile(
                                context = context,
                                displayName = tempName,
                                bioStatus = tempBio,
                                avatarThemeColor = tempColor,
                                onSuccess = {
                                    Toast.makeText(context, "Profile Saved!", Toast.LENGTH_SHORT).show()
                                    onSuccess()
                                },
                                onFailure = {
                                    onDismiss()
                                }
                            )
                        },
                        modifier = Modifier.weight(1f).height(46.dp).testTag("save_profile_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBrandRed, contentColor = WhiteColor)
                    ) {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileLogoutDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(Color(0xFFEF4444).copy(alpha = 0.15f), shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ExitToApp,
                        contentDescription = "Sign Out",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "Sign Out",
                    color = WhiteColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }
        },
        containerColor = SurfaceColor,
        shape = MaQiDesign.DialogShape,
        textContentColor = SecondaryTextColor,
        text = {
            Text(
                text = "Sign out of your account?",
                color = SecondaryTextColor,
                fontSize = 14.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = WhiteColor),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("confirm_logout_button")
            ) {
                Text("Sign Out", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SecondaryTextColor)
            }
        }
    )
}

@Composable
fun ProfileResetDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Reset All Data",
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        },
        containerColor = SurfaceColor,
        shape = MaQiDesign.DialogShape,
        textContentColor = SecondaryTextColor,
        text = {
            Text(
                text = "Reset all app settings, watchlist, and history?",
                color = SecondaryTextColor
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_reset_button")
            ) {
                Text("Reset", color = AccentBrandRed, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SecondaryTextColor)
            }
        }
    )
}

@Composable
fun ProfileDeleteAccountDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(Color(0xFFEF4444).copy(alpha = 0.15f), shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = "Delete Account",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "Delete Account",
                    color = WhiteColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }
        },
        containerColor = SurfaceColor,
        shape = MaQiDesign.DialogShape,
        textContentColor = SecondaryTextColor,
        text = {
            Text(
                text = "Permanently delete account and all saved data?",
                color = SecondaryTextColor,
                fontSize = 14.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = WhiteColor),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("confirm_delete_account_button")
            ) {
                Text("Delete", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SecondaryTextColor)
            }
        }
    )
}

@Composable
fun DeleteHistoryItemDialog(
    item: ContinueWatchingEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(Color(0xFFEF4444).copy(alpha = 0.15f), shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Item",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "Remove Item",
                    color = WhiteColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }
        },
        containerColor = SurfaceColor,
        shape = MaQiDesign.DialogShape,
        textContentColor = SecondaryTextColor,
        text = {
            Text(
                text = "Remove '${item.title}' from history?",
                color = SecondaryTextColor,
                fontSize = 14.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = WhiteColor),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("confirm_delete_history_item_button")
            ) {
                Text("Remove", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SecondaryTextColor)
            }
        }
    )
}
