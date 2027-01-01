package io.github.lonemoonspace.dayloom.core.ui.theme

import androidx.compose.ui.graphics.Color
import io.github.lonemoonspace.dayloom.core.ui.STATUS_CHIP_TINT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WCAG contrast of the status colours on the card, tile and chip backgrounds, and of the text pairs every scheme draws:
 * buttons, line tags, muted and quiet text and the greeting on the page, also where it crosses the background weave. What
 * only one feature draws is in FeatureContrastTest.
 * 状态色在卡片、小块与徽标底色上的 WCAG 对比度，以及每套配色实际用到的文字搭配：按钮、线路号、浅一级和最淡的文字、页面上的问候语，
 * 包括压在背景织纹线上的情况。只有某个功能用到的搭配见 FeatureContrastTest。
 */
class StatusColorsContrastTest {

    @Test
    fun `status colours reach AA text contrast on cards, tiles and chips in every scheme`() {
        for (scheme in appSchemes) {
            for ((name, color) in scheme.status.named()) {
                for ((fill, bg) in scheme.fills) {
                    val where = "${scheme.name}: $name on a $fill"
                    assertTrue(where, contrast(color, bg) >= AA_TEXT)
                    assertTrue("$where, chip", contrast(color, blend(color, bg, STATUS_CHIP_TINT)) >= AA_TEXT)
                }
            }
        }
    }

    @Test
    fun `text pairs reach AA contrast in every scheme`() {
        for (scheme in appSchemes) {
            val name = scheme.name
            val s = scheme.colors
            assertTrue("$name filled button", contrast(s.onPrimary, s.primary) >= AA_TEXT)
            assertTrue("$name line tag", contrast(s.secondaryContainer, s.onSecondaryContainer) >= AA_TEXT)
            assertTrue("$name replacement-bus tag", contrast(s.tertiaryContainer, s.onTertiaryContainer) >= AA_TEXT)
            assertTrue("$name cache tag", contrast(s.onSurfaceVariant, s.surfaceVariant) >= AA_TEXT)
            assertTrue("$name the followed team's line", contrast(s.onSurface, s.primaryContainer) >= AA_TEXT)
            for ((fill, bg) in scheme.fills) {
                assertTrue("$name text on a $fill", contrast(s.onSurface, bg) >= AA_TEXT)
                assertTrue("$name muted text on a $fill", contrast(s.onSurfaceVariant, bg) >= AA_TEXT)
            }
            assertTrue("$name error on card", contrast(s.error, scheme.surfaces.card) >= AA_TEXT)
        }
    }

    @Test
    fun `the quietest text reaches AA contrast wherever it stands`() {
        for (scheme in appSchemes) {
            val s = scheme.colors
            for ((fill, bg) in scheme.fills + scheme.page + ("sheet" to s.surfaceContainerLow)) {
                assertTrue("${scheme.name}: quiet text on a $fill", contrast(s.outline, bg) >= AA_TEXT)
            }
        }
    }

    @Test
    fun `text on the page keeps AA contrast where it crosses a weave thread`() {
        for (scheme in appSchemes) {
            val s = scheme.colors
            for ((under, bg) in scheme.page) {
                for ((name, text) in listOf("text" to s.onBackground, "greeting" to s.primary, "muted text" to s.onSurfaceVariant)) {
                    assertTrue("${scheme.name}: $name on the $under", contrast(text, bg) >= AA_TEXT)
                }
            }
        }
    }

    @Test
    fun `cards are lighter than the page in every scheme`() {
        for (scheme in appSchemes) {
            assertTrue(scheme.name, luminance(scheme.surfaces.card) > luminance(scheme.colors.background))
        }
    }

    @Test
    fun `dark-only presets fall back to a light preset and ids round-trip`() {
        for (preset in ThemePreset.entries) {
            assertSame(preset, ThemePreset.of(preset.id))
            if (preset.darkOnly) assertSame(ThemePreset.LIGHT_FALLBACK.light, preset.schemeFor(dark = false))
        }
        assertNotNull(ThemePreset.LIGHT_FALLBACK.light)
        assertNull(ThemePreset.of(""))
        assertNull(ThemePreset.of("removed_in_a_later_version"))
    }

    @Test
    fun `the contrast formula matches known WCAG values`() {
        assertEquals(21.0, contrast(Color.Black, Color.White), 0.001)
        assertEquals(4.54, contrast(Color(0xFF767676), Color.White), 0.01)
    }

    private fun StatusColors.named() =
        listOf("green" to green, "amber" to amber, "red" to red, "gray" to gray, "orange" to orange, "rain" to rain)
}
