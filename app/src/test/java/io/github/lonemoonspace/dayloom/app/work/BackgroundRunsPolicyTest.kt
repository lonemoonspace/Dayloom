package io.github.lonemoonspace.dayloom.app.work

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundRunsPolicyTest {

    /** Every time below is given in hours after this. / 下面的时刻都写成它之后的小时数。 */
    private val zero = Instant.parse("2026-12-27T00:00:00Z")
    private val boot = zero.minus(Duration.ofDays(20))

    private fun at(hours: Double): Instant = zero.plusSeconds((hours * 3600).toLong())
    private fun at(hours: Int): Instant = at(hours.toDouble())
    private fun hours(n: Double): Duration = Duration.ofSeconds((n * 3600).toLong())

    private fun BackgroundRecord.ran(hours: Double, upSince: Instant = boot) =
        BackgroundRunsPolicy.add(this, BackgroundRun(at(hours).toEpochMilli(), upSince.toEpochMilli()))

    /** Ten days old, with rounds at [hours] only. / 记录了十天，只在 [hours] 跑过。 */
    private fun only(vararg hours: Double) =
        hours.fold(BackgroundRecord(since = zero.minus(Duration.ofDays(10)).toEpochMilli())) { record, h -> record.ran(h) }

    /** Every quarter of an hour until the first of [hours], then at [hours]. / 在 [hours] 的第一个之前每一刻钟一轮，之后在 [hours]。 */
    private fun usualThen(vararg hours: Double) =
        only(*(generateSequence(-48.0) { it + 0.25 }.takeWhile { it < hours.first() }.toList() + hours.toList()).toDoubleArray())

    private fun BackgroundRecord.health(now: Double, upSince: Instant = boot) = BackgroundRunsPolicy.health(this, at(now), upSince)!!

    @Test
    fun `a quiet night with longer gaps is fine`() {
        val health = usualThen(0.0, 1.5, 5.0, 7.0, 7.25, 7.5).health(now = 7.6)
        assertEquals(BackgroundGap(at(1.5), at(5), hours(3.5)), health.longest)
        assertNull(health.stopped)
        assertNull("the record is older than a day", health.since)
    }

    @Test
    fun `a phone that lies unused all day was not stopped`() {
        // The system's own pace: the waits grow to six hours, with a few minutes of work in between.
        // 系统自己的节奏：等待逐次变长，最长六小时，中间工作几分钟。
        val rounds = listOf(1.0, 2.0, 4.0, 6.0, 6.0).runningFold(0.0) { at, wait -> at + wait + 0.125 }
        val health = usualThen(*rounds.toDoubleArray()).health(now = rounds.last() + 0.25)
        assertEquals(hours(6.125), health.longest?.length)
        assertNull(health.stopped)
    }

    @Test
    fun `a longer gap than the system makes means it was stopped`() {
        assertEquals(BackgroundGap(at(0), at(6.75), hours(6.75)), usualThen(0.0, 6.75).health(now = 7.0).stopped)
    }

    @Test
    fun `a stop that is still going on has no end yet`() {
        val health = usualThen(0.0, 1.0).health(now = 9.0)
        assertEquals(BackgroundGap(at(1), null, hours(8.0)), health.stopped)
    }

    @Test
    fun `the round that opening the app brings does not hide the night`() {
        assertEquals(BackgroundGap(at(-3.0), at(7.5), hours(10.5)), usualThen(-3.0, 7.5).health(now = 7.6).stopped)
    }

    @Test
    fun `counts the last 24 hours, and a gap that reaches into them in full`() {
        val record = only(-30.0, -20.0, -8.0, 0.0, 2.0)
        assertEquals("the one 22 hours ago is in, the one 32 hours ago is not", 4, record.health(now = 2.0).runs)
        assertEquals("25 hours ago is out", 3, record.health(now = 5.0).runs)
        assertEquals("but the gap after it ended in time", BackgroundGap(at(-20), at(-8), hours(12.0)), record.health(now = 5.0).longest)
        assertEquals("until its end is out too", BackgroundGap(at(2), null, hours(14.5)), record.health(now = 16.5).longest)
    }

    @Test
    fun `the time the phone was off does not count`() {
        val back = at(8)
        val health = usualThen(0.0).ran(8.5, upSince = back).health(now = 8.6, upSince = back)
        assertEquals(BackgroundGap(back, at(8.5), hours(0.5)), health.longest)
        assertNull(health.stopped)
        // Started and nothing since: counted from the start. / 开机后一直没动静：从开机算起。
        assertEquals(BackgroundGap(back, null, hours(7.0)), usualThen(0.0).health(now = 15.0, upSince = back).stopped)
    }

    @Test
    fun `a retry a minute later is the same round`() {
        val record = only(0.0, 0.02, 0.25)
        assertEquals(listOf(at(0), at(0.25)).map { it.toEpochMilli() }, record.runs.map { it.at })
    }

    @Test
    fun `a young record says since when, and a phone where nothing ever runs is noticed`() {
        assertNull("nothing is known before it begins", BackgroundRunsPolicy.health(BackgroundRecord(), at(0), boot))
        val begun = BackgroundRunsPolicy.begin(BackgroundRecord(), at(0))
        assertEquals("begun only once", begun, BackgroundRunsPolicy.begin(begun, at(5)))
        assertEquals(BackgroundHealth(runs = 0, longest = BackgroundGap(at(0), null, hours(2.0)), since = at(0)), begun.health(now = 2.0))
        assertEquals(BackgroundGap(at(0), null, hours(7.0)), begun.health(now = 7.0).stopped)
        assertEquals("a round can come before the app was ever opened", at(3).toEpochMilli(), BackgroundRecord().ran(3.0).since)
    }

    @Test
    fun `the record stays short`() {
        var record = BackgroundRecord()
        repeat(4 * 24 * 7) { record = record.ran(it * 0.25) }
        assertTrue("a day's worth and one more", record.runs.size in 96..98)
        assertEquals(96, record.health(now = 7 * 24 - 0.25).runs)
    }

    @Test
    fun `a clock set back starts the record over, a small correction does not`() {
        val record = only(0.0, 1.0, 2.0)
        assertEquals(record, BackgroundRunsPolicy.begin(record, at(1.95)))
        val restarted = record.ran(-24.0)
        assertEquals(at(-24).toEpochMilli(), restarted.since)
        assertEquals(1, restarted.runs.size)
        assertNull(restarted.health(now = -23.9).stopped)
    }
}
