package io.github.lonemoonspace.dayloom.feature.football.ui

// The league table and the scorers: same lines, same columns, different figures.
// 积分榜与射手榜：同样的行、同样的列，只是数字不同。

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.ui.fits
import io.github.lonemoonspace.dayloom.core.ui.largeText
import io.github.lonemoonspace.dayloom.core.ui.linesOrAll
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors
import io.github.lonemoonspace.dayloom.core.ui.withText
import io.github.lonemoonspace.dayloom.feature.football.domain.FootballPolicy
import io.github.lonemoonspace.dayloom.feature.football.domain.Scorers
import io.github.lonemoonspace.dayloom.feature.football.domain.TableGroup
import io.github.lonemoonspace.dayloom.feature.football.domain.TableZone
import io.github.lonemoonspace.dayloom.feature.football.domain.TeamRef

/** A column of figures: its title, and its width at the usual text size. / 一列数字：标题，以及平时字号下的宽度。 */
internal data class FigureColumn(val title: String, val usual: Dp)

/** One line: a team, or a player with the team under the name. / 一行：一支球队；或一名球员，名字下面是所在球队。 */
internal data class TableEntry(
    val rank: String,
    val team: TeamRef,
    val name: String,
    val under: String? = null,
    /** One per [FigureColumn]; the last one is what the table is sorted by. / 与 [FigureColumn] 一一对应；最后一个是排名依据。 */
    val figures: List<String>,
    val zone: TableZone = TableZone.NONE,
)

internal data class TableContent(val nameTitle: String, val columns: List<FigureColumn>, val entries: List<TableEntry>) {
    /**
     * Zone bars only where a position decides the next round; the gap is kept on every line so the columns stay aligned.
     * 只有名次决定下一轮去向的表才有色条；每一行都留出色条的位置，各列保持对齐。
     */
    val zoned: Boolean get() = entries.any { it.zone != TableZone.NONE }
}

@Composable
internal fun leagueTable(stage: String, group: TableGroup) = TableContent(
    nameTitle = stringResource(R.string.football_table_team),
    columns = listOf(
        FigureColumn(stringResource(R.string.football_table_played), 26.dp),
        FigureColumn(stringResource(R.string.football_table_won), 26.dp),
        FigureColumn(stringResource(R.string.football_table_drawn), 26.dp),
        FigureColumn(stringResource(R.string.football_table_lost), 26.dp),
        FigureColumn(stringResource(R.string.football_table_gd), 38.dp),
        FigureColumn(stringResource(R.string.football_table_points), 36.dp),
    ),
    entries = group.rows.map { row ->
        TableEntry(
            rank = row.position.toString(),
            team = row.team,
            name = row.team.label,
            figures = listOf(
                row.played.toString(),
                row.won.toString(),
                row.draw.toString(),
                row.lost.toString(),
                if (row.goalDifference > 0) "+${row.goalDifference}" else row.goalDifference.toString(),
                row.points.toString(),
            ),
            zone = FootballPolicy.zone(stage, row.position),
        )
    },
)

@Composable
internal fun scorerTable(scorers: Scorers): TableContent {
    val ranks = FootballPolicy.scorerRanks(scorers.scorers)
    return TableContent(
        nameTitle = stringResource(R.string.football_scorer_player),
        columns = listOf(
            FigureColumn(stringResource(R.string.football_scorer_played), 40.dp),
            FigureColumn(stringResource(R.string.football_scorer_penalties), 40.dp),
            FigureColumn(stringResource(R.string.football_scorer_goals), 42.dp),
        ),
        entries = scorers.scorers.mapIndexed { i, scorer ->
            TableEntry(
                rank = ranks[i].toString(),
                team = scorer.team,
                name = scorer.player,
                under = scorer.team.label,
                // Unknown counts show a dash: "0" would read as "took no penalties". / 未知的数字显示横线：「0」会被读成「一个点球都没罚」。
                figures = listOf(scorer.playedMatches?.toString() ?: "–", scorer.penalties?.toString() ?: "–", scorer.goals.toString()),
            )
        },
    )
}

