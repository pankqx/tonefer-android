package com.pankqx.tonefer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.pankqx.tonefer.R
import com.pankqx.tonefer.data.AppSettings
import com.pankqx.tonefer.data.Backdrop
import com.pankqx.tonefer.data.Palette
import com.pankqx.tonefer.data.ThemeMode
import com.pankqx.tonefer.data.Typeface
import com.pankqx.tonefer.data.WindowStyle

/** Tonefer's palette ("Moss"): paper, ink and a single status light. Same values as the laptop app's tonefer.css. */
data class Tone(
    val desk: Color,
    val paper: Color,
    val ink: Color,
    val muted: Color,
    val soft: Color,
    val mine: Color,
    val mineInk: Color,
    val mineMuted: Color,
    val signal: Color,
    val danger: Color,
    val shadow: Color,
    val line: Color,
    val accent: Color,
    val accentInk: Color,
    val accentSoft: Color,
    val sun: Color,
    val dark: Boolean,
    val classic: Boolean = true,
    val dots: Boolean = true,
    val scale: Float = 1f,
    val family: FontFamily = PlexMono,
)

val PlexMono = FontFamily(
    Font(R.font.plex_mono_regular, FontWeight.Normal),
    Font(R.font.plex_mono_medium, FontWeight.Medium),
    Font(R.font.plex_mono_semibold, FontWeight.SemiBold),
    Font(R.font.plex_mono_italic, FontWeight.Normal, FontStyle.Italic),
)

private val MossLight = Tone( // "Moss" by day: sage paper, pine ink
    desk = Color(0xFFE9EFE6), paper = Color(0xFFF5F8F3), ink = Color(0xFF16261E),
    muted = Color(0xFF5B6F63), soft = Color(0xFFE0E8DC),
    mine = Color(0xFF2F6B4F), mineInk = Color(0xFFF2F8F2), mineMuted = Color(0xBDF2F8F2),
    signal = Color(0xFF2F6B4F), danger = Color(0xFFB0573E), shadow = Color(0x3316261E),
    line = Color(0x2E16261E), accent = Color(0xFF2F6B4F), accentInk = Color(0xFFF2F8F2),
    accentSoft = Color(0x1F2F6B4F), sun = Color(0xFFE3A646), dark = false,
)

private val MossDark = Tone( // "Moss" after dark: forest night, moonlight ink, sage and lantern
    desk = Color(0xFF0F1914), paper = Color(0xFF15221B), ink = Color(0xFFE5EDE2),
    muted = Color(0xFF93A596), soft = Color(0xFF1C2B23),
    mine = Color(0xFF2C5A44), mineInk = Color(0xFFEEF6F0), mineMuted = Color(0xA8EEF6F0),
    signal = Color(0xFFA7CFA9), danger = Color(0xFFE8A48C), shadow = Color(0x66000000),
    line = Color(0x24E5EDE2), accent = Color(0xFFA7CFA9), accentInk = Color(0xFF10201A),
    accentSoft = Color(0x24A7CFA9), sun = Color(0xFFF2BB68), dark = true,
)

private val KleinLight = Tone( // "Klein": ultramarine and marigold
    desk = Color(0xFFEEF0FF), paper = Color(0xFFFBFBFF), ink = Color(0xFF141A5C),
    muted = Color(0xFF4F5794), soft = Color(0xFFE3E7FF),
    mine = Color(0xFF2230D1), mineInk = Color(0xFFF6F7FF), mineMuted = Color(0xBDF6F7FF),
    signal = Color(0xFF2230D1), danger = Color(0xFFC9472A), shadow = Color(0x33141A5C),
    line = Color(0x2E141A5C), accent = Color(0xFF2230D1), accentInk = Color(0xFFF6F7FF),
    accentSoft = Color(0x1A2230D1), sun = Color(0xFFD99A1E), dark = false,
)

