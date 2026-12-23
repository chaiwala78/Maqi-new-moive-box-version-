package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.tasks.await
import com.example.R

object ProfileSyncManager {
    private const val TAG = "ProfileSyncManager"
    private const val PREFS_NAME = "aniflux_profile_prefs"
    private val RTDB_URL: String get() = com.example.data.security.AppSecurityUtil.getFirebaseRtdbFallbackUrl()
    private val GOOGLE_SERVER_CLIENT_ID: String get() = com.example.data.security.AppSecurityUtil.getGoogleServerClientId()
    
    // Auth States
    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn

    private val _currentUserEmail = MutableStateFlow<String?>(null)
    val currentUserEmail: StateFlow<String?> = _currentUserEmail

    private val _currentUserUid = MutableStateFlow<String?>(null)
    val currentUserUid: StateFlow<String?> = _currentUserUid

    // Profile States (Observed in Real-time)
    private val _displayName = MutableStateFlow("Op Gamer")
    val displayName: StateFlow<String> = _displayName

    private val _bioStatus = MutableStateFlow("guest")
    val bioStatus: StateFlow<String> = _bioStatus

    private val _avatarColor = MutableStateFlow("#E50914")
    val avatarColor: StateFlow<String> = _avatarColor

    private var firebaseAuth: FirebaseAuth? = null
    private var firestore: FirebaseFirestore? = null
    private var firebaseDatabase: com.google.firebase.database.FirebaseDatabase? = null
    private var profileListener: ListenerRegistration? = null
    private var isFirebaseSupported = false

    fun getFirebaseDatabaseInstance(): com.google.firebase.database.FirebaseDatabase? = firebaseDatabase

    fun init(context: Context) {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        
        // Load persist status
        _isLoggedIn.value = sharedPrefs.getBoolean("is_logged_in", false)
        _currentUserEmail.value = sharedPrefs.getString("user_email", null)
        _currentUserUid.value = sharedPrefs.getString("user_uid", null)
        _displayName.value = sharedPrefs.getString("user_name", "Op Gamer") ?: "Op Gamer"
        _bioStatus.value = sharedPrefs.getString("user_bio", "guest") ?: "guest"
        _avatarColor.value = sharedPrefs.getString("avatar_color", "#E50914") ?: "#E50914"

        // Initialize Firebase with the BuildConfig parameters
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                val apiKey = com.example.data.security.AppSecurityUtil.getFirebaseApiKey()
                val projectId = com.example.data.security.AppSecurityUtil.getFirebaseProjectId()
                val databaseUrl = com.example.data.security.AppSecurityUtil.getFirebaseRtdbFallbackUrl()
                val appId = com.example.data.security.AppSecurityUtil.getFirebaseAppId()

                if (apiKey.isNotEmpty() && appId.isNotEmpty() && projectId.isNotEmpty()) {
                    val builder = FirebaseOptions.Builder()
                        .setApiKey(apiKey)
                        .setProjectId(projectId)
                        .setApplicationId(appId)
                    if (databaseUrl.isNotEmpty()) {
                        builder.setDatabaseUrl(databaseUrl)
                    }

                    FirebaseApp.initializeApp(context, builder.build())
                    Log.d(TAG, "Firebase initialized successfully with options!")
                } else {
                    FirebaseApp.initializeApp(context)
                    Log.d(TAG, "Firebase initialized with default configuration")
                }
            } else {
                Log.d(TAG, "Firebase already initialized")
            }

            firebaseAuth = FirebaseAuth.getInstance()
            firestore = FirebaseFirestore.getInstance()
            firebaseDatabase = try {
                com.google.firebase.database.FirebaseDatabase.getInstance(RTDB_URL)
            } catch (e: Exception) {
                try {
                    com.google.firebase.database.FirebaseDatabase.getInstance()
                } catch (e2: Exception) {
                    null
                }
            }
            isFirebaseSupported = true
            Log.d(TAG, "Firebase Auth, Firestore & RTDB successfully active!")

            FirestoreUserDataSyncManager.init(context)

