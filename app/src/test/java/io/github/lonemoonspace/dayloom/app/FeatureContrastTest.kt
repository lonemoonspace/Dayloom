package io.github.lonemoonspace.dayloom.app

import io.github.lonemoonspace.dayloom.core.ui.theme.AA_ICON
import io.github.lonemoonspace.dayloom.core.ui.theme.AA_TEXT
import io.github.lonemoonspace.dayloom.core.ui.theme.appSchemes
import io.github.lonemoonspace.dayloom.core.ui.theme.blend
import io.github.lonemoonspace.dayloom.core.ui.theme.contrast
import io.github.lonemoonspace.dayloom.core.ui.theme.overWeave
import io.github.lonemoonspace.dayloom.feature.calendar.ui.COUNTDOWN_TINT
import io.github.lonemoonspace.dayloom.feature.calendar.ui.HIGHLIGHT_TINT
import io.github.lonemoonspace.dayloom.feature.news.ui.UNSTARRED_ALPHA
import io.github.lonemoonspace.dayloom.feature.weather.domain.SkyTone
import io.github.lonemoonspace.dayloom.feature.weather.domain.WarningLevel
import io.github.lonemoonspace.dayloom.feature.weather.ui.QUIET_ALPHA
import io.github.lonemoonspace.dayloom.feature.weather.ui.SKY_ALPHA
import io.github.lonemoonspace.dayloom.feature.weather.ui.skyTint
import io.github.lonemoonspace.dayloom.feature.weather.ui.warningColors
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WCAG contrast of the colours that only one feature draws, in every scheme the app can show.
 * 只有某个功能用到的颜色的 WCAG 对比度，逐一检查 App 可能显示的每套配色。
 */
class FeatureContrastTest {

    @Test
    fun `text on the weather card reaches AA contrast under every sky`() {
        for (scheme in appSchemes) for (sky in SkyTone.entries) for ((name, under) in scheme.page) {
            val top = blend(skyTint(sky, scheme.dark), under, SKY_ALPHA)
            val card = scheme.surfaces.overWeave().card
            val bottom = blend(card, under, card.alpha)
            val where = "${scheme.name}, $sky over the $name"
            for (bg in listOf(top, bottom)) {
                assertTrue("$where: text", contrast(scheme.colors.onSurface, bg) >= AA_TEXT)
                assertTrue("$where: small text", contrast(blend(scheme.colors.onSurface, bg, QUIET_ALPHA), bg) >= AA_TEXT)
            }
            // The chance of rain and the source, in the lowest quarter, where little is left of the sky. / 降水概率与来源在最下面四分之一，那里天色已所剩无几。
            val low = blend(top, bottom, 0.25f)
            assertTrue("$where: quiet text at the bottom", contrast(scheme.colors.outline, low) >= AA_TEXT)
        }
    }

    @Test
    fun `text on a weather warning reaches AA contrast`() {
        for (level in WarningLevel.entries) {
            val (background, content) = warningColors(level)
            assertTrue("$level", contrast(content, background) >= AA_TEXT)
        }
    }

    @Test
    fun `the pills under the date reach AA contrast`() {
        for (scheme in appSchemes) for ((name, under) in scheme.page) {
            val pills = listOf(
                Triple("countdown", scheme.colors.onSurfaceVariant, COUNTDOWN_TINT),
                Triple("solar term", scheme.status.green, HIGHLIGHT_TINT),
                Triple("holiday", scheme.status.red, HIGHLIGHT_TINT),
            )
            for ((pill, color, tint) in pills) {
                assertTrue("${scheme.name}: $pill over the $name", contrast(color, blend(color, under, tint)) >= AA_TEXT)
            }
        }
    }

    @Test
    fun `the star of an article that is not starred can be seen`() {
        for (scheme in appSchemes) for ((fill, bg) in scheme.fills.filter { "card" in it.first }) {
            val star = blend(scheme.colors.onSurfaceVariant, bg, UNSTARRED_ALPHA)
            assertTrue("${scheme.name} on a $fill", contrast(star, bg) >= AA_ICON)
        }
    }
}
