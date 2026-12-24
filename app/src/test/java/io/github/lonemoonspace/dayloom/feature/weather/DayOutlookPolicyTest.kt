package io.github.lonemoonspace.dayloom.feature.weather

import io.github.lonemoonspace.dayloom.feature.weather.domain.DayOutlookPolicy
import io.github.lonemoonspace.dayloom.feature.weather.domain.ForecastPoint
import io.github.lonemoonspace.dayloom.feature.weather.domain.OutlookDay
import io.github.lonemoonspace.dayloom.feature.weather.domain.PrecipKind.MIXED
import io.github.lonemoonspace.dayloom.feature.weather.domain.PrecipKind.RAIN
import io.github.lonemoonspace.dayloom.feature.weather.domain.PrecipKind.SNOW
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherTip
import io.github.lonemoonspace.dayloom.feature.weather.domain.WetSpell
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayOutlookPolicyTest {

    private val zone = ZoneId.of("Europe/Oslo")
    private val monday = LocalDate.of(2026, 10, 5)

    private fun at(day: Int, hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 10, day, hour, minute, 0, 0, zone)

    /** Two days of hourly points from Monday 00:00; [shape] can change any hour. / 周一 00:00 起两天的逐小时数据；[shape] 可改任意一小时。 */
    private fun points(shape: (ZonedDateTime, ForecastPoint) -> ForecastPoint = { _, p -> p }) = (0 until 48).map { h ->
        val t = monday.atStartOfDay(zone).plusHours(h.toLong())
        shape(t, ForecastPoint(time = t.toInstant().toEpochMilli(), temperature = 10.0, windSpeed = 3.0, symbol1h = "cloudy", precipitation1h = 0.0))
    }

    @Test
    fun `daytime shows today, from the evening on tomorrow`() {
        val morning = DayOutlookPolicy.outlook(points(), at(5, 7, 30))!!
        assertEquals(OutlookDay.TODAY, morning.day)
        assertEquals(monday, morning.date)
        val evening = DayOutlookPolicy.outlook(points(), at(5, 18))!!
        assertEquals(OutlookDay.TOMORROW, evening.day)
        assertEquals(monday.plusDays(1), evening.date)
    }

    @Test
    fun `today covers only the hours left, from the current hour`() {
        val temps = points { t, p -> p.copy(temperature = t.hour.toDouble()) }
        val outlook = DayOutlookPolicy.outlook(temps, at(5, 14, 20))!!
        assertEquals(14.0, outlook.minTemp, 0.0)
        assertEquals("the day ends at 22:00", 21.0, outlook.maxTemp, 0.0)
    }

    @Test
    fun `rain hours merge into spells and the symbol follows the wettest hour`() {
        val wet = points { t, p ->
            if (t.dayOfMonth == 5 && t.hour in setOf(9, 10, 15)) p.copy(precipitation1h = if (t.hour == 10) 1.5 else 0.5, symbol1h = "rain") else p
        }
        val outlook = DayOutlookPolicy.outlook(wet, at(5, 7))!!
        assertEquals(listOf(WetSpell(at(5, 9), at(5, 11), RAIN), WetSpell(at(5, 15), at(5, 16), RAIN)), outlook.wetSpells)
        assertEquals(2.5, outlook.precipMm, 1e-9)
        assertEquals("rain", outlook.symbolCode)
        assertTrue(WeatherTip.UMBRELLA in outlook.tips)
    }

    @Test
    fun `drizzle below the umbrella threshold is dry`() {
        val drizzle = points { _, p -> p.copy(precipitation1h = 0.1) }
        val outlook = DayOutlookPolicy.outlook(drizzle, at(5, 7))!!
        assertTrue(outlook.wetSpells.isEmpty())
        assertFalse(WeatherTip.UMBRELLA in outlook.tips)
    }

    @Test
    fun `tips for snow, ice, wind, sun and a wide range`() {
        val winter = points { t, p -> p.copy(temperature = 0.0, symbol1h = if (t.hour == 9) "snow" else "cloudy", precipitation1h = if (t.hour == 9) 0.5 else 0.0) }
        val tips = DayOutlookPolicy.outlook(winter, at(5, 7))!!.tips
        assertTrue(WeatherTip.SNOW in tips)
        assertTrue(WeatherTip.SLIPPERY in tips)
        assertFalse("snow alone needs no umbrella", WeatherTip.UMBRELLA in tips)

        val windy = points { _, p -> p.copy(windGust = 16.0) }
        assertTrue(WeatherTip.STRONG_WIND in DayOutlookPolicy.outlook(windy, at(5, 7))!!.tips)

        val sunny = points { t, p -> p.copy(symbol1h = "clearsky_day", uvIndex = 4.0, temperature = if (t.hour < 10) 8.0 else 18.0) }
        val sunnyTips = DayOutlookPolicy.outlook(sunny, at(5, 7))!!.tips
        assertTrue(WeatherTip.SUNSCREEN in sunnyTips)
        assertTrue(WeatherTip.LAYERS in sunnyTips)

        val cloudyUv = points { _, p -> p.copy(uvIndex = 4.0) }
        assertFalse("clear-sky UV under clouds", WeatherTip.SUNSCREEN in DayOutlookPolicy.outlook(cloudyUv, at(5, 7))!!.tips)
    }

    @Test
    fun `a spell says whether it rains or snows, or both`() {
        val falling = mapOf(8 to "lightsnow", 9 to "snow", 12 to "rain", 13 to "sleet", 16 to "snowshowers_day", 17 to "rainshowers_day")
        val changing = points { t, p -> falling[t.hour]?.let { p.copy(symbol1h = it, precipitation1h = 0.5) } ?: p }
        assertEquals(
            listOf(WetSpell(at(5, 8), at(5, 10), SNOW), WetSpell(at(5, 12), at(5, 14), MIXED), WetSpell(at(5, 16), at(5, 18), MIXED)),
            DayOutlookPolicy.outlook(changing, at(5, 7))!!.wetSpells,
        )
    }

    @Test
    fun `missing hours end a spell`() {
        val raining = points { _, p -> p.copy(symbol1h = "rain", precipitation1h = 0.5) }
        val gap = raining.filterNot { it.time == at(5, 12).toInstant().toEpochMilli() }
        assertEquals(
            listOf(WetSpell(at(5, 7), at(5, 12), RAIN), WetSpell(at(5, 13), at(5, 22), RAIN)),
            DayOutlookPolicy.outlook(gap, at(5, 7))!!.wetSpells,
        )
    }

    @Test
    fun `a little sleet or snow does not make a rainy day an umbrella-free one`() {
        for (late in listOf("sleet", "lightsnow")) {
            val wet = points { t, p -> if (t.hour < 20) p.copy(symbol1h = "rain", precipitation1h = 0.5) else p.copy(symbol1h = late, precipitation1h = 0.1) }
            val tips = DayOutlookPolicy.outlook(wet, at(5, 7))!!.tips
            assertTrue(late, WeatherTip.UMBRELLA in tips)
            assertTrue(late, WeatherTip.SNOW in tips)
        }
        val sleet = points { _, p -> p.copy(symbol1h = "sleet", precipitation1h = 0.5) }
        assertTrue("sleet wets like rain", WeatherTip.UMBRELLA in DayOutlookPolicy.outlook(sleet, at(5, 7))!!.tips)
    }

    @Test
    fun `heavy precipitation is named after what most of it falls as`() {
        val blizzard = points { t, p -> p.copy(temperature = -3.0, symbol1h = "heavysnow", precipitation1h = if (t.hour == 9) 6.0 else 1.0) }
        val snowTips = DayOutlookPolicy.outlook(blizzard, at(5, 7))!!.tips
        assertTrue(WeatherTip.HEAVY_SNOW in snowTips)
        assertFalse(WeatherTip.HEAVY_RAIN in snowTips)

        val downpour = points { t, p -> p.copy(symbol1h = "heavyrain", precipitation1h = if (t.hour == 9) 6.0 else 1.0) }
        val rainTips = DayOutlookPolicy.outlook(downpour, at(5, 7))!!.tips
        assertTrue(WeatherTip.HEAVY_RAIN in rainTips)
        assertFalse(WeatherTip.HEAVY_SNOW in rainTips)

        val mixed = points { t, p -> p.copy(symbol1h = if (t.hour < 10) "heavyrain" else "sleet", precipitation1h = if (t.hour == 9) 6.0 else 1.0) }
        assertTrue("rain turning to sleet is still a wet day", WeatherTip.HEAVY_RAIN in DayOutlookPolicy.outlook(mixed, at(5, 7))!!.tips)

        val mostlySnow = points { t, p -> p.copy(symbol1h = if (t.hour < 9) "rain" else "heavysnow", precipitation1h = 1.0) }
        val mostlySnowTips = DayOutlookPolicy.outlook(mostlySnow, at(5, 7))!!.tips
        assertTrue("two hours of rain do not turn a snowy day into a rainy one", WeatherTip.HEAVY_SNOW in mostlySnowTips)
        assertFalse(WeatherTip.HEAVY_RAIN in mostlySnowTips)
        assertTrue("but they still call for an umbrella", WeatherTip.UMBRELLA in mostlySnowTips)
    }

    @Test
    fun `a mild dry day is pleasant`() {
        val mild = points { _, p -> p.copy(temperature = 18.0) }
        assertEquals(listOf(WeatherTip.PLEASANT), DayOutlookPolicy.outlook(mild, at(5, 7))!!.tips)
    }

    @Test
    fun `every daytime hour for the chart, labelled every three hours from six`() {
        val outlook = DayOutlookPolicy.outlook(points(), at(5, 6))!!
        assertEquals((6..21).toList(), outlook.hours.map { it.time.hour })
        assertEquals(listOf(6, 9, 12, 15, 18, 21), DayOutlookPolicy.ticks(outlook.hours).map { it.time.hour })
    }

    @Test
    fun `no hourly data, no outlook`() {
        val sixHourly = points().map { it.copy(symbol1h = "", precipitation1h = null) }
        assertNull(DayOutlookPolicy.outlook(sixHourly, at(5, 7)))
    }
}
