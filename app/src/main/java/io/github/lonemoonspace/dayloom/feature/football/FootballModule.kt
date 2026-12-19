package io.github.lonemoonspace.dayloom.feature.football

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.i18n.uiText
import io.github.lonemoonspace.dayloom.core.module.CardPlacement
import io.github.lonemoonspace.dayloom.core.module.ConfigState
import io.github.lonemoonspace.dayloom.core.module.FeatureModule
import io.github.lonemoonspace.dayloom.core.module.HomeCard
import io.github.lonemoonspace.dayloom.core.module.ModuleContext
import io.github.lonemoonspace.dayloom.core.module.ModuleInstance
import io.github.lonemoonspace.dayloom.core.module.ModuleTab
import io.github.lonemoonspace.dayloom.core.module.SettingsSection
import io.github.lonemoonspace.dayloom.core.notify.BriefContributor
import io.github.lonemoonspace.dayloom.core.notify.ChannelSpec
import io.github.lonemoonspace.dayloom.core.refresh.Trigger
import io.github.lonemoonspace.dayloom.core.secret.SecretState
import io.github.lonemoonspace.dayloom.core.time.minuteTicks
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.plusBars
import io.github.lonemoonspace.dayloom.core.ui.rememberMinuteTick
import io.github.lonemoonspace.dayloom.core.ui.updatedAgo
import io.github.lonemoonspace.dayloom.feature.football.data.FootballDataApi
import io.github.lonemoonspace.dayloom.feature.football.data.MatchesSource
import io.github.lonemoonspace.dayloom.feature.football.data.ScorersSource
import io.github.lonemoonspace.dayloom.feature.football.data.StandingsParams
import io.github.lonemoonspace.dayloom.feature.football.data.StandingsSource
import io.github.lonemoonspace.dayloom.feature.football.domain.FootballBrief
import io.github.lonemoonspace.dayloom.feature.football.domain.FootballNotifyTarget
import io.github.lonemoonspace.dayloom.feature.football.domain.FootballPolicy
import io.github.lonemoonspace.dayloom.feature.football.domain.KickoffRule
import io.github.lonemoonspace.dayloom.feature.football.domain.Match
import io.github.lonemoonspace.dayloom.feature.football.domain.ResultRule
import io.github.lonemoonspace.dayloom.feature.football.domain.ScorersSet
import io.github.lonemoonspace.dayloom.feature.football.domain.StandingsSet
import io.github.lonemoonspace.dayloom.feature.football.domain.TeamMatches
import io.github.lonemoonspace.dayloom.feature.football.domain.TeamRef
import io.github.lonemoonspace.dayloom.feature.football.ui.Crest
import io.github.lonemoonspace.dayloom.feature.football.ui.CrestLoader
import io.github.lonemoonspace.dayloom.feature.football.ui.FootballSettingsSection
import io.github.lonemoonspace.dayloom.feature.football.ui.FootballTab
import io.github.lonemoonspace.dayloom.feature.football.ui.FootballTabData
import io.github.lonemoonspace.dayloom.feature.football.ui.Hint
import io.github.lonemoonspace.dayloom.feature.football.ui.Scoreboard
import io.github.lonemoonspace.dayloom.feature.football.ui.competitionLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/**
 * The followed team from football-data.org with the user's own key: its own tab with fixtures, results and the table, a
 * home card around match time, and opt-in kick-off and final-score notifications. Off by default because it needs a key.
 * 用用户自己的 Key 从 football-data.org 获取关注球队的数据：自己的标签页（赛程、赛果、积分榜）、比赛前后的首页卡片，以及需要
 * 主动打开的开赛与终场通知。需要 Key，所以默认关闭。
 */
object FootballModule : FeatureModule {
    override val id = "football"
    override val title = R.string.football_title
    override val summary = R.string.football_summary
    override val icon = R.drawable.ic_football
    override val defaultEnabled = false
    override val notificationIds = 3_000..3_999

    override fun create(ctx: ModuleContext): ModuleInstance = FootballInstance(ctx)
}

@Serializable
data class FootballSettings(
    /** Reserved for migrations after v1.0.0. / 预留给 v1.0.0 之后的迁移。 */
    val version: Int = 1,
    /** Competition code the team was picked from, also the table shown. / 挑选球队时所在的赛事代码，也是显示的积分表。 */
    val competition: String = "",
    val team: TeamRef = TeamRef(),
    /** Opt-in, off by default like every notification (design §7.4). / 选择加入，与所有通知一样默认关闭（设计文档 §7.4）。 */
    val notifyKickoff: Boolean = false,
    val notifyResult: Boolean = false,
)

private class FootballInstance(private val ctx: ModuleContext) : ModuleInstance {
    private val store = ctx.settings(FootballSettings.serializer(), FootballSettings())
    private val key = ctx.secret("football_data")
    private val api = FootballDataApi(ctx.http)
    private val crests = CrestLoader(ctx.http)
    private val channel = ChannelSpec("matches", R.string.football_channel, R.string.football_channel_description)

