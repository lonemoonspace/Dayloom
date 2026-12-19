package io.github.lonemoonspace.dayloom.core.update

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {

    @Test
    fun `versions compare by number, and a release outranks its pre-releases`() {
        assertTrue(UpdatePolicy.isNewer("0.3.6", "0.3.5"))
        assertTrue(UpdatePolicy.isNewer("v0.3.6", "0.3.5"))
        assertTrue(UpdatePolicy.isNewer("0.3.10", "0.3.9"))
        assertTrue(UpdatePolicy.isNewer("0.4.0", "0.3.99"))
        assertTrue(UpdatePolicy.isNewer("1.0.0", "0.9.9"))
        assertFalse(UpdatePolicy.isNewer("0.3.5", "0.3.5"))
        assertFalse(UpdatePolicy.isNewer("0.3.5", "0.3.6"))
        // A test build is offered the release it leads to, not the other way round. / 测试版会提示升级到对应的正式版，反过来不会。
        assertTrue(UpdatePolicy.isNewer("0.3.6", "0.3.6-rc.1"))
        assertFalse(UpdatePolicy.isNewer("0.3.6-rc.1", "0.3.6"))
        assertTrue(UpdatePolicy.isNewer("0.3.6-rc.10", "0.3.6-rc.9"))
        assertTrue(UpdatePolicy.isNewer("0.3.6-rc.1", "0.3.5"))
        // Anything that is not a version never nags. / 不是版本号的东西永远不提示。
        assertFalse(UpdatePolicy.isNewer("nightly", "0.3.5"))
        assertFalse(UpdatePolicy.isNewer("0.3.6", "dev"))
        assertFalse(UpdatePolicy.isNewer("0.3", "0.2.9"))
        assertNull(UpdatePolicy.version("0.3.6 beta"))
    }

    private val body = """
        - Expiry reminders: "Remind this many days ahead" now means what it says. With 3 days the first reminder comes three
          days before the last day.
        - Build: Kotlin 2.5.0, Compose BOM 2026.12.00.

        - 到期提醒：「提前几天提醒」现在名副其实。设 3 天时，第一条提醒在截止日前三天到（以前剩两天时才到）；设 1 天时也会收到
          「明天到期」。
        - 构建：Kotlin 2.5.0、Compose BOM 2026.12.00。


        SHA256: 3944857c2c1dffba6603926cb7e2b5adddec0735ec31096032806515faa123a6
    """.trimIndent()

    @Test
    fun `release notes come in the reader's language with wrapped lines joined`() {
        assertEquals(
            listOf("Expiry reminders: \"Remind this many days ahead\" now means what it says. With 3 days the first reminder comes three days before the last day."),
            UpdatePolicy.notes(body, chinese = false),
        )
        // Chinese wraps between characters, so no space is added. / 中文在字间折行，所以不加空格。
        assertEquals(
            listOf("到期提醒：「提前几天提醒」现在名副其实。设 3 天时，第一条提醒在截止日前三天到（以前剩两天时才到）；设 1 天时也会收到「明天到期」。"),
            UpdatePolicy.notes(body, chinese = true),
        )
    }

    @Test
    fun `without the reader's half the other half is shown, and nested items stay items`() {
        val english = "- Fixes:\n  - one\n  - two\r\n\r\nSHA256: 00"
        assertEquals(listOf("Fixes:", "one", "two"), UpdatePolicy.notes(english, chinese = true))
        assertEquals(emptyList<String>(), UpdatePolicy.notes("", chinese = false))
        // A label quoted in Chinese does not make an English block Chinese. / 英文里引用一个中文标签，不会让这一段变成中文。
        assertEquals(listOf("The 今天 lines at the top of Home are gone."), UpdatePolicy.notes("- The 今天 lines at the top of Home are gone.", chinese = false))
    }

    private val release = Release(version = "0.3.6", publishedAt = 1_800_000_000_000)

    @Test
    fun `the home card shows a newer version while checks are on, until it is closed`() {
        assertEquals(release, UpdatePolicy.homeCard(release, current = "0.3.5", autoCheck = true, dismissed = ""))
        assertEquals("an older closed version does not hide a newer one", release, UpdatePolicy.homeCard(release, "0.3.5", true, dismissed = "0.3.5"))
        assertNull(UpdatePolicy.homeCard(release, "0.3.5", autoCheck = false, dismissed = ""))
        assertNull(UpdatePolicy.homeCard(release, "0.3.5", autoCheck = true, dismissed = "0.3.6"))
        assertNull(UpdatePolicy.homeCard(release, "0.3.6", autoCheck = true, dismissed = ""))
        assertNull(UpdatePolicy.homeCard(null, "0.3.5", autoCheck = true, dismissed = ""))
    }

    @Test
    fun `the about line prefers a check under way, then a newer version, then a failure`() {
        val snapshot = Snapshot(release, fetchedAt = 42, paramsKey = "latest", schema = 1)
        val error = AppError.Http("GitHub", 503)
        assertEquals(UpdateState.Checking, UpdatePolicy.state(snapshot, refreshing = true, lastError = error, current = "0.3.5"))
        assertEquals(UpdateState.Available(release), UpdatePolicy.state(snapshot, refreshing = false, lastError = error, current = "0.3.5"))
        assertEquals(UpdateState.Failed(error), UpdatePolicy.state(snapshot, refreshing = false, lastError = error, current = "0.3.6"))
        assertEquals(UpdateState.UpToDate(42), UpdatePolicy.state(snapshot, refreshing = false, lastError = null, current = "0.3.6"))
        assertEquals(UpdateState.Unchecked, UpdatePolicy.state(null, refreshing = false, lastError = null, current = "0.3.6"))
    }
}
