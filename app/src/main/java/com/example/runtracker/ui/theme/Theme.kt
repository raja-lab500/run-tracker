package com.example.runtracker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography

/** Palette: near-black base, charcoal cards, one mint accent, sparing amber and lilac. */
object RtColors {
    val Background = Color(0xFF0E1012)
    val Card = Color(0xFF171A1D)
    val CardRaised = Color(0xFF1F2327)
    val Border = Color(0xFF2A3035)
    val TextPrimary = Color(0xFFF2F4F5)
    val TextMuted = Color(0xFF8B939B)
    val Mint = Color(0xFF3DDC84)
    val Amber = Color(0xFFF2B84B)
    val Lilac = Color(0xFFB9A6F2)
    val Pink = Color(0xFFF29BB5)
}

/** Accent colour chosen in settings. Used for primary actions, routes and highlights. */
val LocalAccent = compositionLocalOf { RtColors.Mint }

private val Type = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Light, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 26.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.6.sp),
)

@Composable
fun RunTrackerTheme(accent: Color = RtColors.Mint, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = accent,
        onPrimary = RtColors.Background,
        primaryContainer = RtColors.CardRaised,
        onPrimaryContainer = accent,
        secondary = RtColors.Amber,
        onSecondary = RtColors.Background,
        tertiary = RtColors.Lilac,
        onTertiary = RtColors.Background,
        background = RtColors.Background,
        onBackground = RtColors.TextPrimary,
        surface = RtColors.Card,
        onSurface = RtColors.TextPrimary,
        surfaceVariant = RtColors.CardRaised,
        onSurfaceVariant = RtColors.TextMuted,
        outline = RtColors.Border,
        outlineVariant = RtColors.Border,
        error = RtColors.Pink,
        onError = RtColors.Background,
    )
    CompositionLocalProvider(LocalAccent provides accent) {
        MaterialTheme(colorScheme = scheme, typography = Type, content = content)
    }
}
