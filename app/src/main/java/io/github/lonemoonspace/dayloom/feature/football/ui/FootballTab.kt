package io.github.lonemoonspace.dayloom.feature.football.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.ui.EndRow
import io.github.lonemoonspace.dayloom.core.ui.ErrorLine
import io.github.lonemoonspace.dayloom.core.ui.FittingRow
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.LocalBarInsets
import io.github.lonemoonspace.dayloom.core.ui.Segments
import io.github.lonemoonspace.dayloom.core.ui.SkeletonLines
import io.github.lonemoonspace.dayloom.core.ui.StatusChip
import io.github.lonemoonspace.dayloom.core.ui.fits
import io.github.lonemoonspace.dayloom.core.ui.keepUnits
import io.github.lonemoonspace.dayloom.core.ui.largeText
import io.github.lonemoonspace.dayloom.core.ui.linesOrAll
import io.github.lonemoonspace.dayloom.core.ui.momentText
import io.github.lonemoonspace.dayloom.core.ui.plusBars
import io.github.lonemoonspace.dayloom.core.ui.theme.CARD_BORDER_WIDTH
import io.github.lonemoonspace.dayloom.core.ui.theme.appSurfaces
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors
import io.github.lonemoonspace.dayloom.core.ui.wholeWords
import io.github.lonemoonspace.dayloom.feature.football.domain.FootballPolicy
import io.github.lonemoonspace.dayloom.feature.football.domain.Match
import io.github.lonemoonspace.dayloom.feature.football.domain.Outcome
import io.github.lonemoonspace.dayloom.feature.football.domain.ScorersSet
import io.github.lonemoonspace.dayloom.feature.football.domain.Standings
import io.github.lonemoonspace.dayloom.feature.football.domain.StandingsSet
import io.github.lonemoonspace.dayloom.feature.football.domain.TableGroup
import io.github.lonemoonspace.dayloom.feature.football.domain.TeamRef
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/** What the football tab shows, kept per source so each part loads and fails on its own. / 足球标签页的数据，按来源分开，各部分各自加载、各自出错。 */
internal class FootballTabData(
    val teamId: Int,
    /** Competition the team was picked from: the default of the competition chips. / 挑选球队时所在的赛事，也是赛事小标签的默认项。 */
    val league: String,
    val matches: List<Match>?,
    val matchesError: AppError?,
    val matchesStale: Boolean,
    val standings: StandingsSet?,
    val standingsFetchedAt: Long?,
    val standingsError: AppError?,
    val standingsStale: Boolean,
    val scorers: ScorersSet?,
    val scorersFetchedAt: Long?,
    val scorersError: AppError?,
    val scorersStale: Boolean,
    /** Older than this, a single table is marked as cached too. / 单张表超过这个时长也标注「缓存」。 */
    val tableMaxAge: Duration,
)

private enum class FootballSection(val label: Int) {
    FIXTURES(R.string.football_section_fixtures),
    TABLE(R.string.football_table),
    SCORERS(R.string.football_section_scorers),
}

/**
 * The football tab, laid out like the original app: a switch between fixtures, the table and the top scorers. The team is
 * not named at the top: the user picked it, and its matches and rows are highlighted.
 * 足球标签页，沿用原 App 的布局：在赛程、积分榜与射手榜之间切换。顶部不写队名：球队是用户自己选的，它的比赛与所在行都会高亮。
 */
