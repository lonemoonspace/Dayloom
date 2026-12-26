package io.github.lonemoonspace.dayloom.feature.calendar.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the number after the name means: age for a birthday, years for an anniversary. / 名字后面的数字含义：生日是周岁，纪念日是周年。 */
@Serializable
enum class AnniversaryKind {
    @SerialName("birthday")
    BIRTHDAY,

    @SerialName("anniversary")
    ANNIVERSARY,
}

/** Which calendar [Anniversary.month] and [Anniversary.day] are in. / [Anniversary.month] 与 [Anniversary.day] 属于哪种历法。 */
@Serializable
enum class CalendarSystem {
    @SerialName("solar")
    SOLAR,

    @SerialName("lunar")
    LUNAR,
}

/**
 * A day that comes back every year: a birthday or an anniversary, kept by its Gregorian or its lunar date.
 * 每年重复的日子：生日或纪念日，按公历或农历日期记。
 */
@Serializable
data class Anniversary(
    /** `day<n>`; never derived from the name, so renaming keeps notification state. / `day<n>`；不由名称生成，改名不影响通知状态。 */
    val id: String = "",
    val name: String = "",
    val kind: AnniversaryKind = AnniversaryKind.BIRTHDAY,
    val calendar: CalendarSystem = CalendarSystem.SOLAR,
    val month: Int = 1,
    val day: Int = 1,
    /** Lunar only: born in a leap month. / 仅农历：生在闰月。 */
    val leapMonth: Boolean = false,
    /** The first year, in the same calendar; 0 when unknown, which hides the age. / 起始年份，与日期同一历法；0 表示不知道，此时不显示岁数。 */
    val year: Int = 0,
    /** Days ahead to remind; 0 on the day only, [AnniversaryPolicy.NO_REMINDER] never. / 提前几天提醒；0 只在当天，[AnniversaryPolicy.NO_REMINDER] 不提醒。 */
    val remindDays: Int = AnniversaryPolicy.DEFAULT_REMIND_DAYS,
)

/**
 * The next time an [Anniversary] comes round, [daysUntil] (≥ 0) days from today. [years] is the age or the number of years,
 * null when the first year is unknown. [day] and [leapMonth] are the day actually kept, which differ from the entry's in a
 * short month or a year without the leap month, so the text always matches the countdown.
 * [Anniversary] 下一次到来的日子，距今 [daysUntil]（≥ 0）天。[years] 是周岁或周年数；不知道起始年份时为 null。[day] 与 [leapMonth]
 * 是实际过的那天，在小月或当年没有闰月时与条目不同，这样文字总与倒计时一致。
 */
data class Occurrence(
    val entry: Anniversary,
    val date: LocalDate,
    val daysUntil: Int,
    val years: Int?,
    val day: Int = entry.day,
    val leapMonth: Boolean = entry.leapMonth,
)

/**
 * When birthdays and anniversaries fall, and when to remind. Pure, no Android, `today` / `now` as parameters.
 * 生日与纪念日落在哪天、何时提醒。纯逻辑、无 Android，`today` / `now` 作参数。
 */
object AnniversaryPolicy {

    /** The header shows entries at most this many days away. / 页头只显示不超过这么多天的条目。 */
    const val HEADER_DAYS = 14

    /** The header shows at most this many entries. / 页头最多显示这么多条。 */
    const val HEADER_MAX = 2

    const val DEFAULT_REMIND_DAYS = 3
    const val NO_REMINDER = -1

    /** The choices in the editor. / 编辑面板里的选项。 */
    val REMIND_CHOICES = listOf(0, 1, 3, 7, NO_REMINDER)

    const val NAME_MAX = 40

    /** Reminders only during the day, as for expiry reminders. / 与到期提醒一样只在白天提醒。 */
    const val NOTIFY_FROM_HOUR = 8
    const val NOTIFY_UNTIL_HOUR = 21

    /** The date with the day and month kind actually kept. / 带实际所过日与是否闰月的日期。 */
    private data class Kept(val date: LocalDate, val day: Int, val leap: Boolean)

    private fun kept(entry: Anniversary, year: Int, lunar: LunarProvider): Kept? = when (entry.calendar) {
        CalendarSystem.SOLAR -> if (entry.month in 1..12 && entry.day in 1..31) {
            val month = YearMonth.of(year, entry.month)
            val day = entry.day.coerceAtMost(month.lengthOfMonth())
            Kept(month.atDay(day), day, leap = false)
        } else {
            null
        }
        CalendarSystem.LUNAR -> {
            val leap = entry.leapMonth && lunar.monthLength(year, entry.month, isLeapMonth = true) != null
            lunar.monthLength(year, entry.month, leap)?.let { length ->
                val day = entry.day.coerceAtMost(length)
                if (entry.day in 1..30) lunar.solarDate(year, entry.month, day, leap)?.let { Kept(it, day, leap) } else null
            }
        }
    }

