package io.github.lonemoonspace.dayloom.feature.transit

import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.feature.transit.ui.RouteWidths
import io.github.lonemoonspace.dayloom.feature.transit.ui.RowLayout
import io.github.lonemoonspace.dayloom.feature.transit.ui.keepPlatforms
import io.github.lonemoonspace.dayloom.feature.transit.ui.rowLayouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteFitTest {

    /** "L1 (1) Asker R12 (3)": chips 22 + 31 and three gaps; two pills of 17 with their gaps; the stop in full. / 常见的换乘行宽度，站名完整。 */
    private val transfer = RouteWidths(fixed = 62.dp, platforms = 40.dp, stop = 33.dp)

    /** "L1 (1)": one chip, one pill. / 直达：一个线路胶囊、一个站台胶囊。 */
    private val direct = RouteWidths(fixed = 22.dp, platforms = 20.dp, stop = null)

    @Test
    fun `with room the platforms stay`() {
        // 160 - 62 - 40 = 58 left for the stop. / 站名还剩 58。
        assertTrue(keepPlatforms(160.dp, listOf(transfer, direct), minStop = 40.dp))
    }

    @Test
    fun `the platforms go when one stop name would get too narrow`() {
        // 140 - 62 - 40 = 38, under 40. / 只剩 38，不到 40。
        assertFalse(keepPlatforms(140.dp, listOf(direct, transfer), minStop = 40.dp))
    }

    @Test
    fun `direct-only cards keep them while they fit, with no stop to leave room for`() {
        assertTrue(keepPlatforms(42.dp, listOf(direct), minStop = 40.dp))
        assertFalse(keepPlatforms(41.dp, listOf(direct), minStop = 40.dp))
    }

    @Test
    fun `the whole route counts the stop only where there is one`() {
        assertEquals(135.dp, transfer.whole)
        assertEquals(42.dp, direct.whole)
    }

    @Test
    fun `large text keeps one line while every row fits in full`() {
        val layouts = rowLayouts(336.dp, whole = listOf(336.dp, 210.dp), times = listOf(200.dp, 190.dp))
        assertEquals(listOf(RowLayout.ONE_LINE, RowLayout.ONE_LINE), layouts)
    }

    @Test
    fun `one route that does not fit moves the route of every row to the next line`() {
        val layouts = rowLayouts(336.dp, whole = listOf(210.dp, 337.dp), times = listOf(200.dp, 336.dp))
        assertEquals(listOf(RowLayout.TWO_LINES, RowLayout.TWO_LINES), layouts)
    }

    @Test
    fun `only a status that does not fit beside its times gets a line of its own`() {
        val layouts = rowLayouts(336.dp, whole = listOf(480.dp, 300.dp), times = listOf(337.dp, 190.dp))
        assertEquals(listOf(RowLayout.STATUS_BELOW, RowLayout.TWO_LINES), layouts)
    }

    @Test
    fun `a route folded under another counts without adding a row`() {
        assertEquals(listOf(RowLayout.TWO_LINES), rowLayouts(336.dp, whole = listOf(300.dp, 340.dp), times = listOf(200.dp)))
        assertEquals(emptyList<RowLayout>(), rowLayouts(336.dp, whole = emptyList(), times = emptyList()))
    }
}
