package io.github.lonemoonspace.dayloom.feature.transit.domain

import io.github.lonemoonspace.dayloom.core.refresh.RefreshCadence
import io.github.lonemoonspace.dayloom.core.routine.CommuteDirection
import io.github.lonemoonspace.dayloom.core.routine.RoutinePolicy
import io.github.lonemoonspace.dayloom.core.time.NorwayHolidays
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.util.Locale

/**
 * The four states a departure can be in. [NO_REALTIME] must never be shown as on time: saying "on time" when we do not
 * know is the unsafe direction.
 * 班次的四种状态。[NO_REALTIME] 绝不能显示成正点：不知道时说「准点」是不安全的方向。
 */
enum class LegState { ON_TIME, DELAYED, NO_REALTIME, CANCELLED }

data class LegStatus(val state: LegState, val delayMinutes: Int)

/** What a shown transfer gains over the direct option it beats. / 显示出来的换乘方案比它胜过的直达方案好在哪里。 */
enum class TransferGainKind { ARRIVE_EARLIER, LEAVE_LATER }

data class TransferGain(val kind: TransferGainKind, val minutes: Int)

/**
 * Pure transit decisions; the status rules and destination matching are ported from the original project's train and bus
 * cards.
 * 公共交通的纯判定逻辑；状态规则与终点匹配移植自原项目的火车与公交卡片。
 */
object TransitPolicy {

    /** How many options the commute card may show. / 通勤卡片最多显示几个方案。 */
    val OPTIONS_RANGE = 1..5
    const val DEFAULT_OPTIONS = 3

    /** Departures kept per favourite stop, more than shown so the card survives a while between refreshes. / 每个收藏站点保留的班次数，多于显示数，刷新间隔里卡片也不会空掉。 */
    const val BOARD_KEEP = 8
    const val BOARD_VISIBLE = 4

    /** A delay of at least this much counts as a disruption worth a notification. / 至少这么久的延误才算值得通知的异常。 */
    const val DISRUPTION_DELAY_MINUTES = 5

    /** Disruptions further ahead than this are left for the card. / 比这更远的异常留给卡片显示。 */
    val ALERT_AHEAD: Duration = Duration.ofMinutes(45)

    fun legStatus(cancelled: Boolean, realtime: Boolean, aimed: Long, expected: Long): LegStatus {
        // Counted between the minutes the card shows, like its struck-out time: 08:24:30 → 08:25:10 reads "08:24" and
        // "08:25", so it is one minute late, not on time.
        // 按卡片显示的分钟来数，与划线的时间一致：08:24:30 → 08:25:10 显示为「08:24」与「08:25」，所以是晚 1 分，不是准点。
        val delay = (Math.floorDiv(expected, MINUTE_MILLIS) - Math.floorDiv(aimed, MINUTE_MILLIS)).toInt().coerceAtLeast(0)
        return when {
            cancelled -> LegStatus(LegState.CANCELLED, 0)
            !realtime -> LegStatus(LegState.NO_REALTIME, 0)
            delay > 0 -> LegStatus(LegState.DELAYED, delay)
            else -> LegStatus(LegState.ON_TIME, 0)
        }
    }

    fun legStatus(leg: TransitLeg): LegStatus = legStatus(leg.cancelled, leg.realtime, leg.aimedDeparture, leg.expectedDeparture)

    fun legStatus(departure: BoardDeparture): LegStatus =
        legStatus(departure.cancelled, departure.realtime, departure.aimed, departure.expected)

    /**
     * The status that describes a whole option: a cancellation beats the longest delay, which beats missing real-time data.
     * Returns the leg it comes from, so the card can name the line.
     * 代表整个方案的状态：取消优先于最长的延误，延误优先于缺实时数据。同时返回来源的那一段，卡片可以说出是哪条线。
     */
    fun worst(option: TripOption): Pair<TransitLeg, LegStatus>? =
        option.legs.map { it to legStatus(it) }.maxWithOrNull(compareBy({ rank(it.second.state) }, { it.second.delayMinutes }))

