package com.ofirpaz.digestdesk.core.designsystem

/**
 * Raw colors as 0xRRGGBB integers, with no Android or Compose types, so tests can check contrast on a
 * plain JVM. Values come from the web Desk's tokens (reference/web-desk/css-parts/app.base.css) and
 * docs/03-design.md.
 *
 * `faint` is for hairlines and disabled icons only. It is not used for text and is not held to the
 * text contrast rule.
 */
public class Palette(
    public val bg: Int,
    public val surface: Int,
    public val chrome: Int,
    public val ink: Int,
    public val muted: Int,
    public val faint: Int,
    public val rule: Int,
    public val accent: Int,
    public val onAccent: Int,
    public val accentSoft: Int,
    /** "You" notes and the green "For you" accent. */
    public val you: Int,
    /** The amber "Your angle" accent. */
    public val angle: Int,
    public val ok: Int,
    public val okBg: Int,
    public val bad: Int,
    public val badBg: Int,
    public val warn: Int,
    public val warnBg: Int,
    /** Chart series 1 to 3. */
    public val series: List<Int>,
    /** The rule beside equation boxes and quiz explanations. A line, not text. */
    public val eqRule: Int,
    /** Chart gridlines. */
    public val grid: Int,
    public val isDark: Boolean,
)

/**
 * Deviations from the web Desk's tokens, forced by ContrastTest (docs/03 requires 4.5:1 for text, and
 * WCAG asks 3:1 for chart lines): the amber `angle` text was 4.43:1 on white and 4.05:1 on sepia, and
 * chart series 3 (green) was 2.82:1. Each was darkened by the smallest step that passes.
 */
public object Palettes {
    public val Light: Palette = Palette(
        bg = 0xF5F6F8, surface = 0xFFFFFF, chrome = 0xECEEF2,
        ink = 0x1B1E25, muted = 0x5A616E, faint = 0x858C98, rule = 0xD8DCE3,
        accent = 0x1E5A96, onAccent = 0xFFFFFF, accentSoft = 0xE2EBF5,
        you = 0x2C7550, angle = 0x9C6215,
        ok = 0x2C7550, okBg = 0xE6F2EA, bad = 0xB0412E, badBg = 0xF8E8E4, warn = 0x9A5F12, warnBg = 0xF6EEDF,
        series = listOf(0x2A78D6, 0xEB6834, 0x189D6D),
        eqRule = 0x8B93B8, grid = 0xE3E6EC,
        isDark = false,
    )

    public val Dark: Palette = Palette(
        bg = 0x121419, surface = 0x1A1D24, chrome = 0x16191F,
        ink = 0xE7E9EE, muted = 0x9BA2AE, faint = 0x737A86, rule = 0x2D323B,
        accent = 0x86B6EA, onAccent = 0x0D1826, accentSoft = 0x1D2B3B,
        you = 0x6FC593, angle = 0xE2AA5C,
        ok = 0x6FC593, okBg = 0x17291F, bad = 0xE8826F, badBg = 0x311B17, warn = 0xE2AA5C, warnBg = 0x2C2316,
        series = listOf(0x3987E5, 0xD95926, 0x199E70),
        eqRule = 0x6A7299, grid = 0x2A2F38,
        isDark = true,
    )

    /** Dark with a pure black background, for OLED screens. Only the surfaces change. */
    public val TrueBlack: Palette = Dark.copy(bg = 0x000000, surface = 0x0B0C0F, chrome = 0x050607)

    public val Sepia: Palette = Palette(
        bg = 0xF3EBDD, surface = 0xFAF4E8, chrome = 0xEAE0CC,
        ink = 0x2E2618, muted = 0x6B5E4A, faint = 0x8A7C64, rule = 0xDCCFB8,
        accent = 0x1E5A96, onAccent = 0xFFFFFF, accentSoft = 0xE9DFCB,
        you = 0x2C7550, angle = 0x9C6215,
        ok = 0x2C7550, okBg = 0xE6F2EA, bad = 0xB0412E, badBg = 0xF8E8E4, warn = 0x9A5F12, warnBg = 0xF6EEDF,
        series = listOf(0x2A78D6, 0xDF6231, 0x189D6D),
        eqRule = 0x8B93B8, grid = 0xDCCFB8,
        isDark = false,
    )
}

internal fun Palette.copy(bg: Int = this.bg, surface: Int = this.surface, chrome: Int = this.chrome): Palette =
    Palette(
        bg, surface, chrome, ink, muted, faint, rule, accent, onAccent, accentSoft, you, angle,
        ok, okBg, bad, badBg, warn, warnBg, series, eqRule, grid, isDark,
    )

/** WCAG 2.x contrast ratio between two 0xRRGGBB colors, from 1.0 (identical) to 21.0 (black on white). */
public fun contrastRatio(a: Int, b: Int): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val (hi, lo) = if (la >= lb) la to lb else lb to la
    return (hi + 0.05) / (lo + 0.05)
}

private fun relativeLuminance(rgb: Int): Double {
    fun channel(shift: Int): Double {
        val c = ((rgb shr shift) and 0xFF) / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}