            // Check if user is already signed in via FirebaseAuth
            val currentAuthUser = firebaseAuth?.currentUser
            if (currentAuthUser != null) {
                val isPasswordProvider = currentAuthUser.providerData.any { it.providerId == "password" }
                if (isPasswordProvider && !currentAuthUser.isEmailVerified) {
                    // Unverified email: block access and sign out
                    firebaseAuth?.signOut()
                    _isLoggedIn.value = false
                    _currentUserEmail.value = null
                    _currentUserUid.value = null
                    sharedPrefs.edit()
                        .putBoolean("is_logged_in", false)
                        .remove("user_email")
                        .remove("user_uid")
                        .apply()
                } else {
                    val uid = currentAuthUser.uid
                    val email = currentAuthUser.email ?: _currentUserEmail.value
                    _isLoggedIn.value = true
                    _currentUserUid.value = uid
                    _currentUserEmail.value = email

                    // Tag user ID and breadcrumb in Firebase Crashlytics
                    CrashlyticsManager.setUserId(uid)
                    CrashlyticsManager.logBreadcrumb("User authenticated: $email ($uid)")

                    sharedPrefs.edit()
                        .putBoolean("is_logged_in", true)
                        .putString("user_email", email)
                        .putString("user_uid", uid)
                        .apply()

                    setupListeners(context, uid)
                    fetchProfileOnce(context, uid)
                    FirestoreUserDataSyncManager.startUserSessionSync(context, uid, email)
                    com.example.data.analytics.DeviceTelemetryManager.onUserLogin(context, uid)
                }
            } else if (_isLoggedIn.value && _currentUserUid.value != null) {
                val uid = _currentUserUid.value!!
                CrashlyticsManager.setUserId(uid)
                CrashlyticsManager.logBreadcrumb("User restored session: $uid")
                setupListeners(context, uid)
                fetchProfileOnce(context, uid)
                FirestoreUserDataSyncManager.startUserSessionSync(context, uid, _currentUserEmail.value)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Firebase initialization fallback", e)
            isFirebaseSupported = false
            firebaseAuth = null
            firestore = null
            firebaseDatabase = null
        }
    }

    private fun setupListeners(context: Context, uid: String) {
        setupFirestoreListener(context, uid)
    }

    private fun setupFirestoreListener(context: Context, uid: String) {
        profileListener?.remove()
        if (!isFirebaseSupported || firestore == null) return

        try {
            profileListener = firestore?.collection("users")?.document(uid)
                ?.addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w(TAG, "Listen failed.", error)
                        return@addSnapshotListener
                    }

                    if (snapshot != null && snapshot.exists()) {
                        val name = snapshot.getString("displayName") ?: _displayName.value
                        val bio = snapshot.getString("bioStatus") ?: _bioStatus.value
                        val color = snapshot.getString("avatarThemeColor") ?: _avatarColor.value

                        _displayName.value = name
                        _bioStatus.value = bio
                        _avatarColor.value = color

                        // Sync to local SharedPreferences
                        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        sharedPrefs.edit()
                            .putString("user_name", name)
                            .putString("user_bio", bio)
                            .putString("avatar_color", color)
                            .apply()

                        // Sync activeTheme here so FirestoreUserDataSyncManager doesn't attach a duplicate listener.
                        val remoteTheme = snapshot.getString("activeTheme")
                        if (!remoteTheme.isNullOrBlank() && remoteTheme != com.example.ui.theme.AppThemeConfig.characterThemeState.value) {
                            com.example.ui.theme.AppThemeConfig.updateTheme(context, remoteTheme)
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting up firestore listener: ${e.message}")
        }
    }

    fun login(
        context: Context,
        email: String,
        password: String,
        onSuccess: () -> Unit,
        onUnverifiedEmail: (userEmail: String) -> Unit,
        onFailure: (String) -> Unit
    ) {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        try {
            val cleanEmail = email.trim()
            if (cleanEmail.isEmpty() || password.isEmpty()) {
                onFailure("Please enter both email and password.")
                return
            }

            if (isFirebaseSupported && firebaseAuth != null) {
                firebaseAuth?.signInWithEmailAndPassword(cleanEmail, password)
                    ?.addOnSuccessListener { authResult ->
                        val user = authResult.user
                        if (user == null) {
                            onFailure("User profile not found. Please try again.")
                            return@addOnSuccessListener
                        }

                        // Reload user to verify current email verification status with Firebase Auth
                        user.reload().addOnCompleteListener { task ->
                            try {
                                val isVerified = user.isEmailVerified
                                if (!isVerified) {
                                    // Block access: do NOT sign them in
                                    firebaseAuth?.signOut()
                                    _isLoggedIn.value = false
                                    _currentUserEmail.value = null
                                    _currentUserUid.value = null

                                    sharedPrefs.edit()
                                        .putBoolean("is_logged_in", false)
                                        .remove("user_email")
                                        .remove("user_uid")
                                        .apply()

                                    onUnverifiedEmail(user.email ?: cleanEmail)
                                } else {
                                    // Email is verified! Allow login
                                    val uid = user.uid
                                    val userEmail = user.email ?: cleanEmail

                                    _isLoggedIn.value = true
                                    _currentUserEmail.value = userEmail
                                    _currentUserUid.value = uid

                                    sharedPrefs.edit()
                                        .putBoolean("is_logged_in", true)
                                        .putString("user_email", userEmail)
                                        .putString("user_uid", uid)
                                        .apply()

                                    setupListeners(context, uid)
                                    fetchProfileOnce(context, uid)
                                    FirestoreUserDataSyncManager.startUserSessionSync(context, uid, userEmail)
                                    com.example.data.analytics.DeviceTelemetryManager.onUserLogin(context, uid)
                                    onSuccess()
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Error in reload completion callback", e)
                                onFailure(e.localizedMessage ?: "Failed to verify account session.")
                            }
                        }
                    }
                    ?.addOnFailureListener { firebaseError ->
                        Log.w(TAG, "Firebase Login failed: ${firebaseError.message}")
                        val friendlyMessage = parseFirebaseAuthError(firebaseError, isRegister = false)
                        onFailure(friendlyMessage)
                    }
            } else {
                onFailure("Firebase Authentication is not available.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during login", e)
            onFailure(e.localizedMessage ?: "Authentication error")
        }
    }

    fun register(
        context: Context,
        email: String,
        password: String,
        displayName: String? = null,
        onVerificationSent: (userEmail: String) -> Unit,
        onFailure: (String) -> Unit
    ) {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        try {
            val cleanEmail = email.trim()
            if (cleanEmail.isEmpty() || password.isEmpty()) {
                onFailure("Please enter email and password.")
                return
            }
            if (password.length < 8) {
                onFailure("Password must be at least 8 characters long.")
                return
            }

            if (isFirebaseSupported && firebaseAuth != null) {
                firebaseAuth?.createUserWithEmailAndPassword(cleanEmail, password)
                    ?.addOnSuccessListener { authResult ->
                        val user = authResult.user
                        val userEmail = user?.email ?: cleanEmail

                        if (!displayName.isNullOrBlank()) {
                            try {
                                val profileUpdates = com.google.firebase.auth.UserProfileChangeRequest.Builder()
                                    .setDisplayName(displayName.trim())
                                    .build()
                                user?.updateProfile(profileUpdates)
                                _displayName.value = displayName.trim()
                                sharedPrefs.edit().putString("display_name", displayName.trim()).apply()
                            } catch (e: Exception) {
                                Log.w(TAG, "Failed to set display name on register", e)
                            }
                        }

                        // Send verification email via Firebase Authentication
                        user?.sendEmailVerification()
                            ?.addOnSuccessListener {
                                // Do not sign them in automatically
                                firebaseAuth?.signOut()
                                _isLoggedIn.value = false
                                _currentUserEmail.value = null
                                _currentUserUid.value = null

                                sharedPrefs.edit()
                                    .putBoolean("is_logged_in", false)
                                    .remove("user_email")
                                    .remove("user_uid")
                                    .apply()

                                onVerificationSent(userEmail)
                            }
                            ?.addOnFailureListener { sendError ->
                                // Sign out even if send fails and notify user
                                firebaseAuth?.signOut()
                                _isLoggedIn.value = false
                                onFailure("Account created, but failed to send verification email: ${sendError.localizedMessage}")
                            }
                    }
                    ?.addOnFailureListener { firebaseError ->
                        Log.w(TAG, "Firebase Register failed: ${firebaseError.message}")
                        val friendlyMessage = parseFirebaseAuthError(firebaseError, isRegister = true)
                        onFailure(friendlyMessage)
                    }
            } else {
                onFailure("Firebase Authentication is not available.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during register", e)
            onFailure(e.localizedMessage ?: "Registration error")
        }
    }

    fun resendVerificationEmail(
        email: String,
        password: String? = null,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) {
            onFailure("Please enter your email address.")
            return
        }

        if (isFirebaseSupported && firebaseAuth != null) {
            val currentUser = firebaseAuth?.currentUser
            if (currentUser != null && currentUser.email.equals(cleanEmail, ignoreCase = true)) {
                currentUser.sendEmailVerification()
                    .addOnSuccessListener {
                        firebaseAuth?.signOut()
                        onSuccess()
                    }
                    .addOnFailureListener { e ->
                        firebaseAuth?.signOut()
                        onFailure(e.localizedMessage ?: "Failed to resend verification email.")
                    }
            } else if (!password.isNullOrBlank()) {
                firebaseAuth?.signInWithEmailAndPassword(cleanEmail, password)
                    ?.addOnSuccessListener { result ->
                        result.user?.sendEmailVerification()
                            ?.addOnSuccessListener {
                                firebaseAuth?.signOut()
                                onSuccess()
                            }
                            ?.addOnFailureListener { e ->
                                firebaseAuth?.signOut()
                                onFailure(e.localizedMessage ?: "Failed to resend verification email.")
                            }
                    }
                    ?.addOnFailureListener { e ->
                        val msg = parseFirebaseAuthError(e, isRegister = false)
                        onFailure(msg)
                    }
            } else {
                onFailure("Please enter your password to resend verification email.")
            }
        } else {
            onFailure("Firebase Authentication is not available.")
        }
    }

    fun sendPasswordReset(email: String, onSuccess: () -> Unit, onFailure: (String) -> Unit) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) {
            onFailure("Please enter your email address to reset password.")
            return
        }
        if (isFirebaseSupported && firebaseAuth != null) {
            firebaseAuth?.sendPasswordResetEmail(cleanEmail)
                ?.addOnSuccessListener {
                    onSuccess()
                }
                ?.addOnFailureListener { error ->
                    val friendlyMessage = parseFirebaseAuthError(error, isRegister = false)
                    onFailure(friendlyMessage)
                }
        } else {
            onFailure("Firebase Auth is currently not active.")
        }
    }

    private fun parseFirebaseAuthError(exception: Exception, isRegister: Boolean): String {
        val msg = exception.message ?: ""
        return when {
            exception is FirebaseAuthInvalidUserException ||
            exception is FirebaseAuthInvalidCredentialsException ||
            msg.contains("no user record", ignoreCase = true) ||
            msg.contains("user-not-found", ignoreCase = true) ||
            msg.contains("USER_NOT_FOUND", ignoreCase = true) ||
            msg.contains("The supplied auth credential is incorrect", ignoreCase = true) ||
            msg.contains("malformed or has expired", ignoreCase = true) ||
            msg.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true) ||
            msg.contains("wrong-password", ignoreCase = true) ||
            msg.contains("invalid-credential", ignoreCase = true) ||
            msg.contains("INVALID_PASSWORD", ignoreCase = true) -> {
                if (isRegister) "Invalid registration details. Please check your email and password."
                else "Incorrect email or password"
            }
            exception is FirebaseAuthUserCollisionException ||
            msg.contains("email address is already in use", ignoreCase = true) ||
            msg.contains("email-already-in-use", ignoreCase = true) ||
            msg.contains("EMAIL_EXISTS", ignoreCase = true) -> {
                "This email is already registered. Please switch to 'Sign In'."
            }
            exception is FirebaseAuthWeakPasswordException ||
            msg.contains("Password should be at least", ignoreCase = true) ||
            msg.contains("weak-password", ignoreCase = true) ||
            msg.contains("WEAK_PASSWORD", ignoreCase = true) -> {
                "Password is too weak. Please use at least 8 characters."
            }
            msg.contains("badly formatted", ignoreCase = true) ||
            msg.contains("invalid-email", ignoreCase = true) ||
            msg.contains("INVALID_EMAIL", ignoreCase = true) -> {
                "Please enter a valid email address."
            }
            exception is FirebaseNetworkException ||
            msg.contains("network error", ignoreCase = true) ||
            msg.contains("NETWORK_ERROR", ignoreCase = true) -> {
                "Network connection error. Please check your internet connection."
            }
            exception is FirebaseTooManyRequestsException ||
            msg.contains("too-many-requests", ignoreCase = true) ||
            msg.contains("TOO_MANY_ATTEMPTS_TRY_LATER", ignoreCase = true) -> {
                "Too many unsuccessful attempts. Please wait a moment and try again."
            }
            else -> exception.localizedMessage ?: "Authentication failed. Please try again."
        }
    }

    private fun unwrapActivity(context: Context): Activity? {
        var currentContext = context
        while (currentContext is ContextWrapper) {
            if (currentContext is Activity) return currentContext
            currentContext = currentContext.baseContext
        }
        return null
    }

    fun loginWithGoogle(
        context: Context,
        coroutineScope: CoroutineScope,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        coroutineScope.launch {
            val activity = unwrapActivity(context)
            if (activity == null) {
                Log.e(TAG, "Cannot launch Google Sign-In: context is not an Activity")
                onFailure("Unable to open Google Sign-In: screen activity is not active.")
                return@launch
            }
            val credentialManager = CredentialManager.create(activity)
            val serverClientId = try {
                context.getString(R.string.default_web_client_id).ifBlank { GOOGLE_SERVER_CLIENT_ID }
            } catch (_: Exception) {
                GOOGLE_SERVER_CLIENT_ID
            }.trim()

            // Primary: Use GetSignInWithGoogleOption specifically designed for explicit button clicks.
            // This presents the standard Google Account Picker with all available accounts on the device.
            val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(serverClientId)
                .build()

            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(signInWithGoogleOption)
                .build()

            var credentialResult: GetCredentialResponse? = null

            try {
                credentialResult = credentialManager.getCredential(
                    request = primaryRequest,
                    context = activity
                )
            } catch (e: GetCredentialCancellationException) {
                Log.d(TAG, "Google Sign-In dismissed by user.")
                onFailure("Google Sign-In was cancelled.")
                return@launch
            } catch (e: Exception) {
                Log.w(TAG, "GetSignInWithGoogleOption did not complete, falling back to GetGoogleIdOption: ${e.message}")
            }

            // Fallback: If primary option was not handled, try GetGoogleIdOption with autoSelect disabled
            if (credentialResult == null) {
                try {
                    val fallbackGoogleIdOption = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(serverClientId)
                        .setAutoSelectEnabled(false) // Must be false so the Google account picker opens
                        .build()

                    val fallbackRequest = GetCredentialRequest.Builder()
                        .addCredentialOption(fallbackGoogleIdOption)
                        .build()

                    credentialResult = credentialManager.getCredential(
                        request = fallbackRequest,
                        context = activity
                    )
                } catch (e: GetCredentialCancellationException) {
                    Log.d(TAG, "Google Sign-In dismissed by user.")
                    onFailure("Google Sign-In was cancelled.")
                    return@launch
                } catch (e: Exception) {
                    Log.e(TAG, "Google Sign-In failed across credential options", e)
                    val friendlyError = when {
                        e is NoCredentialException ->
                            "No Google account available on this device. Please sign in to Google on your phone or use Email/Password."
                        e.message?.contains("network", ignoreCase = true) == true ->
                            "Network connection issue during Google Sign-In. Please check your internet."
                        e.message?.contains("developer", ignoreCase = true) == true ||
                        e.message?.contains("10", ignoreCase = true) == true ||
                        e.message?.contains("16", ignoreCase = true) == true ->
                            "Google Sign-In setup error (Code 10/16). SHA-1 & SHA-256 fingerprints must be registered in Firebase Console under com.maqi.app."
                        else ->
                            e.localizedMessage ?: "Unable to complete Google Sign-In. Please try again or use Email sign-in."
                    }
                    onFailure(friendlyError)
                    return@launch
                }
            }

            val finalResult = credentialResult
            if (finalResult == null) {
                onFailure("Unable to retrieve Google account credentials. Please try again.")
                return@launch
            }

            try {
                val credential = finalResult.credential
                val isGoogleCredential = credential is CustomCredential && (
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL ||
                    credential.type.startsWith("com.google.android.libraries.identity.googleid")
                )

                if (isGoogleCredential && credential is CustomCredential) {
                    val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    val idToken = googleIdTokenCredential.idToken

                    if (idToken.isBlank()) {
                        Log.e(TAG, "Google ID token is blank")
                        onFailure("Failed to receive Google ID token. Please verify your Google account.")
                        return@launch
                    }

                    val auth = firebaseAuth ?: try {
                        FirebaseAuth.getInstance().also { firebaseAuth = it; isFirebaseSupported = true }
                    } catch (_: Exception) { null }

                    if (isFirebaseSupported && auth != null) {
                        try {
                            val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
                            val authResult = withTimeout(20000L) {
                                auth.signInWithCredential(firebaseCredential).await()
                            }
                            val user = authResult.user
                            val uid = user?.uid ?: "user_${System.currentTimeMillis()}"
                            val userEmail = user?.email ?: googleIdTokenCredential.id
                            val userName = user?.displayName
                                ?: googleIdTokenCredential.displayName
                                ?: userEmail.substringBefore("@").replaceFirstChar { it.uppercase() }

                            _isLoggedIn.value = true
                            _currentUserEmail.value = userEmail
                            _currentUserUid.value = uid
                            _displayName.value = userName

                            val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            sharedPrefs.edit()
                                .putBoolean("is_logged_in", true)
                                .putString("user_email", userEmail)
                                .putString("user_uid", uid)
                                .putString("user_name", userName)
                                .apply()

                            saveProfile(context, userName, _bioStatus.value, _avatarColor.value, {}, {})
                            setupListeners(context, uid)
                            fetchProfileOnce(context, uid)
                            FirestoreUserDataSyncManager.startUserSessionSync(context, uid, userEmail)
                            com.example.data.analytics.DeviceTelemetryManager.onUserLogin(context, uid)
                            onSuccess()
                        } catch (firebaseError: Exception) {
                            Log.e(TAG, "Firebase Google Auth failed: ${firebaseError.message}", firebaseError)
                            val friendlyMessage = parseFirebaseAuthError(firebaseError, isRegister = false)
                            onFailure(friendlyMessage)
                        }
                    } else {
                        val fallbackEmail = googleIdTokenCredential.id
                        performLocalSimulation(context, fallbackEmail, onSuccess)
                    }
                } else {
                    onFailure("Google credential format unrecognized.")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error processing Google credential", e)
                onFailure(e.localizedMessage ?: "Google Sign-In failed")
            }
        }
    }

    private fun performLocalSimulation(context: Context, email: String, onSuccess: () -> Unit) {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dummyUid = "local_" + email.hashCode()

        _isLoggedIn.value = true
        _currentUserEmail.value = email
        _currentUserUid.value = dummyUid

        // Extract default display name from email
        val baseName = email.substringBefore("@")
        val formattedName = baseName.replaceFirstChar { it.uppercase() }

        _displayName.value = sharedPrefs.getString("user_name", formattedName) ?: formattedName

        sharedPrefs.edit()
            .putBoolean("is_logged_in", true)
            .putString("user_email", email)
            .putString("user_uid", dummyUid)
            .putString("user_name", _displayName.value)
            .apply()

        onSuccess()
    }

    fun fetchProfileOnce(context: Context, uid: String) {
        if (!isFirebaseSupported) return
        
        // Try Firestore first
        if (firestore != null) {
            try {
                firestore?.collection("users")?.document(uid)?.get()
                    ?.addOnSuccessListener { document ->
                        if (document != null && document.exists()) {
                            val name = document.getString("displayName") ?: _displayName.value
                            val bio = document.getString("bioStatus") ?: _bioStatus.value
                            val color = document.getString("avatarThemeColor") ?: _avatarColor.value

                            updateLocalStateAndPrefs(context, name, bio, color)
                        } else {
                            // Try RTDB if Firestore is empty
                            fetchProfileOnceFromRtdb(context, uid)
                        }
                    }
                    ?.addOnFailureListener {
                        fetchProfileOnceFromRtdb(context, uid)
                    }
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching profile document: ${e.message}")
                fetchProfileOnceFromRtdb(context, uid)
            }
        } else {
            fetchProfileOnceFromRtdb(context, uid)
        }
    }

    private fun fetchProfileOnceFromRtdb(context: Context, uid: String) {
        val db = firebaseDatabase ?: return
        try {
            db.goOnline()
            db.getReference("users").child(uid).get()
                .addOnSuccessListener { snapshot ->
                    if (snapshot.exists()) {
                        val name = snapshot.child("displayName").getValue(String::class.java) ?: _displayName.value
                        val bio = snapshot.child("bioStatus").getValue(String::class.java) ?: _bioStatus.value
                        val color = snapshot.child("avatarThemeColor").getValue(String::class.java) ?: _avatarColor.value

                        updateLocalStateAndPrefs(context, name, bio, color)
                    }
                }
                .addOnCompleteListener {
                    try { db.goOffline() } catch (_: Exception) {}
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching RTDB once: ${e.message}")
        }
    }

    private fun updateLocalStateAndPrefs(context: Context, name: String, bio: String, color: String) {
        _displayName.value = name
        _bioStatus.value = bio
        _avatarColor.value = color

        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPrefs.edit()
            .putString("user_name", name)
            .putString("user_bio", bio)
            .putString("avatar_color", color)
            .apply()
    }

    fun saveProfile(
        context: Context,
        displayName: String,
        bioStatus: String,
        avatarThemeColor: String,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        // Instant real-time UI response (StateFlow updates immediately)
        _displayName.value = displayName
        _bioStatus.value = bioStatus
        _avatarColor.value = avatarThemeColor

        // Save locally to SharedPreferences first
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPrefs.edit()
            .putString("user_name", displayName)
            .putString("user_bio", bioStatus)
            .putString("avatar_color", avatarThemeColor)
            .apply()

        val uid = _currentUserUid.value
        if (isFirebaseSupported && uid != null) {
            val userProfile = hashMapOf(
                "displayName" to displayName,
                "bioStatus" to bioStatus,
                "avatarThemeColor" to avatarThemeColor,
                "activeTheme" to com.example.ui.theme.AppThemeConfig.characterThemeState.value,
                "updatedAt" to System.currentTimeMillis()
            )

            // Write to Firestore
            if (firestore != null) {
                try {
                    firestore?.collection("users")?.document(uid)?.set(userProfile, com.google.firebase.firestore.SetOptions.merge())
                        ?.addOnSuccessListener {
                            Log.d(TAG, "Profile successfully written to Firestore!")
                        }
                        ?.addOnFailureListener { err ->
                            Log.e(TAG, "Error writing profile to Firestore", err)
                        }
                } catch (e: java.lang.Exception) {
                    Log.e(TAG, "Firestore write error", e)
                }
            }

            // Write to RTDB (one-shot connection)
            val db = firebaseDatabase
            if (db != null) {
                try {
                    db.goOnline()
                    db.getReference("users").child(uid).setValue(userProfile)
                        .addOnSuccessListener {
                            Log.d(TAG, "Profile successfully written to RTDB!")
                            onSuccess()
                        }
                        .addOnFailureListener { err ->
                            Log.e(TAG, "Error writing profile to RTDB", err)
                            onSuccess()
                        }
                        .addOnCompleteListener {
                            try { db.goOffline() } catch (_: Exception) {}
                        }
                } catch (e: Exception) {
                    Log.e(TAG, "RTDB write error", e)
                    onSuccess()
                }
            } else {
                onSuccess()
            }
        } else {
            onSuccess()
        }
    }

    fun logout(context: Context) {
        val uid = _currentUserUid.value
        profileListener?.remove()
        profileListener = null

        if (isFirebaseSupported && firebaseAuth != null) {
            try {
                firebaseAuth?.signOut()
            } catch (e: Exception) {
                Log.e(TAG, "Error signing out from FirebaseAuth: ${e.message}")
            }
        }

        _isLoggedIn.value = false
        _currentUserEmail.value = null
        _currentUserUid.value = null
        _displayName.value = "Op Gamer"
        _bioStatus.value = "guest"
        _avatarColor.value = "#E50914"

        FirestoreUserDataSyncManager.onUserSignedOut(context)

        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPrefs.edit()
            .putBoolean("is_logged_in", false)
            .putString("user_email", null)
            .putString("user_uid", null)
            .putString("user_name", "Op Gamer")
            .putString("user_bio", "guest")
            .putString("avatar_color", "#E50914")
            .apply()
        com.example.data.analytics.DeviceTelemetryManager.syncTelemetry(context, forceSync = true)
    }

    suspend fun deleteAccount(
        context: Context,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        val user = firebaseAuth?.currentUser
        if (user != null) {
            try {
                user.delete()
                    .addOnSuccessListener {
                        logout(context)
                        onSuccess()
                    }
                    .addOnFailureListener { e ->
                        onFailure(e.localizedMessage ?: "Failed to delete account")
                    }
            } catch (e: Exception) {
                onFailure(e.localizedMessage ?: "Failed to delete account")
            }
        } else {
            logout(context)
            onSuccess()
        }
    }
}
