package io.github.lonemoonspace.dayloom.app.work

import io.github.lonemoonspace.dayloom.core.storage.ValueStore
import io.github.lonemoonspace.dayloom.core.time.AppClock
import io.github.lonemoonspace.dayloom.core.time.minuteTicks
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Remembers when the background rounds ran and says how that went ([BackgroundRunsPolicy]). Some phones stop apps to save
 * power without a word, and then an alert that never came is all the user would notice.
 * 记住后台各轮是什么时候跑的，并给出结论（[BackgroundRunsPolicy]）。有些手机为了省电会悄悄停掉 App，用户能察觉的只有「提醒没来」。
 */
class BackgroundRuns(
    private val store: ValueStore<BackgroundRecord>,
    private val clock: AppClock,
    /** Time since the phone was started, sleep included. / 手机开机以来的时间，包括睡眠。 */
    private val uptime: () -> Duration,
    private val onError: (Exception) -> Unit = {},
) {
    val health: Flow<BackgroundHealth?> = combine(store.flow, clock.minuteTicks()) { record, now ->
        BackgroundRunsPolicy.health(record, now.toInstant(), upSince(now.toInstant()))
    }.distinctUntilChanged()

    /** Starts the record; called whenever the app starts, and does nothing once it has begun. / 开始记录；App 每次启动都会调用，开始过就什么都不做。 */
    suspend fun begin() = write { BackgroundRunsPolicy.begin(it, clock.instant()) }

    /** Notes a round that starts now. / 记下现在开始的一轮。 */
    suspend fun add() {
        val now = clock.instant()
        write { BackgroundRunsPolicy.add(it, BackgroundRun(now.toEpochMilli(), upSince(now).toEpochMilli())) }
    }

    private fun upSince(now: Instant): Instant = now.minus(uptime())

    // A full disk must not cost the round itself. / 存储写满时不能连这一轮也不跑了。
    private suspend fun write(transform: (BackgroundRecord) -> BackgroundRecord) {
        try {
            store.update(transform)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
        }
    }
}
