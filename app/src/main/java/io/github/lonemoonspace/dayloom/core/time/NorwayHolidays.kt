package io.github.lonemoonspace.dayloom.core.time

import java.time.LocalDate

/** Norway's public holidays (offentlige fridager). / 挪威的公共假日（offentlige fridager）。 */
enum class NorwayHoliday {
    NEW_YEAR, MAUNDY_THURSDAY, GOOD_FRIDAY, EASTER_SUNDAY, EASTER_MONDAY, LABOUR_DAY, CONSTITUTION_DAY, ASCENSION_DAY, WHIT_SUNDAY,
    WHIT_MONDAY, CHRISTMAS_DAY, BOXING_DAY,
}

/**
 * Which days are public holidays in Norway. In core because it is not only the calendar's business: hardly anyone commutes on
 * them, and the timetables are those of a Sunday.
 * 挪威的哪些日子是公共假日。放在 core 里，因为不只日历用得到：这些日子几乎没人通勤，班次也按周日的时刻表。
 */
object NorwayHolidays {

    fun isHoliday(date: LocalDate): Boolean = on(date).isNotEmpty()

    /**
     * Fixed date first, then the Easter-based one; they can fall on the same day (Ascension Day on 1 May 2008 and 17 May
     * 2012, Whit Sunday on 17 May 2043), and both are listed.
     * 固定日期的在前，按复活节推算的在后；两者可能同一天（2008-05-01 与 2012-05-17 的耶稣升天节、2043-05-17 的圣灵降临节），都列出。
     */
    fun on(date: LocalDate): List<NorwayHoliday> {
        val easter = easterSunday(date.year)
        val movable = when (date) {
            easter.minusDays(3) -> NorwayHoliday.MAUNDY_THURSDAY
            easter.minusDays(2) -> NorwayHoliday.GOOD_FRIDAY
            easter -> NorwayHoliday.EASTER_SUNDAY
            easter.plusDays(1) -> NorwayHoliday.EASTER_MONDAY
            easter.plusDays(39) -> NorwayHoliday.ASCENSION_DAY
            easter.plusDays(49) -> NorwayHoliday.WHIT_SUNDAY
            easter.plusDays(50) -> NorwayHoliday.WHIT_MONDAY
            else -> null
        }
        return listOfNotNull(FIXED[date.monthValue to date.dayOfMonth], movable)
    }

    /**
     * Gregorian Easter Sunday (first Sunday after the first full moon on or after the equinox), by the Meeus/Jones/Butcher
     * algorithm; valid from 1583, no table.
     * 公历复活节（春分月圆后的第一个周日），用 Meeus/Jones/Butcher 算法，1583 年起成立，不查表。
     */
    fun easterSunday(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    private val FIXED = mapOf(
        (1 to 1) to NorwayHoliday.NEW_YEAR,
        (5 to 1) to NorwayHoliday.LABOUR_DAY,
        (5 to 17) to NorwayHoliday.CONSTITUTION_DAY,
        (12 to 25) to NorwayHoliday.CHRISTMAS_DAY,
        (12 to 26) to NorwayHoliday.BOXING_DAY,
    )
}