    private fun rank(state: LegState) = when (state) {
        LegState.ON_TIME -> 0
        LegState.NO_REALTIME -> 1
        LegState.DELAYED -> 2
        LegState.CANCELLED -> 3
    }

    /**
     * Mornings to work, from noon homewards, unless the card was turned round by hand ([RoutinePolicy.direction]).
     * 上午去上班，中午起回家，除非卡片被手动掉了头（[RoutinePolicy.direction]）。
     */
    fun commuteMode(now: ZonedDateTime, flippedAtMillis: Long = 0): CommuteMode = when (RoutinePolicy.direction(now, flippedAtMillis)) {
        CommuteDirection.TO_WORK -> CommuteMode.OUTBOUND
        CommuteDirection.BACK_HOME -> CommuteMode.INBOUND
    }

    /**
     * Whether a disruption of [option] is worth a notification now: only on the days and in the stretches of the day set on
     * [route], and only when it leaves within [ALERT_AHEAD]. The card always looks one way or the other, so these limits
     * keep alerts to trips the user may be about to take rather than every disruption all day.
     * [option] 的异常现在是否值得通知：只在 [route] 设定的日子和时段里，且只在它 [ALERT_AHEAD] 内发车时。卡片总在看某一个方向，
     * 靠这些限制把提醒留给用户可能马上要坐的车，而不是全天每一次异常。
     */
    fun isAlertable(option: TripOption, now: ZonedDateTime, route: CommuteRoute): Boolean =
        isAlertTime(now, route) && option.departure - now.toInstant().toEpochMilli() in 0..ALERT_AHEAD.toMillis()

    /** Whether an alert may ring now, on the days and in the stretches of the day set on [route]. / 按 [route] 设定的日子和时段，现在能不能响铃提醒。 */
    fun isAlertTime(now: ZonedDateTime, route: CommuteRoute): Boolean {
        // Norway's holidays wherever the phone is: Entur has no other trips. / 不管手机在哪里都按挪威的假日算：Entur 只有挪威的班次。
        if (route.notifyWeekdaysOnly && (now.dayOfWeek >= DayOfWeek.SATURDAY || NorwayHolidays.isHoliday(now.toLocalDate()))) return false
        val time = now.toLocalTime()
        return time in route.notifyToWork || time in route.notifyBackHome
    }

    /**
     * How long after its expected departure an option stays while no fetch since then has confirmed it left. Long enough
     * for a typical late train, short enough that a card left without network does not fill up with departed trains.
     * 方案过了预计发车时刻、但之后还没有抓取确认它已开走时，最多保留多久。够覆盖常见的晚点，又不至于让断网的卡片堆满已开走的车。
     */
    val UNCONFIRMED_GRACE: Duration = Duration.ofMinutes(30)

    /**
     * Options not yet departed, at most [limit], after [withTransfers]; a cancelled first leg still shows, so the user sees
     * why it is missing. With [fetchedAt], an option whose expected departure passed after that fetch also stays (for up to
     * [UNCONFIRMED_GRACE]) on top of the [limit]: a delay announced since then would otherwise make a train that is still
     * coming vanish, and it must not push the next real train off a short list. Without [fetchedAt] nothing past is kept.
     * 经 [withTransfers] 处理后尚未发车的方案，最多 [limit] 个；第一段被取消的方案照样显示，用户才知道它为什么没了。给了
     * [fetchedAt] 时，预计发车时刻在那次抓取之后才过去的方案也保留（最多 [UNCONFIRMED_GRACE]），且不占 [limit] 的名额：否则
     * 之后才报的晚点会让一班还没来的车消失，它也不能把下一班真正的车挤出很短的列表。不给 [fetchedAt] 就不保留过点的方案。
     */
    fun visibleOptions(options: List<TripOption>, now: ZonedDateTime, limit: Int, fetchedAt: Long? = null): List<TripOption> {
        val nowMillis = now.toInstant().toEpochMilli()
        val shown = shown(options, now, fetchedAt)
        val unconfirmed = shown.filter { it.departure < nowMillis && isUnconfirmed(it, fetchedAt, nowMillis) }
        // A limit from a damaged settings file must not crash the card. / 设置文件损坏得来的上限不能让卡片崩溃。
        val upcoming = shown.filter { it.departure >= nowMillis }.sortedBy { it.departure }.take(limit.coerceAtLeast(0))
        return (unconfirmed + upcoming).sortedBy { it.departure }
    }

