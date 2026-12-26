package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.R
import com.example.ui.theme.bouncyClickable

data class CharacterTheme(
    val id: String,
    val name: String,
    val description: String,
    val colors: List<Color>,
    val imageUrl: String = ""
)

data class AnimeAvatar(
    val id: String,
    val name: String,
    val imageUrl: Any,
    val colorHex: String
)

val animeAvatars = listOf(
    AnimeAvatar("anya", "Anya Forger", R.drawable.anya, "#FFC0CB"),
    AnimeAvatar("sakuna", "Sukuna", R.drawable.sakuna, "#8B0000"),
    AnimeAvatar("luffy", "Monkey D. Luffy", R.drawable.luffy, "#E50914"),
    AnimeAvatar("mitsuri", "Mitsuri Kanroji", R.drawable.mitsuri, "#FF69B4"),
    AnimeAvatar("gojo", "Gojo Satoru", R.drawable.gojo, "#1E90FF"),
    AnimeAvatar("denji", "Denji", R.drawable.denji, "#FFA500"),
    AnimeAvatar("makima", "Makima", R.drawable.makima, "#CD5C5C"),
    AnimeAvatar("toji", "Toji Fushiguro", R.drawable.toji, "#4F4F4F"),
    AnimeAvatar("naruto", "Naruto Uzumaki", R.drawable.naruto, "#FF4500")
)

fun getAvatarForString(input: String): AnimeAvatar {
    return animeAvatars.find { 
        it.id.equals(input, ignoreCase = true) || it.colorHex.equals(input, ignoreCase = true) 
    } ?: animeAvatars.last()
}

@Composable
fun ProfileRowWithIconAndText(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    iconTint: Color = Color(0xFFA1A2AA),
    onClick: () -> Unit,
    showChevron: Boolean = true,
    rightContent: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .minimumInteractiveComponentSize()
            .bouncyClickable(pressedScale = 0.97f) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = Color(0xFFA1A2AA),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal
                )
            }
        }
        if (rightContent != null) {
            rightContent()
        } else if (showChevron) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0xFF6B6B7A),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
