package com.screen2sleep.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** One calm palette: warm off-white, white cards, near-black text. The only blue is Yunus and his sea. */
object Palette {
    val Bg = Color(0xFFFAF8F5)
    val Card = Color(0xFFFFFFFF)
    val Line = Color(0xFFECE7E0)
    val Ink = Color(0xFF1F2328)
    val Muted = Color(0xFF6B6F76)
    val Soft = Color(0xFF4A4F57)
    val Chip = Color(0xFFEFEBE5)
    val TrackOff = Color(0xFFD9D4CC)
    val Sleep = Color(0xFFA35A00)
    val Danger = Color(0xFFB23A1E)
}

private val type =
    Typography(
        headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 34.sp),
        headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 30.sp),
        titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp),
        titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
        bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 25.sp),
        bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
        bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
        labelLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
        displaySmall = TextStyle(fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 44.sp),
    )

@Composable
fun Screen2SleepTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme =
            lightColorScheme(
                primary = Palette.Ink,
                onPrimary = Color.White,
                background = Palette.Bg,
                onBackground = Palette.Ink,
                surface = Palette.Card,
                onSurface = Palette.Ink,
                surfaceVariant = Palette.Chip,
                onSurfaceVariant = Palette.Muted,
                outline = Palette.Line,
                error = Palette.Danger,
            ),
        typography = type,
        content = content,
    )
}
