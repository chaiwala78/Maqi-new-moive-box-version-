package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.castle.ContentSourceMode
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily

/**
 * Compact 1-tap provider switcher mounted on Home and Anime screens so users can
 * immediately see which endpoint catalog is active and switch between Auto (Backup),
 * MovieBox, and Castle without opening Profile settings.
 */
@Composable
fun ContentSourceQuickBar(
    currentMode: ContentSourceMode,
    onSelectMode: (ContentSourceMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val themeColor = LocalThemeColor.current
    val castleGold = Color(0xFFFFB74D)
    val autoCyan = Color(0xFF4DD0E1)

    val activeAccent by animateColorAsState(
        targetValue = when (currentMode) {
            ContentSourceMode.CASTLE -> castleGold
            ContentSourceMode.AUTO -> autoCyan
            ContentSourceMode.MOVIEBOX -> themeColor
        },
        animationSpec = spring(stiffness = 500f),
        label = "source_bar_accent"
    )

    val statusText = when (currentMode) {
        ContentSourceMode.CASTLE -> "Castle Only"
        ContentSourceMode.AUTO -> "Auto Backup"
        ContentSourceMode.MOVIEBOX -> "MovieBox Only"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            listOf(
                ContentSourceMode.AUTO to "Auto",
                ContentSourceMode.MOVIEBOX to "MovieBox",
                ContentSourceMode.CASTLE to "Castle"
            ).forEach { (mode, shortLabel) ->
                val selected = currentMode == mode
                val pillColor = when (mode) {
                    ContentSourceMode.CASTLE -> castleGold
                    ContentSourceMode.AUTO -> autoCyan
                    ContentSourceMode.MOVIEBOX -> themeColor
                }
                val bgColor by animateColorAsState(
                    targetValue = if (selected) pillColor.copy(alpha = 0.18f) else Color(0xFF141418),
                    animationSpec = spring(stiffness = 500f),
                    label = "pill_bg_${mode.id}"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (selected) pillColor.copy(alpha = 0.72f) else Color(0xFF26262E),
                    animationSpec = spring(stiffness = 500f),
                    label = "pill_border_${mode.id}"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) pillColor else Color(0xFFA0A0AC),
                    animationSpec = spring(stiffness = 500f),
                    label = "pill_text_${mode.id}"
                )

                // 48.dp touch target height wrapping a compact 28.dp visual chip
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true, color = pillColor.copy(alpha = 0.25f)),
                            onClick = { onSelectMode(mode) }
                        )
                        .padding(horizontal = 3.dp)
                        .testTag("source_pill_${mode.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = bgColor,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, borderColor)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(pillColor)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                text = shortLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MazzardFontFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp,
                                    color = textColor
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(activeAccent)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MazzardFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.5.sp,
                    color = activeAccent.copy(alpha = 0.92f)
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
