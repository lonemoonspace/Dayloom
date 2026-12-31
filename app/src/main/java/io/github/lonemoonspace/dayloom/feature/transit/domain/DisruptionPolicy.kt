package io.github.lonemoonspace.dayloom.feature.transit.domain

import io.github.lonemoonspace.dayloom.core.notify.Delivery
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

/** What an alert is about. / 一条提醒说的是哪种事。 */
enum class AlertTone {
    /** Cancelled or late. / 取消或晚点。 */
    TROUBLE,

    /** Late, but less than the user was told; on time again included. / 晚点比告诉用户的短了，包括恢复准点。 */
    LESS_LATE,

    /** Not cancelled after all. / 又不取消了。 */
    RUNNING_AGAIN,
}

/**
 * One trip as the user was told about it. A leg goes by its timetable departure, line and stop, a trip by its first leg.
 * 告诉用户时的一班车。一段路以时刻表发车时间、线路和站点来认，一班车以它的第一段来认。
 */
@Serializable
data class ToldTrip(
    val trip: String = "",
    /** The leg the text named. / 文字里说的那一段。 */
    val leg: String = "",
    /** When the trip was expected to leave, epoch millis. / 预计发车时刻，epoch 毫秒。 */
    val departure: Long = 0,
    /** Minutes late of each leg, [DisruptionPolicy.CANCELLED] for a cancelled one; nothing known, no entry. / 各段晚点的分钟数，取消的为 [DisruptionPolicy.CANCELLED]；不知道的不记。 */
    val delays: Map<String, Int> = emptyMap(),
)

@Serializable
data class DisruptionState(
    /** When the phone last rang, epoch millis; 0 for never. / 上次响铃的时刻，epoch 毫秒；0 表示没响过。 */
    val rangAt: Long = 0,
    /** The trip it rang about, as it was then. / 当时说的那班车，以及它当时的样子。 */
    val rang: ToldTrip? = null,
    val tone: AlertTone = AlertTone.TROUBLE,
    /** The trip the notification is about now; it can have taken over from [rang] without a sound. / 通知现在说的那班车；它可能是不出声接替 [rang] 的。 */
    val shown: ToldTrip? = null,
)

/**
 * When a commute disruption makes the phone ring. The background looks every quarter of an hour and real-time delays go up
 * and down a little every time, so only what changes the user's plans rings; everything else rewrites the notification that
 * is already there.
 * 通勤异常什么时候响铃。后台每一刻钟看一次，实时晚点每次都有些上下浮动，所以只有会改变用户安排的变化才响，其余的只改写已经在那里的通知。
 */
object DisruptionPolicy {
    /** Later by this many minutes than when the phone last rang is news. / 比上次响铃时再晚这么多分钟，就是新消息。 */
    const val WORSE_BY = 10

    /** So is leaving this many minutes earlier than the user was told, who may be on the way there at the later time. / 比告诉用户的早开这么多分钟也是：人可能正按晚点的时间慢慢走。 */
    const val EARLIER_BY = 5

    /** Another trip that is only late rings again no sooner than this. / 别的班次如果只是晚点，至少隔这么久才再响。 */
    val RING_AGAIN: Duration = Duration.ofHours(1)

    /** Takes the place of the minutes for a cancelled leg. / 被取消的一段用它代替分钟数。 */
    const val CANCELLED = -1

    data class Alert(
        val leg: TransitLeg,
        /** Minutes, or [CANCELLED]. / 分钟数，或 [CANCELLED]。 */
        val delay: Int,
        val tone: AlertTone,
        val delivery: Delivery,
    ) {
        /** When [leg] leaves, or would have. / [leg] 开走的时刻，取消的则是原本的时刻。 */
        val departure: Instant get() = Instant.ofEpochMilli(leg.aimedDeparture).plus(Duration.ofMinutes(delay.coerceAtLeast(0).toLong()))
    }

    data class Decision(
        val state: DisruptionState,
        val alert: Alert? = null,
        /** The notification no longer holds and nothing takes its place. / 通知已不成立，也没有别的接替它。 */
        val takeDown: Boolean = false,
    )

