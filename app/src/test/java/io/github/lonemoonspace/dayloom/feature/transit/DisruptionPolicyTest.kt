package io.github.lonemoonspace.dayloom.feature.transit

import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.notify.AppNotification
import io.github.lonemoonspace.dayloom.core.notify.Delivery
import io.github.lonemoonspace.dayloom.core.notify.DeliveryPolicy
import io.github.lonemoonspace.dayloom.core.notify.Posting
import io.github.lonemoonspace.dayloom.core.notify.RuleDecision
import io.github.lonemoonspace.dayloom.core.notify.RuleInput
import io.github.lonemoonspace.dayloom.core.notify.ShownNotification
import io.github.lonemoonspace.dayloom.core.refresh.RefreshReport
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.refresh.SourceResult
import io.github.lonemoonspace.dayloom.feature.transit.domain.CommuteMode
import io.github.lonemoonspace.dayloom.feature.transit.domain.CommuteRoute
import io.github.lonemoonspace.dayloom.feature.transit.domain.CommuteTrips
import io.github.lonemoonspace.dayloom.feature.transit.domain.DisruptionRule
import io.github.lonemoonspace.dayloom.feature.transit.domain.DisruptionState
import io.github.lonemoonspace.dayloom.feature.transit.domain.TransitLeg
import io.github.lonemoonspace.dayloom.feature.transit.domain.TripOption
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plays mornings through the rule, one background round after another: what matters is how often the phone rings in all.
 * 让规则一轮接一轮地过完一个个早晨：要紧的是手机总共响几次。
 */
class DisruptionPolicyTest {

    private val zone = ZoneId.of("Europe/Oslo")

    /** 2026-10-05 is a Monday; alerts come 06:00–09:00 and 15:00–18:00 unless set otherwise. / 2026-10-05 是周一；没有另设时，提醒时段是 06:00–09:00 和 15:00–18:00。 */
    private fun t(h: Int, mi: Int, day: Int = 5): ZonedDateTime = ZonedDateTime.of(2026, 10, day, h, mi, 0, 0, zone)

    /** [late] is null without live data. / 没有实时数据时 [late] 为 null。 */
    private fun leg(departure: ZonedDateTime, late: Int? = 0, line: String = "L1", from: String = "Stop A", cancelled: Boolean = false): TransitLeg {
        val aimed = departure.toInstant().toEpochMilli()
        val delay = (late ?: 0) * 60_000L
        val ride = 20 * 60_000L
        return TransitLeg(
            mode = "rail", line = line, fromName = from, toName = "Stop B",
            aimedDeparture = aimed, expectedDeparture = aimed + delay, aimedArrival = aimed + ride, expectedArrival = aimed + ride + delay,
            realtime = late != null, cancelled = cancelled,
        )
    }

    private fun trip(vararg legs: TransitLeg) = TripOption(legs.toList())
    private fun train(departure: ZonedDateTime, late: Int? = 0) = trip(leg(departure, late))
    private fun cancelled(departure: ZonedDateTime) = trip(leg(departure, late = null, cancelled = true))

    private val at0820 = t(8, 20)
    private val at0850 = t(8, 50)

    private inner class Commute(
        route: CommuteRoute = CommuteRoute(notify = true),
        private val mode: CommuteMode = CommuteMode.OUTBOUND,
        var state: DisruptionState = DisruptionState(),
    ) {
        private val id = SourceId("train.trips")
        private var trips = CommuteTrips(mode)
        val rule = DisruptionRule(
            name = "disruption",
            route = flowOf(route),
            refreshed = { it.succeeded(id) },
            trips = { trips },
            channelId = "train.disruption",
            deepLink = "dayloom://train",
            notificationId = 2_000,
        )

        /** A background round while [options] are on the card. / 卡片上是 [options] 时的一轮后台。 */
        suspend fun round(now: ZonedDateTime, vararg options: TripOption, refreshed: Boolean = true): RuleDecision<DisruptionState> {
            trips = if (mode == CommuteMode.OUTBOUND) CommuteTrips(mode, outbound = options.toList()) else CommuteTrips(mode, inbound = options.toList())
            val result = if (refreshed) SourceResult.Success(Instant.EPOCH) else SourceResult.Failed(AppError.Offline())
            // The state goes through the codec, as it does in the app. / 状态和 App 里一样过一遍编解码。
            val previous = rule.codec.decode(rule.codec.encode(state))
            return rule.evaluate(RuleInput(RefreshReport(mapOf(id to result), Instant.EPOCH), now), previous).also { state = it.newState }
        }

        suspend fun delivery(now: ZonedDateTime, vararg options: TripOption): Delivery? = round(now, *options).sent?.delivery
    }

