package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LightGreyText
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite

@Composable
fun MaQiLogo(
    modifier: Modifier = Modifier,
    showEmblem: Boolean = false,
    showWordmark: Boolean = true
) {
    val themeColor = LocalThemeColor.current

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showEmblem) {
            Image(
                painter = painterResource(id = R.drawable.maqi_icon_mark),
                contentDescription = "MaQi Icon Mark",
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
        }

        if (showWordmark) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Ma",
                    fontFamily = MazzardFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 22.sp,
                    color = PureWhite,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = "Qi",
                    fontFamily = MazzardFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 22.sp,
                    color = themeColor,
                    letterSpacing = (-0.5).sp
                )
            }
        }
    }
}

/**
 * Official MaQi Main Logo component using the high-resolution transparent asset.
 */
@Composable
fun MaQiMainLogo(
    modifier: Modifier = Modifier,
    contentDescription: String = "MaQi Logo"
) {
    Image(
        painter = painterResource(id = R.drawable.maqi_main_logo),
        contentDescription = contentDescription,
        modifier = modifier
    )
}

/**
 * Official MaQi Icon Mark (Emblem) component using the transparent monogram asset.
 */
@Composable
fun MaQiIconMark(
    modifier: Modifier = Modifier,
    contentDescription: String = "MaQi Icon Mark"
) {
    Image(
        painter = painterResource(id = R.drawable.maqi_icon_mark),
        contentDescription = contentDescription,
        modifier = modifier
    )
}

// Backward compatibility alias for any existing callers
@Composable
fun AniVortexLogo(modifier: Modifier = Modifier) {
    MaQiLogo(modifier = modifier, showEmblem = true, showWordmark = false)
}

@Composable
fun TypewriterPlaceholder(
    placeholders: List<String>,
    onTextChange: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (placeholders.isEmpty()) return
    var textToDisplay by remember { mutableStateOf("") }
    
    LaunchedEffect(placeholders) {
        var placeholderIndex = 0
        while (true) {
            val currentPlaceholder = placeholders[placeholderIndex]
            onTextChange(currentPlaceholder)
            
            // Type on
            for (i in 0..currentPlaceholder.length) {
                textToDisplay = currentPlaceholder.substring(0, i)
                kotlinx.coroutines.delay(90) // typing speed
            }
            
            kotlinx.coroutines.delay(2200) // wait while fully typed
            
            // Type off (backspace)
            for (i in currentPlaceholder.length downTo 0) {
                textToDisplay = currentPlaceholder.substring(0, i)
                kotlinx.coroutines.delay(45) // backspace speed
            }
            
            kotlinx.coroutines.delay(400) // brief pause before next word
            
            placeholderIndex = (placeholderIndex + 1) % placeholders.size
        }
    }
    
    Text(
        text = textToDisplay,
        fontFamily = MazzardFontFamily,
        color = LightGreyText.copy(alpha = 0.8f),
        fontSize = 13.5.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

