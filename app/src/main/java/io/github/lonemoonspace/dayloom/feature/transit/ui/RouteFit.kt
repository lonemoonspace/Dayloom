package io.github.lonemoonspace.dayloom.feature.transit.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * What one route line needs: [fixed] is its line chips and the gaps between its items, [platforms] its platform pills each
 * with its gap, [stop] its stop name in full; null for a direct route, which names no stop.
 * 一条路线需要的宽度：[fixed] 是线路胶囊与各项之间的间距，[platforms] 是站台胶囊（各带一个间距），[stop] 是完整的站名；直达不写
 * 站名，为 null。
 */
internal data class RouteWidths(val fixed: Dp, val platforms: Dp, val stop: Dp?) {
    /** The whole route with nothing left out. / 什么都不省的整条路线。 */
    val whole: Dp get() = fixed + platforms + (stop ?: 0.dp)
}

/**
 * Whether the card keeps its platform pills: only when every route line still fits in [route] with them, leaving its stop
 * name at least [minStop]. One answer for the whole card, so platforms never show on some rows and not on others.
 * 卡片是否保留站台胶囊：只有每一条路线带着它们仍放得进 [route]、站名还剩至少 [minStop] 时才保留。整张卡片一个答案，不会有的
 * 行有站台、有的行没有。
 */
internal fun keepPlatforms(route: Dp, lines: List<RouteWidths>, minStop: Dp): Boolean =
    lines.all { route - it.fixed - it.platforms >= if (it.stop != null) minStop else 0.dp }

/** How one row of a transit card is laid out. / 交通卡片的一行怎么排。 */
internal enum class RowLayout {
    /** Time, route and status on one line. / 时刻、路线、状态在一行。 */
    ONE_LINE,

    /** The times and the status, and the route on the next line. / 时刻与状态一行，路线在下一行。 */
    TWO_LINES,

    /** As [TWO_LINES], with the status on a line of its own in between. / 同 [TWO_LINES]，状态在两行中间单独占一行。 */
    STATUS_BELOW,
}

/**
 * With large text a row may get taller but must not lose anything. Once one route line of the card does not fit in [width]
 * ([whole] says what each needs), every row moves its route to the next line, so the rows look alike. The status then
 * stays beside the times where it fits ([times] says what the two need, one entry per row); at the right edge it is either
 * way.
 * 大字号时行可以变高，但什么都不能丢。卡片里只要有一条路线放不进 [width]（[whole] 是每条需要的宽度），每一行都把路线换到下一行，
 * 看起来才一致。状态放得下时仍留在时刻旁边（[times] 是两者需要的宽度，每行一项）；无论如何它都靠右。
 */
internal fun rowLayouts(width: Dp, whole: List<Dp>, times: List<Dp>): List<RowLayout> {
    val split = whole.any { it > width }
    return times.map { if (!split) RowLayout.ONE_LINE else if (it <= width) RowLayout.TWO_LINES else RowLayout.STATUS_BELOW }
}
