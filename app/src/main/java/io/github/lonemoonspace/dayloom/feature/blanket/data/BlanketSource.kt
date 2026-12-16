package io.github.lonemoonspace.dayloom.feature.blanket.data

import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.uiText
import io.github.lonemoonspace.dayloom.core.location.Place
import io.github.lonemoonspace.dayloom.core.refresh.CachedSource
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCadence
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.refresh.SourceInput
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import io.github.lonemoonspace.dayloom.core.storage.SnapshotStore
import io.github.lonemoonspace.dayloom.core.time.AppClock
import io.github.lonemoonspace.dayloom.core.time.minuteTicks
import io.github.lonemoonspace.dayloom.feature.blanket.domain.BlanketPolicy
import io.github.lonemoonspace.dayloom.feature.blanket.domain.YearTemps
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

data class BlanketParams(val lat: Double, val lon: Double, val year: Int)

/**
 * `blanket.year`: the daily mean temperatures at Home for the year the blanket shows. It is only fetched while the card is
 * in season, or once the user has opened the blanket from settings; the rest of the year nothing goes out.
 * `blanket.year`：织毯所显示那一年里家所在位置的日平均气温。只在卡片出现的那几周里取，或者用户从设置里打开过织毯之后取；
 * 一年里其余时候不发任何请求。
 */
class BlanketSource(
    id: SourceId,
    store: SnapshotStore<YearTemps>,
    clock: AppClock,
    home: Flow<Place?>,
    /** True once the user has opened the blanket in this run of the app. / 本次运行里用户打开过织毯后为 true。 */
    opened: Flow<Boolean>,
    private val api: OpenMeteoApi,
) : CachedSource<BlanketParams, YearTemps>(id, store, clock) {

    override val schemaVersion = 1

    /** A day old is still current: a new day adds one thread. / 一天前的也还算新：新的一天只多一根线。 */
    override val maxAge: Duration = Duration.ofHours(36)

    /** Only while a screen shows it; nothing needs it in the background. / 只在页面显示时刷新；后台用不到。 */
    override val cadence = RefreshCadence(interval = Duration.ofHours(6), background = false)

    override val inputs: Flow<SourceInput<BlanketParams>> = combine(
        home,
        clock.minuteTicks().map { it.toLocalDate() }.distinctUntilChanged(),
        opened,
    ) { place, today, wanted -> inputFor(place, today, wanted) }.distinctUntilChanged()

    /**
     * Archive days already stored are kept, so a refresh usually asks the archive for a few days only; the days after it are
     * always asked for again, because their forecast-service values are replaced once the archive has them.
     * 已存好的存档日子保留下来，所以刷新时通常只向存档要几天；存档之后的日子每次都重新要，因为存档有了它们之后要替换掉预报服务的值。
     */
    override suspend fun fetch(params: BlanketParams, now: ZonedDateTime, previous: Snapshot<YearTemps>?): YearTemps {
        val today = now.toLocalDate()
        val kept = previous?.value?.takeIf { it.year == params.year }?.let { it.means.take(it.archivedDays) }.orEmpty()
        val archive = BlanketPolicy.archiveRange(params.year, today, kept.size)
            ?.let { api.archive(params.lat, params.lon, it) }
            .orEmpty()
        val archived = BlanketPolicy.assemble(params.year, today, kept, archive, emptyMap()).archivedDays
        val recent = BlanketPolicy.recentPastDays(params.year, today, archived)
            ?.let { api.recent(params.lat, params.lon, it) }
            .orEmpty()
        return BlanketPolicy.assemble(params.year, today, kept, archive, recent)
    }

    companion object {
        fun inputFor(home: Place?, today: LocalDate, opened: Boolean): SourceInput<BlanketParams> {
            if (home == null) return SourceInput.Missing(uiText(R.string.blanket_setup_home))
            if (!opened && !BlanketPolicy.inSeason(today)) return SourceInput.Missing(uiText(R.string.blanket_off_season))
            val year = BlanketPolicy.yearShown(today)
            val key = OpenMeteoApi.formatCoordinate(home.lat) + "," + OpenMeteoApi.formatCoordinate(home.lon) + "," + year
            return SourceInput.Ready(BlanketParams(home.lat, home.lon, year), key = key)
        }
    }
}
