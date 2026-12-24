package io.github.lonemoonspace.dayloom.feature.calendar

import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.notify.AppNotification
import io.github.lonemoonspace.dayloom.core.notify.Delivery
import io.github.lonemoonspace.dayloom.core.notify.RuleInput
import io.github.lonemoonspace.dayloom.core.refresh.RefreshReport
import io.github.lonemoonspace.dayloom.feature.calendar.data.LunarJavaProvider
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Anniversary
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryKind
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryPolicy
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryPolicy.Stage
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryRule
import io.github.lonemoonspace.dayloom.feature.calendar.domain.CalendarSystem
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Holiday
import io.github.lonemoonspace.dayloom.feature.calendar.domain.HolidayCountry
import io.github.lonemoonspace.dayloom.feature.calendar.domain.HolidayPolicy
import io.github.lonemoonspace.dayloom.feature.calendar.domain.LunarDate
import io.github.lonemoonspace.dayloom.feature.calendar.domain.details
import io.github.lonemoonspace.dayloom.feature.calendar.domain.headline
import io.github.lonemoonspace.dayloom.feature.calendar.domain.lunarDateText
import io.github.lonemoonspace.dayloom.feature.calendar.domain.yearsText
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Runs against the real lunar-java provider. Lunar results are checked by converting back with [LunarJavaProvider.lunarDate]
 * (verified against the Hong Kong Observatory tables) and against the holiday rules, rather than against dates typed in.
 * 用真实的 lunar-java 实现测试。农历结果用 [LunarJavaProvider.lunarDate]（已与香港天文台表核对）反查，或与节日规则对照，而不是对照手填的日期。
 */
class AnniversaryPolicyTest {

    private val lunar = LunarJavaProvider()

    private fun solar(month: Int, day: Int, year: Int = 0, kind: AnniversaryKind = AnniversaryKind.ANNIVERSARY, remind: Int = 3, id: String = "day1") =
        Anniversary(id = id, name = "N$id", kind = kind, month = month, day = day, year = year, remindDays = remind)

    private fun lunarDay(month: Int, day: Int, leap: Boolean = false, year: Int = 0, remind: Int = 3, id: String = "day1") = Anniversary(
        id = id, name = "N$id", kind = AnniversaryKind.BIRTHDAY, calendar = CalendarSystem.LUNAR,
        month = month, day = day, leapMonth = leap, year = year, remindDays = remind,
    )

    private fun date(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)

    private fun lunarOf(d: LocalDate): LunarDate = lunar.lunarDate(d)!!

    @Test
    fun `a gregorian date comes round this year or next, with the number of years`() {
        val wedding = solar(12, 7, year = 2022)
        val next = AnniversaryPolicy.next(wedding, date(2026, 12, 4), lunar)!!
        assertEquals(date(2026, 12, 7), next.date)
        assertEquals(3, next.daysUntil)
        assertEquals(4, next.years)
        // On the day it is still this year's, then it moves on. / 当天仍是今年这一次，过了才换到明年。
        assertEquals(0, AnniversaryPolicy.next(wedding, date(2026, 12, 7), lunar)!!.daysUntil)
        val after = AnniversaryPolicy.next(wedding, date(2026, 12, 8), lunar)!!
        assertEquals(date(2027, 12, 7), after.date)
        assertEquals(5, after.years)
    }

    @Test
    fun `the number of years is left out when the first year is unknown or not yet past`() {
        assertNull(AnniversaryPolicy.next(solar(12, 7), date(2026, 12, 4), lunar)!!.years)
        assertNull(AnniversaryPolicy.next(solar(12, 7, year = 2026), date(2026, 12, 4), lunar)!!.years)
    }

    @Test
    fun `29 February falls on 28 February in a common year`() {
        val leapDay = solar(2, 29)
        assertEquals(date(2027, 2, 28), AnniversaryPolicy.next(leapDay, date(2027, 1, 10), lunar)!!.date)
        assertEquals(date(2028, 2, 29), AnniversaryPolicy.next(leapDay, date(2028, 1, 10), lunar)!!.date)
    }

    @Test
    fun `a lunar birthday lands on its lunar date, with the age counted in lunar years`() {
        val mum = lunarDay(11, 2, year = 1965)
        val next = AnniversaryPolicy.next(mum, date(2026, 12, 4), lunar)!!
        assertEquals(LunarDate(11, 2, false, lunarOf(next.date).cycleYear), lunarOf(next.date))
        assertTrue(next.daysUntil in 0..30)
        assertEquals(61, next.years)
    }