    /**
     * The first occurrence on or after [today]. A lunar date can fall in the next Gregorian year (the 12th month), so the
     * years around [today] are tried in order.
     * 不早于 [today] 的第一次。农历日期可能落在下一个公历年（腊月），所以按顺序试 [today] 前后几年。
     */
    fun next(entry: Anniversary, today: LocalDate, lunar: LunarProvider): Occurrence? =
        (today.year - 1..today.year + 1).firstNotNullOfOrNull { year ->
            kept(entry, year, lunar)?.takeIf { !it.date.isBefore(today) }?.let { k ->
                val years = (year - entry.year).takeIf { entry.year > 0 && it > 0 }
                Occurrence(entry, k.date, ChronoUnit.DAYS.between(today, k.date).toInt(), years, k.day, k.leap)
            }
        }

    /**
     * The same first day in the other calendar, so the user can choose which one to keep: a Gregorian birth date becomes its
     * lunar date and lunar year (a date before the Spring Festival belongs to the previous lunar year), and a lunar one its
     * Gregorian date. Null without a first year, or when that day does not exist (29 February in a common year, a leap month
     * or a 30th that year did not have) or is out of range.
     * 换算成另一种历法里的同一天，让用户选按哪个过：公历出生日换成农历日期与农历年份（春节前出生属于上一个农历年），农历的换成公历日期。
     * 没有起始年份，或那一天不存在（平年的 2 月 29 日、那年没有的闰月或三十）、超出范围时为 null。
     */
    fun convert(entry: Anniversary, lunar: LunarProvider): Anniversary? {
        if (entry.year <= 0) return null
        return when (entry.calendar) {
            CalendarSystem.SOLAR -> {
                val date = runCatching { LocalDate.of(entry.year, entry.month, entry.day) }.getOrNull() ?: return null
                val day = lunar.lunarDate(date) ?: return null
                // A lunar month later than the Gregorian one is still last lunar year (the 11th or 12th month in Jan–Feb).
                // 农历月份大于公历月份，说明还在上一个农历年（1–2 月里的冬月、腊月）。
                val year = if (day.month > date.monthValue) date.year - 1 else date.year
                entry.copy(calendar = CalendarSystem.LUNAR, month = day.month, day = day.day, leapMonth = day.isLeapMonth, year = year)
            }
            CalendarSystem.LUNAR -> {
                val date = lunar.solarDate(entry.year, entry.month, entry.day, entry.leapMonth) ?: return null
                entry.copy(calendar = CalendarSystem.SOLAR, month = date.monthValue, day = date.dayOfMonth, leapMonth = false, year = date.year)
            }
        }
    }

    /**
     * Whether saving [draft] should ask which calendar to keep: only when it converts, and the first day is new or changed
     * from [initial] (compared after clamping, so hand-edited out-of-range data does not ask on a rename).
     * 保存 [draft] 时是否要问按哪种历法过：只有能换算、且起始日期是新的或与 [initial] 不同时才问（夹取后再比，手改过的越界数据只改名不会问）。
     */
    fun shouldAsk(initial: Anniversary?, draft: Anniversary, lunar: LunarProvider): Boolean {
        if (convert(draft, lunar) == null) return false
        if (initial == null) return true
        val a = normalised(initial)
        val b = normalised(draft)
        return a.calendar != b.calendar || a.month != b.month || a.day != b.day || a.leapMonth != b.leapMonth || a.year != b.year
    }

    /** Month and day clamped to what the editor can hold. / 月和日夹到编辑面板能表示的范围。 */
    fun normalised(entry: Anniversary): Anniversary {
        val month = entry.month.coerceIn(1, 12)
        val maxDay = if (entry.calendar == CalendarSystem.LUNAR) 30 else java.time.Month.of(month).maxLength()
        return entry.copy(month = month, day = entry.day.coerceIn(1, maxDay), leapMonth = entry.leapMonth && entry.calendar == CalendarSystem.LUNAR)
    }

    /**
     * The list after saving [edited] (one entry, or two for "both") over [existing] (null for a new one): the first keeps the
     * existing id, every other one gets a fresh unused id.
     * 保存 [edited]（一条，或「都过」的两条）后的列表，[existing] 为被编辑的条目（新增时为 null）：第一条沿用原 id，其余各用一个未用过的新 id。
     */
    fun save(all: List<Anniversary>, existing: Anniversary?, edited: List<Anniversary>): List<Anniversary> {
        val kept = all.filterNot { it.id == existing?.id }
        val saved = edited.fold(emptyList<Anniversary>()) { acc, entry ->
            val id = if (acc.isEmpty() && existing != null) existing.id else newId(kept + acc)
            acc + entry.copy(id = id)
        }
        return kept + saved
    }

    /** The first day as a Gregorian date, for the conversion prompt. / 起始那天的公历日期，给换算提示用。 */
    fun firstDate(entry: Anniversary, lunar: LunarProvider): LocalDate? = when (entry.calendar) {
        CalendarSystem.SOLAR -> runCatching { LocalDate.of(entry.year, entry.month, entry.day) }.getOrNull()
        CalendarSystem.LUNAR -> lunar.solarDate(entry.year, entry.month, entry.day, entry.leapMonth)
    }

