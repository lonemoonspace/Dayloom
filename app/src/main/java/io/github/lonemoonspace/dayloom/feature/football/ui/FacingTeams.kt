package io.github.lonemoonspace.dayloom.feature.football.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.core.ui.largeText
import io.github.lonemoonspace.dayloom.core.ui.widthFor
import io.github.lonemoonspace.dayloom.feature.football.domain.Match
import io.github.lonemoonspace.dayloom.feature.football.domain.TeamRef

/**
 * The two teams of a match facing each other, the crest above the name, with [middle] between them. With large text a name
 * may have no room there without breaking inside a word or running over two lines; then the home team, [middle] and the away
 * team stand one under another, each name beside its crest.
 * 一场比赛的两队相对而立，队徽在队名上方，[middle] 在中间。大字号时队名在那里可能放不下：要么从词中间断开，要么超过两行；这时主队、
 * [middle]、客队改成上下排列，队名放在队徽旁边。
 */
@Composable
internal fun FacingTeams(
    match: Match,
    crests: CrestLoader,
    crestSize: Dp,
    nameGap: Dp,
    /** Crests and [middle] start at the same height instead of sharing one centre line. / 队徽与 [middle] 从同一高度开始，而不是共用一条中线。 */
    fromTop: Boolean,
    /** Where the home side stands in its half; the away side mirrors it. / 主队在自己那一半里的位置；客队与之对称。 */
    home: Alignment.Horizontal,
    name: @Composable (team: TeamRef, align: TextAlign) -> Unit,
    modifier: Modifier = Modifier,
    middle: @Composable () -> Unit,
) {
    val large = largeText()
    val centred = home == Alignment.CenterHorizontally
    val away = if (centred) home else Alignment.End
    Layout(
        contents = listOf(
            { Crest(match.home, crests, size = crestSize) },
            { Box { name(match.home, if (centred) TextAlign.Center else TextAlign.Start) } },
            { Box { middle() } },
            { Crest(match.away, crests, size = crestSize) },
            { Box { name(match.away, if (centred) TextAlign.Center else TextAlign.End) } },
        ),
        modifier = modifier.fillMaxWidth(),
    ) { (homeCrest, homeName, middles, awayCrest, awayName), constraints ->
        val width = constraints.widthFor(homeName.single(), middles.single(), awayName.single(), gaps = 0)
        val centre = middles.single().measure(Constraints(maxWidth = width))
        val room = ((width - centre.width) / 2).coerceAtLeast(0)
        val names = listOf(homeName.single(), awayName.single())
        val stacked = large && names.any {
            val line = it.maxIntrinsicHeight(Constraints.Infinity)
            it.minIntrinsicWidth(Constraints.Infinity) > room || it.maxIntrinsicHeight(room) > line * 2.5f
        }
        val crest = Constraints(maxWidth = width)
        if (stacked) {
            val beside = STACK_CREST_GAP.roundToPx()
            val rows = listOf(homeCrest.single() to names[0], awayCrest.single() to names[1]).map { (image, text) ->
                val icon = image.measure(crest)
                icon to text.measure(Constraints(maxWidth = (width - icon.width - beside).coerceAtLeast(0)))
            }
            val gap = STACK_GAP.roundToPx()
            val heights = rows.map { (icon, text) -> maxOf(icon.height, text.height) }
            layout(width, heights.sum() + centre.height + gap * 2) {
                var top = 0
                rows.forEachIndexed { i, (icon, text) ->
                    val left = (width - icon.width - beside - text.width) / 2
                    icon.placeRelative(left, top + (heights[i] - icon.height) / 2)
                    text.placeRelative(left + icon.width + beside, top + (heights[i] - text.height) / 2)
                    top += heights[i] + gap
                    if (i == 0) {
                        centre.placeRelative((width - centre.width) / 2, top)
                        top += centre.height + gap
                    }
                }
            }
        } else {
            val below = nameGap.roundToPx()
            val sides = listOf(homeCrest.single() to names[0], awayCrest.single() to names[1]).map { (image, text) ->
                image.measure(crest) to text.measure(Constraints(maxWidth = room))
            }
            val tallest = sides.maxOf { (icon, text) -> icon.height + below + text.height }
            val height = maxOf(tallest, centre.height)
            fun top(item: Int) = if (fromTop) 0 else Alignment.CenterVertically.align(item, height)
            layout(width, height) {
                centre.placeRelative(room, top(centre.height))
                sides.forEachIndexed { i, (icon, text) ->
                    val start = if (i == 0) 0 else width - room
                    val side = if (i == 0) home else away
                    // Both sides start where the taller one does, so the crests are level. / 两边都从较高那一边的起点开始，两个队徽才一样高。
                    icon.placeRelative(start + side.align(icon.width, room, layoutDirection), top(tallest))
                    text.placeRelative(start + side.align(text.width, room, layoutDirection), top(tallest) + icon.height + below)
                }
            }
        }
    }
}

private val STACK_GAP = 6.dp
private val STACK_CREST_GAP = 10.dp