    @Test
    fun `a 12th-month date late in the year falls in the next gregorian year`() {
        // Laba (12/8) is a holiday rule too, so the two must agree. / 腊八也是节日规则，两边必须一致。
        val laba = AnniversaryPolicy.next(lunarDay(12, 8), date(2026, 12, 4), lunar)!!
        assertEquals(2027, laba.date.year)
        assertEquals(listOf(Holiday.LABA), HolidayPolicy.on(laba.date, setOf(HolidayCountry.CN), lunar))
        // The same goes for Mid-Autumn and the Lantern Festival. / 中秋、元宵同理。
        val midAutumn = AnniversaryPolicy.next(lunarDay(8, 15), date(2026, 1, 1), lunar)!!
        assertEquals(listOf(Holiday.MID_AUTUMN), HolidayPolicy.on(midAutumn.date, setOf(HolidayCountry.CN), lunar))
    }

    @Test
    fun `the 30th of a short month falls on the 29th, the last day`() {
        // 12/30 is New Year's Eve whenever it exists, and New Year's Eve is the 29th when the month is short (2025–2029).
        // 腊月三十存在时就是除夕；腊月只有 29 天时除夕是廿九（2025–2029 年）。
        val daysSeen = mutableSetOf<Int>()
        for (year in 2024..2035) {
            val eve = AnniversaryPolicy.next(lunarDay(12, 30), date(year, 1, 1), lunar)!!
            assertTrue("$year", Holiday.NEW_YEARS_EVE in HolidayPolicy.on(eve.date, setOf(HolidayCountry.CN), lunar))
            daysSeen += lunarOf(eve.date).day
        }
        assertEquals(setOf(29, 30), daysSeen)
    }

    @Test
    fun `the occurrence carries the day actually kept, so the text matches the countdown`() {
        // 2025: the 12th month of lunar 2024 has 29 days, so 12/30 is kept on the 29th. / 2025 年初的腊月只有 29 天，三十在廿九过。
        val eve = AnniversaryPolicy.next(lunarDay(12, 30), date(2025, 1, 1), lunar)!!
        assertEquals(lunarOf(eve.date).day, eve.day)
        val leapBorn = AnniversaryPolicy.next(lunarDay(6, 15, leap = true), date(2026, 1, 1), lunar)!!
        assertEquals(false, leapBorn.leapMonth)
        assertEquals(true, AnniversaryPolicy.next(lunarDay(6, 15, leap = true), date(2025, 7, 20), lunar)!!.leapMonth)
        assertEquals(28, AnniversaryPolicy.next(solar(2, 29), date(2027, 1, 10), lunar)!!.day)
    }

    @Test
    fun `notification text uses the kept lunar day, the real date and the age`() {
        val o = AnniversaryPolicy.next(lunarDay(12, 30, year = 1960), date(2025, 1, 1), lunar)!!
        val lunarPart = lunarDateText(12, o.day, leap = false)
        val expected = UiText.Res(
            R.string.calendar_anniv_join,
            listOf(UiText.Res(R.string.calendar_anniv_join, listOf(lunarPart, UiText.Day(o.date))), UiText.Plural(R.plurals.calendar_anniv_age, o.years!!)),
        )
        assertEquals(expected, details(o))
        assertEquals(UiText.Res(R.string.calendar_anniv_notify_today, listOf(o.entry.name)), headline(o.copy(daysUntil = 0)))
        assertEquals(UiText.Plural(R.plurals.calendar_anniv_notify_days, 3, listOf(o.entry.name, 3)), headline(o.copy(daysUntil = 3)))
        assertNull(yearsText(o.copy(years = null)))
    }

    @Test
    fun `a leap-month birthday uses the leap month when the year has one, the ordinary month otherwise`() {
        // 2025 has a leap 6th month; 2026 has none. / 2025 年有闰六月，2026 年没有。
        val leapBorn = lunarDay(6, 15, leap = true)
        val in2025 = AnniversaryPolicy.next(leapBorn, date(2025, 7, 20), lunar)!!.date
        assertEquals(LunarDate(6, 15, true, 42), lunarOf(in2025))
        val in2026 = AnniversaryPolicy.next(leapBorn, date(2026, 1, 1), lunar)!!.date
        assertEquals(LunarDate(6, 15, false, 43), lunarOf(in2026))
        // Someone born in the ordinary 6th month never moves to the leap one. / 生在平月的人不会挪到闰月。
        val ordinary = AnniversaryPolicy.next(lunarDay(6, 15), date(2025, 1, 1), lunar)!!.date
        assertEquals(LunarDate(6, 15, false, 42), lunarOf(ordinary))
        // Once the ordinary 6/15 of 2025 has passed, the next one is 2026's, not the leap month's. / 2025 年平月十五过后，下一次是 2026 年的，不是闰月那天。
        val afterOrdinary = AnniversaryPolicy.next(lunarDay(6, 15), ordinary.plusDays(1), lunar)!!.date
        assertEquals(LunarDate(6, 15, false, 43), lunarOf(afterOrdinary))
    }

