package io.github.lonemoonspace.dayloom.core.update

import io.github.lonemoonspace.dayloom.core.refresh.CachedSource
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCadence
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.refresh.SourceInput
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import io.github.lonemoonspace.dayloom.core.storage.SnapshotStore
import io.github.lonemoonspace.dayloom.core.time.AppClock
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * `app.update`: the newest release on GitHub. It belongs to the app, not to a module, so the app shell registers it. Its
 * cadence is a day and it never runs in the background: Home asks for it while it is visible and automatic checks are on,
 * and the About page asks when the user taps "Check for updates".
 * `app.update`：GitHub 上最新的发布。它属于 App 而不是某个模块，所以由 App 外壳注册。节奏是一天一次，从不在后台运行：
 * 首页可见且开着自动检查时由首页请求，用户在「关于」里点「检查更新」时由「关于」页请求。
 */
class UpdateSource(
    store: SnapshotStore<Release>,
    clock: AppClock,
    private val api: GitHubReleaseApi,
) : CachedSource<Unit, Release>(ID, store, clock) {

    override val schemaVersion = 1

    override val maxAge: Duration = Duration.ofDays(2)

    override val cadence = RefreshCadence(interval = Duration.ofDays(1), background = false)

    override val inputs: Flow<SourceInput<Unit>> = flowOf(SourceInput.Ready(Unit, key = "latest"))

    override suspend fun fetch(params: Unit, now: ZonedDateTime, previous: Snapshot<Release>?): Release = api.latest()

    companion object {
        val ID = SourceId("app.update")
    }
}
