package io.github.lonemoonspace.dayloom.feature.blanket

import io.github.lonemoonspace.dayloom.core.location.Place
import io.github.lonemoonspace.dayloom.core.network.FakeNetworkStatus
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCoordinator
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.refresh.SourceInput
import io.github.lonemoonspace.dayloom.core.refresh.Trigger
import io.github.lonemoonspace.dayloom.core.storage.InMemorySnapshotStore
import io.github.lonemoonspace.dayloom.core.time.FixedClock
import io.github.lonemoonspace.dayloom.feature.blanket.data.BlanketParams
import io.github.lonemoonspace.dayloom.feature.blanket.data.BlanketSource
import io.github.lonemoonspace.dayloom.feature.blanket.data.OpenMeteoApi
import io.github.lonemoonspace.dayloom.feature.blanket.domain.YearTemps
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BlanketSourceTest {

    private lateinit var server: MockWebServer
    private val home = Place(id = Place.HOME, name = "Somewhere", lat = 60.0, lon = 10.0)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `nothing is fetched outside its weeks unless the blanket was opened`() {
        assertTrue(BlanketSource.inputFor(home, LocalDate.of(2026, 7, 1), opened = false) is SourceInput.Missing)
        assertTrue(BlanketSource.inputFor(null, LocalDate.of(2026, 12, 24), opened = true) is SourceInput.Missing)
        val opened = BlanketSource.inputFor(home, LocalDate.of(2026, 7, 1), opened = true) as SourceInput.Ready
        assertEquals(BlanketParams(60.0, 10.0, 2026), opened.params)
        val january = BlanketSource.inputFor(home, LocalDate.of(2027, 1, 5), opened = false) as SourceInput.Ready
        assertEquals("the finished year, in its own snapshot", "60.00,10.00,2026", january.key)
    }

    private fun daily(from: LocalDate, values: List<Double?>): String {
        val days = values.indices.joinToString(",") { "\"" + from.plusDays(it.toLong()) + "\"" }
        return """{"daily":{"time":[$days],"temperature_2m_mean":[${values.joinToString(",")}]}}"""
    }

    @Test
    fun `a refresh keeps the archive days it has and asks only for the rest`() = runTest {
        val clock = FixedClock(ZonedDateTime.of(2026, 1, 20, 9, 0, 0, 0, ZoneId.of("Europe/Oslo")))
        val store = InMemorySnapshotStore<YearTemps>()
        val api = OpenMeteoApi(OkHttpClient(), archiveUrl = server.url("/v1/archive"), forecastUrl = server.url("/v1/forecast"))
        val source = BlanketSource(SourceId("blanket.year"), store, clock, flowOf(home), flowOf(true), api)
        val coordinator = RefreshCoordinator(FakeNetworkStatus(), clock, backgroundScope, watchInputs = false)
        coordinator.register(listOf(source))
        val jan1 = LocalDate.of(2026, 1, 1)

        // The archive has 1–12 January (the 13th and 14th not yet); the forecast service has 10–20 January.
        // 存档有 1–12 日（13、14 日还没有）；预报服务有 10–20 日。
        server.enqueue(MockResponse().setBody(daily(jan1, List(12) { -(it + 1).toDouble() } + listOf(null, null))))
        server.enqueue(MockResponse().setBody(daily(LocalDate.of(2026, 1, 10), List(11) { 100.0 + it })))
        coordinator.refresh(setOf(source.id), Trigger.USER)

        val archive = server.takeRequest().requestUrl!!
        assertEquals("2026-01-01", archive.queryParameter("start_date"))
        assertEquals("2026-01-14", archive.queryParameter("end_date"))
        assertEquals("from the 13th, the first day the archive lacked", "7", server.takeRequest().requestUrl!!.queryParameter("past_days"))
        val first = store.current!!.value
        assertEquals(19, first.means.size)
        assertEquals(12, first.archivedDays)
        assertEquals(-12.0, first.means[11]!!, 0.0)
        assertEquals("the forecast service only fills what the archive lacks", 103.0, first.means[12]!!, 0.0)

        // Two days later the archive has caught up to the 16th. / 两天后存档补到了 16 日。
        clock.current = clock.current.plusDays(2)
        server.enqueue(MockResponse().setBody(daily(LocalDate.of(2026, 1, 13), listOf(-13.0, -14.0, -15.0, -16.0))))
        server.enqueue(MockResponse().setBody(daily(LocalDate.of(2026, 1, 17), List(6) { 200.0 })))
        coordinator.refresh(setOf(source.id), Trigger.USER)

        val again = server.takeRequest().requestUrl!!
        assertEquals("2026-01-13", again.queryParameter("start_date"))
        assertEquals("2026-01-16", again.queryParameter("end_date"))
        assertEquals("5", server.takeRequest().requestUrl!!.queryParameter("past_days"))
        val second = store.current!!.value
        assertEquals(16, second.archivedDays)
        assertEquals(-16.0, second.means[15]!!, 0.0)
        assertEquals(200.0, second.means[20]!!, 0.0)
        assertEquals(21, second.means.size)
    }
}
