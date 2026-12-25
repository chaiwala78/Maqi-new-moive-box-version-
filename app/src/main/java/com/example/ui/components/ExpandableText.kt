package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppThemeConfig
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.rememberHapticFeedback

/**
 * Clean, lightweight expandable text block with real overflow detection,
 * subtle bottom fade when collapsed, and smooth spring height animation.
 */
@Composable
fun ExpandableText(
    text: String,
    modifier: Modifier = Modifier,
    collapsedMaxLines: Int = 3,
    textColor: Color = Color(0xFFD0D0D6),
    toggleColor: Color = LocalThemeColor.current,
    fadeColor: Color = Color(0xFF09090D),
    fontSize: TextUnit = 13.5.sp,
    lineHeight: TextUnit = 20.sp,
    fontFamily: FontFamily = MazzardFontFamily,
    expandLabel: String = "Show More ▾",
    collapseLabel: String = "Show Less ▴"
) {
    val triggerHaptic = rememberHapticFeedback()
    var isExpanded by remember(text) { mutableStateOf(false) }
    var hasOverflow by remember(text) { mutableStateOf(false) }

    val animSpeed = AppThemeConfig.animSpeedState.value
    val sizeSpec = remember(animSpeed) {
        if (animSpeed == "off") {
            tween<androidx.compose.ui.unit.IntSize>(durationMillis = 0)
        } else {
            spring<androidx.compose.ui.unit.IntSize>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = sizeSpec)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    enabled = hasOverflow || isExpanded,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    triggerHaptic()
                    isExpanded = !isExpanded
                }
        ) {
            Text(
                text = text,
                color = textColor,
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontFamily = fontFamily,
                maxLines = if (isExpanded) Int.MAX_VALUE else collapsedMaxLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!isExpanded) {
                        hasOverflow = result.hasVisualOverflow
                    }
                }
            )

            if (!isExpanded && hasOverflow && fadeColor != Color.Transparent) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, fadeColor.copy(alpha = 0.88f))
                            )
                        )
                )
            }
        }

        if (hasOverflow || isExpanded) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = if (isExpanded) collapseLabel else expandLabel,
                color = toggleColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = fontFamily,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        triggerHaptic()
                        isExpanded = !isExpanded
                    }
                    .padding(vertical = 2.dp)
            )
        }
    }
}
