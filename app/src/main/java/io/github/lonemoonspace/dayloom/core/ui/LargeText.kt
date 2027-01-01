package io.github.lonemoonspace.dayloom.core.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Whether the system font size is larger than usual. At the usual size a card stays compact and shortens what does not
 * fit; with large text nothing may be lost, so what does not fit goes on in the next line and the card grows.
 * 系统字体是否调得比平时大。平时卡片保持紧凑，放不下的就省略；大字号时什么都不能丢，放不下的换到下一行，卡片随之变高。
 */
@Composable
@ReadOnlyComposable
fun largeText(): Boolean = LocalDensity.current.fontScale > 1f

/** At most [lines] at the usual text size, as many as it takes with large text. / 平时最多 [lines] 行，大字号时需要几行就几行。 */
@Composable
@ReadOnlyComposable
fun linesOrAll(lines: Int = 1): Int = if (largeText()) Int.MAX_VALUE else lines

/**
 * Whether [text] can stand in [room] pixels: no word broken in the middle, and at most [lines] lines.
 * [text] 在 [room] 像素宽的地方放不放得下：不从词中间断开，最多 [lines] 行。
 */
fun TextMeasurer.fits(text: String, style: TextStyle, room: Int, lines: Int = Int.MAX_VALUE): Boolean {
    if (room <= 0) return false
    val layout = measure(text, style, constraints = Constraints(maxWidth = room))
    return layout.lineCount <= lines && (1 until layout.lineCount).all { text.mayBreakAt(layout.getLineStart(it)) }
}

/** Whether a line that starts at [index] leaves every word whole. A line may start at any Chinese character. / 从 [index] 开始新的一行，单词是否都还完整。汉字之间哪里都能换行。 */
private fun String.mayBreakAt(index: Int): Boolean =
    this[index - 1].let { it.isWhitespace() || it in "-/" || Character.isIdeographic(it.code) } || Character.isIdeographic(this[index].code)

/** As wide as the widest of [texts] in this style. / 与这种样式下 [texts] 中最宽的一样宽。 */
@Composable
fun TextStyle.widest(texts: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    return with(LocalDensity.current) { texts.maxOf { measurer.measure(it, this@widest).size.width }.toDp() }
}

/** The size of an icon that stands next to text: it grows with the text. / 文字旁边的图标的大小：跟着文字一起变大。 */
@Composable
@ReadOnlyComposable
fun Dp.withText(): Dp = maxOf(this, with(LocalDensity.current) { value.sp.toDp() })

/**
 * How tall one line in this style is. Compose scales the line height along with the font size, and large fonts do not grow
 * in proportion, so this is not simply `lineHeight.toDp()`.
 * 这种样式一行有多高。Compose 让行高跟着字号走，而大字号不是按比例放大的，所以不能直接用 `lineHeight.toDp()`。
 */
@Composable
@ReadOnlyComposable
fun TextStyle.line(): Dp = with(LocalDensity.current) { fontSize.toDp() } * (lineHeight.value / fontSize.value)

/**
 * A pill around text in [style] with [vertical] padding. Around several lines its corners keep the radius they have around
 * one, so a text that wraps sits in a rounded box rather than in an egg.
 * 包住 [style] 文字、上下内边距为 [vertical] 的胶囊。文字有几行时，圆角仍是一行时的大小，看起来是圆角方框，而不是一个蛋形。
 */
@Composable
@ReadOnlyComposable
fun pillShape(style: TextStyle, vertical: Dp): Shape = RoundedCornerShape(PillCorner(style.line() + vertical * 2))

/** [oneLine] is the height around one line; a line with Chinese characters can come out a little taller. / [oneLine] 是一行时的高度；有汉字的行实际可能稍高一点。 */
private data class PillCorner(private val oneLine: Dp) : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float {
        val line = with(density) { oneLine.toPx() }
        return if (shapeSize.height < line * 1.5f) shapeSize.minDimension / 2 else line / 2
    }
}

/**
 * The same text, wrapping only where it stays easy to read: a number keeps its unit ("4 m/s", "11 min", "5 天") and a "·"
 * ends a line instead of starting the next.
 * 同样的文字，但只在不影响阅读的地方换行：数字和单位在一起（「4 m/s」「11 min」「5 天」），「·」留在行尾，不跑到下一行开头。
 */
