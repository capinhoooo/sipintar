package com.example.sipintar.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Brand palette sampled from atlascapture.io, neutrals tuned with Apple's grouped-surface approach.
object Palette {
    val Cream = Color(0xFFFFFEF5)
    val Warm = Color(0xFFFCFAEE)
    val Sand = Color(0xFFEBE9DB)
    val Line = Color(0xFFE8E3DD)
    val Ink = Color(0xFF2F173F)
    val Ink300 = Color(0xFF6D5B74)
    val Ink700 = Color(0xFFBFB6BA)
    val Purple = Color(0xFFC095F1)
    val PurpleTint = Color(0xFFEADCEF)
    val Yellow = Color(0xFFFBB811)
    val YellowTint = Color(0xFFFEF1C7)
    val Orange = Color(0xFFFA530F)
    val OrangeTint = Color(0xFFFFE1D3)
    val Danger = Color(0xFFF03013)
    val DangerTint = Color(0xFFFDE0DA)
    val Green = Color(0xFF1F9D63)
    val GreenTint = Color(0xFFDDF3E6)
    val Pink = Color(0xFFF3A1D2)
    val Mint = Color(0xFF8FDCC0)
    val Sky = Color(0xFF8DB8FF)
    val White = Color(0xFFFFFFFF)
    val Track = Color(0xFFF2EEE4)
    val Dashed = Color(0xFFE0D9CF)
    val Freeze = Color(0xFF3A6BC4)
    val FreezeTint = Color(0xFFDCEBFF)
    val GreenDeep = Color(0xFF146B43)
    val DangerDeep = Color(0xFF9E200C)
    val DangerMid = Color(0xFFC42A12)
    val OrangeDeep = Color(0xFFB83A08)
    val Ochre = Color(0xFF7A5600)
    val InkSoft = Color(0xFF4A3654)

    val NightBg = Color(0xFF150B1C)
    val NightSurface = Color(0xFF21142B)
    val NightElevated = Color(0xFF2C1D38)
    val NightLine = Color(0xFF3A2A47)
    val NightMuted = Color(0xFFB3A6BA)
}

@Immutable
data class SiColors(
    val background: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val line: Color,
    val text: Color,
    val textMuted: Color,
    val textFaint: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val accentTint: Color,
    val streak: Color,
    val xp: Color,
    val xpTint: Color,
    val success: Color,
    val successTint: Color,
    val danger: Color,
    val dangerTint: Color,
    val track: Color,
    val dashed: Color,
    val freeze: Color,
    val freezeTint: Color,
    val successText: Color,
    val dangerText: Color,
    val dangerStrong: Color,
    val isDark: Boolean,
)

val LightSiColors = SiColors(
    background = Palette.Cream,
    surface = Palette.White,
    surfaceMuted = Palette.Warm,
    line = Palette.Line,
    text = Palette.Ink,
    textMuted = Palette.Ink300,
    textFaint = Palette.Ink700,
    primary = Palette.Ink,
    onPrimary = Palette.Cream,
    accent = Palette.Purple,
    accentTint = Palette.PurpleTint,
    streak = Palette.Orange,
    xp = Palette.Yellow,
    xpTint = Palette.YellowTint,
    success = Palette.Green,
    successTint = Palette.GreenTint,
    danger = Palette.Danger,
    dangerTint = Palette.DangerTint,
    track = Palette.Track,
    dashed = Palette.Dashed,
    freeze = Palette.Freeze,
    freezeTint = Palette.FreezeTint,
    successText = Palette.GreenDeep,
    dangerText = Palette.DangerDeep,
    dangerStrong = Palette.DangerMid,
    isDark = false,
)

val DarkSiColors = SiColors(
    background = Palette.NightBg,
    surface = Palette.NightSurface,
    surfaceMuted = Palette.NightElevated,
    line = Palette.NightLine,
    text = Palette.Cream,
    textMuted = Palette.NightMuted,
    textFaint = Color(0xFF7A6B83),
    primary = Palette.Cream,
    onPrimary = Palette.Ink,
    accent = Palette.Purple,
    accentTint = Color(0xFF3B2A52),
    streak = Color(0xFFFF7A3D),
    xp = Palette.Yellow,
    xpTint = Color(0xFF3D3016),
    success = Color(0xFF3CCB86),
    successTint = Color(0xFF173828),
    danger = Color(0xFFFF6A52),
    dangerTint = Color(0xFF3F1C18),
    track = Palette.NightElevated,
    dashed = Palette.NightLine,
    freeze = Color(0xFF8DB8FF),
    freezeTint = Color(0xFF1C2A44),
    successText = Color(0xFF6FE0A6),
    dangerText = Color(0xFFFF9A88),
    dangerStrong = Color(0xFFFF6A52),
    isDark = true,
)

val LocalSiColors = staticCompositionLocalOf { LightSiColors }

/** Accent per topic so each subject reads as its own "world", like Duolingo units. */
fun topicAccent(topicId: String): Color = when (topicId) {
    "pemrograman" -> Palette.Purple
    "basis-data" -> Palette.Yellow
    "jaringan-komputer" -> Palette.Orange
    "sistem-informasi" -> Palette.Pink
    "struktur-data" -> Palette.Mint
    "kecerdasan-buatan" -> Palette.Sky
    else -> Palette.Purple
}

/** Light card fill per topic; text on it stays ink in both themes. */
fun topicTint(topicId: String): Color = when (topicId) {
    "pemrograman" -> Palette.PurpleTint
    "basis-data" -> Palette.YellowTint
    "jaringan-komputer" -> Palette.OrangeTint
    "sistem-informasi" -> Color(0xFFFCE3F1)
    "struktur-data" -> Color(0xFFDDF5EC)
    "kecerdasan-buatan" -> Color(0xFFDDEAFF)
    else -> Palette.PurpleTint
}
