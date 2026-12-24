package io.github.lonemoonspace.dayloom.app.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.lonemoonspace.dayloom.app.ActiveModule
import io.github.lonemoonspace.dayloom.app.ModuleHost
import io.github.lonemoonspace.dayloom.core.module.CardPlacement
import io.github.lonemoonspace.dayloom.core.module.HomeCard
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCoordinator
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.refresh.Trigger
import io.github.lonemoonspace.dayloom.core.routine.RoutinePolicy
import io.github.lonemoonspace.dayloom.core.storage.AppSettings
import io.github.lonemoonspace.dayloom.core.storage.Saves
import io.github.lonemoonspace.dayloom.core.storage.ValueStore
import io.github.lonemoonspace.dayloom.core.time.AppClock
import io.github.lonemoonspace.dayloom.core.update.Release
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * A module's card with its stored key `<moduleId>.<key>`, and the key it had before its module was split out.
 * 模块的一张卡片，带存储键 `<模块id>.<键>`，以及模块拆分前它的键。
 */
class HomeCardEntry(val moduleId: String, val card: HomeCard, val formerKey: String? = null) {
    val key: String = "$moduleId.${card.key}"
}

data class HomeState(
    /** False until the enabled modules are known. / 已开启模块确定之前为 false。 */
    val loaded: Boolean = false,
    /** The cards to show, in display order (pinned cards first). / 要显示的卡片，按显示顺序（置顶的在前）。 */
    val cards: List<HomeCardEntry> = emptyList(),
    /** In the user's order, for edit mode. / 按用户顺序，供编辑模式使用。 */
    val userOrder: List<HomeCardEntry> = emptyList(),
    val refreshing: Boolean = false,
    /** A newer version to offer in a card under the first one. / 在第一张卡片下面提示的新版本。 */
    val update: Release? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val active: StateFlow<List<ActiveModule>?>,
    private val settings: ValueStore<AppSettings>,
    private val coordinator: RefreshCoordinator,
    private val clock: AppClock,
    /** Saves the card order outside this screen; a failure says "Not saved". / 在页面之外保存卡片顺序；失败时显示「没保存成功」。 */
    private val saves: Saves,
    /**
     * Sources Home also keeps current that belong to no module (the update check), checked on the same cadence rules.
     * 首页顺带保持更新、但不属于任何模块的来源（检查更新），按同样的节奏规则检查。
     */
    private val extraDue: suspend () -> Set<SourceId> = { emptySet() },
    updateCard: Flow<Release?> = flowOf(null),
) : ViewModel() {

    private var polling: Job? = null

    private val placedCards: Flow<List<Pair<HomeCardEntry, CardPlacement>>?> = active.flatMapLatest { modules ->
        when {
            modules == null -> flowOf(null)
            else -> {
                val entries = modules.flatMap { a ->
                    a.instance.homeCards.map { card ->
                        val former = a.module.splitFrom?.let { from -> card.formerKey?.let { "$from.$it" } }
                        HomeCardEntry(a.module.id, card, former)
                    }
                }
                if (entries.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(entries.map { e -> e.card.placement.map { e to it } }) { it.toList() }
                }
            }
        }
    }

    private val refreshing: Flow<Boolean> = combine(active, coordinator.status) { modules, status ->
        val ids = modules?.let(ModuleHost::sourceIds).orEmpty()
        ids.any { status[it]?.refreshing == true }
    }

    val state: StateFlow<HomeState> = combine(placedCards, settings.flow, refreshing, updateCard) { placed, s, busy, update ->
        if (placed == null) return@combine HomeState(refreshing = busy)
        val byKey = placed.associate { (entry, _) -> entry.key to entry }
        val hidden = placed.filter { (_, placement) -> placement == CardPlacement.HIDDEN }.mapTo(mutableSetOf()) { (entry, _) -> entry.key }
        val cards = placed.map { (entry, placement) ->
            CardOrderPolicy.Card(entry.key, entry.card.defaultOrder, pinnedToTop = placement == CardPlacement.TOP, formerKey = entry.formerKey)
        }
        HomeState(
            loaded = true,
            // A hidden card still has its place in the order being edited, so reordering never loses it.
            // 隐藏的卡片在编辑顺序时照样在列，重新排序不会把它弄丢。
            cards = CardOrderPolicy.displayOrder(cards, s.cardOrder).filterNot { it in hidden }.map(byKey::getValue),
            userOrder = CardOrderPolicy.userOrder(cards, s.cardOrder).map(byKey::getValue),
            refreshing = busy,
            update = update,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    fun refresh(trigger: Trigger = Trigger.USER) {
        viewModelScope.launch {
            // Like the polling: a pull on a cold start waits for the enabled modules instead of refreshing nothing.
            // 与轮询一样：冷启动时下拉刷新会等已开启的模块确定，而不是什么都不刷。
            val ids = ModuleHost.sourceIds(active.filterNotNull().first())
            try {
                coordinator.refresh(ids, trigger)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Per-source errors are in coordinator.status; this only guards an unexpected failure. / 各来源的错误在 coordinator.status 里；这里只兜意外失败。
            }
        }
    }

    /**
     * While the home screen is visible, refreshes whatever is due by each source's cadence: at once (visibly, so the user
     * sees it happen on return), then silently every minute. In a commute window the departures stay current without the
     * user pulling; outside, most minutes nothing is due and no request goes out.
     * 首页可见期间，按各来源的节奏刷新到期的来源：先立即刷新一次（可见，用户回到 App 时看得到），之后每分钟静默检查一次。
     * 通勤时间窗内发车信息不用手动刷新也保持最新；时间窗外大多数分钟里没有来源到期，不会发请求。
     */
    fun startPolling() {
        if (polling?.isActive == true) return
        polling = viewModelScope.launch {
            var trigger = Trigger.AUTO
            while (true) {
                refreshDue(trigger)
                trigger = Trigger.LIVE_POLL
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    fun stopPolling() {
        polling?.cancel()
        polling = null
    }

    private suspend fun refreshDue(trigger: Trigger) {
        // On a cold start the enabled modules may not be known yet; wait rather than refresh nothing.
        // 冷启动时可能还不知道开启了哪些模块；等一等，而不是什么都不刷。
        val ids = ModuleHost.sourceIds(active.filterNotNull().first())
        try {
            coordinator.refreshDue(ids + extraDue(), trigger, RoutinePolicy.isDaytime(clock.now()), throttleFailures = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // As in refresh(): per-source errors are in coordinator.status. / 与 refresh() 相同：各来源的错误在 coordinator.status 里。
        }
    }

    fun saveOrder(keys: List<String>) {
        saves.launch { settings.update { it.copy(cardOrder = keys) } }
    }

    private companion object {
        const val POLL_INTERVAL_MS = 60_000L
    }
}