    @Test
    fun `the header shows at most two entries within two weeks, soonest first`() {
        val today = date(2026, 12, 4)
        val entries = listOf(
            solar(12, 20, id = "day1"),
            solar(12, 7, id = "day2"),
            solar(12, 5, id = "day3"),
            solar(12, 4, id = "day4"),
        )
        assertEquals(listOf("day4", "day3"), AnniversaryPolicy.header(entries, today, lunar).map { it.entry.id })
        assertEquals(emptyList<String>(), AnniversaryPolicy.header(listOf(solar(12, 19)), today, lunar).map { it.entry.id })
        assertEquals(listOf("day1"), AnniversaryPolicy.header(listOf(solar(12, 18)), today, lunar).map { it.entry.id })
    }

    @Test
    fun `brief items are those inside their own reminder window`() {
        val today = date(2026, 12, 4)
        val entries = listOf(solar(12, 7, remind = 3, id = "day1"), solar(12, 6, remind = 1, id = "day2"), solar(12, 4, remind = -1, id = "day3"))
        assertEquals(listOf("day3", "day1"), AnniversaryPolicy.briefItems(entries, today, lunar).map { it.entry.id })
    }

    @Test
    fun `reminded once ahead and once on the day, only in daytime`() {
        val entries = listOf(solar(12, 7, remind = 3))
        var state = AnniversaryPolicy.NotifiedState()
        fun at(y: Int, m: Int, d: Int, h: Int): List<Stage> {
            val decision = AnniversaryPolicy.evaluate(entries, LocalDateTime.of(y, m, d, h, 0), lunar, state)
            state = decision.newState
            return decision.reminders.map { it.stage }
        }
        assertEquals(emptyList<Stage>(), at(2026, 12, 3, 12))
        assertEquals(emptyList<Stage>(), at(2026, 12, 4, 7))
        assertEquals(listOf(Stage.AHEAD), at(2026, 12, 4, 8))
        assertEquals(emptyList<Stage>(), at(2026, 12, 5, 12))
        assertEquals(listOf(Stage.ON_THE_DAY), at(2026, 12, 7, 9))
        assertEquals(emptyList<Stage>(), at(2026, 12, 7, 15))
        // Next year starts over; this year's keys are dropped. / 明年重新计；今年的键被清理。
        assertEquals(listOf(Stage.AHEAD), at(2027, 12, 4, 9))
        assertTrue(state.keys.none { it.contains("2026") })
    }

    @Test
    fun `a first check on the day sends one reminder, and the choices on the day only and never hold`() {
        val day = LocalDateTime.of(2026, 12, 7, 10, 0)
        val first = AnniversaryPolicy.evaluate(listOf(solar(12, 7, remind = 3)), day, lunar, AnniversaryPolicy.NotifiedState())
        assertEquals(listOf(Stage.ON_THE_DAY), first.reminders.map { it.stage })
        assertEquals(2, first.newState.keys.size)
        val onDayOnly = listOf(solar(12, 7, remind = 0))
        assertEquals(0, AnniversaryPolicy.evaluate(onDayOnly, day.minusDays(1), lunar, AnniversaryPolicy.NotifiedState()).reminders.size)
        assertEquals(1, AnniversaryPolicy.evaluate(onDayOnly, day, lunar, AnniversaryPolicy.NotifiedState()).reminders.size)
        assertEquals(0, AnniversaryPolicy.evaluate(listOf(solar(12, 7, remind = -1)), day, lunar, AnniversaryPolicy.NotifiedState()).reminders.size)
    }

