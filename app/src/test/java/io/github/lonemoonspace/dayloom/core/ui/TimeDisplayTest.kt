package io.github.lonemoonspace.dayloom.core.ui

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeDisplayTest {
    private val today = LocalDate.of(2026, 1, 1)

    @Test
    fun `a moment names its day only when it is not today, and its year only when it is not this year`() {
        assertEquals("", dateSkeleton(today, today, evenToday = false))
        assertEquals("MMMd", dateSkeleton(today, today))
        assertEquals("MMMd", dateSkeleton(today.plusDays(1), today, evenToday = false))
        // New Year's Eve is yesterday, and last year. / 除夕就是昨天，也是去年。
        assertEquals("yMMMd", dateSkeleton(today.minusDays(1), today, evenToday = false))
    }
}
