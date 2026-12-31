package io.github.lonemoonspace.dayloom.feature.weather

import io.github.lonemoonspace.dayloom.feature.weather.domain.ToldWarning
import io.github.lonemoonspace.dayloom.feature.weather.domain.WarningPolicy
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherWarning
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WarningPolicyTest {

    private val zone = ZoneId.of("Europe/Oslo")
    private val now = ZonedDateTime.of(2026, 10, 20, 8, 20, 0, 0, zone)

    private fun at(hours: Long) = now.plusHours(hours).toInstant().toEpochMilli()

    private fun warning(event: String, level: Int, start: Long, end: Long, id: String = "$event-$level") =
        WeatherWarning(id = id, event = event, level = level, start = at(start), end = at(end))

    @Test
    fun `active drops ended and unknown levels and puts the most severe first`() {
        val over = warning("rain", 4, -10, -1)
        val unknown = warning("snow", 0, 1, 5)
        val yellowSoon = warning("ice", 2, 1, 5)
        val yellowLater = warning("rain", 2, 3, 9)
        val orange = warning("wind", 3, 20, 30)

        val active = WarningPolicy.active(listOf(over, unknown, yellowLater, orange, yellowSoon), now)

        assertEquals(listOf(orange, yellowSoon, yellowLater), active)
    }

    @Test
    fun `a warning already in force has no start`() {
        val window = WarningPolicy.window(warning("wind", 3, -2, 6), now)
        assertNull(window.start)
        assertEquals(now.plusHours(6), window.end)
        assertEquals(now.plusHours(2), WarningPolicy.window(warning("wind", 3, 2, 6), now).start)
    }

    private fun toNotify(vararg active: WeatherWarning, told: List<ToldWarning>) = WarningPolicy.toNotify(active.toList(), told, now)

    @Test
    fun `an update with a new id or a moved period is not told again but a raised level is`() {
        val first = warning("wind", 2, 4, 10, id = "a")
        val (news, told) = toNotify(first, told = emptyList())
        assertEquals(listOf(first), news)

        assertEquals(emptyList<WeatherWarning>(), toNotify(first.copy(id = "b", description = "Stronger gusts on the coast."), told = told).first)
        assertEquals(emptyList<WeatherWarning>(), toNotify(warning("wind", 2, 3, 12, id = "c"), told = told).first)
        val raised = first.copy(id = "d", level = 3)
        assertEquals(listOf(raised), toNotify(raised, told = told).first)
    }

    @Test
    fun `a warning keeps the highest level told, and its latest period`() {
        val (_, told) = toNotify(warning("wind", 3, 4, 10), told = emptyList())
        val (_, lowered) = toNotify(warning("wind", 2, 8, 14), told = told)
        assertEquals(listOf(ToldWarning("wind", level = 3, start = at(8), end = at(14))), lowered)
        // Moved on again: near the period told last, though not near the first one. / 又往后挪了：和上次说的接得上，和第一次的接不上。
        assertEquals(emptyList<WeatherWarning>(), toNotify(warning("wind", 3, 19, 25), told = lowered).first)
    }

    @Test
    fun `the same weather well after it was over is a new warning, and so is another kind at the same time`() {
        val (_, told) = toNotify(warning("wind", 3, 4, 10), told = emptyList())
        assertEquals(emptyList<WeatherWarning>(), toNotify(warning("wind", 3, 16, 20), told = told).first)
        val nextDay = warning("wind", 2, 17, 24)
        assertEquals(listOf(nextDay), toNotify(nextDay, told = told).first)
        val rain = warning("rain", 2, 4, 10)
        assertEquals(listOf(rain), toNotify(rain, told = told).first)
    }

    @Test
    fun `one that is missing is remembered as such until its end`() {
        val wind = ToldWarning("wind", 3, at(1), at(5))
        val gone = toNotify(told = listOf(ToldWarning("rain", 2, at(-10), at(-1)), wind)).second
        assertEquals(listOf(wind.copy(missing = true)), gone)
        assertEquals("back again", listOf(wind), toNotify(warning("wind", 3, 1, 5), told = gone).second)
    }
}
