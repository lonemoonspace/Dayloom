package io.github.lonemoonspace.dayloom.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.pow

/** The least contrast WCAG AA asks for small text, and for icons and other marks. / WCAG AA 对小字的最低对比度，以及对图标等标记的最低对比度。 */
internal const val AA_TEXT = 4.5
internal const val AA_ICON = 3.0

/** A scheme the app can show. / App 可能显示的一套配色。 */
internal class AppScheme(val name: String, val colors: ColorScheme, val dark: Boolean) {
    val status: StatusColors get() = if (dark) DarkStatusColors else LightStatusColors
    val surfaces: AppSurfaces get() = appSurfacesFor(colors, dark)

    /** What a see-through card can have behind it: the page, and a thread of its weave. / 半透明卡片背后可能是什么：页面，以及页面织纹的一根线。 */
    val page: List<Pair<String, Color>>
        get() {
            val thread = weaveColor(colors, dark)
            return listOf("page" to colors.background, "thread" to blend(thread, colors.background, thread.alpha))
        }

    /** Every fill a text inside a card can stand on, solid and see-through. / 卡片里的文字可能压在哪些底色上，包括不透明与半透明的。 */
    val fills: List<Pair<String, Color>>
        get() {
            val clear = surfaces.overWeave()
            return listOf("card" to surfaces.card, "tile" to surfaces.tile) + page.flatMap { (name, under) ->
                val card = blend(clear.card, under, clear.card.alpha)
                listOf("card over the $name" to card, "tile over the $name" to blend(clear.tile, card, clear.tile.alpha))
            }
        }
}

internal val presetSchemes: List<AppScheme> = ThemePreset.entries.flatMap { preset ->
    listOfNotNull(
        preset.light?.let { AppScheme("${preset.id} light", it, dark = false) },
        AppScheme("${preset.id} dark", preset.dark, dark = true),
    )
}

/**
 * The presets and the wallpaper. Colours from a wallpaper differ from phone to phone, but each role has a fixed lightness,
 * which is what contrast depends on, so the M3 baseline stands in for all of them.
 * 各个预设与壁纸配色。壁纸配色随手机而变，但每个角色的明度是固定的，而对比度取决于明度，所以用 M3 基线代表它们。
 */
internal val appSchemes: List<AppScheme> = presetSchemes + listOf(
    AppScheme("wallpaper light", lightColorScheme().asAppScheme(dark = false), dark = false),
    AppScheme("wallpaper dark", darkColorScheme().asAppScheme(dark = true), dark = true),
)

internal fun blend(fg: Color, bg: Color, alpha: Float) = Color(
    red = fg.red * alpha + bg.red * (1 - alpha),
    green = fg.green * alpha + bg.green * (1 - alpha),
    blue = fg.blue * alpha + bg.blue * (1 - alpha),
)

internal fun luminance(c: Color): Double {
    fun lin(v: Float): Double {
        val s = Math.round(v * 255f) / 255.0
        return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
}

internal fun contrast(a: Color, b: Color): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}