    /**
     * [options] are the trips that have not left, soonest first. The one to talk about is the next one if it is disrupted and
     * alertable ([TransitPolicy.isAlertable]), else the one the notification is about: that one is followed until it leaves,
     * also when it is on time again or the hours set are over, because a notification that vanished would leave open which.
     * [options] 是还没开走的各班车，最早的在前。要说的是下一班（如果它异常且该提醒，[TransitPolicy.isAlertable]），否则是通知正在说的
     * 那班：一直跟到它开走，恢复准点或过了设定的时段也一样，因为通知要是直接消失，用户分不清是哪一种。
     */
    fun evaluate(options: List<TripOption>, now: ZonedDateTime, route: CommuteRoute, previous: DisruptionState): Decision {
        val at = now.toInstant().toEpochMilli()
        val next = options.firstOrNull()?.takeIf { TransitPolicy.isAlertable(it, now, route) && it.legs.any(::isDisrupted) }
        val trip = next ?: options.firstOrNull { idOf(it) == previous.shown?.trip } ?: return nothingToFollow(previous, at)
        val id = idOf(trip)
        val delays = delaysOf(trip, previous.shown)
        if (delays.isEmpty()) return Decision(previous)

        val news = if (TransitPolicy.isAlertTime(now, route)) newsAbout(id, delays, previous, at) else null
        val named = news ?: legToName(id, delays, previous)
        val leg = trip.legs.first { idOf(it) == named }
        val delay = delays.getValue(named)
        val tone = toneOf(id, named, delay, previous)
        val told = ToldTrip(id, named, trip.departure, delays)
        val delivery = when {
            news != null -> Delivery.RING
            previous.shown?.trip == id -> Delivery.UPDATE
            else -> Delivery.QUIET
        }
        return Decision(
            state = if (news != null) DisruptionState(rangAt = at, rang = told, tone = tone, shown = told) else previous.copy(shown = told),
            alert = Alert(leg, delay, tone, delivery),
        )
    }

    /**
     * No trip to talk about. The notification stays when its trip has simply left: the system takes it down soon after the
     * time it names, and a connection it names may still be ahead. A trip that is gone before its time (the card was turned
     * round, or it left after all) takes the notification with it.
     * 没有要说的车。那班车只是开走了的话，通知留着：过了它写的时刻不久系统会撤下，而它说的换乘车可能还没开。还没到时间就不见了的（卡片
     * 掉了头，或者车还是提前走了），通知也一起撤下。
     */
    private fun nothingToFollow(previous: DisruptionState, at: Long): Decision {
        val shown = previous.shown ?: return Decision(previous)
        return Decision(previous.copy(shown = null), takeDown = shown.departure > at)
    }

    /** The leg that makes the phone ring now, or null for none. / 现在让手机响铃的那一段；没有则为 null。 */
    private fun newsAbout(trip: String, delays: Map<String, Int>, previous: DisruptionState, at: Long): String? {
        val rang = previous.rang
        val before = previous.delaysAtLastRing(trip)
        delays.keys.firstOrNull { delays[it] == CANCELLED && before[it] != CANCELLED }?.let { return it }
        // Told before, and as long as it is cancelled nothing else about this trip matters. / 已经说过；只要还取消着，这班车的其他变化都不重要。
        if (CANCELLED in delays.values) return null

        val worst = delays.maxBy { it.value }
        // A time in the future is from before the clock was set back. / 未来的时刻是时钟被调回之前记下的。
        val justRang = at - previous.rangAt in 0 until RING_AGAIN.toMillis()
        val unheard = trip != rang?.trip && trip != previous.shown?.trip && !justRang
        val worstAtLastRing = rang?.delays?.values?.maxOrNull()?.coerceAtLeast(0) ?: 0
        if (worst.value >= TransitPolicy.DISRUPTION_DELAY_MINUTES && (unheard || worst.value >= worstAtLastRing + WORSE_BY)) return worst.key

        // Better news counts only for what the user was told: the other legs were never mentioned. / 好消息只对说过的那一段算数：其他几段从没提过。
        val named = rang?.leg ?: return null
        val told = before[named] ?: return null
        val delay = delays[named] ?: return null
        if (told == CANCELLED) return named
        // A connection that leaves earlier than told is no good news while the train before it is late. / 前一趟还晚着，换乘车比说过的早开就算不上好消息。
        val lateBefore = delays.entries.takeWhile { it.key != named }.any { it.value >= TransitPolicy.DISRUPTION_DELAY_MINUTES }
        return named.takeIf { told - delay >= EARLIER_BY && !lateBefore }
    }