    /** All entries by their next date, soonest first. / 全部条目按下一次的日期排列，最近的在前。 */
    fun upcoming(entries: List<Anniversary>, today: LocalDate, lunar: LunarProvider): List<Occurrence> =
        entries.mapNotNull { next(it, today, lunar) }.sortedWith(compareBy({ it.date }, { it.entry.name }))

    /** What the header shows: at most [HEADER_MAX] within [HEADER_DAYS] days. / 页头显示的条目：[HEADER_DAYS] 天内，最多 [HEADER_MAX] 条。 */
    fun header(entries: List<Anniversary>, today: LocalDate, lunar: LunarProvider): List<Occurrence> =
        upcoming(entries, today, lunar).filter { it.daysUntil <= HEADER_DAYS }.take(HEADER_MAX)

    /**
     * Entries for the morning brief and the home summary: those inside their own reminder window, or today for an entry
     * that is never reminded.
     * 早间简报与首页摘要要说的条目：处在各自提醒期内的，不提醒的条目只在当天说。
     */
    fun briefItems(entries: List<Anniversary>, today: LocalDate, lunar: LunarProvider): List<Occurrence> =
        upcoming(entries, today, lunar).filter { it.daysUntil <= it.entry.remindDays.coerceAtLeast(0) }

    /** A fresh id: `day<n>` with the smallest unused n. / 新 id：`day<n>`，n 取最小未用的数。 */
    fun newId(entries: List<Anniversary>): String {
        val used = entries.mapTo(mutableSetOf()) { it.id }
        return generateSequence(1) { it + 1 }.map { "day$it" }.first { it !in used }
    }

    /** The number in `day<n>`, for the notification id; 0 for anything else. / `day<n>` 里的数字，用于通知 id；其他格式为 0。 */
    fun idNumber(id: String): Int = id.removePrefix("day").toIntOrNull() ?: 0

    /**
     * Entries of [before] that were deleted, given another date, or reminded later or not at all in [after]; their
     * notifications are withdrawn. A rename keeps the notification, which the next background round rewrites.
     * [before] 里在 [after] 中被删除、改了日期、或改成更晚提醒/不提醒的条目；撤下它们的通知。只改名时保留通知，下一轮后台会改写它。
     */
    fun outdated(before: List<Anniversary>, after: List<Anniversary>): List<Anniversary> {
        val now = after.associateBy { it.id }
        return before.filter { old ->
            val new = now[old.id]
            new == null || new.calendar != old.calendar || new.month != old.month || new.day != old.day ||
                new.leapMonth != old.leapMonth || new.remindDays < old.remindDays
        }
    }

    enum class Stage { AHEAD, ON_THE_DAY }

    /** Keys of reminders already sent. / 已发送提醒的键。 */
    @Serializable
    data class NotifiedState(val keys: Set<String> = emptySet())

    data class Reminder(val occurrence: Occurrence, val stage: Stage)

    data class Decision(
        val reminders: List<Reminder>,
        val newState: NotifiedState,
        /** Reminded of before; what their notifications say may have changed since ("in 3 days"). / 之前提醒过的；它们的通知现在说法可能不同了（「还有 3 天」）。 */
        val updates: List<Occurrence> = emptyList(),
    )

    /**
     * Each occurrence is reminded once ahead (when it enters its reminder days) and once on the day. Keys carry the date,
     * so next year starts over and keys of past dates are dropped. A first check on the day sends one reminder, not two.
     * 每一次各提醒两回：进入提前天数时一次，当天一次。键里带日期，所以明年重新计，过去日期的键被清理。第一次检查就在当天时只发一条。
     */
    fun evaluate(entries: List<Anniversary>, now: LocalDateTime, lunar: LunarProvider, previous: NotifiedState): Decision {
        val occurrences = upcoming(entries, now.toLocalDate(), lunar)
        val liveKeys = occurrences.flatMap { o -> Stage.entries.map { key(o, it) } }.toSet()
        val kept = previous.keys.filterTo(mutableSetOf()) { it in liveKeys }
        val toldBefore = occurrences.filter { o -> Stage.entries.any { key(o, it) in kept } }
        if (now.hour !in NOTIFY_FROM_HOUR until NOTIFY_UNTIL_HOUR) return Decision(emptyList(), NotifiedState(kept), toldBefore)
        val reminders = mutableListOf<Reminder>()
        for (o in occurrences) {
            val ahead = o.entry.remindDays
            if (ahead < 0 || o.daysUntil > ahead) continue
            val stage = if (o.daysUntil == 0) Stage.ON_THE_DAY else Stage.AHEAD
            if (key(o, stage) in kept) continue
            Stage.entries.filter { it.ordinal <= stage.ordinal }.forEach { kept += key(o, it) }
            reminders += Reminder(o, stage)
        }
        return Decision(reminders, NotifiedState(kept), toldBefore - reminders.mapTo(mutableSetOf()) { it.occurrence })
    }

    private fun key(o: Occurrence, stage: Stage) = "${o.entry.id}:${o.date}:${stage.name}"
}