    @Test
    fun `a reminder still shown counts the days down without a sound, and goes when the day is over`() = runTest {
        val rule = AnniversaryRule(flowOf(true), { listOf(solar(12, 7, remind = 3)) }, lunar, "calendar.anniversaries", "dayloom://home") { 5_001 }
        val zone = ZoneId.of("Europe/Oslo")
        var state = AnniversaryPolicy.NotifiedState()
        suspend fun at(d: Int, h: Int): AppNotification? {
            val decision = rule.evaluate(RuleInput(RefreshReport(emptyMap(), Instant.EPOCH), ZonedDateTime.of(2026, 12, d, h, 0, 0, 0, zone)), state)
            state = decision.newState
            return decision.notifications.singleOrNull()
        }
        fun inDays(n: Int) = UiText.Plural(R.plurals.calendar_anniv_notify_days, n, listOf("Nday1", n))

        val ahead = at(4, 9)!!
        assertEquals(Delivery.RING to inDays(3), ahead.delivery to ahead.title)
        val nextDay = at(5, 1)!!
        assertEquals(Delivery.UPDATE to inDays(2), nextDay.delivery to nextDay.title)
        val onTheDay = at(7, 9)!!
        assertEquals(Delivery.RING to UiText.Res(R.string.calendar_anniv_notify_today, listOf("Nday1")), onTheDay.delivery to onTheDay.title)
        val midnight = date(2026, 12, 8).atStartOfDay(zone).toInstant()
        assertEquals("the same end every time", listOf(midnight, midnight, midnight), listOf(ahead, nextDay, onTheDay).map { it.until })
        assertNull(at(8, 9))
    }

    @Test
    fun `a rename keeps the notification, a new date or a delete withdraws it`() {
        val old = listOf(solar(12, 7, id = "day1"), solar(1, 1, id = "day2"))
        val renamed = listOf(old[0].copy(name = "other"), old[1])
        assertEquals(emptyList<Anniversary>(), AnniversaryPolicy.outdated(old, renamed))
        val moved = listOf(old[0].copy(day = 8), old[1])
        assertEquals(listOf(old[0]), AnniversaryPolicy.outdated(old, moved))
        assertEquals(listOf(old[1]), AnniversaryPolicy.outdated(old, listOf(old[0])))
        // Reminding later or never withdraws a shown reminder; earlier does not. / 改成更晚提醒或不提醒会撤下已显示的提醒；改早则不会。
        assertEquals(listOf(old[0]), AnniversaryPolicy.outdated(old, listOf(old[0].copy(remindDays = -1), old[1])))
        assertEquals(emptyList<Anniversary>(), AnniversaryPolicy.outdated(old, listOf(old[0].copy(remindDays = 7), old[1])))
    }

    @Test
    fun `a gregorian birth date converts to its lunar date and lunar year, and back`() {
        // 1966-01-20 is before that year's Spring Festival: lunar 12/29 of lunar year 1965. / 1966-01-20 在春节前：农历 1965 年腊月廿九。
        val solarBorn = solar(1, 20, year = 1966, kind = AnniversaryKind.BIRTHDAY)
        val asLunar = AnniversaryPolicy.convert(solarBorn, lunar)!!
        assertEquals(CalendarSystem.LUNAR, asLunar.calendar)
        assertEquals(listOf(12, 29, 1965), listOf(asLunar.month, asLunar.day, asLunar.year))
        assertEquals(false, asLunar.leapMonth)
        assertEquals(solarBorn.copy(), AnniversaryPolicy.convert(asLunar, lunar))
        // After the Spring Festival the lunar year is the same. / 春节后农历年份相同。
        val spring = AnniversaryPolicy.convert(solar(3, 15, year = 1988), lunar)!!
        assertEquals(listOf(1, 28, 1988), listOf(spring.month, spring.day, spring.year))
        assertEquals(date(1966, 1, 20), AnniversaryPolicy.firstDate(asLunar, lunar))
    }

    @Test
    fun `the lunar year switches exactly at the Spring Festival`() {
        // The Spring Festival of 2023 was on 22 January. / 2023 年春节是 1 月 22 日。
        fun lunarOf(y: Int, m: Int, d: Int) = AnniversaryPolicy.convert(solar(m, d, year = y), lunar)!!
        assertEquals(listOf(12, 2022), lunarOf(2023, 1, 21).let { listOf(it.month, it.year) })
        assertEquals(listOf(1, 1, 2023), lunarOf(2023, 1, 22).let { listOf(it.month, it.day, it.year) })
        assertEquals(listOf(1, 2023), lunarOf(2023, 1, 25).let { listOf(it.month, it.year) })
        // Late December is the 11th or 12th month of the same lunar year. / 12 月下旬是同一农历年的冬月或腊月。
        assertEquals(2025, lunarOf(2025, 12, 20).year)
        assertEquals(2025, lunarOf(2025, 12, 31).year)
        // Every day of 1990–2030 converts back to itself. / 1990–2030 年每一天换算回来都是它自己。
        var day = date(1990, 1, 1)
        while (day.year <= 2030) {
            val back = AnniversaryPolicy.convert(lunarOf(day.year, day.monthValue, day.dayOfMonth), lunar)!!
            assertEquals("$day", day, date(back.year, back.month, back.day))
            day = day.plusDays(1)
        }
    }