fun String.keepUnits(): String {
    val joined = replace(NUMBER_AND_UNIT, NO_BREAK_SPACE).replace(" ·", "$NO_BREAK_SPACE·")
    return BREAKABLE_UNITS.fold(joined) { text, unit -> text.replace(unit, unit.toList().joinToString(WORD_JOINER)) }
}

/**
 * The same text, whose words with a hyphen count as one. Android never ends a line at a hyphen, but the narrowest width
 * Compose reports for a text assumes that it does; a layout that relies on that width would cut "Saint-Germain" anywhere.
 * 同样的文字，但带连字符的词算作一个整体。Android 不会在连字符处换行，而 Compose 报出的最小宽度却以为会；布局若相信这个宽度，
 * 「Saint-Germain」就会被从任意位置切断。
 */
fun String.wholeWords(): String = replace("-", "-$WORD_JOINER")

private val NUMBER_AND_UNIT = Regex("(?<=\\d) (?=\\p{L})")

/** Units with a place inside where a line could break: after the slash, and between any two Chinese characters. / 中间可能被断开的单位：斜杠后面，以及任意两个汉字之间。 */
private val BREAKABLE_UNITS = listOf("m/s", "分钟", "毫米", "周年")
private const val NO_BREAK_SPACE = "\u00A0"
private const val WORD_JOINER = "\u2060"

/**
 * [main] with [end] at the right edge of the same line. At the usual text size [main] gets what is left and shortens. With
 * large text it wraps beside [end] as long as half the row is left for it, and otherwise [end] moves under it, still at the
 * right edge, so the ends of a list stay in one column.
 * [main] 与同一行右边缘上的 [end]。平时 [main] 用剩下的宽度，放不下就省略。大字号时，只要还剩半行，[main] 就在 [end] 旁边换行；
 * 不到半行，[end] 移到它下面，仍然靠右，一列条目的末尾照样对齐。
 */
@Composable
fun EndRow(
    modifier: Modifier = Modifier,
    gap: Dp = 8.dp,
    end: @Composable () -> Unit,
    main: @Composable () -> Unit,
) {
    val large = largeText()
    Layout(
        contents = listOf({ Slot(main) }, { Slot(end) }),
        modifier = modifier,
    ) { (mains, ends), constraints ->
        val width = constraints.widthFor(mains.single(), ends.single(), gaps = gap.roundToPx())
        val endPlaceable = ends.single().measureUpTo(width)
        val room = (width - endPlaceable.width - if (endPlaceable.width > 0) gap.roundToPx() else 0).coerceAtLeast(0)
        val text = mains.single()
        val below = large && (
            text.minIntrinsicWidth(Constraints.Infinity) > room ||
                room < width / 2 && text.maxIntrinsicWidth(Constraints.Infinity) > room
            )
        val mainPlaceable = text.measure(Constraints.fixedWidth(if (below) width else room))
        val lines = if (below) listOf(listOf(mainPlaceable), listOf(endPlaceable)) else listOf(listOf(mainPlaceable, endPlaceable))
        val height = lines.sumOf { it.height() } + LINE_GAP.roundToPx() * (lines.size - 1)
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var top = ((constraints.minHeight - height) / 2).coerceAtLeast(0)
            for (line in lines) {
                for (item in line) {
                    item.placeRelative(if (item === endPlaceable) width - item.width else 0, top + centred(item.height, line.height()))
                }
                top += line.height() + LINE_GAP.roundToPx()
            }
        }
    }
}

/**
 * [start], then [middle], then [end] and [action] at the right edge, on one line. At the usual text size [middle] shortens
 * when they do not all fit. With large text it moves to the next line over the full width once it no longer [fits], and
 * [end] goes below that when it has no room beside [start]; [action] always stays on the first line.
 * [start]、[middle]，再到右边缘的 [end] 与 [action]，排成一行。平时放不下就省略 [middle]。大字号时，[middle] 一旦不再 [fits]，就
 * 换到下一行、占满整行；[end] 在 [start] 旁边也放不下时再往下排；[action] 始终在第一行。
 */