    private val RuleDecision<*>.sent: AppNotification?
        get() {
            assertTrue("one notification per route", notifications.size <= 1)
            return notifications.firstOrNull()
        }

    private fun time(h: Int, mi: Int) = UiText.Time(LocalTime.of(h, mi))
    private fun delayed(late: Int, from: UiText.Time, leaves: UiText.Time, line: String = "L1") =
        UiText.Plural(R.plurals.transit_notify_delayed, late, listOf(line, from, late, leaves))
    private val AppNotification.words: Pair<Int, UiText> get() = (title as UiText.Res).id to body

    // How often it rings / 响几次

    @Test
    fun `a delay that goes up and down rings once, and the next train that is late too comes without a sound`() = runTest {
        val morning = Commute()
        assertEquals(Delivery.RING, morning.delivery(t(8, 0), train(at0820, late = 10), train(at0850)))
        assertEquals(Delivery.UPDATE, morning.delivery(t(8, 15), train(at0820, late = 9), train(at0850)))
        assertEquals(Delivery.UPDATE, morning.delivery(t(8, 30), train(at0820, late = 12), train(at0850)))
        // Gone at 08:32. / 08:32 开走了。
        assertEquals(Delivery.QUIET, morning.delivery(t(8, 45), train(at0850, late = 6)))
        assertEquals(Delivery.UPDATE, morning.delivery(t(8, 50), train(at0850, late = 6)))
    }

    @Test
    fun `ten minutes later than when it last rang is news, however slowly it gets there`() = runTest {
        val morning = Commute()
        assertEquals(Delivery.RING, morning.delivery(t(7, 45), train(at0820, late = 6)))
        assertEquals(Delivery.UPDATE, morning.delivery(t(8, 0), train(at0820, late = 11)))
        assertEquals("nine more", Delivery.UPDATE, morning.delivery(t(8, 5), train(at0820, late = 15)))
        assertEquals("ten more", Delivery.RING, morning.delivery(t(8, 10), train(at0820, late = 16)))
        assertEquals("counted from there", Delivery.UPDATE, morning.delivery(t(8, 15), train(at0820, late = 25)))
        assertEquals(Delivery.RING, morning.delivery(t(8, 20), train(at0820, late = 26)))
    }

    @Test
    fun `every cancellation rings, once`() = runTest {
        val morning = Commute()
        assertEquals(Delivery.RING, morning.delivery(t(8, 0), train(at0820, late = 10), train(at0850)))
        assertEquals("the one told about", Delivery.RING, morning.delivery(t(8, 10), cancelled(at0820), train(at0850)))
        assertEquals(Delivery.UPDATE, morning.delivery(t(8, 15), cancelled(at0820), train(at0850)))
        assertEquals("a late one after it", Delivery.QUIET, morning.delivery(t(8, 30), train(at0850, late = 6)))
        assertEquals("and that one cancelled", Delivery.RING, morning.delivery(t(8, 40), cancelled(at0850)))
        assertEquals("right after the last ring", Delivery.RING, morning.delivery(t(8, 52), cancelled(t(9, 20))))
    }

    @Test
    fun `another late train rings again after an hour, or when it is much later than the last one was`() = runTest {
        val morning = Commute()
        assertEquals(Delivery.RING, morning.delivery(t(7, 0), train(t(7, 20), late = 8)))
        assertEquals("59 minutes on", Delivery.QUIET, morning.delivery(t(7, 59), train(at0820, late = 8)))
        assertEquals("shown already, so no news once the hour is over", Delivery.UPDATE, morning.delivery(t(8, 5), train(at0820, late = 8)))
        assertEquals(Delivery.RING, morning.delivery(t(8, 30), train(at0850, late = 8)))

        val worse = Commute()
        assertEquals(Delivery.RING, worse.delivery(t(8, 0), train(at0820, late = 8)))
        assertEquals("ten later than the first", Delivery.RING, worse.delivery(t(8, 30), train(at0850, late = 18)))
    }

