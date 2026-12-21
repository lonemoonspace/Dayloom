package io.github.lonemoonspace.dayloom.app.update

import io.github.lonemoonspace.dayloom.core.network.FakeNetworkStatus
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCoordinator
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.storage.AppSettings
import io.github.lonemoonspace.dayloom.core.storage.InMemorySnapshotStore
import io.github.lonemoonspace.dayloom.core.storage.InMemoryValueStore
import io.github.lonemoonspace.dayloom.core.storage.Saves
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import io.github.lonemoonspace.dayloom.core.time.FixedClock
import io.github.lonemoonspace.dayloom.core.update.GitHubReleaseApi
import io.github.lonemoonspace.dayloom.core.update.Release
import io.github.lonemoonspace.dayloom.core.update.UpdateSource
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdatesTest {

    private val clock = FixedClock(ZonedDateTime.of(2026, 12, 20, 9, 0, 0, 0, ZoneId.of("Europe/Oslo")))
    private val newer = Release(version = "0.3.6")
    private val settings = InMemoryValueStore(AppSettings())

    /** No request is made here: the API points nowhere. / 这里不发请求：接口地址没有指向任何服务。 */
    private fun TestScope.updates(latest: Release? = null): Updates {
        val snapshot = latest?.let { Snapshot(it, fetchedAt = clock.instant().toEpochMilli(), paramsKey = "latest", schema = 1) }
        val source = UpdateSource(InMemorySnapshotStore(snapshot), clock, GitHubReleaseApi(OkHttpClient(), "http://localhost/".toHttpUrl()))
        val coordinator = RefreshCoordinator(FakeNetworkStatus(), clock, backgroundScope, watchInputs = false)
        coordinator.register(listOf(source))
        return Updates(source, coordinator, settings, backgroundScope, Saves(backgroundScope), clock, currentVersion = "0.3.5")
    }

    @Test
    fun `home asks only while the switch is on and a day has passed since the last request`() = runTest {
        val updates = updates()
        assertEquals(setOf(UpdateSource.ID), updates.dueIds())
        settings.update { it.copy(updateRequestedAt = clock.instant().minus(Duration.ofHours(23)).toEpochMilli()) }
        assertEquals(emptySet<SourceId>(), updates.dueIds())
        settings.update { it.copy(updateRequestedAt = clock.instant().minus(Duration.ofDays(1)).toEpochMilli()) }
        assertEquals(setOf(UpdateSource.ID), updates.dueIds())
        updates.setAutoCheck(false)
        runCurrent()
        assertEquals(emptySet<SourceId>(), updates.dueIds())
    }

    @Test
    fun `the home card follows the switch and the closed version, the settings line only the version`() = runTest {
        val updates = updates(latest = newer)
        assertEquals(newer, updates.homeCard.first())
        updates.dismiss("0.3.6")
        runCurrent()
        assertNull(updates.homeCard.first())
        assertEquals("the About row still names it", newer, updates.available.first())
        settings.update { it.copy(updateDismissed = "", updateCheck = false) }
        assertNull(updates.homeCard.first())
        assertEquals(newer, updates.available.first())
    }
}