    /**
     * Whether the card shows an uncancelled option whose expected departure passed after [fetchedAt], so it is not known yet
     * whether it left. The commute source then refreshes every minute until a fetch settles it. Computed on what the card
     * shows, so options the card hides never drive the faster refresh.
     * 卡片上是否有未取消、且预计发车时刻在 [fetchedAt] 之后才过去的方案，因而还不知道它开走没有。这时通勤来源每分钟刷新一次，
     * 直到有抓取确认。按卡片显示的内容来算，卡片不显示的方案不会引起加快刷新。
     */
    fun awaitingDeparture(options: List<TripOption>, fetchedAt: Long, now: ZonedDateTime): Boolean {
        val nowMillis = now.toInstant().toEpochMilli()
        return shown(options, now, fetchedAt).any { it.departure < nowMillis && isUnconfirmed(it, fetchedAt, nowMillis) && !it.isCancelled() }
    }

    /** What [visibleOptions] picks from: after [withTransfers], with a first leg. / [visibleOptions] 从中挑选的方案：经过 [withTransfers]、且至少有一段。 */
    private fun shown(options: List<TripOption>, now: ZonedDateTime, fetchedAt: Long?): List<TripOption> =
        withTransfers(options, now, fetchedAt).filter { it.legs.isNotEmpty() }

    /**
     * The commute source's cadence: [AWAITING_CADENCE] while [awaitingDeparture], else [normal].
     * 通勤来源的刷新节奏：[awaitingDeparture] 时用 [AWAITING_CADENCE]，否则用 [normal]。
     */
    fun commuteCadence(options: List<TripOption>, fetchedAt: Long, now: ZonedDateTime, normal: RefreshCadence): RefreshCadence =
        if (awaitingDeparture(options, fetchedAt, now)) AWAITING_CADENCE else normal

    /** Every minute, day or night: a train about to be confirmed gone is the same at any hour. / 白天夜里都每分钟一次：确认一班车是否开走不分时段。 */
    val AWAITING_CADENCE = RefreshCadence(interval = Duration.ofMinutes(1))

    /** Not departed by the clock, or departed only after [fetchedAt] and so not yet confirmed. / 按时钟还没发车，或者在 [fetchedAt] 之后才过发车时刻、还没被确认。 */
    private fun isPending(option: TripOption, fetchedAt: Long?, nowMillis: Long): Boolean =
        option.departure >= nowMillis || isUnconfirmed(option, fetchedAt, nowMillis)

    private fun isUnconfirmed(option: TripOption, fetchedAt: Long?, nowMillis: Long): Boolean =
        fetchedAt != null && option.departure >= fetchedAt && option.departure >= nowMillis - UNCONFIRMED_GRACE.toMillis()

    /**
     * Keeps an [TripOption.alternative] only when it has a [transferGain], is not cancelled, and nothing else leaves at least
     * as late and arrives at least as early. A kept transfer that starts on the same ride as a direct option and arrives
     * earlier replaces it: staying on board at the transfer stop is that direct option, so two rows would repeat the same
     * train. Only direct, uncancelled options are replaced; anything else keeps its row.
     * 只有当 [TripOption.alternative] 有 [transferGain]、没被取消、且没有别的方案出发不早于它又到达不晚于它时，才保留它。
     * 保留下来的换乘方案若和某个直达方案第一段是同一班车、又到得更早，就取代那个直达：在换乘站不下车就是那个直达，两行会
     * 重复同一班车。只取代未被取消的直达，其他方案都保留自己的一行。
     */
    fun withTransfers(options: List<TripOption>, now: ZonedDateTime, fetchedAt: Long? = null): List<TripOption> {
        if (options.none { it.alternative }) return options
        val kept = options.withIndex().filter { (i, option) ->
            option.alternative && !option.isCancelled() && transferGain(option, options, now, fetchedAt) != null &&
                options.withIndex().none { (j, other) -> j != i && beats(other, option, otherFirst = j < i) }
        }.map { it.value }
        return options.filter { option ->
            when {
                option.alternative -> kept.any { it === option }
                option.transfers > 0 || option.isCancelled() -> true
                else -> kept.none { sameFirstRide(it, option) && it.arrival < option.arrival }
            }
        }
    }

