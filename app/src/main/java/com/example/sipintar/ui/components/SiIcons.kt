package com.example.sipintar.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import com.example.sipintar.ui.theme.Palette

/** Icons traced from the canvas SVGs (24 viewport) so glyphs match the design exactly. Tint with Icon. */
object SiIcons {
    val Flame by lazy { filled("flame", "M12 2c1 4 5 6 5 11a5 5 0 0 1-10 0c0-2 1-3.5 2-4.5 0 2 1 3 2 3 0-3-1-6 1-9.5z") }
    val Bolt by lazy { filled("bolt", "M13 2L4 14h7l-1 8 9-12h-7z") }
    val Snowflake by lazy { stroked("snow", 2.4f, "M12 3v18M4 7.5l16 9M20 7.5l-16 9") }
    val Check by lazy { stroked("check", 3.2f, "M5 12l5 5 9-10") }
    val Cross by lazy { stroked("cross", 3.6f, "M6 6l12 12M18 6L6 18") }
    val Chat by lazy { stroked("chat", 2.2f, "M21 12a8 8 0 0 1-11.6 7.1L4 20l1-4.6A8 8 0 1 1 21 12z") }
    val Mail by lazy { stroked("mail", 2f, "M6 5h12a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z", "M3 8l9 6 9-6") }
    val Sparkle by lazy { stroked("sparkle", 2f, "M12 3l2 5 5 2-5 2-2 5-2-5-5-2 5-2z") }
    val Back by lazy { stroked("back", 2.2f, "M15 18l-6-6 6-6") }
    val Arrow by lazy { stroked("arrow", 2.4f, "M5 12h14M13 6l6 6-6 6") }
    val Bulb by lazy { stroked("bulb", 2.2f, "M9 18h6M10 21h4M12 3a6 6 0 0 0-4 10.5c.6.6 1 1.4 1 2.5h6c0-1.1.4-1.9 1-2.5A6 6 0 0 0 12 3z") }
    val Shield by lazy { stroked("shield", 2.2f, "M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6z") }
    val Chevron by lazy { stroked("chevron", 2.4f, "M9 6l6 6-6 6") }
    val Calendar by lazy { stroked("calendar", 2.4f, "M6 5h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z", "M3 10h18M8 3v4M16 3v4") }
    val Cap by lazy { stroked("cap", 2.4f, "M22 10L12 5 2 10l10 5 10-5zM6 12v5c3 2 9 2 12 0v-5") }
    val Info by lazy { stroked("info", 2.2f, "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0z", "M12 8v4M12 16v.5") }
    val Trash by lazy { stroked("trash", 2f, "M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3") }
    val SendUp by lazy { stroked("sendUp", 2.4f, "M12 19V5M5 12l7-7 7 7") }
    val Star by lazy { filled("star", "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z") }
    val Camera by lazy { stroked("camera", 2f, "M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z", "M8.5 13.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0z") }
    val Gallery by lazy { stroked("gallery", 2f, "M6 4h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z", "M7 10a2 2 0 1 0 4 0a2 2 0 1 0-4 0z", "M21 16l-5-5-9 9") }
    val Lock by lazy { stroked("lock", 2.2f, "M7 11h10a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z", "M8 11V8a4 4 0 0 1 8 0v3") }
    val Pencil by lazy { stroked("pencil", 2.2f, "M4 20h4L19 9l-4-4L4 16zM14 6l4 4") }
    val File by lazy { stroked("file", 2.2f, "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5") }
    val FileUp by lazy { stroked("fileUp", 2f, "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5M12 18v-6M9 15l3-3 3 3") }
    val Bookmark by lazy { stroked("bookmark", 2.4f, "M6 3h12v18l-6-4-6 4z") }
    val Mic by lazy { stroked("mic", 2.2f, "M9 6a3 3 0 0 1 6 0v5a3 3 0 0 1-6 0z", "M5 11a7 7 0 0 0 14 0M12 18v3") }
    val Pause by lazy { filled("pause", "M7.5 5h1A1.5 1.5 0 0 1 10 6.5v11A1.5 1.5 0 0 1 8.5 19h-1A1.5 1.5 0 0 1 6 17.5v-11A1.5 1.5 0 0 1 7.5 5zM15.5 5h1A1.5 1.5 0 0 1 18 6.5v11a1.5 1.5 0 0 1-1.5 1.5h-1a1.5 1.5 0 0 1-1.5-1.5v-11A1.5 1.5 0 0 1 15.5 5z") }
    val Play by lazy { filled("play", "M8 5.5v13a1 1 0 0 0 1.5.9l10-6.5a1 1 0 0 0 0-1.7l-10-6.5A1 1 0 0 0 8 5.5z") }
    val Timer by lazy { stroked("timer", 2.6f, "M4 13a8 8 0 1 0 16 0a8 8 0 1 0-16 0z", "M12 9v4l2 2M10 2h4") }
    val Retry by lazy { stroked("retry", 2.4f, "M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5") }

    val Home by lazy { stroked("home", 2.2f, "M4 11l8-7 8 7v9a1 1 0 0 1-1 1h-4v-6H9v6H5a1 1 0 0 1-1-1z") }
    val Clock by lazy { stroked("clock", 2f, "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0z", "M12 7v5l3 2") }
    val Trophy by lazy { stroked("trophy", 2f, "M8 21h8M12 17v4M7 4h10v5a5 5 0 0 1-10 0zM7 6H4v1a3 3 0 0 0 3 3M17 6h3v1a3 3 0 0 1-3 3") }
    val Person by lazy { stroked("person", 2f, "M8 8a4 4 0 1 0 8 0a4 4 0 1 0-8 0z", "M4 21a8 8 0 0 1 16 0") }

    /** Large two-tone streak flame (24x28 viewport) from the streak screen. */
    val BigFlame by lazy {
        ImageVector.Builder("bigFlame", 24.dp, 28.dp, 24f, 28f)
            .addPath(nodes("M12 1c1.4 5 7 7.6 7 14.4A7 7 0 0 1 5 15.4c0-2.8 1.3-4.9 2.8-6.3 0 2.8 1.4 4.2 2.8 4.2 0-4.2-1.4-8.4 1.4-12.3z"), fill = SolidColor(Palette.Orange))
            .addPath(nodes("M12 12c.8 2.8 4 4.3 4 8a4 4 0 0 1-8 0c0-1.6.8-2.8 1.6-3.6 0 1.6.8 2.4 1.6 2.4 0-2.4-.8-4.8.8-6.8z"), fill = SolidColor(Palette.Yellow))
            .build()
    }

    private fun nodes(d: String) = PathParser().parsePathString(d).toNodes()

    private fun filled(name: String, d: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(nodes(d), fill = SolidColor(Color.Black))
        .build()

    private fun stroked(name: String, width: Float, vararg d: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .apply {
            d.forEach {
                addPath(
                    nodes(it),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        .build()
}
