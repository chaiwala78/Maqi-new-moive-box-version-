# ==============================================================================
# ProGuard Configuration for Release Hardening
# ==============================================================================

# Preserve Activities, Application, and Android OS entry points
-keep public class com.example.MainActivity { *; }
-keep public class com.example.MaQiApplication { *; }
-keep public class com.maqi.app.MaQiApplication { *; }
-keep public class * extends android.app.Activity { *; }
-keep public class * extends android.app.Application { *; }
-keep public class * extends android.app.Service { *; }
-keep public class * extends android.content.BroadcastReceiver { *; }
-keep public class * extends android.content.ContentProvider { *; }

# Keep standard Kotlin and reflection metadata while stripping source file names
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute MaQiVault
-repackageclasses 'o'
-allowaccessmodification

# Strip android.util.Log verbose, debug, info, and warn logs in release build
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

# Preserve all @JavascriptInterface methods and bridges ONLY (obfuscate all extractors & security classes!)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.example.ui.screens.AndroidPlayerBridge { *; }
-keep class com.example.ui.screens.StreamJsInterface { *; }
-keep class com.example.ui.screens.*$StreamJsInterface* { *; }
-keep class com.example.data.extractor.StreamBridge { *; }

# Keep ONLY annotated serialization DTOs, Retrofit service interfaces, and Room schemas.
# Intentionally DO NOT keep com.example.data.moviebox.** or security/helper logic so R8 obfuscates
# MovieBoxClient, MovieBoxMobileBff, MovieBoxStreamBridge, and AppSecurityUtil into single-letter classes!
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class * extends com.squareup.moshi.JsonAdapter { *; }
-keep class com.squareup.moshi.** { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keep @com.squareup.moshi.JsonQualifier public @interface *

# Retrofit & OkHttp (R8 uses official AAR consumer rules; keep annotated service methods only)
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-keep interface * {
    @retrofit2.http.* <methods>;
}
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}

# Room Database, DAOs, and Entities
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.room.RoomDatabase$Callback { *; }
-keep class * extends androidx.room.migration.Migration { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Database class * { *; }
-dontwarn androidx.room.**
-keep interface com.example.data.local.AnimeDao { *; }

# Firebase & Play Services (official AAR consumer rules preserve required entry points)
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**

# Jetpack Compose (official AAR consumer rules handle runtime & icons; do NOT keep all icons!)
-dontwarn androidx.compose.**

# ViewModels constructors
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# Credential Manager & Google ID (official AAR consumer rules apply)
-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**

# Image & Animation libraries
-dontwarn coil.**
-dontwarn com.airbnb.lottie.**

# App Updates components (Security Vault is intentionally NOT kept so R8 obfuscates all its symbol names)
-keep class com.example.data.AppUpdateService { *; }
-keep class com.example.data.AppUpdateInfo { *; }
-keep class com.example.data.DownloadProgressState { *; }

# Native Guard JNI bridge (required by RegisterNatives in libmaqi_guard.so)
-keep class com.example.data.security.MaQiNativeGuard {
    native <methods>;
}