    /**
     * What [option] gains over the latest ordinary option in [options] (the raw list, before [withTransfers]) that it beats
     * and that has not left yet; null for ordinary options. Arriving earlier is named first; otherwise the same arrival with
     * a later start. The baseline is any ordinary option, not only direct ones, so routes with no direct train benefit too.
     * "Not left yet" follows [visibleOptions]: with [fetchedAt], a baseline past its time but not confirmed gone still counts,
     * so a late transfer does not swap back to its slower direct option the moment the clock passes it.
     * [option] 比 [options]（[withTransfers] 之前的原始列表）里它胜过、且还没开走的最晚出发的普通方案好在哪里；普通方案
     * 返回 null。先看能否早到；否则是同时到、但可以晚走。比较对象是任何普通方案而不只是直达，没有直达车的线路也能受益。
     * 「还没开走」与 [visibleOptions] 一致：给了 [fetchedAt] 时，过了时刻但还没确认开走的比较对象也算，晚点的换乘方案不会在
     * 时钟走过它的那一刻又换回更慢的直达。
     */
    fun transferGain(option: TripOption, options: List<TripOption>, now: ZonedDateTime, fetchedAt: Long? = null): TransferGain? {
        if (!option.alternative) return null
        val nowMillis = now.toInstant().toEpochMilli()
        val baseline = options.filter {
            !it.alternative && it.legs.isNotEmpty() && !it.isCancelled() && isPending(it, fetchedAt, nowMillis) &&
                it.departure <= option.departure && it.arrival >= option.arrival
        }.maxByOrNull { it.departure } ?: return null
        val earlier = Duration.ofMillis(baseline.arrival - option.arrival).toMinutes().toInt()
        val later = Duration.ofMillis(option.departure - baseline.departure).toMinutes().toInt()
        return when {
            earlier > 0 -> TransferGain(TransferGainKind.ARRIVE_EARLIER, earlier)
            later > 0 -> TransferGain(TransferGainKind.LEAVE_LATER, later)
            else -> null
        }
    }

    /**
     * [other] makes [option] pointless: it leaves no earlier and arrives no later. On a tie an ordinary option, or the one
     * listed first, wins, so equal options do not hide each other. A cancelled option beats nothing.
     * [other] 让 [option] 没有意义：出发不更早、到达不更晚。打平时普通方案或排在前面的胜出，相同的方案不会互相隐藏。
     * 被取消的方案胜不过任何方案。
     */
    private fun beats(other: TripOption, option: TripOption, otherFirst: Boolean): Boolean {
        if (other.legs.isEmpty() || other.isCancelled() || other.departure < option.departure || other.arrival > option.arrival) return false
        return other.departure > option.departure || other.arrival < option.arrival || !other.alternative || otherFirst
    }

    /**
     * The direct option [withTransfers] folded into the shown transfer [option] (same first ride, arriving later): staying on
     * board at the transfer stop. The card shows it dimmed under the transfer so the two arrivals can be compared. Null for
     * ordinary options and when no direct option was folded in.
     * [withTransfers] 并入换乘方案 [option] 的那个直达方案（第一段是同一班车、到得更晚），也就是在换乘站不下车。卡片把它淡色
     * 显示在换乘方案下面，两个到达时刻一比就清楚。普通方案或没有并入直达时返回 null。
     */
    fun foldedDirect(option: TripOption, options: List<TripOption>): TripOption? {
        if (!option.alternative) return null
        return options.filter {
            !it.alternative && it.transfers == 0 && !it.isCancelled() && sameFirstRide(option, it) && option.arrival < it.arrival
        }.minByOrNull { it.arrival }
    }

