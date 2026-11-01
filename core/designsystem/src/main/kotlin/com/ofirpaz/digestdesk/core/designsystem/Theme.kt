package com.ofirpaz.digestdesk.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/** How the user wants the app to look. */
public enum class ThemeMode { System, Light, Dark, Sepia }

/** Our own colors, for things Material's slots don't cover (the "you" and "angle" accents, chart series). */
public class DeskColors internal constructor(
    public val chrome: Color,
    public val faint: Color,
    public val you: Color,
    public val angle: Color,
    public val ok: Color,
    public val okBg: Color,
    public val bad: Color,
    public val badBg: Color,
    public val warn: Color,
    public val warnBg: Color,
    public val series: List<Color>,
    public val isDark: Boolean,
)

private val LocalDeskColors = staticCompositionLocalOf<DeskColors> { error("DeskTheme is missing") }
private val LocalDeskPalette = staticCompositionLocalOf<Palette> { error("DeskTheme is missing") }
private val LocalDeskType = staticCompositionLocalOf<DeskTypography> { error("DeskTheme is missing") }

public object DeskTheme {
    public val colors: DeskColors
        @Composable @ReadOnlyComposable get() = LocalDeskColors.current
    public val type: DeskTypography
        @Composable @ReadOnlyComposable get() = LocalDeskType.current

    /** The raw colors of the active theme, for places that don't use Compose colors (the reader's web page). */
    public val palette: Palette
        @Composable @ReadOnlyComposable get() = LocalDeskPalette.current
}

/**
 * The app theme.
 *
 * [dynamicColor] (Material You) is off by default so the editorial identity stays. It never applies
 * to Sepia, which is a fixed reading palette. [trueBlack] only affects dark mode.
 *
 * [layoutDirection] is left-to-right by default, whatever the phone's language. The app and the
 * editions are English-only, and a phone set to Hebrew would otherwise mirror the whole layout and
 * push punctuation to the wrong end of English sentences. Pass [LayoutDirection.Rtl] only once the
 * app has real right-to-left content.
 */
@Composable
public fun DeskTheme(
    mode: ThemeMode = ThemeMode.System,
    dynamicColor: Boolean = false,
    trueBlack: Boolean = false,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Dark -> true
        ThemeMode.Light, ThemeMode.Sepia -> false
    }
    val palette = when {
        mode == ThemeMode.Sepia -> Palettes.Sepia
        dark && trueBlack -> Palettes.TrueBlack
        dark -> Palettes.Dark
        else -> Palettes.Light
    }
    val context = LocalContext.current
    val scheme: ColorScheme =
        if (dynamicColor && mode != ThemeMode.Sepia) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            palette.toColorScheme()
        }

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalDeskColors provides palette.toDeskColors(),
        LocalDeskPalette provides palette,
        LocalDeskType provides deskTypography(),
    ) {
        MaterialTheme(colorScheme = scheme, typography = materialTypography(), content = content)
    }
}

private fun Int.c(): Color = Color(0xFF000000.toInt() or this)

internal fun Palette.toDeskColors(): DeskColors = DeskColors(
    chrome = chrome.c(), faint = faint.c(), you = you.c(), angle = angle.c(),
    ok = ok.c(), okBg = okBg.c(), bad = bad.c(), badBg = badBg.c(), warn = warn.c(), warnBg = warnBg.c(),
    series = series.map { it.c() }, isDark = isDark,
)

internal fun Palette.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent.c(),
        onPrimary = onAccent.c(),
        primaryContainer = accentSoft.c(),
        onPrimaryContainer = ink.c(),
        secondary = accent.c(),
        onSecondary = onAccent.c(),
        secondaryContainer = accentSoft.c(),
        onSecondaryContainer = ink.c(),
        tertiary = angle.c(),
        background = bg.c(),
        onBackground = ink.c(),
        surface = surface.c(),
        onSurface = ink.c(),
        surfaceVariant = chrome.c(),
        onSurfaceVariant = muted.c(),
        surfaceContainerLowest = bg.c(),
        surfaceContainerLow = surface.c(),
        surfaceContainer = chrome.c(),
        surfaceContainerHigh = chrome.c(),
        surfaceContainerHighest = chrome.c(),
        outline = faint.c(),
        outlineVariant = rule.c(),
        error = bad.c(),
        onError = onAccent.c(),
        errorContainer = badBg.c(),
        onErrorContainer = bad.c(),
    )
}
