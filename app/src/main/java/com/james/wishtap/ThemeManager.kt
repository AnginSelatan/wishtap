package com.james.wishtap

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/**
 * ThemeManager — the 20 Wishtap themes plus the dynamic (system-following)
 * theme derived from a single accent colour.
 *
 * Static palettes are ported from the HTML prototype CSS. Dynamic palettes
 * are derived with [mix], ported from the prototype's JS.
 */
object ThemeManager {

    data class Palette(
        val kbBg: Int,
        val keyBg: Int,
        val keyText: Int,
        val keySub: Int,
        val specialBg: Int,
        val specialText: Int,
        val accent: Int,
        val shadow: Int
    )

    data class ThemeDef(
        val id: String,
        val name: String,
        val c1: Int,
        val c2: Int
    )

    val THEMES: List<ThemeDef> = listOf(
        ThemeDef("mochi", "Mochi", Color.parseColor("#e9e3da"), Color.parseColor("#d96f47")),
        ThemeDef("sakura", "Sakura Blush", Color.parseColor("#f8e2e9"), Color.parseColor("#e5638c")),
        ThemeDef("ocean", "Ocean Breeze", Color.parseColor("#d5ebf5"), Color.parseColor("#1b87b8")),
        ThemeDef("matcha", "Matcha", Color.parseColor("#e2ecd7"), Color.parseColor("#5d8a3c")),
        ThemeDef("midnight", "Midnight", Color.parseColor("#1c222c"), Color.parseColor("#2cb59c")),
        ThemeDef("sunset", "Sunset", Color.parseColor("#fdebd3"), Color.parseColor("#e85d26")),
        ThemeDef("lavender", "Lavender", Color.parseColor("#e9e2f5"), Color.parseColor("#7c5cbf")),
        ThemeDef("mint", "Mint Fresh", Color.parseColor("#d9f2e6"), Color.parseColor("#0da678")),
        ThemeDef("coffee", "Coffee", Color.parseColor("#ece1d3"), Color.parseColor("#8b5a2b")),
        ThemeDef("forest", "Forest", Color.parseColor("#1a2b1f"), Color.parseColor("#6bcb77")),
        ThemeDef("sky", "Sky Blue", Color.parseColor("#dbeeff"), Color.parseColor("#2f80ed")),
        ThemeDef("peach", "Peach", Color.parseColor("#ffe8d6"), Color.parseColor("#ff7e47")),
        ThemeDef("denim", "Denim", Color.parseColor("#d6e0ee"), Color.parseColor("#345995")),
        ThemeDef("lemon", "Lemon", Color.parseColor("#fef6c7"), Color.parseColor("#d9a404")),
        ThemeDef("coral", "Coral", Color.parseColor("#ffe2dc"), Color.parseColor("#ff5a4e")),
        ThemeDef("navy", "Navy Night", Color.parseColor("#141e33"), Color.parseColor("#4da3ff")),
        ThemeDef("rosewood", "Rosewood", Color.parseColor("#f3dfe2"), Color.parseColor("#b0304d")),
        ThemeDef("sand", "Sand", Color.parseColor("#f2ead8"), Color.parseColor("#c08a2d")),
        ThemeDef("grape", "Grape", Color.parseColor("#eedeff"), Color.parseColor("#8e44ad")),
        ThemeDef("charcoal", "Charcoal", Color.parseColor("#2b2b2b"), Color.parseColor("#ff8c42"))
    )

    val DYN_ACCENTS: List<Pair<String, String>> = listOf(
        "Biru" to "#2f80ed",
        "Teal" to "#0b7a68",
        "Daun" to "#5d8a3c",
        "Terakota" to "#d96f47",
        "Mawar" to "#e5638c",
        "Anggur" to "#7c5cbf",
        "Kuning" to "#d9a404"
    )

    /** Light-theme key shadow: 25% black-ish of the key text colour. */
    private fun lightShadow(keyText: Int): Int =
        Color.argb(64, Color.red(keyText), Color.green(keyText), Color.blue(keyText))

