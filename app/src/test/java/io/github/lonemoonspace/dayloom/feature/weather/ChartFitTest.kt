package io.github.lonemoonspace.dayloom.feature.weather

import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.feature.weather.ui.chartHeight
import io.github.lonemoonspace.dayloom.feature.weather.ui.labelEvery
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartFitTest {

    @Test
    fun `at the usual text size the chart keeps its height`() {
        assertEquals(118.dp, chartHeight(wet = true, valueLine = 16.dp, labelLine = 16.dp))
        assertEquals(100.dp, chartHeight(wet = false, valueLine = 16.dp, labelLine = 16.dp))
        // Smaller text than usual does not make it lower. / 字号比平时小，图表也不变矮。
        assertEquals(118.dp, chartHeight(wet = true, valueLine = 14.dp, labelLine = 14.dp))
    }

    @Test
    fun `with large text it grows by what its lines of text grow, so the curve keeps its room`() {
        // The value above the curve, the hours, and on a wet day the amounts. / 曲线上方的数值、钟点，下雨天还有降水量。
        assertEquals(118.dp + 14.dp + 16.dp * 2, chartHeight(wet = true, valueLine = 30.dp, labelLine = 32.dp))
        assertEquals(100.dp + 14.dp + 16.dp, chartHeight(wet = false, valueLine = 30.dp, labelLine = 32.dp))
    }

    private fun labels(width: Float, step: Float, count: Int = 5) = List(count) { i -> i * step..i * step + width }

    @Test
    fun `as many hours as stay apart are labelled`() {
        assertEquals(1, labelEvery(labels(width = 30f, step = 40f), gap = 8f))
        assertEquals(2, labelEvery(labels(width = 33f, step = 40f), gap = 8f))
        assertEquals(3, labelEvery(labels(width = 75f, step = 40f), gap = 8f))
    }

    @Test
    fun `one label alone is always drawn`() {
        assertEquals(5, labelEvery(labels(width = 300f, step = 40f), gap = 8f))
        assertEquals(1, labelEvery(labels(width = 300f, step = 40f, count = 1), gap = 8f))
        assertEquals(1, labelEvery(emptyList(), gap = 8f))
    }
}
