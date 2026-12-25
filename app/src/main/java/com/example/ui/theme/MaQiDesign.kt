package com.example.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Single source of truth for MaQi's OLED neutral surface palette, shapes, and hairline borders.
 * Rule:
 * - Matte neutral dark surfaces (`Card` / `CardElevated`) for all content cards and settings rows.
 * - Elevated neutral surface (`Surface`) + subtle border + unified drag handle for all sheets & dialogs.
 * - Dynamic accent (`LocalThemeColor.current`) for primary actions, active states, and highlights.
 */
object MaQiDesign {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF0E0E12)
    val Card = Color(0xFF121216)
    val CardElevated = Color(0xFF1A1A20)

    val Border = Color(0x14FFFFFF)       // 8% white hairline
    val BorderStrong = Color(0x24FFFFFF) // 14% white hairline
    val DragHandle = Color(0x3DFFFFFF)   // 24% white pill handle
    val Scrim = Color(0xB8000000)        // 72% black scrim

    val Danger = Color(0xFFEF4444)
    val Success = Color(0xFF00E676)

    val DialogShape: RoundedCornerShape = RoundedCornerShape(22.dp)
    val SheetShape: RoundedCornerShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val CardShape: RoundedCornerShape = RoundedCornerShape(16.dp)
    val ButtonShape: RoundedCornerShape = RoundedCornerShape(14.dp)
    val ControlShape: RoundedCornerShape = RoundedCornerShape(12.dp)
}

/**
 * Material 3 shape scale mapped directly to MaQiDesign so fallback M3 components stay consistent.
 */
val MaQiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

/**
 * Unified top drag handle for every ModalBottomSheet in MaQi.
 */
@Composable
fun MaQiSheetDragHandle(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(MaQiDesign.DragHandle)
        )
    }
}

/**
 * Clean matte dark card surface with consistent hairline border — no visual clutter.
 */
fun Modifier.maqiMatteCard(
    shape: Shape = MaQiDesign.CardShape,
    backgroundColor: Color = MaQiDesign.Card,
    borderColor: Color = MaQiDesign.Border,
    borderWidth: Dp = 0.8.dp
): Modifier = this
    .clip(shape)
    .background(backgroundColor)
    .border(borderWidth, borderColor, shape)
