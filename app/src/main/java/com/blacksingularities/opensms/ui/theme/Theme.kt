package com.blacksingularities.opensms.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.blacksingularities.opensms.data.AppTheme
import com.blacksingularities.opensms.data.Settings

object Palette {
    /** Jasny motyw. Stan Compose, więc zmiana odświeża każdy ekran, który czyta kolory. */
    var light by mutableStateOf(false)

    private fun pick(dark: Long, bright: Long) = if (light) Color(bright) else Color(dark)

    // Czarno-biały interfejs jak w OpenPDF: akcent = biel (w jasnym motywie czerń), czerwień dla błędów i usuwania.
    val Accent get() = pick(0xFFFFFFFF, 0xFF111111)
    /** Tekst i ikony na tle aplikacji. */
    val Fg get() = Accent
    val Record get() = pick(0xFFFF3B47, 0xFFD3202F)
    val Ok get() = pick(0xFF4CD964, 0xFF1E8E3E)
    val Warn get() = pick(0xFFFFB74D, 0xFFA65300)
    /** Tło ekranu, a zarazem tekst na akcencie. */
    val Ink get() = pick(0xFF000000, 0xFFFFFFFF)
    val Panel get() = Ink
    val PanelHigh get() = pick(0xFF1C1C1C, 0xFFF1F1F3)
    val PanelHigher get() = pick(0xFF2A2A2A, 0xFFDFDFE3)
    val TextDim get() = pick(0xB3FFFFFF, 0xA6000000)
    val TextFaint get() = pick(0x66FFFFFF, 0x85000000)
    val Hairline get() = pick(0x1FFFFFFF, 0x1F000000)

    /** Dymki: wychodzące – w kolorze akcentu, przychodzące – szare. */
    val BubbleOut get() = Accent
    val BubbleIn get() = pick(0xFF1C1C1C, 0xFFECECEF)

    /** Stonowane kolory awatarów (gdy włączone „kolorowe awatary”). */
    val AvatarColors = listOf(
        Color(0xFF5C6BC0), Color(0xFF26A69A), Color(0xFFEF5350), Color(0xFFAB47BC),
        Color(0xFFFFA726), Color(0xFF42A5F5), Color(0xFF66BB6A), Color(0xFFEC407A),
        Color(0xFF8D6E63), Color(0xFF78909C),
    )
}

private fun scheme() = (if (Palette.light) lightColorScheme() else darkColorScheme()).copy(
    primary = Palette.Accent,
    onPrimary = Palette.Ink,
    secondary = if (Palette.light) Color(0xFF303030) else Color(0xFFE0E0E0),
    onSecondary = Palette.Ink,
    background = Palette.Ink,
    onBackground = Palette.Fg,
    surface = Palette.Panel,
    onSurface = Palette.Fg,
    surfaceVariant = Palette.PanelHigh,
    onSurfaceVariant = Palette.TextDim,
    surfaceContainerLow = Palette.Panel,
    surfaceContainer = Palette.PanelHigh,
    surfaceContainerHigh = Palette.PanelHigh,
    surfaceContainerHighest = Palette.PanelHigher,
    outline = Palette.Fg.copy(alpha = 0.2f),
    error = Palette.Record,
)

@Composable
fun OpenSmsTheme(content: @Composable () -> Unit) {
    val light = when (Settings.get(LocalContext.current).theme) {
        AppTheme.DARK -> false
        AppTheme.LIGHT -> true
        AppTheme.SYSTEM -> !isSystemInDarkTheme()
    }
    if (Palette.light != light) Palette.light = light
    MaterialTheme(colorScheme = scheme(), typography = Typography()) {
        CompositionLocalProvider(
            LocalTextSelectionColors provides TextSelectionColors(handleColor = Palette.Fg, backgroundColor = Palette.Fg.copy(alpha = 0.3f)),
            content = content,
        )
    }
}
