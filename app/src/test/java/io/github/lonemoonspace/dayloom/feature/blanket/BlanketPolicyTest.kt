package io.github.lonemoonspace.dayloom.feature.blanket

import io.github.lonemoonspace.dayloom.feature.blanket.domain.BlanketPolicy
import io.github.lonemoonspace.dayloom.feature.blanket.domain.DayTemp
import io.github.lonemoonspace.dayloom.feature.blanket.domain.YearTemps
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlanketPolicyTest {

    private fun day(month: Int, day: Int, year: Int = 2026) = LocalDate.of(year, month, day)

    @Test
    fun `the card is in season from 20 December to 10 January`() {
        assertFalse(BlanketPolicy.inSeason(day(12, 19)))
        assertTrue(BlanketPolicy.inSeason(day(12, 20)))
        assertTrue(BlanketPolicy.inSeason(day(12, 31)))
        assertTrue(BlanketPolicy.inSeason(day(1, 1, 2027)))
        assertTrue(BlanketPolicy.inSeason(day(1, 10, 2027)))
        assertFalse(BlanketPolicy.inSeason(day(1, 11, 2027)))
        assertFalse(BlanketPolicy.inSeason(day(7, 1)))
    }

    @Test
    fun `early January shows the year that just ended`() {
        assertEquals(2026, BlanketPolicy.yearShown(day(12, 20)))
        assertEquals(2026, BlanketPolicy.yearShown(day(1, 10, 2027)))
        assertEquals(2027, BlanketPolicy.yearShown(day(1, 11, 2027)))
    }

    @Test
    fun `the last finished day is yesterday, or New Year's Eve once the year is over`() {
        assertEquals(day(12, 19), BlanketPolicy.lastDay(2026, day(12, 20)))
        assertEquals(day(12, 31), BlanketPolicy.lastDay(2026, day(1, 5, 2027)))
        assertEquals(day(12, 31), BlanketPolicy.lastDay(2026, day(1, 1, 2027)))
        assertNull(BlanketPolicy.lastDay(2027, day(1, 1, 2027)))
    }

    @Test
    fun `bands are 5 degrees wide with open ends`() {
        assertEquals(0, BlanketPolicy.band(-14.4))
        assertEquals(1, BlanketPolicy.band(-10.0))
        assertEquals(2, BlanketPolicy.band(-0.1))
        assertEquals(3, BlanketPolicy.band(0.0))
        assertEquals(5, BlanketPolicy.band(14.9))
        assertEquals(8, BlanketPolicy.band(25.0))
        assertEquals(8, BlanketPolicy.band(31.0))
        assertEquals(BlanketPolicy.BAND_COUNT - 1, BlanketPolicy.band(40.0))
    }

    @Test
    fun `the archive is asked from its first missing day to six days ago`() {
        val today = day(12, 20)
        assertEquals(day(1, 1)..day(12, 14), BlanketPolicy.archiveRange(2026, today, archivedDays = 0))
        assertEquals(day(12, 10)..day(12, 14), BlanketPolicy.archiveRange(2026, today, archivedDays = day(12, 9).dayOfYear))
        assertNull(BlanketPolicy.archiveRange(2026, today, archivedDays = day(12, 14).dayOfYear))
        // Early January for the year just ended: the archive stops at the year's end if it can. / 一月初看刚过完的一年：存档最多到年底。
        assertEquals(day(1, 1)..day(12, 31), BlanketPolicy.archiveRange(2026, day(1, 10, 2027), archivedDays = 0))
        assertEquals(day(1, 1)..day(12, 29), BlanketPolicy.archiveRange(2026, day(1, 4, 2027), archivedDays = 0))
    }

    @Test
    fun `the forecast service covers every day after the archive, within its limit`() {
        val today = day(12, 20)
        assertEquals(5, BlanketPolicy.recentPastDays(2026, today, archivedDays = day(12, 14).dayOfYear))
        assertNull(BlanketPolicy.recentPastDays(2026, today, archivedDays = day(12, 19).dayOfYear))
        assertEquals(BlanketPolicy.MAX_PAST_DAYS, BlanketPolicy.recentPastDays(2026, today, archivedDays = 0))
        assertEquals(4, BlanketPolicy.recentPastDays(2026, day(1, 4, 2027), archivedDays = day(12, 30).dayOfYear))
    }

    @Test
    fun `assembling keeps the archive first and fills the rest from the forecast service`() {
        val today = day(1, 8)
        val kept = listOf(-3.0, -4.0)
        val archive = mapOf(day(1, 3) to -5.04, day(1, 4) to null)
        val recent = mapOf(day(1, 1) to 9.0, day(1, 4) to -6.0, day(1, 5) to -7.06, day(1, 7) to -8.0, day(1, 8) to 99.0)

        val year = BlanketPolicy.assemble(2026, today, kept, archive, recent)

        assertEquals(2026, year.year)
        assertEquals(listOf(-3.0, -4.0, -5.0, -6.0, -7.1, null, -8.0), year.means)
        // The archive's own last reading, not the forecast's. / 存档自己的最后一个读数，不算预报服务的。
        assertEquals(3, year.archivedDays)
    }

    @Test
    fun `statistics read the woven days only`() {
        val means = listOf(-2.0, 4.0, null, -6.5, 12.25, -6.5, 12.25)
        val stats = BlanketPolicy.stats(YearTemps(2026, means))!!

        assertEquals(DayTemp(day(1, 4), -6.5), stats.coldest)
        assertEquals(DayTemp(day(1, 5), 12.25), stats.warmest)
        assertEquals(3, stats.frostDays)
        assertEquals(day(1, 7), stats.wovenThrough)
        assertEquals(2.3, stats.mean, 0.0)
        assertFalse(BlanketPolicy.finished(stats))
        assertNull(BlanketPolicy.stats(YearTemps(2026, listOf(null, null))))
    }

    @Test
    fun `a year woven to 31 December is finished`() {
        val stats = BlanketPolicy.stats(YearTemps(2026, List(365) { 1.0 }))!!
        assertTrue(BlanketPolicy.finished(stats))
        assertEquals(day(12, 31), stats.wovenThrough)
    }

    @Test
    fun `a day outside the year or past the readings has no mean`() {
        val temps = YearTemps(2026, listOf(1.0, 2.0))
        assertEquals(2.0, BlanketPolicy.mean(temps, day(1, 2))!!, 0.0)
        assertNull(BlanketPolicy.mean(temps, day(1, 3)))
        assertNull(BlanketPolicy.mean(temps, day(1, 2, 2027)))
    }
}
