package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ProfileSyncManager
import com.example.ui.theme.*

private val ScreenBackground = com.example.ui.theme.MaQiDesign.Background
private val FieldBackground = com.example.ui.theme.MaQiDesign.Card
private val FieldBorder = com.example.ui.theme.MaQiDesign.BorderStrong
private val TextMuted = Color(0xFFA0A0AB)
private val TextPlaceholder = Color(0xFF6E6E7A)
private val AccentRed = Color(0xFFFF2E3D)

@Composable
fun GoogleGIcon(modifier: Modifier = Modifier.size(24.dp)) {
    Image(
        painter = painterResource(id = R.drawable.google_sign_in),
        contentDescription = "Google",
        modifier = modifier,
        contentScale = ContentScale.Fit
    )
}


@Composable
fun AuthInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: ImageVector,
    accentColor: Color,
    isPassword: Boolean = false,
    isPasswordVisible: Boolean = false,
    onPasswordVisibilityToggle: (() -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    testTag: String = ""
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(FieldBackground, RoundedCornerShape(14.dp))
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused) accentColor else FieldBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = placeholder,
                tint = accentColor,
                modifier = Modifier.size(20.dp)
            )

            Spacer(modifier = Modifier.width(14.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = TextPlaceholder,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal
                    )
                }

                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    visualTransformation = if (isPassword && !isPasswordVisible) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = imeAction
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { onImeAction() },
                        onDone = { onImeAction() }
                    ),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .testTag(testTag)
                )
            }

            if (isPassword && onPasswordVisibilityToggle != null) {
                IconButton(
                    onClick = onPasswordVisibilityToggle,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = if (isPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = "Toggle Password Visibility",
                        tint = Color(0xFF8E8E9A),
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else if (value.isNotEmpty()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear",
                        tint = Color(0xFF8E8E9A),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TopPosterHeader(
    onNavigateBack: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
    ) {
        // High quality background poster image showing Naruto, Witcher, Squid Game, Luffy
        AsyncImage(
            model = R.drawable.login_background,
            contentDescription = "Anime & Movie Posters Background",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Smooth cinematic gradient overlay fading into dark canvas
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.30f),
                        0.30f to Color.Transparent,
                        0.60f to Color.Black.copy(alpha = 0.50f),
                        0.82f to Color.Black.copy(alpha = 0.85f),
                        1.0f to ScreenBackground
                    )
                )
        )

        // Floating Back Navigation Button with sleek badge
        IconButton(
            onClick = onNavigateBack,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp)
                .size(40.dp)
                .background(Color.Black.copy(alpha = 0.40f), CircleShape)
                .testTag("auth_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun LoginScreen(
    onNavigateBack: () -> Unit,
    onNavigateToSignUp: () -> Unit,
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

    var emailOrPhoneInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var unverifiedEmail by remember { mutableStateOf<String?>(null) }
    var isResendingEmail by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ScreenBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(ScreenBackground)
        ) {
            val minHeight = maxHeight

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = minHeight),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (unverifiedEmail != null) {
                        // Email Verification Screen (Clean screen without top poster)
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
                                    onClick = { unverifiedEmail = null },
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
                                text = "We sent a verification link to $unverifiedEmail. Please check your inbox and verify your email to start streaming.",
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
                                        emailOrPhoneInput = unverifiedEmail ?: ""
                                        unverifiedEmail = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Log In",
                                    color = onThemeColor,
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
                                    .testTag("resend_verification_email_button")
                            ) {
                                if (isResendingEmail) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Text(
                                        text = "Resend Verification Email",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            TextButton(onClick = { unverifiedEmail = null }) {
                                Text("Back to Login", color = TextMuted, fontSize = 14.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    } else {
                        // Top Container: Header Poster + All Form Controls
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            TopPosterHeader(onNavigateBack = onNavigateBack)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                // Title Headline following dynamic theme
                                Text(
                                    text = "Your Next",
                                    color = Color.White,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily,
                                    textAlign = TextAlign.Center
                                )

                                Text(
                                    text = "Obsession Awaits",
                                    color = currentThemeColor,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily,
                                    textAlign = TextAlign.Center
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = "Sign in and start streaming instantly.",
                                    color = TextMuted,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Normal,
                                    textAlign = TextAlign.Center
                                )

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

                                Spacer(modifier = Modifier.height(18.dp))

                                // Email or Phone field
                                AuthInputField(
                                    value = emailOrPhoneInput,
                                    onValueChange = { emailOrPhoneInput = it },
                                    placeholder = "Email or Phone",
                                    leadingIcon = Icons.Default.Person,
                                    accentColor = currentThemeColor,
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next,
                                    onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
                                    testTag = "login_email_input"
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                // Password field
                                AuthInputField(
                                    value = passwordInput,
                                    onValueChange = { passwordInput = it },
                                    placeholder = "Password",
                                    leadingIcon = Icons.Default.Lock,
                                    accentColor = currentThemeColor,
                                    isPassword = true,
                                    isPasswordVisible = isPasswordVisible,
                                    onPasswordVisibilityToggle = { isPasswordVisible = !isPasswordVisible },
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done,
                                    onImeAction = { focusManager.clearFocus() },
                                    testTag = "login_password_input"
                                )

                                // Forgot Password Link
                                Spacer(modifier = Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Text(
                                        text = "Forgot Password?",
                                        color = if (isLoading) currentThemeColor.copy(alpha = 0.5f) else currentThemeColor,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clickable(enabled = !isLoading) {
                                                val targetEmail = emailOrPhoneInput.trim()
                                                if (targetEmail.isBlank()) {
                                                    Toast.makeText(context, "Please enter your email above to reset password", Toast.LENGTH_SHORT).show()
                                                } else if (!android.util.Patterns.EMAIL_ADDRESS.matcher(targetEmail).matches()) {
                                                    errorMessage = "Please enter a valid email address to reset your password."
                                                    Toast.makeText(context, "Please enter a valid email address", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    isLoading = true
                                                    errorMessage = null
                                                    focusManager.clearFocus()
                                                    ProfileSyncManager.sendPasswordReset(
                                                        email = targetEmail,
                                                        onSuccess = {
                                                            isLoading = false
                                                            Toast.makeText(
                                                                context,
                                                                "Password reset email sent to $targetEmail. Check your inbox.",
                                                                Toast.LENGTH_LONG
                                                            ).show()
                                                        },
                                                        onFailure = { err ->
                                                            isLoading = false
                                                            errorMessage = err
                                                            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                                        }
                                                    )
                                                }
                                            }
                                            .padding(vertical = 2.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Login Button matching dynamic app theme
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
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
                                        .clickable(enabled = !isLoading) {
                                            val email = emailOrPhoneInput.trim()
                                            val password = passwordInput.trim()

                                            if (email.isBlank() || password.isBlank()) {
                                                Toast.makeText(context, "Please fill in all fields", Toast.LENGTH_SHORT).show()
                                                return@clickable
                                            }
                                            if (password.length < 6) {
                                                Toast.makeText(context, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show()
                                                return@clickable
                                            }

                                            isLoading = true
                                            errorMessage = null
                                            focusManager.clearFocus()

                                            ProfileSyncManager.login(
                                                context = context,
                                                email = email,
                                                password = password,
                                                onSuccess = {
                                                    isLoading = false
                                                    Toast.makeText(context, "Welcome back!", Toast.LENGTH_SHORT).show()
                                                    onNavigateBack()
                                                },
                                                onUnverifiedEmail = { userEmail ->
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
                                        .testTag("submit_login_button"),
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
                                            text = "Login",
                                            color = onThemeColor,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(18.dp))

                                // "or continue with" Divider
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    HorizontalDivider(
                                        modifier = Modifier.weight(1f),
                                        color = Color(0xFF1E1E26),
                                        thickness = 1.dp
                                    )
                                    Text(
                                        text = "or continue with",
                                        color = TextPlaceholder,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.weight(1f),
                                        color = Color(0xFF1E1E26),
                                        thickness = 1.dp
                                    )
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Google Sign In Button - Full Width & Prominent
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
                                        .testTag("google_login_button"),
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
                            }
                        }

                        // Bottom Sign Up Switcher positioned with comfortable bottom padding
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(top = 18.dp, bottom = 24.dp)
                        ) {
                            Text(
                                text = "Don’t have an account? ",
                                color = TextMuted,
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = "Sign up",
                                color = currentThemeColor,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable {
                                        errorMessage = null
                                        focusManager.clearFocus()
                                        onNavigateToSignUp()
                                    }
                                    .padding(4.dp)
                                    .testTag("navigate_to_signup_button")
                            )
                        }
                    }
                }
            }
        }
    }
}
