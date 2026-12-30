package io.github.lonemoonspace.dayloom.app.work

import java.time.Duration
import java.time.Instant
import kotlinx.serialization.Serializable

/**
 * One background round: when it started, and since when the phone had been on by then. Both are epoch millis.
 * 一轮后台工作：什么时候开始的，以及那时手机从什么时候起一直开着。都是 epoch 毫秒。
 */
@Serializable
data class BackgroundRun(val at: Long = 0, val upSince: Long = 0)

/**
 * The latest background rounds, oldest first. [since] is when this record began, so that a phone on which no round ever
 * runs can be told from one where nothing is known yet; 0 before that.
 * 最近的各轮后台工作，最早的在前。[since] 是开始记录的时刻，这样才分得清「一轮都没跑过」和「还不知道」；开始之前为 0。
 */
@Serializable
data class BackgroundRecord(val since: Long = 0, val runs: List<BackgroundRun> = emptyList())

/** A stretch without a background round; [to] is null when it still lasts. / 没有后台工作的一段时间；还没结束时 [to] 为 null。 */
data class BackgroundGap(val from: Instant, val to: Instant?, val length: Duration)

/**
 * How the background rounds of the last [BackgroundRunsPolicy.WINDOW] went. [since] is set while the record itself is younger
 * than that, because [runs] then counts from there.
 * 最近 [BackgroundRunsPolicy.WINDOW] 里后台工作的情况。记录本身还没这么久时才有 [since]，因为这时 [runs] 是从那一刻数起的。
 */
data class BackgroundHealth(val runs: Int, val longest: BackgroundGap?, val since: Instant? = null) {
    /** The longest gap if alerts came late because of it. / 最长的间隔，如果提醒因此迟到的话。 */
    val stopped: BackgroundGap? get() = longest?.takeIf { it.length > BackgroundRunsPolicy.TOO_LONG }
}

/**
 * Whether the system lets the app work in the background. The time of the last round would not tell: opening the app makes
 * WorkManager catch up at once, so the last round always looks recent to whoever is looking.
 * 系统让不让 App 在后台工作。只看上一轮是什么时候没有用：一打开 App，WorkManager 就会马上补跑，看的人看到的总是「刚刚」。
 */
object BackgroundRunsPolicy {
    val WINDOW: Duration = Duration.ofHours(24)

    /**
     * A longer gap means that this phone keeps the app from running. Android itself makes a phone that lies unused wait 1, 2,
     * 4 and then 6 hours at a time, and lets it work for up to ten minutes in between, so a little over six hours is normal.
     * 间隔更长，就是这台手机不让 App 运行。手机放着不动时，Android 自己会让它一次等 1、2、4 小时，之后每次 6 小时，中间最多
     * 工作十分钟，所以六个小时出头是正常的。
     */
    val TOO_LONG: Duration = Duration.ofHours(6).plusMinutes(30)

    /** A round started this soon after another is a retry of it. / 离上一轮这么近的，是它的重试。 */
    val RETRY: Duration = Duration.ofMinutes(5)

    /**
     * A record that reaches into the future is started over: the clock was set back since, so its times say nothing any more.
     * A few minutes are only the clock being corrected.
     * 记录伸到了未来就重新开始：说明时钟后来被调回过，里面的时刻已经说明不了什么。只差几分钟的，是时钟在校准。
     */
    fun begin(record: BackgroundRecord, now: Instant): BackgroundRecord {
        val latest = record.runs.lastOrNull()?.at ?: record.since
        val known = record.since != 0L && latest <= now.plus(RETRY).toEpochMilli()
        return if (known) record else BackgroundRecord(since = now.toEpochMilli())
    }

    fun add(record: BackgroundRecord, run: BackgroundRun): BackgroundRecord {
        val begun = begin(record, Instant.ofEpochMilli(run.at))
        val last = begun.runs.lastOrNull()
        if (last != null && run.at - last.at < RETRY.toMillis()) return begun
        // One more than the window holds, because the gap after it reaches into the window. / 比时间窗里多留一轮，因为它后面的间隔伸进了时间窗。
        val kept = begun.runs.takeLast(begun.runs.count { it.at > run.at - WINDOW.toMillis() } + 1)
        return begun.copy(runs = kept + run)
    }

    /**
     * Null while nothing has been recorded. [upSince] is when the phone was last started.
     * 还没开始记录时为 null。[upSince] 是手机上次开机的时刻。
     */
    fun health(record: BackgroundRecord, now: Instant, upSince: Instant): BackgroundHealth? {
        if (record.since == 0L) return null
        val at = now.toEpochMilli()
        val windowStart = at - WINDOW.toMillis()
        val runs = record.runs.filter { it.at <= at }
        val starts = listOf(record.since) + runs.map { it.at }
        val ends = runs + BackgroundRun(at, upSince.toEpochMilli())
        val gaps = starts.zip(ends).mapIndexed { i, (start, end) ->
            // A phone that was off could not run anything. / 关着的手机什么都跑不了。
            val from = maxOf(start, end.upSince)
            BackgroundGap(Instant.ofEpochMilli(from), Instant.ofEpochMilli(end.at).takeIf { i < runs.size }, Duration.ofMillis(end.at - from))
        }
        return BackgroundHealth(
            runs = runs.count { it.at > windowStart },
            longest = gaps.filter { (it.to == null || it.to.toEpochMilli() > windowStart) && !it.length.isNegative }.maxByOrNull { it.length },
            since = Instant.ofEpochMilli(record.since).takeIf { record.since > windowStart },
        )
    }
}
