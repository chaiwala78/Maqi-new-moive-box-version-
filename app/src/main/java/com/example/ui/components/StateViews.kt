package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ErrorType
import com.example.data.model.UiState
import com.example.ui.theme.*

/**
 * Universal Global Error View with rich visual feedback and 1-tap Retry functionality.
 */
@Composable
fun GlobalErrorView(
    title: String = "Something Went Wrong",
    message: String = "We encountered an issue while loading data. Please check your internet connection and try again.",
    isOffline: Boolean = false,
    errorType: ErrorType = ErrorType.NETWORK,
    onRetry: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()
    val brandRed = MaterialTheme.colorScheme.primary
    var isRetrying by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "error_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val icon: ImageVector = when {
        isOffline -> Icons.Rounded.WifiOff
        errorType == ErrorType.NETWORK -> Icons.Rounded.CloudOff
        errorType == ErrorType.SERVER -> Icons.Default.Dns
        else -> Icons.Rounded.ErrorOutline
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF14141E))
                .border(1.dp, Color(0xFF28283C), RoundedCornerShape(24.dp))
                .padding(28.dp)
                .testTag("global_error_card")
        ) {
            // Glowing Error Icon Indicator
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                (if (isOffline) Color(0xFFF59E0B) else brandRed).copy(alpha = pulseAlpha),
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .background(Color(0xFF201B24), CircleShape)
                        .border(
                            1.5.dp,
                            if (isOffline) Color(0xFFF59E0B).copy(alpha = 0.7f) else brandRed.copy(alpha = 0.7f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = "Error icon",
                        tint = if (isOffline) Color(0xFFF59E0B) else brandRed,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Error Status Tag
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isOffline) Color(0xFF3B2D14) else Color(0xFF34171A),
                border = BorderStroke(
                    1.dp,
                    if (isOffline) Color(0xFF78561C) else Color(0xFF6B2228)
                )
            ) {
                Text(
                    text = if (isOffline) "OFFLINE MODE" else if (errorType == ErrorType.SERVER) "SERVER BUSY" else "CONNECTION FAILED",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isOffline) Color(0xFFFBBF24) else Color(0xFFF87171),
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Title
            Text(
                text = title,
                fontFamily = MazzardFontFamily,
                color = PureWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Description (always sanitized so raw Java/HTTP errors never leak to UI)
            val displayMessage = remember(message) {
                AppErrorFormatter.sanitizeMessage(message, "content")
            }
            Text(
                text = displayMessage,
                color = LightGreyText,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Primary Action: Retry Button
            Button(
                onClick = {
                    triggerHaptic()
                    isRetrying = true
                    onRetry()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = brandRed,
                    contentColor = LocalOnThemeColor.current
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("retry_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Retry",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Try Again",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Optional Secondary Action Button
            if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        triggerHaptic()
                        onSecondaryAction()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFF333346)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = PureWhite
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = secondaryActionLabel,
                        fontSize = 13.sp,
                        color = LightGreyText,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

/**
 * Universal Global Empty State View with custom icon/Lottie and action CTA.
 */
@Composable
fun GlobalEmptyStateView(
    title: String,
    message: String,
    icon: ImageVector = Icons.Default.SearchOff,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val triggerHaptic = rememberHapticFeedback()
    val brandRed = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .testTag("global_empty_state")
        ) {
            // Circle Icon Container
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .background(Color(0xFF191924), CircleShape)
                    .border(1.dp, Color(0xFF2E2E40), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "Empty State",
                    tint = LightGreyText,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = title,
                fontFamily = MazzardFontFamily,
                color = PureWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = message,
                color = LightGreyText,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            if (!actionLabel.isNullOrBlank() && onActionClick != null) {
                Spacer(modifier = Modifier.height(22.dp))
                Button(
                    onClick = {
                        triggerHaptic()
                        onActionClick()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = brandRed,
                        contentColor = LocalOnThemeColor.current
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Universal State Container that automatically switches between Loading, Error, Empty, and Success states.
 */
@Composable
fun <T> StateContainer(
    state: UiState<T>,
    loadingContent: @Composable () -> Unit,
    emptyContent: @Composable (UiState.Empty) -> Unit = { empty ->
        GlobalEmptyStateView(
            title = empty.title,
            message = empty.message,
            actionLabel = empty.actionLabel
        )
    },
    errorContent: @Composable (UiState.Error) -> Unit = { error ->
        GlobalErrorView(
            message = error.message,
            isOffline = error.isOffline,
            errorType = error.errorType,
            onRetry = {}
        )
    },
    content: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = state,
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(150))
        },
        label = "state_container"
    ) { targetState ->
        when (targetState) {
            is UiState.Idle, is UiState.Loading -> loadingContent()
            is UiState.Empty -> emptyContent(targetState)
            is UiState.Error -> errorContent(targetState)
            is UiState.Success -> content(targetState.data)
        }
    }
}

/**
 * Floating Global Error Banner that slides in when background tasks fail.
 */
@Composable
fun GlobalErrorBanner(
    errorMessage: String?,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !errorMessage.isNullOrBlank(),
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier
    ) {
        if (errorMessage != null) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2D1215)),
                border = BorderStroke(1.dp, Color(0xFF5A1E24)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .shadow(12.dp, RoundedCornerShape(14.dp))
                    .testTag("global_error_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Warning",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    val friendlyBannerText = remember(errorMessage) {
                        AppErrorFormatter.sanitizeMessage(errorMessage, "request")
                    }
                    Text(
                        text = friendlyBannerText,
                        color = Color(0xFFFCA5A5),
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 2
                    )

                    if (onRetry != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Retry",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .background(Color(0xFFE50914), RoundedCornerShape(8.dp))
                                .minimumInteractiveComponentSize()
                                .clickable { onRetry() }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
