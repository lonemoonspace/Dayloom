package io.github.lonemoonspace.dayloom.core.update

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.network.FakeNetworkStatus
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCoordinator
import io.github.lonemoonspace.dayloom.core.refresh.Trigger
import io.github.lonemoonspace.dayloom.core.storage.InMemorySnapshotStore
import io.github.lonemoonspace.dayloom.core.time.FixedClock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UpdateSourceTest {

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

    private val clock = FixedClock(ZonedDateTime.of(2026, 12, 20, 9, 12, 0, 0, ZoneId.of("Europe/Oslo")))

    /** Trimmed from a real `releases/latest` answer. / 从真实的 `releases/latest` 返回里截取。 */
    private fun latest(tag: String = "v0.3.6", apkUrl: String = "https://github.com/o/r/releases/download/v0.3.6/Dayloom-v0.3.6.apk") = """
        {"tag_name":"$tag","name":"$tag","draft":false,"prerelease":false,
         "html_url":"https://github.com/o/r/releases/tag/$tag","published_at":"2026-12-20T08:00:00Z",
         "body":"- One.\n\n- 一。\n\nSHA256: 00",
         "assets":[{"name":"checksums.txt","size":80,"browser_download_url":"https://github.com/o/r/releases/download/v0.3.6/checksums.txt"},
                   {"name":"Dayloom-v0.3.6.apk","size":5449467,"content_type":"application/vnd.android.package-archive","browser_download_url":"$apkUrl"}]}
    """.trimIndent()

    /** Every request the source reports, as the app would store it. / 来源报告的每一次请求，就像 App 会记下的那样。 */
    private val requests = mutableListOf<Instant>()

    private fun source(store: InMemorySnapshotStore<Release>) =
        UpdateSource(store, clock, GitHubReleaseApi(OkHttpClient(), server.url("/repos/o/r/releases/latest")), onRequest = { requests += it })

    @Test
    fun `the latest release is read with its apk, page and notes`() = runTest {
        val store = InMemorySnapshotStore<Release>()
        val source = source(store)
        val coordinator = RefreshCoordinator(FakeNetworkStatus(), clock, backgroundScope, watchInputs = false)
        coordinator.register(listOf(source))
        server.enqueue(MockResponse().setBody(latest()))

        coordinator.refresh(setOf(source.id), Trigger.USER)

        val request = server.takeRequest()
        assertEquals("/repos/o/r/releases/latest", request.path)
        assertEquals("application/vnd.github+json", request.getHeader("Accept"))
        assertEquals("2022-11-28", request.getHeader("X-GitHub-Api-Version"))
        assertEquals(listOf(clock.current.toInstant()), requests)
        val release = store.current!!.value
        assertEquals("0.3.6", release.version)
        assertEquals(Instant.parse("2026-12-20T08:00:00Z").toEpochMilli(), release.publishedAt)
        assertEquals("https://github.com/o/r/releases/download/v0.3.6/Dayloom-v0.3.6.apk", release.apkUrl)
        assertEquals(5_449_467L, release.apkBytes)
        assertEquals("https://github.com/o/r/releases/tag/v0.3.6", release.pageUrl)
        assertEquals(listOf("一。"), UpdatePolicy.notes(release.notes, chinese = true))
    }

    @Test
    fun `home asks at most once a day`() = runTest {
        val store = InMemorySnapshotStore<Release>()
        val source = source(store)
        val coordinator = RefreshCoordinator(FakeNetworkStatus(), clock, backgroundScope, watchInputs = false)
        coordinator.register(listOf(source))
        server.enqueue(MockResponse().setBody(latest()))
        server.enqueue(MockResponse().setBody(latest(tag = "v0.3.7")))

        coordinator.refreshDue(setOf(source.id), Trigger.AUTO, daytime = true, throttleFailures = true)
        clock.current = clock.current.plusHours(23)
        coordinator.refreshDue(setOf(source.id), Trigger.LIVE_POLL, daytime = true, throttleFailures = true)
        assertEquals(1, server.requestCount)

        clock.current = clock.current.plusHours(1)
        coordinator.refreshDue(setOf(source.id), Trigger.LIVE_POLL, daytime = true, throttleFailures = true)
        assertEquals(2, server.requestCount)
        assertEquals(2, requests.size)
        assertEquals("0.3.7", store.current!!.value.version)
    }

    @Test
    fun `a refused request or a tag that is not a version is a failure, not an update`() = runTest {
        val store = InMemorySnapshotStore<Release>()
        val source = source(store)
        val coordinator = RefreshCoordinator(FakeNetworkStatus(), clock, backgroundScope, watchInputs = false)
        coordinator.register(listOf(source))

        server.enqueue(MockResponse().setResponseCode(403))
        coordinator.refresh(setOf(source.id), Trigger.USER)
        assertEquals(403, (coordinator.status.value[source.id]?.lastError as AppError.Http).code)

        server.enqueue(MockResponse().setBody(latest(tag = "nightly")))
        coordinator.refresh(setOf(source.id), Trigger.USER)
        assertTrue(coordinator.status.value[source.id]?.lastError is AppError.BadData)
        assertEquals(null, store.current)
        // Failed requests count too, so the daily limit holds after a restart. / 失败的请求也算数，重启之后每天一次的限制仍然成立。
        assertEquals(2, requests.size)
    }

    @Test
    fun `an apk link that is not https is left out`() {
        val dto = ReleaseDto(
            tagName = "v0.3.6",
            htmlUrl = "http://example.org/page",
            publishedAt = "yesterday",
            assets = listOf(ReleaseDto.AssetDto(name = "Dayloom.apk", size = 1, url = "http://example.org/Dayloom.apk")),
        )
        val release = GitHubReleaseApi.parse(dto)
        assertEquals("", release.apkUrl)
        assertEquals("", release.pageUrl)
        assertEquals(0L, release.publishedAt)
    }
}
