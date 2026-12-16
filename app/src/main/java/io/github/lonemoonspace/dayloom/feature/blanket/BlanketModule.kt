package io.github.lonemoonspace.dayloom.feature.blanket

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.uiText
import io.github.lonemoonspace.dayloom.core.location.Place
import io.github.lonemoonspace.dayloom.core.module.CardPlacement
import io.github.lonemoonspace.dayloom.core.module.ConfigState
import io.github.lonemoonspace.dayloom.core.module.FeatureModule
import io.github.lonemoonspace.dayloom.core.module.HomeCard
import io.github.lonemoonspace.dayloom.core.module.ModuleContext
import io.github.lonemoonspace.dayloom.core.module.ModuleInstance
import io.github.lonemoonspace.dayloom.core.module.SettingsSection
import io.github.lonemoonspace.dayloom.core.refresh.Trigger
import io.github.lonemoonspace.dayloom.core.time.minuteTicks
import io.github.lonemoonspace.dayloom.feature.blanket.data.BlanketSource
import io.github.lonemoonspace.dayloom.feature.blanket.data.OpenMeteoApi
import io.github.lonemoonspace.dayloom.feature.blanket.domain.BlanketPolicy
import io.github.lonemoonspace.dayloom.feature.blanket.domain.YearTemps
import io.github.lonemoonspace.dayloom.feature.blanket.ui.BlanketCard
import io.github.lonemoonspace.dayloom.feature.blanket.ui.BlanketSettingsSection
import io.github.lonemoonspace.dayloom.feature.blanket.ui.BlanketSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The temperature blanket: the year at Home woven one day at a time, each day dyed by its mean temperature. On the home
 * screen from 20 December to 10 January only, under the date; openable from settings the rest of the year. Temperatures
 * come from Open-Meteo (no key); no notifications.
 * 温度织毯：家所在位置的一年按天织成，每天按当天的平均气温染色。只在 12 月 20 日到 1 月 10 日出现在首页、日期下面；其他时候
 * 可以从设置里打开。气温来自 Open-Meteo（无需 Key）；没有通知。
 */
object BlanketModule : FeatureModule {
    override val id = "blanket"
    override val title = R.string.blanket_title
    override val summary = R.string.blanket_summary
    override val icon = R.drawable.ic_blanket
    override val defaultEnabled = true

    override fun create(ctx: ModuleContext): ModuleInstance = BlanketInstance(ctx)
}

private class BlanketInstance(private val ctx: ModuleContext) : ModuleInstance {
    private val home: Flow<Place?> = ctx.places.observe(Place.HOME)

    /**
     * Set once the blanket is opened, so it is fetched outside its weeks too; it lasts until the app is closed.
     * 打开过织毯后置位，于是在首页显示期以外也会去取数据；一直保持到 App 关闭。
     */
    private val opened = MutableStateFlow(false)

    /** `blanket.year`. */
    private val source = BlanketSource(
        id = ctx.sourceId("year"),
        store = ctx.snapshots(ctx.sourceId("year"), YearTemps.serializer()),
        clock = ctx.clock,
        home = home,
        opened = opened,
        api = OpenMeteoApi(ctx.http),
    )

    override val sources = listOf(source)

    override val configured: Flow<ConfigState> = home.map {
        if (it == null) ConfigState.NeedsSetup(uiText(R.string.blanket_setup_home)) else ConfigState.Ready
    }

    override val homeCards = listOf(
        HomeCard(
            key = "year",
            title = R.string.blanket_title,
            // Right under the date card, which is where the turn of the year is. / 紧跟在日期卡片下面，那里就是年末岁初所在。
            defaultOrder = 50,
            placement = ctx.clock.minuteTicks()
                .map { if (BlanketPolicy.inSeason(it.toLocalDate())) CardPlacement.NORMAL else CardPlacement.HIDDEN }
                .distinctUntilChanged(),
        ) { Card() },
    )

    override val settings = SettingsSection {
        var showing by rememberSaveable { mutableStateOf(false) }
        BlanketSettingsSection(onOpen = { showing = true })
        if (showing) Sheet { showing = false }
    }

    @Composable
    private fun Card() {
        val snapshot by source.observe().collectAsStateWithLifecycle(initialValue = null)
        val status by ctx.coordinator.status.collectAsStateWithLifecycle()
        var showing by rememberSaveable { mutableStateOf(false) }
        BlanketCard(snapshot, status[source.id]?.lastError, source::isStale, onOpen = { showing = true })
        if (showing) Sheet { showing = false }
    }

    @Composable
    private fun Sheet(onDismiss: () -> Unit) {
        val snapshot by source.observe().collectAsStateWithLifecycle(initialValue = null)
        val status by ctx.coordinator.status.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) {
            opened.value = true
            // Also when the module is off and only its settings are open, where nothing else refreshes it.
            // 模块关闭、只打开了它的设置时也要刷新，那里没有别的地方会刷新它。
            try {
                ctx.coordinator.refreshDue(setOf(source.id), Trigger.AUTO, daytime = false, throttleFailures = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The error is in coordinator.status. / 错误在 coordinator.status 里。
            }
        }
        BlanketSheet(snapshot, status[source.id]?.lastError, stringResource(R.string.place_home), onDismiss)
    }
}