private val KleinDark = Tone(
    desk = Color(0xFF0E1240), paper = Color(0xFF141A56), ink = Color(0xFFE9EBFF),
    muted = Color(0xFFA3AAE6), soft = Color(0xFF1A2060),
    mine = Color(0xFF2A36C9), mineInk = Color(0xFFF6F7FF), mineMuted = Color(0xADF6F7FF),
    signal = Color(0xFFFFC76A), danger = Color(0xFFFF8466), shadow = Color(0x66000000),
    line = Color(0x24E9EBFF), accent = Color(0xFFFFC76A), accentInk = Color(0xFF231A05),
    accentSoft = Color(0x24FFC76A), sun = Color(0xFFFFC76A), dark = true,
)

private val DuskLight = Tone( // "Dusk": plum, lilac, rose and apricot
    desk = Color(0xFFF5EEF8), paper = Color(0xFFFDF9FF), ink = Color(0xFF2B1B33),
    muted = Color(0xFF6B5873), soft = Color(0xFFEEE3F2),
    mine = Color(0xFF7A52C7), mineInk = Color(0xFFFBF6FF), mineMuted = Color(0xBDFBF6FF),
    signal = Color(0xFF7A52C7), danger = Color(0xFFB8405F), shadow = Color(0x332B1B33),
    line = Color(0x2E2B1B33), accent = Color(0xFF7A52C7), accentInk = Color(0xFFFBF6FF),
    accentSoft = Color(0x1C7A52C7), sun = Color(0xFFE4855A), dark = false,
)

private val DuskDark = Tone(
    desk = Color(0xFF1D1326), paper = Color(0xFF241830), ink = Color(0xFFF3E8F4),
    muted = Color(0xFFB79FB8), soft = Color(0xFF2B1D35),
    mine = Color(0xFF4B2F6E), mineInk = Color(0xFFF6EFFF), mineMuted = Color(0xA8F6EFFF),
    signal = Color(0xFFC4B3FF), danger = Color(0xFFFF7A9A), shadow = Color(0x66000000),
    line = Color(0x24F3E8F4), accent = Color(0xFFC4B3FF), accentInk = Color(0xFF1D1030),
    accentSoft = Color(0x24C4B3FF), sun = Color(0xFFFFAB80), dark = true,
)

val LocalTone = staticCompositionLocalOf { MossLight }

/** Scaled font size that follows Settings → Text size. */
@Composable
fun ts(size: Float): TextUnit = (size * LocalTone.current.scale).sp

@Composable
fun ToneferTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val family = if (settings.typeface == Typeface.MONO) PlexMono else FontFamily.Default
    val pair = when (settings.palette) {
        Palette.MOSS -> MossLight to MossDark
        Palette.KLEIN -> KleinLight to KleinDark
        Palette.DUSK -> DuskLight to DuskDark
    }
    val tone = (if (dark) pair.second else pair.first).copy(
        classic = settings.windowStyle == WindowStyle.CLASSIC,
        dots = settings.backdrop == Backdrop.DOTS,
        scale = settings.textSize.scale,
        family = family,
    )
    val base = TextStyle(
        fontFamily = family,
        fontSize = (14 * tone.scale).sp,
        lineHeight = (21 * tone.scale).sp,
        color = tone.ink,
    )
    val scheme = if (dark) {
        darkColorScheme(primary = tone.ink, onPrimary = tone.paper, background = tone.desk, onBackground = tone.ink,
            surface = tone.paper, onSurface = tone.ink, surfaceVariant = tone.soft, outline = tone.ink)
    } else {
        lightColorScheme(primary = tone.ink, onPrimary = tone.paper, background = tone.desk, onBackground = tone.ink,
            surface = tone.paper, onSurface = tone.ink, surfaceVariant = tone.soft, outline = tone.ink)
    }
    val typography = Typography(
        bodyLarge = base, bodyMedium = base, bodySmall = base.copy(fontSize = (12 * tone.scale).sp),
        labelLarge = base, labelMedium = base, titleMedium = base.copy(fontWeight = FontWeight.SemiBold),
    )
    MaterialTheme(colorScheme = scheme, typography = typography) {
        CompositionLocalProvider(LocalTone provides tone, LocalTextStyle provides base, content = content)
    }
}
