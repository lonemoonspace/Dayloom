package io.github.lonemoonspace.dayloom.core.time

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class NorwayHolidaysTest {

    @Test
    fun `easter follows the moon`() {
        val sundays = listOf(LocalDate.of(2024, 3, 31), LocalDate.of(2025, 4, 20), LocalDate.of(2026, 4, 5), LocalDate.of(2027, 3, 28))
        assertEquals(sundays, sundays.map { NorwayHolidays.easterSunday(it.year) })
    }

    @Test
    fun `the twelve public holidays of 2026, and no other day`() {
        val year = generateSequence(LocalDate.of(2026, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == 2026 }
        val holidays = listOf("01-01", "04-02", "04-03", "04-05", "04-06", "05-01", "05-14", "05-17", "05-24", "05-25", "12-25", "12-26")
        assertEquals(holidays.map { LocalDate.parse("2026-$it") }, year.filter(NorwayHolidays::isHoliday).toList())
    }

    @Test
    fun `two holidays on one day are both named`() {
        assertEquals(listOf(NorwayHoliday.CONSTITUTION_DAY, NorwayHoliday.ASCENSION_DAY), NorwayHolidays.on(LocalDate.of(2012, 5, 17)))
    }
}
