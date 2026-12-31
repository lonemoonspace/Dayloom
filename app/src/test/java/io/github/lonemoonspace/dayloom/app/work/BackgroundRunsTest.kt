package io.github.lonemoonspace.dayloom.app.work

import io.github.lonemoonspace.dayloom.core.storage.InMemoryValueStore
import io.github.lonemoonspace.dayloom.core.storage.ValueStore
import io.github.lonemoonspace.dayloom.core.time.FixedClock
import java.io.IOException
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackgroundRunsTest {

    private val start = ZonedDateTime.of(2026, 12, 27, 20, 40, 0, 0, ZoneId.of("Europe/Oslo"))
    private val clock = FixedClock(start)
    private val store = InMemoryValueStore(BackgroundRecord())
    private val runs = BackgroundRuns(store, clock, uptime = { Duration.between(start.minusDays(3), clock.now()) })

    @Test
    fun `notes each round with the time the phone was started`() = runTest {
        runs.add()
        val run = store.get().runs.single()
        assertEquals(start.toInstant().toEpochMilli() to start.minusDays(3).toInstant().toEpochMilli(), run.at to run.upSince)
    }

    @Test
    fun `tells of a night without rounds`() = runTest {
        assertNull(runs.health.first())
        runs.begin()
        runs.add()
        clock.current = start.plusHours(10).plusMinutes(25)
        runs.add()
        val stopped = runs.health.first()!!.stopped!!
        assertEquals(Duration.ofHours(10).plusMinutes(25), stopped.length)
        assertEquals(start.toInstant() to clock.instant(), stopped.from to stopped.to)
    }

    @Test
    fun `a record that cannot be written does not stop the round`() = runTest {
        val errors = mutableListOf<Exception>()
        val full = object : ValueStore<BackgroundRecord> {
            override val flow = store.flow
            override suspend fun update(transform: (BackgroundRecord) -> BackgroundRecord) = throw IOException("no space left")
        }
        BackgroundRuns(full, clock, uptime = { Duration.ZERO }, onError = { errors += it }).add()
        assertEquals("no space left", errors.single().message)
    }
}
