package com.screen2sleep.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** A few line icons drawn for the app (24 dp grid, 1.8 stroke), so no icon library is needed. */
object Icons {
    private fun line(
        name: String,
        vararg paths: String,
        filled: Boolean = false,
    ): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = if (filled) SolidColor(Color.Black) else null,
                stroke = if (filled) null else SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    val Moon = line("moon", "M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z")
    val MoonFilled = line("moonFilled", "M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z", filled = true)
    val Chart = line("chart", "M5 20V11", "M12 20V5", "M19 20v-6")
    val Settings =
        line(
            "settings",
            "M12 15a3 3 0 1 0 0-6a3 3 0 0 0 0 6z",
            "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3a1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5a1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8a1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1a1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5a1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z",
        )
    val Chevron = line("chevron", "M9 6l6 6-6 6")
    val Lock = line("lock", "M6 11h12v9H6z", "M8.5 11V8a3.5 3.5 0 0 1 7 0v3")
    val Bell = line("bell", "M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15z", "M10 20.5a2 2 0 0 0 4 0")
    val Phone = line("phone", "M7 3h10v18H7z", "M11 18h2")
    val Watch = line("watch", "M8 7h8v10H8z", "M9.5 7l.5-4h4l.5 4", "M9.5 17l.5 4h4l.5-4")
    val Clock = line("clock", "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z", "M12 7v5l3 2")
    val Check = line("check", "M5 12.5l4.5 4.5L19 7.5")
    val Close = line("close", "M6 6l12 12", "M18 6L6 18")
    val Trash = line("trash", "M4 7h16", "M9 7V4.5h6V7", "M6.5 7l1 13h9l1-13")
    val Export = line("export", "M12 15V4", "M8 8l4-4 4 4", "M5 13v6h14v-6")
    val Info = line("info", "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z", "M12 11v5", "M12 7.5v.5")
    val Globe = line("globe", "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z", "M3 12h18", "M12 3c2.5 2.6 3.8 5.6 3.8 9s-1.3 6.4-3.8 9c-2.5-2.6-3.8-5.6-3.8-9s1.3-6.4 3.8-9z")
    val Pulse = line("pulse", "M3 12h4l2-5 4 10 2-5h6")
    val EyeOff =
        line(
            "eyeOff",
            "M3 3l18 18",
            "M10.6 6.1A9.8 9.8 0 0 1 12 6c5 0 9 6 9 6a15.4 15.4 0 0 1-2.6 3.2",
            "M6.6 7.6A15.6 15.6 0 0 0 3 12s4 6 9 6a9 9 0 0 0 4.4-1.1",
        )
    val History = line("history", "M4 12a8 8 0 1 0 2.3-5.6", "M4 4v4h4", "M12 8v4l3 2")
    val Dnd = line("dnd", "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z", "M8 12h8")
    val Calendar = line("calendar", "M4 6h16v14H4z", "M4 10h16", "M8 3v4", "M16 3v4")
}
