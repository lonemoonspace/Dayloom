package io.github.lonemoonspace.dayloom.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LineBreaksTest {

    /** What a line can be made of: [text] cut at the spaces where it may still break. / 一行由哪些部分组成：在还能换行的空格处切开 [text]。 */
    private fun parts(text: String) = text.split(' ').map { it.replace('\u00A0', ' ') }

    @Test
    fun `a number stays with its unit, and a dot with what comes before it`() {
        assertEquals(listOf("Wind", "4 m\u2060/\u2060s ·", "gusts", "9 m\u2060/\u2060s"), parts("Wind 4 m/s · gusts 9 m/s".keepUnits()))
        assertEquals(listOf("Without", "traffic", "21 min ·", "5 min", "slower"), parts("Without traffic 21 min · 5 min slower".keepUnits()))
        assertEquals(listOf("8:20 AM"), parts("8:20 AM".keepUnits()))
    }

    @Test
    fun `a Chinese unit is not split between its characters`() {
        assertEquals(listOf("畅通时", "21 分\u2060钟 ·", "比平时慢", "5 分\u2060钟"), parts("畅通时 21 分钟 · 比平时慢 5 分钟".keepUnits()))
        assertEquals(listOf("还有", "3 天"), parts("还有 3 天".keepUnits()))
    }

    @Test
    fun `text without numbers or dots stays as it is`() {
        assertEquals("Mum's birthday", "Mum's birthday".keepUnits())
        assertEquals("Lunar 9/16", "Lunar 9/16".keepUnits())
    }

    @Test
    fun `a name with a hyphen is one word`() {
        assertEquals("Union Saint-\u2060Gilloise", "Union Saint-Gilloise".wholeWords())
        assertEquals("Nordby", "Nordby".wholeWords())
    }
}
