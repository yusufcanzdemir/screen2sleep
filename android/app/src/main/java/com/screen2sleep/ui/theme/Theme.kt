package com.screen2sleep.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/**
 * Grouped-list look in the spirit of iOS Settings/Health: a plain ground, rounded cards, hairline separators,
 * one Samsung-blue accent. Night is the main use, so dark is designed first; light follows the system setting.
 */
@Immutable
data class Tokens(
    val bg: Color,
    val card: Color,
    val cardRaised: Color,
    val separator: Color,
    val label: Color,
    val secondary: Color,
    val tertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val warm: Color,
    val good: Color,
    val danger: Color,
    val fill: Color,
    val isDark: Boolean,
)

val DarkTokens =
    Tokens(
        bg = Color(0xFF000000),
        card = Color(0xFF1C1C1E),
        cardRaised = Color(0xFF2C2C2E),
        separator = Color(0xFF38383A),
        label = Color(0xFFFFFFFF),
        secondary = Color(0x99EBEBF5),
        tertiary = Color(0x4DEBEBF5),
        accent = Color(0xFF6E97FF),
        onAccent = Color(0xFF000000),
        warm = Color(0xFFA9C2FF),
        good = Color(0xFF63E6BE),
        danger = Color(0xFFFF6961),
        fill = Color(0x3D787880),
        isDark = true,
    )

val LightTokens =
    Tokens(
        bg = Color(0xFFF2F2F7),
        card = Color(0xFFFFFFFF),
        cardRaised = Color(0xFFFFFFFF),
        separator = Color(0xFFD8D8DC),
        label = Color(0xFF000000),
        secondary = Color(0x993C3C43),
        tertiary = Color(0x4D3C3C43),
        accent = Color(0xFF1428A0),
        onAccent = Color(0xFFFFFFFF),
        warm = Color(0xFF2453D6),
        good = Color(0xFF1E8E6A),
        danger = Color(0xFFD7372E),
        fill = Color(0x1F787880),
        isDark = false,
    )

val LocalTokens = staticCompositionLocalOf { DarkTokens }

/** The current colour tokens: `T.accent`, `T.secondary`, … */
val T: Tokens
    @Composable @ReadOnlyComposable
    get() = LocalTokens.current

private val trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

private val type =
    Typography(
        // Large title, numbers and headlines are tight; body text keeps air.
        displayLarge = TextStyle(fontSize = 56.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp, lineHeight = 60.sp, lineHeightStyle = trim),
        displayMedium = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp, lineHeight = 44.sp, lineHeightStyle = trim),
        displaySmall = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, lineHeight = 32.sp, lineHeightStyle = trim),
        headlineLarge = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, lineHeight = 40.sp),
        headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, lineHeight = 28.sp),
        titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, lineHeight = 25.sp),
        titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
        bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
    )

@Composable
fun Screen2SleepTheme(content: @Composable () -> Unit) {
    val t = if (isSystemInDarkTheme()) DarkTokens else LightTokens
    val scheme =
        if (t.isDark) {
            darkColorScheme(
                primary = t.accent, onPrimary = t.onAccent, background = t.bg, onBackground = t.label,
                surface = t.card, onSurface = t.label, surfaceVariant = t.cardRaised, onSurfaceVariant = t.secondary,
                outline = t.separator, error = t.danger, surfaceContainerHigh = t.cardRaised,
            )
        } else {
            lightColorScheme(
                primary = t.accent, onPrimary = t.onAccent, background = t.bg, onBackground = t.label,
                surface = t.card, onSurface = t.label, surfaceVariant = t.bg, onSurfaceVariant = t.secondary,
                outline = t.separator, error = t.danger, surfaceContainerHigh = t.card,
            )
        }
    CompositionLocalProvider(LocalTokens provides t) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
