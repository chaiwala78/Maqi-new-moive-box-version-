package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

// Figtree (SIL OFL-1.1) font definitions — soft, clean, eye-friendly on OLED dark mode
val FigtreeRegularFont = Font(R.font.figtree_regular, FontWeight.Normal)
val FigtreeMediumFont = Font(R.font.figtree_medium, FontWeight.Medium)
val FigtreeSemiBoldFont = Font(R.font.figtree_semibold, FontWeight.SemiBold)
val FigtreeBoldFont = Font(R.font.figtree_bold, FontWeight.Bold)
val FigtreeExtraBoldFont = Font(R.font.figtree_extrabold, FontWeight.ExtraBold)

// Consolidated FontFamily for M3 Typography auto-weight resolution
val FigtreeFontFamily = FontFamily(
    FigtreeRegularFont,
    FigtreeMediumFont,
    FigtreeSemiBoldFont,
    FigtreeBoldFont,
    FigtreeExtraBoldFont,
    Font(R.font.figtree_extrabold, FontWeight.Black)
)

// Backwards-compatible aliases so every screen across the app automatically uses Figtree
val InterRegularFont = FigtreeRegularFont
val InterMediumFont = FigtreeMediumFont
val InterSemiBoldFont = FigtreeSemiBoldFont
val InterBoldFont = FigtreeBoldFont
val InterExtraBoldFont = FigtreeExtraBoldFont
val InterFontFamily = FigtreeFontFamily

val MazzardHMediumFont = FigtreeMediumFont
val MazzardHSemiBoldFont = FigtreeSemiBoldFont
val MazzardHBoldFont = FigtreeBoldFont
val MazzardFontFamily = FigtreeFontFamily

val MazzardBold = FontFamily(FigtreeBoldFont)
val MazzardSemiBold = FontFamily(FigtreeSemiBoldFont)
val MazzardMedium = FontFamily(FigtreeMediumFont)

val PlusJakartaSansFontFamily = FigtreeFontFamily
val BadgeFontFamily = FigtreeFontFamily
val ModernGeometricFont = FigtreeFontFamily

// Material 3 Typography tuned for Figtree: calm, glare-free readability on OLED dark screens
val Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.4).sp
    ),
    displayMedium = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = (-0.3).sp
    ),
    displaySmall = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.2).sp
    ),

    headlineLarge = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.1).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp
    ),

    titleLarge = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 27.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.05.sp
    ),

    bodyLarge = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.15.sp
    ),

    labelLarge = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.15.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FigtreeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp
    )
)