/**
 * How wide the columns are. With a [gap], all figures but the last stand under the name, that far apart; without one, they
 * stand beside it.
 * 各列多宽。有 [gap] 时，最后一个以外的数字都放在名称下面，间距就是它；没有时放在名称旁边。
 */
internal class TableColumns(val rank: Dp, val figures: List<Dp>, val gap: Dp? = null)

/**
 * The columns every line of [content] shares in a table [width] wide. At the usual text size their widths are fixed and a
 * long name shortens. With large text each column takes what its widest entry needs; when that leaves no room for some name,
 * every line puts all figures but the last under the name.
 * [content] 的每一行共用的列，表宽 [width]。平时各列定宽，名称太长就省略。大字号时每列取最宽的那项所需的宽度；只要有一个名称因此放不下，
 * 每一行都把最后一个以外的数字放到名称下面。
 */
@Composable
internal fun tableColumns(content: TableContent, width: Dp): TableColumns {
    if (!largeText()) return TableColumns(RANK_WIDTH, content.columns.map { it.usual })
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val title = MaterialTheme.typography.labelMedium
    // Bold is the widest a figure or a name gets. / 加粗时最宽。
    val body = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
    val small = MaterialTheme.typography.labelSmall
    val crest = CREST_SIZE.withText() + CREST_GAP
    return remember(content, width, density, title, body, small) {
        with(density) {
            fun widest(head: String, entries: List<String>) =
                maxOf(measurer.measure(head, title).size.width, entries.distinct().maxOf { measurer.measure(it, body).size.width }).toDp()
            val rank = maxOf(RANK_WIDTH, widest(RANK_TITLE, content.entries.map { it.rank }) + FIGURE_GAP)
            val tight = content.columns.mapIndexed { i, column -> widest(column.title, content.entries.map { it.figures[i] }) }
            val beside = tight.mapIndexed { i, needed -> maxOf(content.columns[i].usual, needed + FIGURE_GAP) }
            val zone = if (content.zoned) ZONE_WIDTH + ZONE_GAP else 0.dp
            val free = width - LINE_PADDING * 2 - zone - rank - crest
            val room = (free - beside.total()).roundToPx()
            if (content.entries.all { measurer.fits(it.name, body, room) && measurer.fits(it.under.orEmpty(), small, room) }) {
                TableColumns(rank, beside)
            } else {
                // Closer together rather than one of them alone on another line; 1 dp is for rounding. / 宁可靠近一点，也不让其中一个单独落到下一行；1 dp 留给取整误差。
                TableColumns(rank, tight, gap = ((free - tight.total()) / (tight.size - 2) - 1.dp).coerceIn(FIGURE_GAP, FIGURE_GAP * 2))
            }
        }
    }
}

private fun List<Dp>.total(): Dp = fold(0.dp) { sum, it -> sum + it }

