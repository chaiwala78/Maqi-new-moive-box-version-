package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AppShareConfig
import com.example.ui.theme.MaQiDesign
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite

private val TelegramBlue = Color(0xFF2AABEE)
private val TelegramBadgeBg = Color(0xFF102A3A)

object CommunityJoinPromptPrefs {
    private const val PREFS_NAME = "maqi_community_prompt_prefs"
    private const val KEY_SHOWN_ONCE = "community_prompt_done_once"

    fun shouldShow(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return !prefs.getBoolean(KEY_SHOWN_ONCE, false)
    }

    fun markJoined(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOWN_ONCE, true)
            .apply()
    }

    fun markMaybeLater(context: Context) {
        // Strictly one-time on fresh install — never nag the user again.
        markJoined(context)
    }
}

@Composable
fun CommunityJoinDialog(
    onJoinClick: () -> Unit,
    onAlreadyMemberClick: () -> Unit,
    onMaybeLaterClick: () -> Unit
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onMaybeLaterClick,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaQiDesign.Surface)
                    .border(0.8.dp, MaQiDesign.BorderStrong, RoundedCornerShape(24.dp))
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top circular Telegram badge
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(TelegramBadgeBg)
                        .border(0.8.dp, TelegramBlue.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    TelegramPlaneIcon(
                        color = TelegramBlue,
                        size = 28.dp
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Join the MaQi\ncommunity",
                    color = PureWhite,
                    fontSize = 23.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Get release updates, request titles, and reach support directly on Telegram.",
                    color = Color(0xFF9E9EA8),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontFamily = MazzardFontFamily,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                // 3-item highlights container
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaQiDesign.CardShape)
                        .background(MaQiDesign.CardElevated)
                        .border(0.8.dp, MaQiDesign.Border, MaQiDesign.CardShape)
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CommunityPerkRow(
                        text = "New movie, series, and anime updates",
                        icon = { ClapperIcon(color = TelegramBlue, size = 18.dp) }
                    )
                    CommunityPerkRow(
                        text = "Request titles you want added",
                        icon = { ChatPlusIcon(color = TelegramBlue, size = 18.dp) }
                    )
                    CommunityPerkRow(
                        text = "Direct support and community feedback",
                        icon = { HeadsetIcon(color = TelegramBlue, size = 18.dp) }
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Primary Telegram CTA
                Button(
                    onClick = {
                        runCatching {
                            val url = AppShareConfig.telegramUrl.ifBlank { "https://t.me/maqi_anime" }
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                        onJoinClick()
                    },
                    shape = MaQiDesign.ButtonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TelegramBlue,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    TelegramPlaneIcon(color = PureWhite, size = 18.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Join Telegram Channel",
                        fontFamily = MazzardFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Secondary outlined action
                OutlinedButton(
                    onClick = onAlreadyMemberClick,
                    shape = MaQiDesign.ButtonShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaQiDesign.Card,
                        contentColor = PureWhite
                    ),
                    border = androidx.compose.foundation.BorderStroke(0.9.dp, MaQiDesign.BorderStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = "I'm already a member",
                        fontFamily = MazzardFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Maybe later",
                    color = Color(0xFFB5B5BE),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = MazzardFontFamily,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onMaybeLaterClick() }
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun CommunityPerkRow(
    text: String,
    icon: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier.size(22.dp),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
        Text(
            text = text,
            color = PureWhite.copy(alpha = 0.92f),
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = MazzardFontFamily
        )
    }
}

@Composable
private fun TelegramPlaneIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.92f, h * 0.16f)
            lineTo(w * 0.08f, h * 0.49f)
            lineTo(w * 0.36f, h * 0.60f)
            lineTo(w * 0.78f, h * 0.30f)
            lineTo(w * 0.47f, h * 0.64f)
            lineTo(w * 0.45f, h * 0.87f)
            lineTo(w * 0.59f, h * 0.73f)
            lineTo(w * 0.79f, h * 0.88f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
private fun ClapperIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.10f, h * 0.24f),
            size = Size(w * 0.80f, h * 0.62f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
            style = stroke
        )
        drawLine(color = color, start = Offset(w * 0.10f, h * 0.44f), end = Offset(w * 0.90f, h * 0.44f), strokeWidth = w * 0.09f)
        drawLine(color = color, start = Offset(w * 0.30f, h * 0.24f), end = Offset(w * 0.40f, h * 0.44f), strokeWidth = w * 0.09f)
        drawLine(color = color, start = Offset(w * 0.58f, h * 0.24f), end = Offset(w * 0.68f, h * 0.44f), strokeWidth = w * 0.09f)
    }
}

@Composable
private fun ChatPlusIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.09f
        val bubble = Path().apply {
            moveTo(w * 0.16f, h * 0.18f)
            lineTo(w * 0.84f, h * 0.18f)
            lineTo(w * 0.84f, h * 0.68f)
            lineTo(w * 0.42f, h * 0.68f)
            lineTo(w * 0.22f, h * 0.86f)
            lineTo(w * 0.22f, h * 0.68f)
            lineTo(w * 0.16f, h * 0.68f)
            close()
        }
        drawPath(path = bubble, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color = color, start = Offset(w * 0.50f, h * 0.31f), end = Offset(w * 0.50f, h * 0.55f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.38f, h * 0.43f), end = Offset(w * 0.62f, h * 0.43f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
private fun HeadsetIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.09f
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.16f, h * 0.16f),
            size = Size(w * 0.68f, h * 0.64f),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.12f, h * 0.48f),
            size = Size(w * 0.16f, h * 0.28f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.72f, h * 0.48f),
            size = Size(w * 0.16f, h * 0.28f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = Offset(w * 0.40f, h * 0.56f),
            size = Size(w * 0.40f, h * 0.30f),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
    }
}
