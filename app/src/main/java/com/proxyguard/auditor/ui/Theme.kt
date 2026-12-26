package com.proxyguard.auditor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.proxyguard.auditor.R
import com.proxyguard.core.Lang

data class Palette(
    val ground: Color, val surface: Color, val line: Color, val ink: Color, val muted: Color,
    val accent: Color, val onAccent: Color, val bad: Color, val warn: Color,
)

val Dark = Palette(
    Color(0xFF12151C), Color(0xFF1D222C), Color(0xFF323A48), Color(0xFFEEF1F6), Color(0xFFB0B9C8),
    Color(0xFF9DBDFF), Color(0xFF0F1A33), Color(0xFFFF9A70), Color(0xFFF2CC5C),
)
val Light = Palette(
    Color(0xFFF2F4F8), Color(0xFFFFFFFF), Color(0xFFCFD6E1), Color(0xFF151A23), Color(0xFF525C6D),
    Color(0xFF2456C4), Color(0xFFFFFFFF), Color(0xFFAD3F0C), Color(0xFF7A5900),
)

val LocalPalette = staticCompositionLocalOf { Dark }
val LocalLang = staticCompositionLocalOf { Lang.EN }

val Latin = FontFamily(
    Font(R.font.plex_sans_regular, FontWeight.Normal), Font(R.font.plex_sans_medium, FontWeight.Medium), Font(R.font.plex_sans_semibold, FontWeight.SemiBold),
)
val Arabic = FontFamily(
    Font(R.font.plex_arabic_regular, FontWeight.Normal), Font(R.font.plex_arabic_medium, FontWeight.Medium), Font(R.font.plex_arabic_semibold, FontWeight.SemiBold),
)
val Mono = FontFamily(Font(R.font.plex_mono_regular, FontWeight.Normal))

/** Picks the wording for the language chosen in the app. */
@Composable
fun tr(en: String, ar: String): String = if (LocalLang.current == Lang.AR) ar else en

@Composable
fun AppTheme(dark: Boolean, lang: Lang, content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    val scheme = if (dark) darkColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.ground, onBackground = p.ink, surface = p.ground, onSurface = p.ink,
        surfaceVariant = p.surface, onSurfaceVariant = p.muted, outline = p.muted, error = p.bad, surfaceContainerHigh = p.surface,
    ) else lightColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.ground, onBackground = p.ink, surface = p.ground, onSurface = p.ink,
        surfaceVariant = p.surface, onSurfaceVariant = p.muted, outline = p.muted, error = p.bad, surfaceContainerHigh = p.surface,
    )
    val f = if (lang == Lang.AR) Arabic else Latin
    fun s(size: Int, line: Int, w: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = f, fontSize = size.sp, lineHeight = line.sp, fontWeight = w)
    val type = Typography(
        displayLarge = s(64, 70, FontWeight.SemiBold), headlineLarge = s(30, 40, FontWeight.SemiBold), headlineMedium = s(25, 34, FontWeight.SemiBold),
        titleLarge = s(20, 28, FontWeight.SemiBold), titleMedium = s(16, 24, FontWeight.SemiBold), titleSmall = s(16, 23, FontWeight.Medium),
        bodyLarge = s(16, 25), bodyMedium = s(15, 22), bodySmall = s(14, 21), labelLarge = s(16, 22, FontWeight.SemiBold), labelMedium = s(13, 18, FontWeight.Medium),
    )
    CompositionLocalProvider(
        LocalPalette provides p, LocalLang provides lang,
        LocalLayoutDirection provides if (lang == Lang.AR) LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) { MaterialTheme(colorScheme = scheme, typography = type, content = content) }
}