@Composable
internal fun FootballTab(data: FootballTabData, now: ZonedDateTime, crests: CrestLoader) {
    var section by rememberSaveable { mutableStateOf(FootballSection.FIXTURES) }
    // One choice for both the table and the scorers, starting on the league. / 积分榜与射手榜共用一个选择，从联赛开始。
    var chosen by rememberSaveable(data.league) { mutableStateOf(data.league) }
    val codes = data.standings?.codes.orEmpty()
    val competition = chosen.takeIf { it in codes } ?: data.league.takeIf { it in codes } ?: codes.firstOrNull() ?: data.league
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(start = 12.dp, end = 12.dp, top = LocalBarInsets.current.calculateTopPadding() + 8.dp, bottom = 4.dp)) {
            Segments(labels = FootballSection.entries.map { stringResource(it.label) }, selected = section.ordinal) { section = FootballSection.entries[it] }
        }
        // Fixtures stay one list across competitions; each card already names its competition.
        // 赛程不按赛事拆开；每张卡片上本来就写着赛事。
        if (section != FootballSection.FIXTURES && codes.size > 1) {
            val chips = @Composable {
                data.standings?.tables.orEmpty().forEach { t ->
                    FilterChip(
                        selected = t.competitionCode == competition,
                        onClick = { chosen = t.competitionCode },
                        label = { Text(competitionLabel(t.competitionCode, t.competition), maxLines = linesOrAll()) },
                    )
                }
            }
            val spacing = Arrangement.spacedBy(8.dp)
            if (largeText()) {
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = spacing) { chips() }
            } else {
                // Scrolls sideways when long names do not fit. / 名称太长放不下时可以横向滑动。
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = spacing) { chips() }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth - SIDE_PADDING * 2
            // The tables are measured here, all lines at once, so that they share their columns. / 表格在这里整体测量，各行才能共用同样的列宽。
            val standings = data.standings?.tables?.firstOrNull { section == FootballSection.TABLE && it.competitionCode == competition }
            val group = standings?.groupOf(data.teamId)
            val scorers = data.scorers?.tables?.firstOrNull { section == FootballSection.SCORERS && it.competitionCode == competition }?.takeIf { it.scorers.isNotEmpty() }
            val content = if (group != null) leagueTable(standings.stage, group) else scorers?.let { scorerTable(it) }
            val columns = content?.let { tableColumns(it, width) }
            val stacked = section == FootballSection.FIXTURES && resultsStacked(data.matches.orEmpty(), width)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = SIDE_PADDING, end = SIDE_PADDING, top = 4.dp, bottom = 12.dp).plusBars(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (section) {
                    FootballSection.FIXTURES -> fixtures(data, now, crests, stacked)
                    FootballSection.TABLE -> {
                        data.standingsError?.let { error -> item(key = "error") { ErrorLine(error) } }
                        if (group != null && content != null && columns != null) {
                            tableHeader(standings, group, data, now)
                            tableLines(content, columns, data.teamId, crests)
                            item(key = "attribution") { Attribution() }
                        } else if (data.standingsError == null) {
                            item(key = "empty") { Hint(stringResource(R.string.football_no_table)) }
                        }
                    }
                    FootballSection.SCORERS -> {
                        data.scorersError?.let { error -> item(key = "error") { ErrorLine(error) } }
                        if (scorers != null && content != null && columns != null) {
                            item(key = "header") {
                                LeagueHeader(
                                    competitionLabel(scorers.competitionCode, scorers.competition),
                                    scorers.matchday,
                                    scorers.fetchedAt.takeIf { it > 0 } ?: data.scorersFetchedAt,
                                    data.scorersStale || isOld(scorers.fetchedAt, data.tableMaxAge, now),
                                    now,
                                )
                            }
                            tableLines(content, columns, data.teamId, crests)
                            item(key = "attribution") { Attribution() }
                        } else if (data.scorersError == null) {
                            item(key = "empty") { Hint(stringResource(R.string.football_no_scorers)) }
                        }
                    }
                }
            }
        }
    }
}

/** The group the followed team plays in, else the first one. / 关注的球队所在的小组，没有就取第一个。 */
private fun Standings.groupOf(teamId: Int): TableGroup? =
    (groups.firstOrNull { g -> g.rows.any { it.team.id == teamId } } ?: groups.firstOrNull())?.takeIf { it.rows.isNotEmpty() }

private fun LazyListScope.tableHeader(standings: Standings, group: TableGroup, data: FootballTabData, now: ZonedDateTime) {
    item(key = "header") {
        LeagueHeader(
            competitionLabel(standings.competitionCode, standings.competition),
            standings.matchday,
            standings.fetchedAt.takeIf { it > 0 } ?: data.standingsFetchedAt,
            data.standingsStale || isOld(standings.fetchedAt, data.tableMaxAge, now),
            now,
            stage = if (standings.stage == FootballPolicy.LEAGUE_STAGE) stringResource(R.string.football_stage_league) else null,
        )
    }
    if (group.group.isNotBlank()) {
        item(key = "group") {
            Hint(stringResource(R.string.football_group, group.group.removePrefix("GROUP_").replace('_', ' ')))
        }
    }
}

