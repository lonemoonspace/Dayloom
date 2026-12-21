package io.github.lonemoonspace.dayloom.app.update

import io.github.lonemoonspace.dayloom.core.refresh.RefreshCoordinator
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.refresh.Trigger
import io.github.lonemoonspace.dayloom.core.storage.AppSettings
import io.github.lonemoonspace.dayloom.core.storage.Saves
import io.github.lonemoonspace.dayloom.core.storage.ValueStore
import io.github.lonemoonspace.dayloom.core.time.AppClock
import io.github.lonemoonspace.dayloom.core.update.Release
import io.github.lonemoonspace.dayloom.core.update.UpdatePolicy
import io.github.lonemoonspace.dayloom.core.update.UpdateSource
import io.github.lonemoonspace.dayloom.core.update.UpdateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The app's side of the update check: what Home, the settings list and the About page show, and what the user can do.
 * Actions run in the process scope, so leaving the screen right after a tap does not drop them.
 * 检查更新在 App 这一侧的部分：首页、设置列表与「关于」页显示什么，以及用户能做什么。操作在进程作用域里运行，
 * 点完马上离开页面也不会丢。
 */
class Updates(
    private val source: UpdateSource,
    private val coordinator: RefreshCoordinator,
    private val settings: ValueStore<AppSettings>,
    private val scope: CoroutineScope,
    /** The two settings the user changes here; a failure says "Not saved". / 用户在这里改的两个设置；失败时显示「没保存成功」。 */
    private val saves: Saves,
    private val clock: AppClock,
    val currentVersion: String,
    private val onError: (Throwable) -> Unit = {},
) {
    /** The About page's line. / 「关于」页上的那一行。 */
    val state: Flow<UpdateState> = combine(source.observe(), coordinator.status.map { it[source.id] }.distinctUntilChanged()) { snapshot, status ->
        UpdatePolicy.state(snapshot, status?.refreshing == true, status?.lastError, currentVersion)
    }.distinctUntilChanged()

    val autoCheck: Flow<Boolean> = settings.flow.map { it.updateCheck }.distinctUntilChanged()

    /** A newer release, for the settings list. / 更新的版本，给设置列表用。 */
    val available: Flow<Release?> =
        source.observe().map { snapshot -> snapshot?.value?.takeIf { UpdatePolicy.isNewer(it.version, currentVersion) } }.distinctUntilChanged()

    /** The release for the Home card. / 首页卡片要显示的版本。 */
    val homeCard: Flow<Release?> = combine(source.observe(), settings.flow) { snapshot, s ->
        UpdatePolicy.homeCard(snapshot?.value, currentVersion, s.updateCheck, s.updateDismissed)
    }.distinctUntilChanged()

    /**
     * Added to Home's due check while automatic checks are on and a day has passed since the last request; the source's
     * daily cadence then skips it after a success, so it is one request a day either way.
     * 自动检查开着、且距上次请求满一天时，加进首页的到期检查；成功之后来源一天一次的节奏也会跳过它，所以无论如何每天只发一次请求。
     */
    suspend fun dueIds(): Set<SourceId> {
        val s = settings.get()
        return if (s.updateCheck && UpdatePolicy.autoCheckDue(s.updateRequestedAt, clock.instant())) setOf(source.id) else emptySet()
    }

    /** The user asked, so it goes out even when the device looks offline. / 用户主动要查，所以看起来离线时也照样发。 */
    fun checkNow() = launchAction { coordinator.refresh(setOf(source.id), Trigger.USER) }

    fun setAutoCheck(on: Boolean) {
        saves.launch { settings.update { it.copy(updateCheck = on) } }
    }

    /** Closes the Home card for [version]; a later version brings it back. / 关掉 [version] 的首页卡片；之后的新版本会再出现。 */
    fun dismiss(version: String) {
        saves.launch { settings.update { it.copy(updateDismissed = version) } }
    }

    private fun launchAction(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed check shows in the coordinator's status, so the log is enough here. / 检查失败会显示在协调器状态里，这里记日志就够了。
                onError(e)
            }
        }
    }
}