    /** Dark-theme key shadow: ~50% black. */
    private val darkShadow: Int = Color.argb(128, 0, 0, 0)

    private val STATIC_PALETTES: Map<String, Palette> = mapOf(
        "mochi" to Palette(
            kbBg = Color.parseColor("#e9e3da"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#33302b"), keySub = Color.parseColor("#8a8378"),
            specialBg = Color.parseColor("#d9d1c3"), specialText = Color.parseColor("#33302b"),
            accent = Color.parseColor("#d96f47"),
            shadow = Color.argb(64, 0x33, 0x30, 0x2b)
        ),
        "sakura" to Palette(
            kbBg = Color.parseColor("#f8e2e9"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#5b2a35"), keySub = Color.parseColor("#b98a97"),
            specialBg = Color.parseColor("#f2c3d2"), specialText = Color.parseColor("#5b2a35"),
            accent = Color.parseColor("#e5638c"),
            shadow = lightShadow(Color.parseColor("#5b2a35"))
        ),
        "ocean" to Palette(
            kbBg = Color.parseColor("#d5ebf5"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#173f52"), keySub = Color.parseColor("#7fa8bc"),
            specialBg = Color.parseColor("#a9d3e7"), specialText = Color.parseColor("#173f52"),
            accent = Color.parseColor("#1b87b8"),
            shadow = lightShadow(Color.parseColor("#173f52"))
        ),
        "matcha" to Palette(
            kbBg = Color.parseColor("#e2ecd7"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#2f4423"), keySub = Color.parseColor("#8ba67c"),
            specialBg = Color.parseColor("#c3d9ad"), specialText = Color.parseColor("#2f4423"),
            accent = Color.parseColor("#5d8a3c"),
            shadow = lightShadow(Color.parseColor("#2f4423"))
        ),
        "midnight" to Palette(
            kbBg = Color.parseColor("#1c222c"), keyBg = Color.parseColor("#2d3542"),
            keyText = Color.parseColor("#eef2f7"), keySub = Color.parseColor("#8494a7"),
            specialBg = Color.parseColor("#222935"), specialText = Color.parseColor("#eef2f7"),
            accent = Color.parseColor("#2cb59c"),
            shadow = darkShadow
        ),
        "sunset" to Palette(
            kbBg = Color.parseColor("#fdebd3"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#5a2d16"), keySub = Color.parseColor("#c08a6a"),
            specialBg = Color.parseColor("#f9cfa3"), specialText = Color.parseColor("#5a2d16"),
            accent = Color.parseColor("#e85d26"),
            shadow = lightShadow(Color.parseColor("#5a2d16"))
        ),
        "lavender" to Palette(
            kbBg = Color.parseColor("#e9e2f5"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#3d2c5a"), keySub = Color.parseColor("#9a86c2"),
            specialBg = Color.parseColor("#d5c6ee"), specialText = Color.parseColor("#3d2c5a"),
            accent = Color.parseColor("#7c5cbf"),
            shadow = lightShadow(Color.parseColor("#3d2c5a"))
        ),
        "mint" to Palette(
            kbBg = Color.parseColor("#d9f2e6"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#1a3d2e"), keySub = Color.parseColor("#7fb99e"),
            specialBg = Color.parseColor("#b5e3cd"), specialText = Color.parseColor("#1a3d2e"),
            accent = Color.parseColor("#0da678"),
            shadow = lightShadow(Color.parseColor("#1a3d2e"))
        ),
        "coffee" to Palette(
            kbBg = Color.parseColor("#ece1d3"), keyBg = Color.parseColor("#fffaf3"),
            keyText = Color.parseColor("#3d2a1a"), keySub = Color.parseColor("#a68a6d"),
            specialBg = Color.parseColor("#d9c2a3"), specialText = Color.parseColor("#3d2a1a"),
            accent = Color.parseColor("#8b5a2b"),
            shadow = lightShadow(Color.parseColor("#3d2a1a"))
        ),
        "forest" to Palette(
            kbBg = Color.parseColor("#1a2b1f"), keyBg = Color.parseColor("#2a4030"),
            keyText = Color.parseColor("#e8f2e9"), keySub = Color.parseColor("#7fa88a"),
            specialBg = Color.parseColor("#22382a"), specialText = Color.parseColor("#e8f2e9"),
            accent = Color.parseColor("#6bcb77"),
            shadow = darkShadow
        ),
        "sky" to Palette(
            kbBg = Color.parseColor("#dbeeff"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#1a3552"), keySub = Color.parseColor("#7aa8c9"),
            specialBg = Color.parseColor("#b3d9f2"), specialText = Color.parseColor("#1a3552"),
            accent = Color.parseColor("#2f80ed"),
            shadow = lightShadow(Color.parseColor("#1a3552"))
        ),
        "peach" to Palette(
            kbBg = Color.parseColor("#ffe8d6"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#5a2e1a"), keySub = Color.parseColor("#c99a7a"),
            specialBg = Color.parseColor("#ffd1a8"), specialText = Color.parseColor("#5a2e1a"),
            accent = Color.parseColor("#ff7e47"),
            shadow = lightShadow(Color.parseColor("#5a2e1a"))
        ),
        "denim" to Palette(
            kbBg = Color.parseColor("#d6e0ee"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#1e2f4a"), keySub = Color.parseColor("#7d95b5"),
            specialBg = Color.parseColor("#b8c9e0"), specialText = Color.parseColor("#1e2f4a"),
            accent = Color.parseColor("#345995"),
            shadow = lightShadow(Color.parseColor("#1e2f4a"))
        ),
        "lemon" to Palette(
            kbBg = Color.parseColor("#fef6c7"), keyBg = Color.parseColor("#fffef5"),
            keyText = Color.parseColor("#4a3d0a"), keySub = Color.parseColor("#b8a86a"),
            specialBg = Color.parseColor("#f5e79a"), specialText = Color.parseColor("#4a3d0a"),
            accent = Color.parseColor("#d9a404"),
            shadow = lightShadow(Color.parseColor("#4a3d0a"))
        ),
        "coral" to Palette(
            kbBg = Color.parseColor("#ffe2dc"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#5a201a"), keySub = Color.parseColor("#c98a80"),
            specialBg = Color.parseColor("#ffc4b3"), specialText = Color.parseColor("#5a201a"),
            accent = Color.parseColor("#ff5a4e"),
            shadow = lightShadow(Color.parseColor("#5a201a"))
        ),
        "navy" to Palette(
            kbBg = Color.parseColor("#141e33"), keyBg = Color.parseColor("#22304d"),
            keyText = Color.parseColor("#e6edf7"), keySub = Color.parseColor("#7a90b5"),
            specialBg = Color.parseColor("#1a2742"), specialText = Color.parseColor("#e6edf7"),
            accent = Color.parseColor("#4da3ff"),
            shadow = Color.argb(140, 0, 0, 0)
        ),
        "rosewood" to Palette(
            kbBg = Color.parseColor("#f3dfe2"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#4a1f28"), keySub = Color.parseColor("#b07f8a"),
            specialBg = Color.parseColor("#e3b8c0"), specialText = Color.parseColor("#4a1f28"),
            accent = Color.parseColor("#b0304d"),
            shadow = lightShadow(Color.parseColor("#4a1f28"))
        ),
        "sand" to Palette(
            kbBg = Color.parseColor("#f2ead8"), keyBg = Color.parseColor("#fffdf5"),
            keyText = Color.parseColor("#4a3d22"), keySub = Color.parseColor("#b0a07a"),
            specialBg = Color.parseColor("#e0d3b0"), specialText = Color.parseColor("#4a3d22"),
            accent = Color.parseColor("#c08a2d"),
            shadow = lightShadow(Color.parseColor("#4a3d22"))
        ),
        "grape" to Palette(
            kbBg = Color.parseColor("#eedeff"), keyBg = Color.parseColor("#ffffff"),
            keyText = Color.parseColor("#3a1f5a"), keySub = Color.parseColor("#a07fc2"),
            specialBg = Color.parseColor("#d9bff5"), specialText = Color.parseColor("#3a1f5a"),
            accent = Color.parseColor("#8e44ad"),
            shadow = lightShadow(Color.parseColor("#3a1f5a"))
        ),
        "charcoal" to Palette(
            kbBg = Color.parseColor("#2b2b2b"), keyBg = Color.parseColor("#3d3d3d"),
            keyText = Color.parseColor("#f2f2f2"), keySub = Color.parseColor("#9a9a9a"),
            specialBg = Color.parseColor("#222222"), specialText = Color.parseColor("#f2f2f2"),
            accent = Color.parseColor("#ff8c42"),
            shadow = Color.argb(140, 0, 0, 0)
        )
    )

    fun parseColor(hex: String): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: IllegalArgumentException) {
            Color.parseColor("#2f80ed")
        }
    }

    /**
     * Linear RGB mix: t = 0 returns [a], t = 1 returns [b].
     * Alpha is kept opaque.
     */
    fun mix(a: Int, b: Int, t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        val r = (Color.red(a) * (1f - clamped) + Color.red(b) * clamped).toInt()
        val g = (Color.green(a) * (1f - clamped) + Color.green(b) * clamped).toInt()
        val bl = (Color.blue(a) * (1f - clamped) + Color.blue(b) * clamped).toInt()
        return Color.rgb(r, g, bl)
    }

    fun paletteFor(context: Context): Palette {
        if (!Prefs.dynEnabled) {
            return STATIC_PALETTES[Prefs.themeId] ?: STATIC_PALETTES.getValue("mochi")
        }

        val accent = parseColor(Prefs.dynAccent)
        val isDark = when (Prefs.dynMode) {
            "dark" -> true
            "light" -> false
            else -> {
                val nightMask = context.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK
                nightMask == Configuration.UI_MODE_NIGHT_YES
            }
        }

        return if (isDark) {
            val keyText = mix(accent, Color.parseColor("#ffffff"), 0.88f)
            Palette(
                kbBg = mix(accent, Color.parseColor("#11161d"), 0.84f),
                keyBg = mix(accent, Color.parseColor("#242e3a"), 0.85f),
                keyText = keyText,
                keySub = mix(accent, Color.parseColor("#8b98a9"), 0.55f),
                specialBg = mix(accent, Color.parseColor("#1a222d"), 0.82f),
                specialText = keyText,
                accent = mix(accent, Color.parseColor("#ffffff"), 0.22f),
                shadow = Color.argb(128, 0, 0, 0)
            )
        } else {
            val keyText = mix(accent, Color.parseColor("#14202b"), 0.78f)
            Palette(
                kbBg = mix(accent, Color.parseColor("#ffffff"), 0.86f),
                keyBg = Color.parseColor("#ffffff"),
                keyText = keyText,
                keySub = mix(accent, Color.parseColor("#7a8699"), 0.45f),
                specialBg = mix(accent, Color.parseColor("#ffffff"), 0.72f),
                specialText = keyText,
                accent = accent,
                shadow = Color.argb(64, Color.red(keyText), Color.green(keyText), Color.blue(keyText))
            )
        }
    }

    /**
     * Returns (keyDp, panelDp, kbDp) corner radii in dp.
     * For "pill" the key radius is 999 — callers must clamp it to half
     * the key height to get a fully rounded key.
     */
    fun cornerRadius(corner: String): Triple<Int, Int, Int> = when (corner) {
        "rounder" -> Triple(16, 18, 20)
        "pill" -> Triple(999, 24, 28)
        "sharp" -> Triple(0, 0, 0)
        else -> Triple(8, 10, 12) // "rounded" and any unknown value
    }

    fun padBottomDp(pad: String): Int = when (pad) {
        "none" -> 0
        "s" -> 12
        "m" -> 28
        "l" -> 48
        else -> 28
    }
}