    private val matches = MatchesSource(
        id = ctx.sourceId("matches"),
        store = ctx.snapshots(ctx.sourceId("matches"), TeamMatches.serializer()),
        clock = ctx.clock,
        teamId = store.flow.map { it.team.id }.distinctUntilChanged(),
        secret = key.observe(),
        apiKey = key::usable,
        api = api,
    )

    private val standings = StandingsSource(
        id = ctx.sourceId("standings"),
        store = ctx.snapshots(ctx.sourceId("standings"), StandingsSet.serializer()),
        clock = ctx.clock,
        params = store.flow.map { StandingsParams(it.team.id, it.competition) }.distinctUntilChanged(),
        secret = key.observe(),
        apiKey = key::usable,
        api = api,
    )

    /**
     * The matches of the team in the settings; a snapshot of the previous team (until the new one is fetched) is ignored.
     * 设置里那支球队的比赛；换队后新数据到来之前，旧球队的快照一律忽略。
     */
    private val teamMatches: Flow<List<Match>?> = combine(matches.observe(), store.flow) { snapshot, s ->
        snapshot?.value?.takeIf { it.teamId == s.team.id }?.matches
    }

    private suspend fun currentTeamMatches(): List<Match>? =
        matches.current()?.value?.takeIf { it.teamId == store.get().team.id }?.matches


    private val scorers = ScorersSource(
        id = ctx.sourceId("scorers"),
        store = ctx.snapshots(ctx.sourceId("scorers"), ScorersSet.serializer()),
        clock = ctx.clock,
        params = store.flow.map { StandingsParams(it.team.id, it.competition) }.distinctUntilChanged(),
        tableCodes = standings.observe().map { it?.value?.codes.orEmpty() }.distinctUntilChanged(),
        secret = key.observe(),
        apiKey = key::usable,
        api = api,
    )

    override val sources = listOf(matches, standings, scorers)

    override val configured: Flow<ConfigState> = combine(store.flow, key.observe()) { s, secret ->
        when {
            secret.display.isBlank() -> ConfigState.NeedsSetup(uiText(R.string.football_setup_key))
            s.team.id <= 0 -> ConfigState.NeedsSetup(uiText(R.string.football_setup_team))
            else -> ConfigState.Ready
        }
    }

    /** The followed team, named as elsewhere in the app. / 关注的球队，名称写法与 App 其他地方一致。 */
    override val settingsStatus: Flow<UiText?> = store.flow.map { s ->
        s.team.takeIf { it.id > 0 }?.let { UiText.Raw(it.label) }
    }

    /** Around match time only; at other times the card takes no space. / 只在比赛前后出现；其余时间卡片不占位置。 */
    override val homeCards = listOf(
        HomeCard(
            key = "match",
            title = R.string.football_title,
            defaultOrder = 250,
            // A live match moves above the user's order while it lasts; with no match to show the card is left out.
            // 比赛进行期间卡片排到最前；没有比赛可显示时卡片不出现。
            placement = combine(teamMatches, ctx.clock.minuteTicks()) { list, now ->
                val matches = list.orEmpty()
                when {
                    matches.any { FootballPolicy.isLiveNow(it, now.toInstant()) } -> CardPlacement.TOP
                    FootballPolicy.homeMatch(matches, now.toInstant()) == null -> CardPlacement.HIDDEN
                    else -> CardPlacement.NORMAL
                }
            }.distinctUntilChanged(),
        ) { HomeMatchCard() },
    )

    override val tab = ModuleTab(label = R.string.football_title, icon = R.drawable.ic_football, iconContent = { tint -> TabIcon(tint) }) { Tab() }

    override val settings = SettingsSection {
        val saved by store.flow.collectAsStateWithLifecycle(initialValue = FootballSettings())
        val secret by key.observe().collectAsStateWithLifecycle(initialValue = SecretState.EMPTY)
        FootballSettingsSection(
            saved = saved,
            secret = secret,
            channelId = ctx.channelId(channel.name),
            crests = crests,
            loadTeams = { code -> api.teams(key.usable(), code) },
            saveKey = { plain -> ctx.appScope.launch { key.put(plain) } },
        ) { transform -> ctx.appScope.launch { store.update(transform) } }
    }

    override val brief = BriefContributor { now ->
        val snapshot = matches.current()?.takeUnless { matches.isStale(it, now.toInstant()) } ?: return@BriefContributor null
        if (snapshot.value.teamId != store.get().team.id) return@BriefContributor null
        FootballBrief.line(snapshot.value.matches, now)
    }

    override val notificationChannels = listOf(channel)

    private val target get() = FootballNotifyTarget(ctx.channelId(channel.name), ctx.deepLink) { id -> ctx.notificationId(FootballPolicy.notificationSlot(id)) }

    override val notificationRules = listOf(
        KickoffRule(
            enabled = { store.get().notifyKickoff },
            matches = { currentTeamMatches() },
            target = target,
        ),
        ResultRule(
            enabled = { store.get().notifyResult },
            refreshed = { report -> report.succeeded(matches.id) },
            matches = { currentTeamMatches() },
            teamId = { store.get().team.id },
            target = target,
        ),
    )

