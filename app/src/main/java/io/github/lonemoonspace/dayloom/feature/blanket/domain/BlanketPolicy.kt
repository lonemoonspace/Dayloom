package io.github.lonemoonspace.dayloom.feature.blanket.domain

import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

/**
 * One year of daily mean temperatures at Home, one entry per day from 1 January up to the last finished day; null = no
 * reading. The first [archivedDays] come from the reanalysis archive and are final; the rest come from the forecast service
 * and are asked for again until the archive has them.
 * 家所在位置一整年的日平均气温，从 1 月 1 日起每天一项，到最近一个过完的日子为止；null = 没有读数。前 [archivedDays] 天来自
 * 再分析存档，不会再变；之后的来自预报服务，等存档有了再重新取。
 */
@Serializable
data class YearTemps(
    val year: Int = 0,
    /** °C, rounded to one decimal. / 摄氏度，保留一位小数。 */
    val means: List<Double?> = emptyList(),
    val archivedDays: Int = 0,
)

/** A day and its mean temperature. / 某一天和它的平均气温。 */
data class DayTemp(val date: LocalDate, val mean: Double)

data class BlanketStats(
    val mean: Double,
    val coldest: DayTemp,
    val warmest: DayTemp,
    /** Days whose mean stayed below 0 °C. / 日平均气温低于 0 °C 的天数。 */
    val frostDays: Int,
    /** The last day with a reading: how far the blanket is woven. / 最后一个有读数的日子：织到了哪一天。 */
    val wovenThrough: LocalDate,
)

/**
 * The temperature blanket: a year woven one day at a time, each day dyed by its mean temperature in 5 °C bands, as knitters
 * make them. Shown on the home screen around the turn of the year only; the rest of the year it can be opened from
 * settings.
 * 温度织毯：一年按天织，每天按当天的平均气温染色，每 5 °C 一档，就像织毛线的人做的那样。只在年底年初出现在首页；其他时候可以
 * 从设置里打开。
 */
object BlanketPolicy {

    /** On the home screen from this day... / 从这天起出现在首页…… */
    val SEASON_START: MonthDay = MonthDay.of(12, 20)

    /** ...to this day of the next year, which still shows the finished year. / ……到次年这一天，期间显示织完的上一年。 */
    val SEASON_END: MonthDay = MonthDay.of(1, 10)

    /**
     * Lower edges of the colour bands, °C: below the first is band 0, at or above the last is the top band.
     * 各色档的下沿（°C）：低于第一个是第 0 档，不低于最后一个是最高档。
     */
    val BAND_EDGES: List<Int> = listOf(-10, -5, 0, 5, 10, 15, 20, 25)

    val BAND_COUNT: Int = BAND_EDGES.size + 1

    /**
     * The archive (ERA5) is about five days behind; asking a day more for safety, the forecast service fills the rest.
     * 存档（ERA5）大约晚五天；保险起见多让一天，剩下的由预报服务补上。
     */
    const val ARCHIVE_LAG_DAYS: Long = 6

    /** The forecast service keeps this many past days. / 预报服务保留的过去天数上限。 */
    const val MAX_PAST_DAYS: Int = 92

    fun inSeason(today: LocalDate): Boolean {
        val day = MonthDay.from(today)
        return !day.isBefore(SEASON_START) || !day.isAfter(SEASON_END)
    }

    /** Early January still shows the year that just ended. / 一月初仍显示刚过完的那一年。 */
    fun yearShown(today: LocalDate): Int = if (MonthDay.from(today).isAfter(SEASON_END)) today.year else today.year - 1

    /** The last finished day of [year], or null before it has one. / [year] 里最近一个过完的日子；还一天都没过完时为 null。 */
    fun lastDay(year: Int, today: LocalDate): LocalDate? {
        val last = minOf(today.minusDays(1), LocalDate.of(year, 12, 31))
        return last.takeIf { it.year == year }
    }

    fun band(mean: Double): Int = BAND_EDGES.count { mean >= it }

    /**
     * The days to ask the archive for: from the first day it has not given yet to the last day it should have.
     * 要向存档要的日子：从它还没给过的第一天，到它应该已经有的最后一天。
     */
    fun archiveRange(year: Int, today: LocalDate, archivedDays: Int): ClosedRange<LocalDate>? {
        val last = lastDay(year, today) ?: return null
        val start = LocalDate.of(year, 1, 1).plusDays(archivedDays.toLong())
        val end = minOf(last, today.minusDays(ARCHIVE_LAG_DAYS))
        return if (start <= end) start..end else null
    }

    /**
     * How many past days to ask the forecast service for, so that it covers every day after the archive's share; null when
     * nothing is left. Beyond its limit the oldest of those days simply stay empty.
     * 向预报服务要多少个过去的日子，好覆盖存档那部分之后的每一天；没有剩下的就为 null。超出上限时，其中最早的几天就空着。
     */
    fun recentPastDays(year: Int, today: LocalDate, archivedDays: Int): Int? {
        val last = lastDay(year, today) ?: return null
        val start = LocalDate.of(year, 1, 1).plusDays(archivedDays.toLong())
        if (start > last) return null
        return ChronoUnit.DAYS.between(start, today).toInt().coerceIn(1, MAX_PAST_DAYS)
    }

    /**
     * Puts the year together: the archive days kept from last time, then the archive's new answer, then the forecast service's
     * for whatever is still empty. [archivedDays] grows to the archive's last reading, so its days are not asked for again.
     * 拼出一整年：上次保留的存档日子，然后是存档这次的回答，仍然空着的再用预报服务的。[archivedDays] 增长到存档的最后一个读数，
     * 这些日子以后不再重复索取。
     */
    fun assemble(
        year: Int,
        today: LocalDate,
        kept: List<Double?>,
        archive: Map<LocalDate, Double?>,
        recent: Map<LocalDate, Double?>,
    ): YearTemps {
        val last = lastDay(year, today) ?: return YearTemps(year = year)
        val first = LocalDate.of(year, 1, 1)
        var archived = 0
        val means = (0 until last.dayOfYear).map { i ->
            val date = first.plusDays(i.toLong())
            val fromArchive = kept.getOrNull(i) ?: archive[date]
            if (fromArchive != null) archived = i + 1
            (fromArchive ?: recent[date])?.let(::round1)
        }
        return YearTemps(year = year, means = means, archivedDays = archived)
    }

    /** The reading for a day of the year shown, if any. / 所显示年份里某一天的读数（如果有）。 */
    fun mean(temps: YearTemps, date: LocalDate): Double? =
        if (date.year != temps.year) null else temps.means.getOrNull(date.dayOfYear - 1)

    fun stats(temps: YearTemps): BlanketStats? {
        val days = temps.means.mapIndexedNotNull { i, mean ->
            mean?.let { DayTemp(LocalDate.ofYearDay(temps.year, i + 1), it) }
        }
        if (days.isEmpty()) return null
        return BlanketStats(
            mean = round1(days.sumOf { it.mean } / days.size),
            // The first of equal days, so ties are stable. / 相等时取最早的一天，结果稳定。
            coldest = days.minBy { it.mean },
            warmest = days.maxBy { it.mean },
            frostDays = days.count { it.mean < 0.0 },
            wovenThrough = days.last().date,
        )
    }

    /** Whether the year is woven to its last day. / 这一年是否已经织到最后一天。 */
    fun finished(stats: BlanketStats): Boolean = stats.wovenThrough.dayOfYear == stats.wovenThrough.lengthOfYear()

    private fun round1(value: Double): Double = Math.round(value * 10.0) / 10.0
}