    @Test
    fun `leaving at least five minutes earlier than told rings, on time or running again included`() = runTest {
        val morning = Commute()
        assertEquals(Delivery.RING, morning.delivery(t(8, 0), train(at0820, late = 20)))
        assertEquals("four earlier", Delivery.UPDATE, morning.delivery(t(8, 5), train(at0820, late = 16)))
        assertEquals("five earlier", Delivery.RING, morning.delivery(t(8, 10), train(at0820, late = 15)))
        assertEquals("counted from there", Delivery.UPDATE, morning.delivery(t(8, 12), train(at0820, late = 11)))
        assertEquals("on time after all", Delivery.RING, morning.delivery(t(8, 15), train(at0820)))
        assertEquals("once", Delivery.UPDATE, morning.delivery(t(8, 18), train(at0820)))

        val cancelled = Commute()
        assertEquals(Delivery.RING, cancelled.delivery(t(8, 0), cancelled(at0820)))
        assertEquals(Delivery.RING, cancelled.delivery(t(8, 10), train(at0820, late = 2)))
    }

    @Test
    fun `better news about a train that never rang is not worth a sound`() = runTest {
        val morning = Commute()
        assertEquals(Delivery.RING, morning.delivery(t(8, 0), train(at0820, late = 10), train(at0850)))
        assertEquals(Delivery.QUIET, morning.delivery(t(8, 35), train(at0850, late = 14)))
        assertEquals(Delivery.UPDATE, morning.delivery(t(8, 45), train(at0850)))
    }

    @Test
    fun `five minutes late counts, and an unknown delay never does`() = runTest {
        assertNull(Commute().delivery(t(8, 0), train(at0820, late = 4)))
        assertEquals(Delivery.RING, Commute().delivery(t(8, 0), train(at0820, late = 5)))
        // A timetable time that differs from the expected one, but no live data behind it. / 预计时间与时刻表不同，却没有实时数据。
        assertNull(Commute().delivery(t(8, 0), trip(leg(at0820, late = 30).copy(realtime = false))))
        assertEquals("a cancellation needs no live data", Delivery.RING, Commute().delivery(t(8, 0), cancelled(at0820)))
    }

    @Test
    fun `live data that drops out is neither on time nor running again`() = runTest {
        val late = Commute()
        late.round(t(8, 0), train(at0820, late = 12))
        val without = late.round(t(8, 15), train(at0820, late = null)).sent!!
        assertEquals(Delivery.UPDATE, without.delivery)
        assertEquals("still what was last known", delayed(12, time(8, 20), time(8, 32)), without.body)
        assertEquals(Delivery.UPDATE, late.delivery(t(8, 20), train(at0820, late = 12)))

        val gone = Commute()
        gone.round(t(8, 0), cancelled(at0820))
        val unknown = gone.round(t(8, 15), train(at0820, late = null)).sent!!
        assertEquals(Delivery.UPDATE, unknown.delivery)
        assertEquals(UiText.Res(R.string.transit_notify_cancelled, listOf("L1", time(8, 20))), unknown.body)
    }

    // Which trip, which leg / 说哪班车、哪一段

    @Test
    fun `a disrupted connection counts, and the worst leg is the one named`() = runTest {
        val change = t(8, 45)
        fun trip(first: Int, second: Int, cancelled: Boolean = false) =
            trip(leg(at0820, first), leg(change, second, line = "R12", from = "Stop C", cancelled = cancelled))
        val morning = Commute()

        val late = morning.round(t(8, 0), trip(first = 6, second = 9)).sent!!
        assertEquals(delayed(9, time(8, 45), time(8, 54), line = "R12"), late.body)

        // The leg that was not named coming right is no news to the user. / 没说过的那一段恢复了，对用户不是新消息。
        assertEquals(Delivery.UPDATE, morning.delivery(t(8, 5), trip(first = 0, second = 9)))

        val lost = morning.round(t(8, 10), trip(first = 8, second = 0, cancelled = true)).sent!!
        assertEquals(Delivery.RING, lost.delivery)
        assertEquals(UiText.Res(R.string.transit_notify_cancelled, listOf("R12", time(8, 45))), lost.body)
        assertEquals("with the change gone, the first leg's delay is no news", Delivery.UPDATE, morning.delivery(t(8, 15), trip(first = 25, second = 0, cancelled = true)))

        // The first train has left with the user on it; the change is still ahead. / 第一趟车已经带着人开走，换乘车还没到点。
        val left = morning.round(t(8, 50), train(at0850))
        assertNull(left.sent)
        assertTrue("the system takes it down when the change would have left", left.cancel.isEmpty())
        assertEquals(t(8, 50).toInstant(), lost.until)
    }