    /**
     * "Asker stasjon" becomes "Asker": Entur names rail stops this way, and the suffix does not fit the card's station column.
     * 「Asker stasjon」变成「Asker」：Entur 的火车站都这样命名，卡片的站名列放不下这个后缀。
     */
    fun shortStopName(name: String): String {
        val trimmed = name.trim()
        return if (trimmed.endsWith(STATION_SUFFIX, ignoreCase = true) && trimmed.length > STATION_SUFFIX.length) {
            trimmed.dropLast(STATION_SUFFIX.length).trimEnd()
        } else {
            trimmed
        }
    }

    private const val STATION_SUFFIX = " stasjon"

    private fun sameFirstRide(a: TripOption, b: TripOption): Boolean {
        val x = a.legs.firstOrNull() ?: return false
        val y = b.legs.firstOrNull() ?: return false
        return x.line == y.line && x.fromName == y.fromName && x.aimedDeparture == y.aimedDeparture
    }

    private fun TripOption.isCancelled() = legs.any { it.cancelled }

    /**
     * Whole minutes until a board departure when it leaves within the hour, else null: later ones show only their clock time.
     * 一小时内发车时返回还有几分钟，否则返回 null：更晚的班次只显示时刻。
     */
    fun minutesUntil(expected: Long, now: ZonedDateTime): Int? =
        Duration.between(now.toInstant(), Instant.ofEpochMilli(expected)).toMinutes().coerceAtLeast(0).takeIf { it < 60 }?.toInt()

    fun visibleDepartures(departures: List<BoardDeparture>, now: ZonedDateTime, limit: Int = BOARD_VISIBLE): List<BoardDeparture> {
        val nowMillis = now.toInstant().toEpochMilli()
        return departures.filter { it.expected >= nowMillis }.sortedBy { it.expected }.take(limit)
    }

    /**
     * A favourite stop's departures: only the chosen lines and destinations, not yet departed, soonest first.
     * 收藏站点的班次：只留所选线路与终点、尚未发车的，按时间先后排列。
     */
    fun filterBoard(board: FavouriteBoard, departures: List<BoardDeparture>, now: ZonedDateTime): List<BoardDeparture> {
        val lines = board.lines.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val nowMillis = now.toInstant().toEpochMilli()
        return departures.asSequence()
            .filter { lines.isEmpty() || it.line.lowercase(Locale.ROOT) in lines }
            .filter { board.destinations.none { d -> d.isNotBlank() } || board.destinations.any { d -> destinationMatches(it.frontText, d) } }
            .filter { it.expected >= nowMillis }
            .sortedBy { it.expected }
            .take(BOARD_KEEP)
            .toList()
    }

    /**
     * Matches the sign on the vehicle against a wanted destination. Tolerates "Sentrum stasjon" and "Sentrum via X", but is
     * not a substring match, which would mistake unrelated termini for the same direction.
     * 车前显示牌与想要的终点是否匹配。容忍「Sentrum stasjon」「Sentrum via X」这类写法，但不做子串匹配——那会把无关的终点
     * 误判成同一方向。
     */
    fun destinationMatches(frontText: String?, wanted: String): Boolean {
        val candidate = normalize(frontText) ?: return false
        val target = normalize(wanted) ?: return false
        return candidate == target || candidate.startsWith("$target ")
    }

    private fun normalize(raw: String?): String? = raw
        ?.lowercase(Locale.ROOT)
        ?.replace(" stasjon", "")
        ?.trim()
        ?.replace(Regex("\\s+"), " ")
        ?.takeIf { it.isNotEmpty() }

    /** Splits a comma-separated filter as typed in settings. / 拆分设置里以逗号分隔的过滤条件。 */
    fun parseList(text: String): List<String> = text.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** A fresh id: `board<n>` with the smallest unused n. / 新 id：`board<n>`，n 取最小未用的数。 */
    fun newBoardId(boards: List<FavouriteBoard>): String {
        val used = boards.mapTo(mutableSetOf()) { it.id }
        return generateSequence(1) { it + 1 }.map { "board$it" }.first { it !in used }
    }

    private const val MINUTE_MILLIS = 60_000L
}