    @Test
    fun `first date in both calendars`() {
        assertEquals(date(1966, 1, 20), AnniversaryPolicy.firstDate(solar(1, 20, year = 1966), lunar))
        assertEquals(date(1966, 1, 20), AnniversaryPolicy.firstDate(lunarDay(12, 29, year = 1965), lunar))
    }

    @Test
    fun `asks only for a new or changed first day that converts`() {
        val born = solar(1, 20, year = 1966, kind = AnniversaryKind.BIRTHDAY)
        assertTrue(AnniversaryPolicy.shouldAsk(null, born, lunar))
        assertTrue(!AnniversaryPolicy.shouldAsk(born, born.copy(name = "renamed", remindDays = 7), lunar))
        assertTrue(AnniversaryPolicy.shouldAsk(born, born.copy(day = 21), lunar))
        assertTrue(AnniversaryPolicy.shouldAsk(born, born.copy(year = 1967), lunar))
        assertTrue(!AnniversaryPolicy.shouldAsk(null, born.copy(year = 0), lunar))
        // Hand-edited 31 April is clamped to 30 April in the editor; a rename must not ask. / 手改的 4 月 31 日在编辑面板里夹成 30 日；只改名不能问。
        val odd = solar(4, 31, year = 1990)
        assertTrue(!AnniversaryPolicy.shouldAsk(odd, AnniversaryPolicy.normalised(odd).copy(name = "x"), lunar))
    }

    @Test
    fun `saving keeps the edited id and gives a second entry a fresh one`() {
        val a = solar(1, 1, id = "day1")
        val b = solar(2, 2, id = "day2")
        val asLunar = lunarDay(12, 29, year = 1965)
        // New, one entry. / 新增一条。
        assertEquals(listOf("day1", "day2", "day3"), AnniversaryPolicy.save(listOf(a, b), null, listOf(asLunar)).map { it.id })
        // New, both: two fresh ids. / 新增「都过」：两个新 id。
        assertEquals(listOf("day1", "day2", "day3", "day4"), AnniversaryPolicy.save(listOf(a, b), null, listOf(asLunar, asLunar)).map { it.id })
        // Edit with both: the edited id stays on the first, the second takes the smallest free id. / 编辑后「都过」：原 id 留给第一条，第二条取最小空闲 id。
        val edited = AnniversaryPolicy.save(listOf(a, b), a, listOf(a.copy(name = "solar"), asLunar))
        assertEquals(listOf("day2", "day1", "day3"), edited.map { it.id })
        assertEquals("solar", edited[1].name)
        assertEquals(edited.size, edited.map { it.id }.toSet().size)
        // Edit with one: nothing added or lost. / 编辑保存一条：不增不减。
        assertEquals(listOf("day2", "day1"), AnniversaryPolicy.save(listOf(a, b), a, listOf(asLunar)).map { it.id })
    }

    @Test
    fun `no conversion without a year or for a day that did not exist`() {
        assertNull(AnniversaryPolicy.convert(solar(1, 20), lunar))
        assertNull(AnniversaryPolicy.convert(solar(2, 29, year = 2023), lunar))
        // 2026 has no leap 6th month. / 2026 年没有闰六月。
        assertNull(AnniversaryPolicy.convert(lunarDay(6, 15, leap = true, year = 2026), lunar))
    }

    @Test
    fun `new ids take the smallest unused number`() {
        assertEquals("day1", AnniversaryPolicy.newId(emptyList()))
        assertEquals("day2", AnniversaryPolicy.newId(listOf(solar(1, 1, id = "day1"), solar(1, 1, id = "day3"))))
        assertEquals(3, AnniversaryPolicy.idNumber("day3"))
        assertEquals(0, AnniversaryPolicy.idNumber("x"))
    }

    @Test
    fun `lunar month lengths and missing leap months`() {
        assertEquals(null, lunar.monthLength(2026, 6, isLeapMonth = true))
        assertTrue(lunar.monthLength(2025, 6, isLeapMonth = true) in 29..30)
        assertNull(lunar.solarDate(2025, 6, 31, isLeapMonth = false))
        assertEquals(date(2025, 7, 25), lunar.solarDate(2025, 6, 1, isLeapMonth = true))
        assertNull(lunar.monthLength(2100, 1, isLeapMonth = false))
    }
}