    @Test
    fun `a connection on time again is no good news while the train before it is late`() = runTest {
        val change = t(8, 45)
        fun trip(first: Int, second: Int) = trip(leg(at0820, first), leg(change, second, line = "R12", from = "Stop C"))

        val morning = Commute()
        morning.round(t(8, 0), trip(first = 0, second = 7))
        val first = morning.round(t(8, 5), trip(first = 14, second = 0)).sent!!
        assertEquals("seven more than told", Delivery.UPDATE, first.delivery)
        assertEquals(R.string.transit_notify_to_work to delayed(14, time(8, 20), time(8, 34)), first.words)
        assertEquals("both on time", Delivery.RING, morning.delivery(t(8, 10), trip(first = 0, second = 0)))

        // The other way round it is: whoever counts on the later time misses the first train. / 反过来就算：指望晚点时间的人会错过第一趟车。
        val other = Commute()
        other.round(t(8, 0), trip(first = 25, second = 14))
        assertEquals(Delivery.RING, other.delivery(t(8, 5), trip(first = 0, second = 14)))
        val connection = other.round(t(8, 10), trip(first = 0, second = 7)).sent!!
        assertEquals("never mentioned, so not shorter", R.string.transit_notify_to_work to delayed(7, time(8, 45), time(8, 52), line = "R12"), connection.words)
    }

    @Test
    fun `only a trip that leaves soon, in the hours set, is told about`() = runTest {
        val at0815 = t(8, 15)
        val morning = Commute()
        assertNull("50 minutes ahead", morning.delivery(t(7, 25), cancelled(at0815)))
        assertEquals(Delivery.RING, morning.delivery(t(7, 35), cancelled(at0815)))

        assertNull("at noon", Commute(mode = CommuteMode.INBOUND).delivery(t(13, 0), cancelled(t(13, 10))))
        assertNull("on Saturday", Commute().delivery(t(8, 0, day = 10), cancelled(t(8, 20, day = 10))))
        assertEquals(
            Delivery.RING,
            Commute(CommuteRoute(notify = true, notifyWeekdaysOnly = false)).delivery(t(8, 0, day = 10), cancelled(t(8, 20, day = 10))),
        )
    }

    @Test
    fun `after the hours set, a train told about is followed without a sound and no other is taken up`() = runTest {
        val at0920 = t(9, 20)
        val morning = Commute()
        assertEquals(Delivery.RING, morning.delivery(t(8, 50), train(at0920, late = 6)))

        val gone = morning.round(t(9, 5), cancelled(at0920)).sent!!
        assertEquals("taken down, it would read as all being well again", Delivery.UPDATE, gone.delivery)
        assertEquals(UiText.Res(R.string.transit_notify_cancelled, listOf("L1", time(9, 20))), gone.body)
        assertEquals(Delivery.UPDATE, morning.delivery(t(9, 15), train(at0920)))
        assertNull(morning.delivery(t(9, 22), cancelled(t(9, 40))))
    }

    @Test
    fun `a delay that moves the train out of reach still rings`() = runTest {
        val morning = Commute()
        morning.round(t(8, 0), train(at0820, late = 6))
        assertEquals("55 minutes ahead by now", Delivery.RING, morning.delivery(t(8, 5), train(at0820, late = 40)))
    }

    @Test
    fun `once the train has left the system takes the alert down, but a trip that is gone early is taken down here`() = runTest {
        val morning = Commute()
        val alert = morning.round(t(8, 0), train(at0820, late = 12), train(t(9, 30))).sent!!
        assertEquals("a few minutes after the time it names", t(8, 37).toInstant(), alert.until)
        val left = morning.round(t(8, 40), train(t(9, 30)))
        assertTrue(left.cancel.isEmpty())
        assertNull(left.newState.shown)

        // The card was turned round, say. / 比如卡片掉了头。
        val turned = Commute()
        turned.round(t(8, 0), train(at0820, late = 12))
        assertEquals(listOf(2_000), turned.round(t(8, 5), train(t(8, 10))).cancel)
        assertTrue("once", turned.round(t(8, 10), train(t(8, 40))).cancel.isEmpty())
        assertTrue("nothing told, nothing to take down", Commute().round(t(8, 5), train(at0820)).cancel.isEmpty())
    }

