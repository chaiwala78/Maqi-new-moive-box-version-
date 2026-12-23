package com.example.ui.screens.profile

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import com.example.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ProfileSyncManager
import com.example.ui.theme.hapticClickable
import kotlinx.coroutines.launch

private val AccentBrandRed = Color(0xFFE50914)
private val SecondaryTextColor = Color(0xFFA1A1AA)

@Composable
fun ProfileAuthBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onLoginSuccess: () -> Unit
) {
    if (visible) {
        BackHandler {
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        val context = LocalContext.current
        val coroutineScope = rememberCoroutineScope()
        var emailInput by remember { mutableStateOf("") }
        var passwordInput by remember { mutableStateOf("") }
        var isRegistrationMode by remember { mutableStateOf(false) }
        var isPasswordVisible by remember { mutableStateOf(false) }
        var isAuthLoading by remember { mutableStateOf(false) }
        var unverifiedEmail by remember { mutableStateOf<String?>(null) }
        var isResendingEmail by remember { mutableStateOf(false) }
        var errorMessage by remember { mutableStateOf<String?>(null) }
        var infoMessage by remember { mutableStateOf<String?>(null) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.60f))
                .hapticClickable(enabled = !isAuthLoading, onClick = onDismiss)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color(0xFF121212), shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .border(BorderStroke(1.dp, Color(0xFF1E1E1E)), shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .hapticClickable(enabled = true, onClick = {})
                    .padding(horizontal = 24.dp, vertical = 20.dp)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                if (unverifiedEmail != null) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(4.dp)
                                .background(Color(0xFF333333), shape = CircleShape)
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .background(AccentBrandRed.copy(alpha = 0.12f), CircleShape)
                                .border(1.5.dp, AccentBrandRed.copy(alpha = 0.5f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Email,
                                contentDescription = "Verify Email",
                                tint = AccentBrandRed,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "Verify Your Email",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "We have sent you a verification email to $unverifiedEmail. Please verify it and log in.",
                            color = SecondaryTextColor,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        Button(
                            onClick = {
                                isRegistrationMode = false
                                emailInput = unverifiedEmail ?: ""
                                unverifiedEmail = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBrandRed, contentColor = Color.White),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sheet_verification_login_button")
                        ) {
                            Text(
                                text = "Log In",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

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
                            border = BorderStroke(1.dp, Color(0xFF1E1E1E)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color(0xFF1A1A1A),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            if (isResendingEmail) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            } else {
                                Text("Resend Verification Email", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        TextButton(onClick = { unverifiedEmail = null }) {
                            Text("Back to Login", color = SecondaryTextColor, fontSize = 12.sp)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(4.dp)
                                .background(Color(0xFF333333), shape = CircleShape)
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = if (isRegistrationMode) "Create Account" else "Welcome Back",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isRegistrationMode) "Sign up with Firebase to start tracking" else "Login via Firebase to access custom bios & colors",
                            color = SecondaryTextColor,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .background(Color(0xFF1A1A1A), shape = RoundedCornerShape(8.dp))
                                .padding(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(
                                        color = if (!isRegistrationMode) AccentBrandRed else Color.Transparent,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .hapticClickable { 
                                        isRegistrationMode = false 
                                        errorMessage = null
                                        infoMessage = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Login",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(
                                        color = if (isRegistrationMode) AccentBrandRed else Color.Transparent,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .hapticClickable { 
                                        isRegistrationMode = true 
                                        errorMessage = null
                                        infoMessage = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Register",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (errorMessage != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF2E0D10), shape = RoundedCornerShape(8.dp))
                                    .border(1.dp, Color(0xFFE50914).copy(alpha = 0.5f), shape = RoundedCornerShape(8.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = errorMessage ?: "",
                                    color = Color(0xFFFF8B8B),
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Start
                                )
                            }
                        }

                        if (infoMessage != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF0D251A), shape = RoundedCornerShape(8.dp))
                                    .border(1.dp, Color(0xFF00C853).copy(alpha = 0.5f), shape = RoundedCornerShape(8.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = infoMessage ?: "",
                                    color = Color(0xFF81C784),
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Start
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Email Address",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextField(
                                value = emailInput,
                                onValueChange = { 
                                    emailInput = it 
                                    errorMessage = null
                                },
                                placeholder = { Text("user@maqi.app", color = SecondaryTextColor, fontSize = 14.sp) },
                                singleLine = true,
                                enabled = !isAuthLoading,
                                shape = RoundedCornerShape(8.dp),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color(0xFF000000),
                                    unfocusedContainerColor = Color(0xFF000000),
                                    focusedIndicatorColor = AccentBrandRed,
                                    unfocusedIndicatorColor = Color(0xFF1E1E1E),
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("login_email_input")
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Password",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextField(
                                value = passwordInput,
                                onValueChange = { 
                                    passwordInput = it 
                                    errorMessage = null
                                },
                                placeholder = { Text("••••••••", color = SecondaryTextColor, fontSize = 14.sp) },
                                singleLine = true,
                                enabled = !isAuthLoading,
                                shape = RoundedCornerShape(8.dp),
                                visualTransformation = if (isPasswordVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color(0xFF000000),
                                    unfocusedContainerColor = Color(0xFF000000),
                                    focusedIndicatorColor = AccentBrandRed,
                                    unfocusedIndicatorColor = Color(0xFF1E1E1E),
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                ),
                                trailingIcon = {
                                    TextButton(
                                        onClick = { isPasswordVisible = !isPasswordVisible },
                                        colors = ButtonDefaults.textButtonColors(contentColor = SecondaryTextColor)
                                    ) {
                                        Text(if (isPasswordVisible) "Hide" else "Show", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("login_password_input")
                            )
                        }

                        if (!isRegistrationMode) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Text(
                                    text = "Forgot password?",
                                    color = AccentBrandRed,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.hapticClickable {
                                        if (emailInput.isBlank()) {
                                            errorMessage = "Please enter your email above to receive a password reset link."
                                        } else {
                                            isAuthLoading = true
                                            errorMessage = null
                                            infoMessage = null
                                            ProfileSyncManager.sendPasswordReset(
                                                email = emailInput,
                                                onSuccess = {
                                                    isAuthLoading = false
                                                    infoMessage = "Password reset email sent! Check your inbox."
                                                },
                                                onFailure = { err ->
                                                    isAuthLoading = false
                                                    errorMessage = err
                                                }
                                            )
                                        }
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = {
                                if (emailInput.isBlank() || passwordInput.isBlank()) {
                                    errorMessage = "Please fill in both email and password."
                                    return@Button
                                }
                                if (isRegistrationMode && passwordInput.trim().length < 8) {
                                    errorMessage = "Password must be at least 8 characters."
                                    return@Button
                                }
                                isAuthLoading = true
                                errorMessage = null
                                infoMessage = null

                                if (isRegistrationMode) {
                                    ProfileSyncManager.register(
                                        context = context,
                                        email = emailInput,
                                        password = passwordInput,
                                        onVerificationSent = { userEmail ->
                                            isAuthLoading = false
                                            unverifiedEmail = userEmail
                                        },
                                        onFailure = { err ->
                                            isAuthLoading = false
                                            errorMessage = err
                                        }
                                    )
                                } else {
                                    ProfileSyncManager.login(
                                        context = context,
                                        email = emailInput,
                                        password = passwordInput,
                                        onSuccess = {
                                            isAuthLoading = false
                                            Toast.makeText(context, "Logged in successfully!", Toast.LENGTH_SHORT).show()
                                            onLoginSuccess()
                                        },
                                        onUnverifiedEmail = { userEmail ->
                                            isAuthLoading = false
                                            unverifiedEmail = userEmail
                                        },
                                        onFailure = { err ->
                                            isAuthLoading = false
                                            errorMessage = err
                                        }
                                    )
                                }
                            },
                            enabled = !isAuthLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBrandRed, contentColor = Color.White),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("submit_login_button")
                        ) {
                            if (isAuthLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text(
                                    text = if (isRegistrationMode) "Register" else "Login",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }



                        Spacer(modifier = Modifier.height(10.dp))

                        TextButton(
                            onClick = onDismiss,
                            enabled = !isAuthLoading
                        ) {
                            Text("Cancel", color = SecondaryTextColor, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
