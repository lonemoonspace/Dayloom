package io.github.lonemoonspace.dayloom.feature.blanket

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.feature.blanket.data.OpenMeteoApi
import java.time.LocalDate
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class OpenMeteoApiTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun api() = OpenMeteoApi(OkHttpClient(), archiveUrl = server.url("/v1/archive"), forecastUrl = server.url("/v1/forecast"))

    private val body = """{"latitude":59.94,"longitude":10.72,"timezone":"Europe/Oslo","daily_units":{"time":"iso8601","temperature_2m_mean":"°C"},
        "daily":{"time":["2026-12-01","2026-12-02","2026-12-03"],"temperature_2m_mean":[-3.4,null,1.2]}}"""

    @Test
    fun `the archive is asked for the range at two decimals, cut at local midnight`() {
        server.enqueue(MockResponse().setBody(body))

        val days = api().archive(59.94321, 10.71555, LocalDate.of(2026, 12, 1)..LocalDate.of(2026, 12, 3))

        val url = server.takeRequest().requestUrl!!
        assertEquals("/v1/archive", url.encodedPath)
        assertEquals("59.94", url.queryParameter("latitude"))
        assertEquals("10.72", url.queryParameter("longitude"))
        assertEquals("2026-12-01", url.queryParameter("start_date"))
        assertEquals("2026-12-03", url.queryParameter("end_date"))
        assertEquals("temperature_2m_mean", url.queryParameter("daily"))
        assertEquals("auto", url.queryParameter("timezone"))
        assertEquals(mapOf(LocalDate.of(2026, 12, 1) to -3.4, LocalDate.of(2026, 12, 2) to null, LocalDate.of(2026, 12, 3) to 1.2), days)
    }

    @Test
    fun `recent days come from the forecast service's past days`() {
        server.enqueue(MockResponse().setBody(body))

        api().recent(59.94, 10.72, pastDays = 5)

        val url = server.takeRequest().requestUrl!!
        assertEquals("/v1/forecast", url.encodedPath)
        assertEquals("5", url.queryParameter("past_days"))
        assertEquals("1", url.queryParameter("forecast_days"))
    }

    @Test
    fun `errors and mismatched lists are errors, not empty days`() {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":true,"reason":"Daily API request limit exceeded."}"""))
        assertThrows(AppError.Http::class.java) { api().recent(59.0, 10.0, 3) }
        server.enqueue(MockResponse().setBody("""{"daily":{"time":["2026-12-01","2026-12-02"],"temperature_2m_mean":[1.0]}}"""))
        assertThrows(AppError.BadData::class.java) { api().recent(59.0, 10.0, 3) }
        server.enqueue(MockResponse().setBody("""{"latitude":59.0}"""))
        assertThrows(AppError.BadData::class.java) { api().recent(59.0, 10.0, 3) }
        server.enqueue(MockResponse().setBody("""{"daily":"""))
        assertThrows(AppError.BadData::class.java) { api().recent(59.0, 10.0, 3) }
    }
}