    @Composable
    private fun HomeMatchCard() {
        val snapshot by matches.observe().collectAsStateWithLifecycle(initialValue = null)
        val settings by store.flow.collectAsStateWithLifecycle(initialValue = null)
        val now = rememberMinuteTick()
        val match = snapshot?.value?.matches?.let { FootballPolicy.homeMatch(it, now.toInstant()) } ?: return
        if (settings?.team?.id != snapshot?.value?.teamId) return
        InfoCard(
            title = stringResource(R.string.football_title),
            icon = R.drawable.ic_football,
            subtitle = competitionLabel(match.competitionCode, match.competition),
            meta = snapshot?.let { updatedAgo(it.fetchedAt, now) },
            stale = snapshot?.let { matches.isStale(it, now.toInstant()) } == true,
        ) {
            Scoreboard(match, now, crests)
        }
    }

    /**
     * The tab: fixtures, the table and the top scorers. While it is open and the app is in the foreground the due sources are
     * refreshed every minute, which during a match means a live score.
     * 标签页：赛程、积分榜与射手榜。页面打开且 App 在前台时，每分钟刷新到期的来源，比赛进行中即为实时比分。
     */
    @Composable
    private fun Tab() {
        val settings by store.flow.collectAsStateWithLifecycle(initialValue = null)
        val matchSnapshot by matches.observe().collectAsStateWithLifecycle(initialValue = null)
        val tableSnapshot by standings.observe().collectAsStateWithLifecycle(initialValue = null)
        val scorersSnapshot by scorers.observe().collectAsStateWithLifecycle(initialValue = null)
        val status by ctx.coordinator.status.collectAsStateWithLifecycle()
        val now = rememberMinuteTick()
        // The tab stays composed while the app is in the background, so polling stops with the app, as on Home; coming back
        // starts with an ordinary refresh, as opening the tab does.
        // App 切到后台后标签页仍在组合树里，所以轮询随 App 停止，与首页一致；回到前台时像打开标签页一样先做一次普通刷新。
        val scope = rememberCoroutineScope()
        LifecycleStartEffect(ctx.coordinator) {
            val polling = scope.launch {
                var trigger = Trigger.AUTO
                while (true) {
                    try {
                        ctx.coordinator.refreshDue(setOf(matches.id, standings.id, scorers.id), trigger, daytime = false, throttleFailures = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Errors are in the coordinator's status and shown in the tab. / 错误记录在协调器状态里，标签页里会显示。
                    }
                    trigger = Trigger.LIVE_POLL
                    delay(POLL_MS)
                }
            }
            onStopOrDispose { polling.cancel() }
        }
        val s = settings ?: return
        if (s.team.id <= 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp).plusBars(top = true),
            ) {
                item { InfoCard(title = stringResource(R.string.football_title), icon = R.drawable.ic_football) { Hint(stringResource(R.string.football_tab_setup)) } }
            }
            return
        }
        // Both snapshots only match the current team and competitions, so a previous team's tables never show.
        // 两份快照只在球队与赛事都对得上时才匹配，所以不会显示上一支球队的表。
        val table = tableSnapshot
        val top = scorersSnapshot
        FootballTab(
            data = FootballTabData(
                teamId = s.team.id,
                league = s.competition,
                matches = matchSnapshot?.value?.takeIf { it.teamId == s.team.id }?.matches,
                matchesError = status[matches.id]?.lastError,
                matchesStale = matchSnapshot?.let { matches.isStale(it, now.toInstant()) } == true,
                standings = table?.value,
                standingsFetchedAt = table?.fetchedAt,
                standingsError = status[standings.id]?.lastError,
                standingsStale = table?.let { standings.isStale(it, now.toInstant()) } == true,
                scorers = top?.value,
                scorersFetchedAt = top?.fetchedAt,
                scorersError = status[scorers.id]?.lastError,
                scorersStale = top?.let { scorers.isStale(it, now.toInstant()) } == true,
                tableMaxAge = standings.maxAge,
            ),
            now = now,
            crests = crests,
        )
    }

    /**
     * The tab icon is the followed team's crest; the football icon stands in until it loads or while no team is chosen.
     * 标签图标是关注球队的队徽；没选球队或队徽还没加载出来时，用足球图标代替。
     */
    @Composable
    private fun TabIcon(tint: Color) {
        val settings by store.flow.collectAsStateWithLifecycle(initialValue = null)
        val crestUrl = settings?.team?.crest.orEmpty()
        val crest by produceState<ImageBitmap?>(null, crestUrl) {
            value = if (crestUrl.isBlank()) {
                null
            } else {
                try {
                    crests.load(crestUrl)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A missing crest only changes the icon. / 缺队徽只影响图标。
                    null
                }
            }
        }
        val image = crest
        if (image != null) {
            Image(image, contentDescription = null, modifier = Modifier.size(26.dp))
        } else {
            Icon(painterResource(R.drawable.ic_football), contentDescription = null, tint = tint)
        }
    }

    private companion object {
        const val POLL_MS = 60_000L
    }
}
