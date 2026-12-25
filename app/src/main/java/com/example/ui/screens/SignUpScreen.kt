package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import com.example.R
import com.example.data.ProfileSyncManager
import com.example.ui.theme.*

private val ScreenBackground = com.example.ui.theme.MaQiDesign.Background
private val FieldBackground = com.example.ui.theme.MaQiDesign.Card
private val FieldBorder = com.example.ui.theme.MaQiDesign.BorderStrong
private val TextMuted = Color(0xFFA1A1AA)
private val TextPlaceholder = Color(0xFF71717A)

@Composable
fun SignUpScreen(
    onNavigateBack: () -> Unit,
    onNavigateToLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val currentThemeColor = LocalThemeColor.current
    val onThemeColor = LocalOnThemeColor.current
    val currentAccentGradient = LocalThemeAccentGradient.current
    val currentGlowColor = LocalThemeGlowColor.current

    var usernameInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var isTermsAccepted by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var unverifiedEmail by remember { mutableStateOf<String?>(null) }
    var isResendingEmail by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ScreenBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ScreenBackground)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // 2. Main Sign Up Layout
                if (unverifiedEmail != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top Bar with Back Button
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 24.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            IconButton(
                                onClick = { onNavigateToLogin() },
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(FieldBackground, CircleShape)
                                    .border(1.dp, FieldBorder, CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .background(currentThemeColor.copy(alpha = 0.15f), CircleShape)
                                .border(1.5.dp, currentThemeColor.copy(alpha = 0.6f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Email,
                                contentDescription = "Verify Email",
                                tint = currentThemeColor,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = "Verify Your Email",
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "We sent a verification link to $unverifiedEmail. Please click the link to activate your account and start streaming.",
                            color = TextMuted,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(28.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .shadow(
                                    elevation = 6.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    spotColor = currentGlowColor,
                                    ambientColor = currentGlowColor
                                )
                                .background(
                                    brush = Brush.horizontalGradient(currentAccentGradient),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    onNavigateToLogin()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Proceed to Log In",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedButton(
                            onClick = {
                                isResendingEmail = true
                                ProfileSyncManager.resendVerificationEmail(
                                    email = unverifiedEmail ?: "",
                                    password = passwordInput.takeIf { it.isNotBlank() },
                                    onSuccess = {
                                        isResendingEmail = false
                                        Toast.makeText(context, "Verification email resent! Please check your inbox.", Toast.LENGTH_SHORT).show()
                                    },
                                    onFailure = { err ->
                                        isResendingEmail = false
                                        Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                    }
                                )
                            },
                            enabled = !isResendingEmail,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, FieldBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = FieldBackground,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            if (isResendingEmail) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Text(
                                    text = "Resend Email",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        TextButton(onClick = { onNavigateToLogin() }) {
                            Text("Back to Login", color = TextMuted, fontSize = 14.sp)
                        }
                    }
                } else {
                    // Top Poster Header using background.png with seamless fade
                    TopPosterHeader(onNavigateBack = onNavigateBack)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Title Headline
                        Text(
                            text = "Create Your",
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "Free Account",
                            color = currentThemeColor,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "Sign up to track and stream your favorite anime.",
                            color = TextMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                            textAlign = TextAlign.Center
                        )

                        // Error Banner
                        AnimatedVisibility(
                            visible = errorMessage != null,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            errorMessage?.let { msg ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF241014)),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Color(0xFFE50914).copy(alpha = 0.5f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Warning,
                                                contentDescription = "Error",
                                                tint = Color(0xFFFF5252),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = msg,
                                                color = Color(0xFFFFCDD2),
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { errorMessage = null },
                                                modifier = Modifier.size(20.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Clear,
                                                    contentDescription = "Dismiss",
                                                    tint = Color(0xFFFFCDD2),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Username Field
                        AuthInputField(
                            value = usernameInput,
                            onValueChange = { usernameInput = it },
                            placeholder = "Username / Nickname",
                            leadingIcon = Icons.Default.Person,
                            accentColor = currentThemeColor,
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                            onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
                            testTag = "signup_username_input"
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Email Field
                        AuthInputField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            placeholder = "Email Address",
                            leadingIcon = Icons.Default.Email,
                            accentColor = currentThemeColor,
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                            onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
                            testTag = "signup_email_input"
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Password Field
                        AuthInputField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            placeholder = "Password (min 8 chars)",
                            leadingIcon = Icons.Default.Lock,
                            accentColor = currentThemeColor,
                            isPassword = true,
                            isPasswordVisible = isPasswordVisible,
                            onPasswordVisibilityToggle = { isPasswordVisible = !isPasswordVisible },
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                            onImeAction = { focusManager.clearFocus() },
                            testTag = "signup_password_input"
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Terms & Conditions Checkbox
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .testTag("terms_checkbox_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .background(
                                        if (isTermsAccepted) currentThemeColor else Color.Transparent,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .border(
                                        width = 1.5.dp,
                                        color = if (isTermsAccepted) currentThemeColor else Color(0xFF8E8E9A),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { isTermsAccepted = !isTermsAccepted },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isTermsAccepted) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Agreed",
                                        tint = onThemeColor,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "I agree to the ",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { isTermsAccepted = !isTermsAccepted }
                                )
                                Text(
                                    text = "Terms & conditions",
                                    color = currentThemeColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        try {
                                            val intent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://maqiii.web.app/terms")
                                            ).apply {
                                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                            }
                                            context.startActivity(intent)
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Could not open Terms & conditions", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Sign Up Action Button
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .shadow(
                                    elevation = 8.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    spotColor = currentGlowColor,
                                    ambientColor = currentGlowColor
                                )
                                .background(
                                    brush = Brush.horizontalGradient(currentAccentGradient),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = !isLoading) {
                                    val email = emailInput.trim()
                                    val password = passwordInput.trim()
                                    val name = usernameInput.trim()

                                    if (email.isBlank() || password.isBlank()) {
                                        Toast.makeText(context, "Please fill in email and password", Toast.LENGTH_SHORT).show()
                                        return@clickable
                                    }
                                    if (password.length < 8) {
                                        Toast.makeText(context, "Password must be at least 8 characters", Toast.LENGTH_SHORT).show()
                                        return@clickable
                                    }
                                    if (!isTermsAccepted) {
                                        Toast.makeText(context, "Please agree to the Terms & conditions", Toast.LENGTH_SHORT).show()
                                        return@clickable
                                    }

                                    isLoading = true
                                    errorMessage = null
                                    focusManager.clearFocus()

                                    ProfileSyncManager.register(
                                        context = context,
                                        email = email,
                                        password = password,
                                        displayName = name.takeIf { it.isNotBlank() },
                                        onVerificationSent = { userEmail ->
                                            isLoading = false
                                            unverifiedEmail = userEmail
                                        },
                                        onFailure = { err ->
                                            isLoading = false
                                            errorMessage = err
                                            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                        }
                                    )
                                }
                                .testTag("submit_signup_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    color = onThemeColor,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Text(
                                    text = "Create Account",
                                    color = onThemeColor,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // "or continue with" Divider
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = Color(0xFF1E1E24),
                                thickness = 1.dp
                            )
                            Text(
                                text = "or continue with",
                                color = TextPlaceholder,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = Color(0xFF1E1E24),
                                thickness = 1.dp
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Google Sign-In Button - Full Width & Prominent
                        Button(
                            onClick = {
                                isLoading = true
                                ProfileSyncManager.loginWithGoogle(
                                    context = context,
                                    coroutineScope = coroutineScope,
                                    onSuccess = {
                                        isLoading = false
                                        Toast.makeText(context, "Signed in with Google", Toast.LENGTH_SHORT).show()
                                        onNavigateBack()
                                    },
                                    onFailure = { err ->
                                        isLoading = false
                                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                    }
                                )
                            },
                            enabled = !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("google_signup_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF1F1F1F)
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.google_sign_in),
                                    contentDescription = "Google",
                                    modifier = Modifier.size(24.dp),
                                    contentScale = ContentScale.Fit
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Continue with Google",
                                    color = Color(0xFF1F1F1F),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Bottom Switcher to Login
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 16.dp)
                        ) {
                            Text(
                                text = "Already have an account? ",
                                color = TextMuted,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Log in",
                                color = currentThemeColor,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable {
                                        errorMessage = null
                                        focusManager.clearFocus()
                                        onNavigateToLogin()
                                    }
                                    .padding(4.dp)
                                    .testTag("navigate_to_login_button")
                            )
                        }
                    }
                }
            }
        }
    }
}