private fun LazyListScope.fixtures(data: FootballTabData, now: ZonedDateTime, crests: CrestLoader, stacked: Boolean) {
    data.matchesError?.let { error -> item(key = "error") { ErrorLine(error) } }
    if (data.matchesStale) item(key = "stale") { StaleChip() }
    val list = data.matches
    if (list == null) {
        if (data.matchesError == null) item(key = "loading") { InfoCard(title = null) { SkeletonLines() } }
        return
    }
    val upcoming = FootballPolicy.upcoming(list, now.toInstant())
    val recent = FootballPolicy.recent(list)
    item(key = "upcoming-title") { SectionTitle(stringResource(R.string.football_upcoming_header)) }
    if (upcoming.isEmpty()) {
        item(key = "upcoming-none") { Hint(stringResource(R.string.football_no_matches)) }
    } else {
        // The next match, or the one being played, gets the large card. / 下一场（或正在进行的一场）用大卡片。
        item(key = "hero-${upcoming.first().id}") { NextMatchHero(upcoming.first(), data.teamId, now, crests) }
        upcoming.drop(1).forEach { match -> item(key = "next-${match.id}") { FixtureCard(match, data.teamId, now, crests) } }
    }
    item(key = "recent-title") { SectionTitle(stringResource(R.string.football_recent_header)) }
    if (recent.isEmpty()) {
        item(key = "recent-none") { Hint(stringResource(R.string.football_no_results)) }
    } else {
        recent.forEach { match -> item(key = "last-${match.id}") { ResultCard(match, data.teamId, now, crests, stacked) } }
    }
    item(key = "attribution") { Attribution() }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

/** "LaLiga · Matchday 8 · Updated 21:19". / 「西甲 · 第 8 轮 · 更新于 21:19」。 */
@Composable
private fun LeagueHeader(competition: String, matchday: Int?, fetchedAt: Long?, stale: Boolean, now: ZonedDateTime, stage: String? = null) {
    val parts = listOfNotNull(
        competition.takeIf { it.isNotBlank() },
        stage,
        matchday?.let { stringResource(R.string.football_matchday, it) },
        fetchedAt?.let { stringResource(R.string.football_updated_at, momentText(it, now)) },
    )
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
        Text(
            parts.joinToString(" · ").keepUnits(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (stale) {
            Spacer(Modifier.width(8.dp))
            StaleChip()
        }
    }
}

/** Marks data older than its source allows, as cards do elsewhere. / 与其他卡片一样，标出超过来源时效的数据。 */
@Composable
private fun StaleChip() {
    StatusChip(stringResource(R.string.common_cached), MaterialTheme.statusColors.gray)
}

/** A table kept from an earlier round after a failed request can be older than its snapshot. / 请求失败后沿用的旧表可能比整份快照更旧。 */
private fun isOld(fetchedAt: Long, maxAge: Duration, now: ZonedDateTime): Boolean =
    fetchedAt > 0 && Duration.between(Instant.ofEpochMilli(fetchedAt), now.toInstant()) > maxAge

/**
 * The next match (or the one being played) as a large card: both crests facing each other, the kick-off time or the score
 * between them, and the countdown or the status underneath.
 * 下一场（或正在进行的一场）的大卡片：两队队徽相对，中间是开球时间或比分，下面是倒计时或比赛状态。
 */
@Composable
private fun NextMatchHero(match: Match, teamId: Int, now: ZonedDateTime, crests: CrestLoader) {
    val accent = MaterialTheme.colorScheme.primary
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appSurfaces.card, contentColor = MaterialTheme.colorScheme.onSurface),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                competitionLabel(match.competitionCode, match.competition),
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                maxLines = linesOrAll(),
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            // From the top, so the crests stay level when only one of the names takes two lines. / 从顶端对齐，只有一边队名占两行时队徽也一样高。
            FacingTeams(
                match = match,
                crests = crests,
                crestSize = 44.dp,
                nameGap = 6.dp,
                fromTop = true,
                home = Alignment.CenterHorizontally,
                name = { team, align ->
                    val ours = team.id == teamId
                    Text(
                        team.label.wholeWords(),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (ours) FontWeight.Bold else FontWeight.Medium,
                        color = if (ours) accent else MaterialTheme.colorScheme.onSurface,
                        textAlign = align,
                        maxLines = linesOrAll(2),
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 8.dp)) {
                    val started = match.status.isLive || match.status.isFinished
                    if (started && match.homeGoals != null && match.awayGoals != null) {
                        Text("${match.homeGoals} : ${match.awayGoals}", fontSize = 30.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    } else {
                        Text(kickoffTime(match, now), fontSize = 30.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            kickoffDay(match, now),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val countdown = if (match.status.isUpcoming) FootballPolicy.countdown(match.kickoff, now.toInstant()) else null
            if (countdown != null) {
                Text(
                    when {
                        countdown.days > 0 -> stringResource(R.string.football_countdown_days, countdown.days, countdown.hours)
                        countdown.hours > 0 -> stringResource(R.string.football_countdown_hours, countdown.hours, countdown.minutes)
                        else -> stringResource(R.string.football_countdown_minutes, countdown.minutes)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                MatchStatusChip(match, now)
            }
        }
    }
}

/**
 * A coming match: competition, the opponent's crest (the followed team's is the same every time), home and away lines with
 * the followed team in bold, and the kick-off on the right.
 * 一场即将进行的比赛：赛事、对手的队徽（关注球队的队徽每场都一样）、主客两行（关注球队加粗），右边是开球时间。
 */
@Composable
private fun FixtureCard(match: Match, teamId: Int, now: ZonedDateTime, crests: CrestLoader) {
    InfoCard(title = null) {
        Text(
            competitionLabel(match.competitionCode, match.competition),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = linesOrAll(),
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        EndRow(
            gap = 10.dp,
            end = {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${kickoffDay(match, now)} ${kickoffTime(match, now)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = linesOrAll(),
                    )
                    if (match.status.isUpcoming) {
                        Text(stringResource(R.string.football_not_started), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        MatchStatusChip(match, now)
                    }
                }
            },
        ) {
            Crest(FootballPolicy.opponent(match, teamId), crests, size = 28.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                TeamLine(match.home, home = true, ours = match.home.id == teamId)
                TeamLine(match.away, home = false, ours = match.away.id == teamId)
            }
        }
    }
}

@Composable
private fun TeamLine(team: TeamRef, home: Boolean, ours: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(if (home) R.string.football_home_abbr else R.string.football_away_abbr),
            style = MaterialTheme.typography.labelMedium,
            color = if (home) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            team.label.wholeWords(),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (ours) FontWeight.Bold else null,
            maxLines = linesOrAll(),
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Whether the results put the two teams under each other: with large text, once some name has no room beside its score.
 * Decided for all results together, so that the list keeps one shape.
 * 赛果是否把两队上下排列：大字号时，只要有一个队名在比分旁边放不下就这样排。所有赛果一起决定，列表的样子保持一致。
 */
@Composable
private fun resultsStacked(matches: List<Match>, width: Dp): Boolean {
    if (!largeText()) return false
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val name = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
    val score = LocalTextStyle.current.merge(fontSize = RESULT_SCORE, fontWeight = FontWeight.SemiBold)
    val small = MaterialTheme.typography.labelSmall
    return with(LocalDensity.current) {
        FootballPolicy.recent(matches).any { match ->
            val middle = maxOf(
                measurer.measure(scoreText(match), score).size.width,
                penaltiesText(match)?.let { measurer.measure(it, small).size.width } ?: 0,
            )
            val sides = width - RESULT_EDGE - RESULT_START - RESULT_END - RESULT_SCORE_GAP * 2 - (RESULT_CREST + RESULT_CREST_GAP) * 2
            val room = (sides.roundToPx() - middle) / 2
            !measurer.fits(match.home.label, name, room, lines = 2) || !measurer.fits(match.away.label, name, room, lines = 2)
        }
    }
}

@Composable
private fun penaltiesText(match: Match): String? =
    if (match.homePens != null && match.awayPens != null) stringResource(R.string.football_penalties_short, match.homePens, match.awayPens) else null

private fun scoreText(match: Match) = "${goalsText(match.homeGoals)} : ${goalsText(match.awayGoals)}"

private fun goalsText(goals: Int?) = goals?.toString() ?: "–"

/**
 * A finished match on one line, home crest and name, the score, away name and crest; a coloured edge and pill for win, draw
 * or loss from the followed team's side. [stacked] gives each team a line of its own, its goals at the end.
 * 一场已结束的比赛排成一行：主队队徽与队名、比分、客队队名与队徽；左边的色条和胶囊从关注球队角度标出胜、平、负。[stacked] 时每队单独
 * 一行，进球数在行尾。
 */
@Composable
private fun ResultCard(match: Match, teamId: Int, now: ZonedDateTime, crests: CrestLoader, stacked: Boolean) {
    val outcome = FootballPolicy.outcome(match, teamId)
    val edge = when (outcome) {
        Outcome.WIN -> MaterialTheme.statusColors.green
        Outcome.DRAW -> MaterialTheme.statusColors.gray
        Outcome.LOSS -> MaterialTheme.statusColors.red
        null -> Color.Transparent
    }
    val surfaces = MaterialTheme.appSurfaces
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = surfaces.card, contentColor = MaterialTheme.colorScheme.onSurface),
        // Over the weave the fill is see-through; the hairline keeps the edge, as on every card. / 织纹上底色半透明，与其他卡片一样靠细边保留边缘。
        border = surfaces.cardBorder.takeIf { it != Color.Transparent }?.let { BorderStroke(CARD_BORDER_WIDTH, it) },
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(RESULT_EDGE)
                    .fillMaxHeight()
                    .background(edge),
            )
            Column(Modifier.padding(start = RESULT_START, end = RESULT_END, top = 10.dp, bottom = 10.dp)) {
                ResultHead(match, outcome, now)
                Spacer(Modifier.height(6.dp))
                val penalties = penaltiesText(match)
                if (stacked) {
                    listOf(match.home to match.homeGoals, match.away to match.awayGoals).forEach { (team, goals) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Crest(team, crests, size = RESULT_CREST)
                            Spacer(Modifier.width(RESULT_CREST_GAP))
                            ResultTeam(team, ours = team.id == teamId, end = false, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(RESULT_SCORE_GAP))
                            Text(goalsText(goals), fontSize = RESULT_SCORE, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (penalties != null) PenaltiesLine(penalties)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Crest(match.home, crests, size = RESULT_CREST)
                        Spacer(Modifier.width(RESULT_CREST_GAP))
                        ResultTeam(match.home, ours = match.home.id == teamId, end = false, modifier = Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = RESULT_SCORE_GAP)) {
                            Text(scoreText(match), fontSize = RESULT_SCORE, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            if (penalties != null) PenaltiesLine(penalties)
                        }
                        ResultTeam(match.away, ours = match.away.id == teamId, end = true, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(RESULT_CREST_GAP))
                        Crest(match.away, crests, size = RESULT_CREST)
                    }
                }
            }
        }
    }
}

/** Competition, kick-off and the outcome at the right edge. / 赛事、开球时间，以及右边缘的胜负。 */
@Composable
private fun ResultHead(match: Match, outcome: Outcome?, now: ZonedDateTime) {
    val competition = @Composable { modifier: Modifier ->
        Text(
            competitionLabel(match.competitionCode, match.competition),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = linesOrAll(),
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
    val kickoff = @Composable {
        Text(
            "${kickoffDay(match, now)} ${kickoffTime(match, now)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = linesOrAll(),
        )
    }
    val pill = @Composable { if (outcome != null) OutcomePill(outcome) else MatchStatusChip(match, now) }
    if (largeText()) {
        FittingRow(start = { competition(Modifier) }, end = { Box(Modifier.padding(end = 8.dp)) { kickoff() } }, action = pill)
    } else {
        // Here it is the competition that shortens. / 平时放不下时省略的是赛事名称。
        Row(verticalAlignment = Alignment.CenterVertically) {
            competition(Modifier.weight(1f))
            kickoff()
            Spacer(Modifier.width(8.dp))
            pill()
        }
    }
}

@Composable
private fun PenaltiesLine(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ResultTeam(team: TeamRef, ours: Boolean, end: Boolean, modifier: Modifier) {
    Text(
        team.label,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (ours) FontWeight.Bold else null,
        color = if (ours) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        textAlign = if (end) TextAlign.End else TextAlign.Start,
        maxLines = linesOrAll(),
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

private val SIDE_PADDING = 12.dp

private val RESULT_EDGE = 4.dp
private val RESULT_START = 10.dp
private val RESULT_END = 12.dp
private val RESULT_CREST = 24.dp
private val RESULT_CREST_GAP = 6.dp
private val RESULT_SCORE_GAP = 10.dp
private val RESULT_SCORE = 24.sp
