package io.github.lonemoonspace.dayloom.feature.weather.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

/**
 * How tall the day chart has to be: its lines of text grow with the font size ([valueLine] above the curve, [labelLine] for
 * the hours and, on a [wet] day, for the amount of rain), and the curve keeps the height it has at the usual size. In a
 * chart of fixed height large text would squeeze the curve flat and then turn it upside down.
 * 一天的图表要有多高：图里的文字随字号变高（曲线上方的 [valueLine]，钟点以及 [wet] 时降水量各占的 [labelLine]），曲线则保持平时的
 * 高度。高度固定的话，大字号会先把曲线压平，再把它上下颠倒。
 */
internal fun chartHeight(wet: Boolean, valueLine: Dp, labelLine: Dp): Dp {
    val labelGrowth = (labelLine - USUAL_LINE).coerceAtLeast(0.dp)
    return (if (wet) CHART_HEIGHT_WET + labelGrowth * 2 else CHART_HEIGHT_DRY + labelGrowth) + (valueLine - USUAL_LINE).coerceAtLeast(0.dp)
}

/**
 * Whether to draw every hour label, every second one and so on: the most of them that still stay [gap] apart. [labels] are
 * the stretches they would take up, from left to right.
 * 钟点是每个都标，还是隔一个标一个，依此类推：在彼此至少留出 [gap] 的前提下尽量多标。[labels] 是各个标注从左到右占的范围。
 */
internal fun labelEvery(labels: List<ClosedFloatingPointRange<Float>>, gap: Float): Int = (1..labels.size).firstOrNull { every ->
    labels.filterIndexed { i, _ -> i % every == 0 }.zipWithNext().all { (a, b) -> b.start - a.endInclusive >= gap }
} ?: 1

private val CHART_HEIGHT_WET = 118.dp
private val CHART_HEIGHT_DRY = 100.dp

/** A line of either label at the usual text size. / 平时的字号下，两种标注的行高。 */
private val USUAL_LINE = 16.dp