    @Test
    fun `a train that leaves a little later than its alert says still has it corrected, unless it was swiped away`() = runTest {
        suspend fun inTheShadeAt0830(swiped: Boolean): String? {
            val morning = Commute()
            var shade: ShownNotification? = null
            suspend fun round(now: ZonedDateTime, late: Int) {
                val sent = morning.round(now, train(at0820, late)).sent!!
                val wanted = ShownNotification("${sent.title}", "${sent.body}", sent.until)
                // The system's own timer. / 系统自己的计时。
                shade = shade?.takeIf { it.until!! > now.toInstant() }
                when (DeliveryPolicy.posting(sent.delivery, wanted, shade, now.toInstant())) {
                    Posting.ALOUD, Posting.SILENTLY -> shade = wanted
                    Posting.TAKE_DOWN -> shade = null
                    Posting.LEAVE -> Unit
                }
            }
            round(t(8, 0), late = 10)
            round(t(8, 15), late = 9)
            if (swiped) shade = null
            // It said about 08:29. / 它写的是约 08:29 开。
            round(t(8, 30), late = 12)
            return shade?.body
        }
        assertEquals("${delayed(12, time(8, 20), time(8, 32))}", inTheShadeAt0830(swiped = false))
        assertNull(inTheShadeAt0830(swiped = true))
    }

    @Test
    fun `without a fresh fetch nothing is decided`() = runTest {
        val morning = Commute()
        morning.round(t(8, 0), train(at0820, late = 12))
        val before = morning.state
        val offline = morning.round(t(8, 15), refreshed = false)
        assertNull(offline.sent)
        assertTrue(offline.cancel.isEmpty())
        assertEquals(before, morning.state)
    }

    @Test
    fun `a new day starts afresh`() = runTest {
        val week = Commute()
        assertEquals(Delivery.RING, week.delivery(t(8, 0), train(at0820, late = 25)))
        assertEquals("fewer minutes than yesterday", Delivery.RING, week.delivery(t(8, 0, day = 6), train(t(8, 20, day = 6), late = 6)))
    }

    // Words / 文字

    @Test
    fun `it says what changed, and when the train leaves now`() = runTest {
        suspend fun words(mode: CommuteMode, vararg minutes: Int?): List<Pair<Int, UiText>> {
            val commute = Commute(mode = mode)
            return minutes.mapIndexed { i, late -> commute.round(t(8, i), if (late == null) cancelled(at0820) else train(at0820, late)).sent!!.words }
        }
        fun lessLate(late: Int, leaves: UiText.Time) = UiText.Plural(R.plurals.transit_notify_less_late, late, listOf("L1", time(8, 20), late, leaves))
        val onTime = UiText.Res(R.string.transit_notify_on_time, listOf("L1", time(8, 20)))
        val runs = UiText.Res(R.string.transit_notify_runs, listOf("L1", time(8, 20)))
        assertEquals(
            listOf(
                R.string.transit_notify_to_work to delayed(20, time(8, 20), time(8, 40)),
                R.string.transit_notify_less_late_to_work to lessLate(6, time(8, 26)),
                R.string.transit_notify_less_late_to_work to onTime,
                R.string.transit_notify_to_work to delayed(12, time(8, 20), time(8, 32)),
            ),
            words(CommuteMode.OUTBOUND, 20, 6, 0, 12),
        )
        // Longer again than when it was called shorter, though too little to ring for. / 比说「缩短了」时又长了，虽然还不到响铃的程度。
        assertEquals(
            listOf(
                R.string.transit_notify_less_late_to_work to lessLate(15, time(8, 35)),
                R.string.transit_notify_to_work to delayed(24, time(8, 20), time(8, 44)),
                R.string.transit_notify_less_late_to_work to lessLate(14, time(8, 34)),
            ),
            words(CommuteMode.OUTBOUND, 20, 15, 24, 14).drop(1),
        )
        assertEquals(
            listOf(
                R.string.transit_notify_back_home to UiText.Res(R.string.transit_notify_cancelled, listOf("L1", time(8, 20))),
                R.string.transit_notify_runs_back_home to runs,
                R.string.transit_notify_runs_back_home to delayed(3, time(8, 20), time(8, 23)),
            ),
            words(CommuteMode.INBOUND, null, 0, 3),
        )
    }

    @Test
    fun `the notification goes to the module's channel and tab, and the switch is the route's`() = runTest {
        val sent = Commute().round(t(8, 0), train(at0820, late = 12)).sent!!
        assertEquals(listOf(2_000, "train.disruption", "dayloom://train"), listOf(sent.id, sent.channelId, sent.deepLink))
        assertTrue(Commute().rule.enabled.first())
        assertFalse(Commute(CommuteRoute()).rule.enabled.first())
    }

    @Test
    fun `a state it cannot read starts over`() {
        assertEquals(DisruptionState(), Commute().rule.codec.decode("R1#1759642800000#d10"))
    }
}