internal fun LazyListScope.tableLines(content: TableContent, columns: TableColumns, teamId: Int, crests: CrestLoader) {
    item(key = "columns") {
        TableLine(
            columns = columns,
            rank = RANK_TITLE,
            figures = content.columns.map { it.title },
            title = true,
            start = { if (content.zoned) ZoneBar(TableZone.NONE, describe = false) },
            // Under the name, the titles start where the figures do. / 数字放在名称下面时，标题与数字从同一处开始。
            crest = { if (columns.gap != null) Spacer(Modifier.width(CREST_SIZE.withText() + CREST_GAP)) },
        ) {
            Text(content.nameTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = linesOrAll())
        }
    }
    itemsIndexed(content.entries, key = { i, entry -> "line-$i-${entry.team.id}-${entry.name}" }) { _, entry ->
        val ours = entry.team.id == teamId
        TableLine(
            columns = columns,
            rank = entry.rank,
            figures = entry.figures,
            ours = ours,
            start = { if (content.zoned) ZoneBar(entry.zone) },
            crest = {
                Crest(entry.team, crests, size = CREST_SIZE.withText())
                Spacer(Modifier.width(CREST_GAP))
            },
        ) {
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (ours) FontWeight.Bold else null,
                maxLines = linesOrAll(),
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.under != null) {
                Text(
                    entry.under,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = linesOrAll(),
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (content.zoned) item(key = "zones") { ZoneLegend() }
}

/** One line of a table; the followed team's is filled. / 表格的一行；关注球队那一行加底色。 */
@Composable
private fun TableLine(
    columns: TableColumns,
    rank: String,
    figures: List<String>,
    title: Boolean = false,
    ours: Boolean = false,
    start: @Composable () -> Unit,
    crest: @Composable () -> Unit,
    name: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (ours) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, RoundedCornerShape(10.dp))
            .padding(LINE_PADDING),
    ) {
        start()
        Cell(rank, columns.rank, title, bold = ours, TextAlign.Start)
        crest()
        val inner = @Composable { figures.dropLast(1).forEachIndexed { i, text -> Cell(text, columns.figures[i], title, bold = ours) } }
        Column(Modifier.weight(1f)) {
            name()
            if (columns.gap != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(columns.gap)) { inner() }
        }
        if (columns.gap == null) inner()
        Cell(figures.last(), columns.figures.last(), title, bold = true)
    }
}

/** A figure or a column title, in the width every line gives it. / 一个数字或列标题，宽度与其他各行相同。 */
@Composable
private fun Cell(text: String, width: Dp, title: Boolean, bold: Boolean, align: TextAlign = TextAlign.End) {
    Text(
        text,
        style = if (title) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
        color = if (title) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
        fontWeight = if (bold && !title) FontWeight.Bold else null,
        textAlign = align,
        maxLines = 1,
        modifier = Modifier.width(width),
    )
}

/** The coloured edge of a table line; [TableZone.NONE] keeps the space empty. / 表格行左侧的色条；[TableZone.NONE] 只留空位。 */
@Composable
private fun ZoneBar(zone: TableZone, describe: Boolean = true) {
    val color = when (zone) {
        TableZone.QUALIFY -> MaterialTheme.statusColors.green
        TableZone.PLAYOFF -> MaterialTheme.statusColors.amber
        TableZone.NONE -> Color.Transparent
    }
    // Screen readers hear the zone, which the colour alone cannot tell. / 读屏会读出区域，单靠颜色无法传达。
    val label = if (describe) zoneLabel(zone) else null
    Box(
        Modifier
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
            .width(ZONE_WIDTH)
            .height(18.dp.withText())
            .background(color, RoundedCornerShape(2.dp)),
    )
    Spacer(Modifier.width(ZONE_GAP))
}

/** What the two bar colours mean, under the table. / 表格下方说明两种色条的含义。 */
@Composable
private fun ZoneLegend() {
    FlowRow(Modifier.padding(start = 8.dp, top = 2.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf(TableZone.QUALIFY, TableZone.PLAYOFF).forEach { zone ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                ZoneBar(zone, describe = false)
                Text(zoneLabel(zone).orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun zoneLabel(zone: TableZone): String? = when (zone) {
    TableZone.QUALIFY -> stringResource(R.string.football_zone_qualify, FootballPolicy.QUALIFY_PLACES.first, FootballPolicy.QUALIFY_PLACES.last)
    TableZone.PLAYOFF -> stringResource(R.string.football_zone_playoff, FootballPolicy.PLAYOFF_PLACES.first, FootballPolicy.PLAYOFF_PLACES.last)
    TableZone.NONE -> null
}

private const val RANK_TITLE = "#"
private val RANK_WIDTH = 24.dp
private val CREST_SIZE = 20.dp
private val CREST_GAP = 8.dp
private val ZONE_WIDTH = 3.dp
private val ZONE_GAP = 6.dp
private val LINE_PADDING = 8.dp

/** Between two figures with large text, whose columns are only as wide as they need. / 大字号时各列只取所需宽度，两个数字之间的间距。 */
private val FIGURE_GAP = 6.dp
