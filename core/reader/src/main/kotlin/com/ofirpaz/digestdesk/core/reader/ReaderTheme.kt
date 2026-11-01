package com.ofirpaz.digestdesk.core.reader

import com.ofirpaz.digestdesk.core.designsystem.Palette

/** Turns the app's colors into the CSS variables the reader page understands. */
public object ReaderTheme {
    /** `#rrggbb` for a 0xRRGGBB integer. */
    public fun hex(rgb: Int): String = "#%06x".format(rgb and 0xFFFFFF)

    public fun cssVars(p: Palette): Map<String, String> = linkedMapOf(
        "--bg" to hex(p.bg),
        "--surface" to hex(p.surface),
        "--chrome" to hex(p.chrome),
        "--ink" to hex(p.ink),
        "--muted" to hex(p.muted),
        "--faint" to hex(p.faint),
        "--rule" to hex(p.rule),
        "--accent" to hex(p.accent),
        "--accent-ink" to hex(p.onAccent),
        "--accent-soft" to hex(p.accentSoft),
        "--you" to hex(p.you),
        "--angle" to hex(p.angle),
        "--eqrule" to hex(p.eqRule),
        "--ok" to hex(p.ok),
        "--okbg" to hex(p.okBg),
        "--bad" to hex(p.bad),
        "--badbg" to hex(p.badBg),
        "--warn" to hex(p.warn),
        "--warnbg" to hex(p.warnBg),
        "--s1" to hex(p.series[0]),
        "--s2" to hex(p.series[1]),
        "--s3" to hex(p.series[2]),
        "--grid" to hex(p.grid),
        "color-scheme" to if (p.isDark) "dark" else "light",
    )
}
