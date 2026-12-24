package io.github.lonemoonspace.dayloom.feature.weather

import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.notify.Delivery
import io.github.lonemoonspace.dayloom.core.notify.RuleDecision
import io.github.lonemoonspace.dayloom.core.notify.RuleInput
import io.github.lonemoonspace.dayloom.core.refresh.RefreshReport
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.refresh.SourceResult
import io.github.lonemoonspace.dayloom.feature.weather.domain.ToldWarning
import io.github.lonemoonspace.dayloom.feature.weather.domain.WarningRule
import io.github.lonemoonspace.dayloom.feature.weather.domain.WarningText
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherWarning
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherWarnings
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WarningRuleTest {

    private val id = SourceId("weather.warnings")
    private val start = ZonedDateTime.of(2026, 10, 20, 8, 0, 0, 0, ZoneId.of("Europe/Oslo"))
    private var feed = WeatherWarnings()
    private var refreshed = true
    private var told = emptyList<ToldWarning>()

    private val rule = WarningRule(
        enabled = flowOf(true),
        refreshed = { refreshed },
        warnings = { feed },
        channelId = "weather.warnings",
        deepLink = "dayloom://weather",
        notificationId = 1000,
    )

    private fun at(hours: Long): Instant = start.plusHours(hours).toInstant()

    /** A background round [hours] in, with these warnings in force. / 过了 [hours] 小时的一轮后台，这时有这些预警。 */
    private suspend fun round(hours: Long, vararg warnings: WeatherWarning): RuleDecision<List<ToldWarning>> {
        feed = WeatherWarnings(warnings.toList())
        val input = RuleInput(RefreshReport(mapOf(id to SourceResult.Success(start.toInstant())), start.toInstant()), start.plusHours(hours))
        // The state goes through the codec, as it does in the app. / 状态和 App 里一样过一遍编解码。
        return rule.evaluate(input, rule.codec.decode(rule.codec.encode(told))).also { told = it.newState }
    }

    private val wind = WeatherWarning(id = "w1", event = "wind", level = 3, start = at(2).toEpochMilli(), end = at(12).toEpochMilli())
    private val rain = WeatherWarning(id = "r1", event = "rain", level = 2, start = at(4).toEpochMilli(), end = at(20).toEpochMilli())

    @Test
    fun `rings for a new warning and a raised level, and only updates for the rest`() = runTest {
        val first = round(0, wind).notifications.single()
        assertEquals(Delivery.RING, first.delivery)
        assertEquals(WarningText.title(wind), first.title)
        assertEquals("the system takes it down when the warning ends", at(12), first.until)

        val reworded = round(1, wind.copy(id = "w2", description = "Reworded.")).notifications.single()
        assertEquals("another id and other words", Delivery.UPDATE, reworded.delivery)
        assertEquals("the same text, so nothing moves in the shade", first.title to first.body, reworded.title to reworded.body)

        val lowered = wind.copy(level = 2)
        assertEquals(Delivery.UPDATE, round(2, lowered).notifications.single().delivery)
        assertEquals("back up to what was told", Delivery.UPDATE, round(3, wind).notifications.single().delivery)
        assertEquals("higher than ever told", Delivery.RING, round(4, wind.copy(level = 4)).notifications.single().delivery)
    }

    @Test
    fun `a new warning beside one told about rings and goes first`() = runTest {
        round(0, wind)
        val both = round(1, wind, rain).notifications.single()
        assertEquals(Delivery.RING, both.delivery)
        assertEquals(UiText.Res(R.string.weather_warning_notify_title), both.title)
        assertEquals(UiText.Lines(listOf(rain, wind).map { WarningText.line(it, start.plusHours(1)) }), both.body)
        assertEquals("until the last one ends", at(20), both.until)

        // Wind ends at +12 h; rain goes on. / 大风在 +12 小时结束，雨还在。
        val oneEnded = round(13, wind, rain).notifications.single()
        assertEquals(Delivery.UPDATE, oneEnded.delivery)
        assertEquals(WarningText.title(rain), oneEnded.title)
    }

    @Test
    fun `goes when all are over, once`() = runTest {
        round(0, wind)
        assertEquals("withdrawn before its end", listOf(1000), round(1).cancel)
        // It can be missing from one answer and back in the next. / 可能这次的回答里没有它，下次又有了。
        assertEquals(Delivery.UPDATE, round(2, wind).notifications.single().delivery)

        val over = round(21, wind)
        assertEquals(listOf(1000), over.cancel)
        assertTrue(over.newState.isEmpty())
        assertTrue(round(22).cancel.isEmpty())
    }

    @Test
    fun `does nothing when the warnings were not refreshed this round`() = runTest {
        refreshed = false
        val decision = round(0, wind)
        assertTrue(decision.notifications.isEmpty())
        assertTrue(decision.newState.isEmpty())
    }
}
