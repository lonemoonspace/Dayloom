package io.github.lonemoonspace.dayloom.feature.weather.domain

import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

/**
 * When a warning applies, relative to now: [start] is null once it has begun, so the card says "until 18:00" instead of a
 * start that is already past.
 * 预警的生效时间（相对于现在）：已经开始时 [start] 为 null，卡片说「至 18:00」，而不是一个已经过去的开始时间。
 */
data class WarningWindow(val start: ZonedDateTime?, val end: ZonedDateTime)

/**
 * A warning the user was told about: its latest period and the highest level told, both as MET gives them.
 * 告诉过用户的一条预警：它最新的时间段，以及说过的最高级别，都按 MET 的写法。
 */
@Serializable
data class ToldWarning(
    val event: String = "",
    val level: Int = 0,
    val start: Long = 0,
    val end: Long = 0,
    /** MET's latest answer did not have it, though its time is not over. / MET 最近一次的回答里没有它，虽然它的时间还没过。 */
    val missing: Boolean = false,
)

/**
 * Which warnings to show and to notify about. Pure: [now] is passed in.
 * 显示哪些预警、通知哪些预警。纯函数：[now] 由调用方传入。
 */
object WarningPolicy {

    /**
     * Warnings not yet over, most severe first, then the soonest. Unknown levels are left out: the colour is the message.
     * 还没结束的预警，最严重的在前，其次按开始时间。级别不明的不显示：颜色本身就是信息。
     */
    fun active(warnings: List<WeatherWarning>, now: ZonedDateTime): List<WeatherWarning> {
        val at = now.toInstant().toEpochMilli()
        return warnings
            .filter { it.end > at && it.severity != null }
            .sortedWith(compareByDescending<WeatherWarning> { it.level }.thenBy { it.start })
    }

    fun window(warning: WeatherWarning, now: ZonedDateTime): WarningWindow {
        val start = Instant.ofEpochMilli(warning.start).atZone(now.zone)
        val end = Instant.ofEpochMilli(warning.end).atZone(now.zone)
        return WarningWindow(start.takeIf { it.isAfter(now) }, end)
    }

    /**
     * Which of [active] are news, and what to remember. MET gives an updated warning a new id and often moves its start by
     * an hour, so neither tells one warning from another: the same event is a new warning only when its period does not touch
     * the one told about ([MOVED_BY]). Of the same warning only a level above the highest told is news.
     * [active] 里哪些是新消息，以及要记住什么。MET 更新预警会换 id，还常把开始时间挪一小时，所以两者都认不出是不是同一条：同一种天气
     * 只有时间和说过的那条接不上（[MOVED_BY]）才算新的一条。同一条预警只有级别高过说过的最高级才是新消息。
     */
    fun toNotify(active: List<WeatherWarning>, told: List<ToldWarning>, now: ZonedDateTime): Pair<List<WeatherWarning>, List<ToldWarning>> {
        fun levelTold(warning: WeatherWarning) = told.filter { isSame(it, warning) }.maxOfOrNull { it.level } ?: 0
        val news = active.filter { it.level > levelTold(it) }
        val current = active.map { ToldWarning(it.event, maxOf(it.level, levelTold(it)), it.start, it.end) }
        // One that is missing now can be back in the next answer, and is still no news then. / 这次没出现的，下次可能又有了，那时也不算新消息。
        val missing = told.filter { t -> t.end > now.toInstant().toEpochMilli() && active.none { isSame(t, it) } }.map { it.copy(missing = true) }
        return news to current + missing
    }

    private fun isSame(told: ToldWarning, warning: WeatherWarning): Boolean = told.event == warning.event &&
        warning.start <= told.end + MOVED_BY.toMillis() && told.start <= warning.end + MOVED_BY.toMillis()

    /** How far an updated warning may have moved away from its old period. / 预警更新后，时间最多和原来差这么远。 */
    val MOVED_BY: Duration = Duration.ofHours(6)
}