@Composable
fun FittingRow(
    modifier: Modifier = Modifier,
    gap: Dp = 6.dp,
    start: @Composable () -> Unit,
    middle: @Composable () -> Unit = {},
    end: @Composable () -> Unit = {},
    action: @Composable () -> Unit = {},
    /** Whether the middle is still fine in this much room: by default, whether it fits in one line. / 这么宽时中间部分还放得好吗：默认看一行放不放得下。 */
    fits: (middle: IntrinsicMeasurable, room: Int) -> Boolean = { it, room -> it.maxIntrinsicWidth(Constraints.Infinity) <= room },
) {
    val large = largeText()
    Layout(
        contents = listOf({ Slot(start) }, { Slot(middle) }, { Slot(end) }, { Slot(action) }),
        modifier = modifier,
    ) { (starts, middles, ends, actions), constraints ->
        val space = gap.roundToPx()
        val width = constraints.widthFor(starts.single(), middles.single(), ends.single(), actions.single(), gaps = space * 2)
        val actionPlaceable = actions.single().measureUpTo(width)
        // The part of the first line the action leaves free. / 第一行里除去 action 的部分。
        val line = (width - actionPlaceable.width).coerceAtLeast(0)
        val startPlaceable = starts.single().measureUpTo(line)
        val endPlaceable = ends.single().measureUpTo(if (large) width else (line - startPlaceable.width).coerceAtLeast(0))
        val endSpace = if (endPlaceable.width > 0) endPlaceable.width + space else 0
        val text = middles.single()
        val hasMiddle = text.maxIntrinsicWidth(Constraints.Infinity) > 0
        val room = line - startPlaceable.width - endSpace - if (hasMiddle) space else 0
        val middleBeside = !large || !hasMiddle || room > 0 && fits(text, room)
        val endBeside = !large || startPlaceable.width + endSpace <= line
        val middlePlaceable = text.measure(Constraints.fixedWidth(if (middleBeside) room.coerceAtLeast(0) else width))

        val first = listOfNotNull(startPlaceable, middlePlaceable.takeIf { middleBeside }, endPlaceable.takeIf { endBeside }, actionPlaceable)
        val lines = listOfNotNull(
            first,
            listOf(middlePlaceable).takeIf { !middleBeside },
            listOf(endPlaceable).takeIf { !endBeside },
        )
        val height = lines.sumOf { it.height() } + LINE_GAP.roundToPx() * (lines.size - 1)
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var top = 0
            for (items in lines) {
                for (item in items) {
                    val left = when {
                        items !== first || item === startPlaceable -> 0
                        item === middlePlaceable -> startPlaceable.width + space
                        item === endPlaceable -> line - item.width
                        else -> width - item.width
                    }
                    item.placeRelative(left, top + centred(item.height, items.height()))
                }
                top += items.height() + LINE_GAP.roundToPx()
            }
        }
    }
}

/**
 * The width on offer; where nothing limits it, as when a parent asks how large its content would like to be, what [items]
 * need on one line.
 * 可用的宽度；没有限制时（比如父布局在问内容想要多大），取 [items] 排成一行所需的宽度。
 */
fun Constraints.widthFor(vararg items: IntrinsicMeasurable, gaps: Int): Int =
    if (hasBoundedWidth) maxWidth else items.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + gaps

/**
 * Measured in at most [width], and never offered more than it would like: when a parent only asks for a height, an item
 * says it is as wide as the offer.
 * 在最多 [width] 宽里测量，而且给的宽度不超过它想要的：父布局只问高度时，子项会说自己和所给的宽度一样宽。
 */
private fun Measurable.measureUpTo(width: Int): Placeable = measure(Constraints(maxWidth = minOf(width, maxIntrinsicWidth(Constraints.Infinity))))

/** One measurable per slot, whatever is in it. / 每个插槽不论放了什么，都只有一个可测量的节点。 */
@Composable
private fun Slot(content: @Composable () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) { content() }

private fun List<Placeable>.height(): Int = maxOf { it.height }

private fun centred(item: Int, line: Int): Int = Alignment.CenterVertically.align(item, line)

private val LINE_GAP = 2.dp