    /** Without news: the leg that is cancelled or late enough to matter, else the one named before. / 没有新消息时：取消的或晚得够多的那一段，否则还是之前说的那一段。 */
    private fun legToName(trip: String, delays: Map<String, Int>, previous: DisruptionState): String {
        delays.keys.firstOrNull { delays[it] == CANCELLED }?.let { return it }
        val worst = delays.maxBy { it.value }
        if (worst.value >= TransitPolicy.DISRUPTION_DELAY_MINUTES) return worst.key
        return listOfNotNull(previous.shown, previous.rang).firstOrNull { it.trip == trip && it.leg in delays }?.leg ?: worst.key
    }

    private fun toneOf(trip: String, leg: String, delay: Int, previous: DisruptionState): AlertTone {
        val before = previous.delaysAtLastRing(trip)[leg]
        // Only one leg was named; "shorter" would puzzle someone who never heard of this one. / 只说过其中一段；没听说过这一段的人会看不懂「缩短了」。
        val told = before.takeIf { leg == previous.rang?.leg }
        return when {
            delay == CANCELLED -> AlertTone.TROUBLE
            before == CANCELLED -> AlertTone.RUNNING_AGAIN
            told != null && stillHolds(previous.tone, told, delay) -> previous.tone
            delay < TransitPolicy.DISRUPTION_DELAY_MINUTES || (told != null && delay <= told - EARLIER_BY) -> AlertTone.LESS_LATE
            else -> AlertTone.TROUBLE
        }
    }

    /**
     * Whether the better news told last still describes the trip. "Running again" does until the delay itself becomes news;
     * "shorter" only while the delay has not grown past the one it was said of.
     * 上次说的好消息现在是否还对。「又不取消了」一直成立，直到晚点本身成了新消息；「晚点缩短了」只在晚点没有超过当时说的那么长时成立。
     */
    private fun stillHolds(tone: AlertTone, told: Int, delay: Int): Boolean = when (tone) {
        AlertTone.TROUBLE -> false
        AlertTone.LESS_LATE -> delay <= told
        AlertTone.RUNNING_AGAIN -> delay > told - EARLIER_BY && delay < told + WORSE_BY
    }

    private fun DisruptionState.delaysAtLastRing(trip: String): Map<String, Int> = rang?.takeIf { it.trip == trip }?.delays.orEmpty()

    /**
     * How late each leg is, as far as anyone knows. A leg whose live data is missing keeps what was last known about it: a feed
     * that drops out must not read as "on time" or "running again".
     * 各段晚了多少，以已知的为限。缺实时数据的一段沿用上次知道的情况：数据中断不能被当成「准点」或「又不取消了」。
     */
    private fun delaysOf(trip: TripOption, shown: ToldTrip?): Map<String, Int> {
        val before = shown?.takeIf { it.trip == idOf(trip) }?.delays.orEmpty()
        return buildMap {
            for (leg in trip.legs) {
                val id = idOf(leg)
                val status = TransitPolicy.legStatus(leg)
                val delay = when (status.state) {
                    LegState.CANCELLED -> CANCELLED
                    LegState.NO_REALTIME -> before[id]
                    LegState.ON_TIME, LegState.DELAYED -> status.delayMinutes
                }
                if (delay != null) put(id, delay)
            }
        }
    }

    /**
     * Cancelled, or a known delay of at least [TransitPolicy.DISRUPTION_DELAY_MINUTES]. Without real-time data the delay is
     * unknown, so only a cancellation counts: better to stay quiet than to alarm on unreliable data.
     * 已取消，或已知延误至少 [TransitPolicy.DISRUPTION_DELAY_MINUTES] 分钟。没有实时数据时延误未知，只看取消：宁可不说，
     * 也不拿不可靠的数据打扰人。
     */
    private fun isDisrupted(leg: TransitLeg): Boolean {
        val status = TransitPolicy.legStatus(leg)
        return status.state == LegState.CANCELLED ||
            (status.state == LegState.DELAYED && status.delayMinutes >= TransitPolicy.DISRUPTION_DELAY_MINUTES)
    }

    private fun idOf(trip: TripOption): String = trip.legs.firstOrNull()?.let(::idOf).orEmpty()

    // The timetable time, never the expected one, which moves with the delay. / 用时刻表时间，不用会随晚点移动的预计时间。
    private fun idOf(leg: TransitLeg): String = "${leg.aimedDeparture}#${leg.line}#${leg.fromName}"
}
