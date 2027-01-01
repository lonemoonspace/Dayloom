package io.github.lonemoonspace.dayloom.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.app.settings.ModuleSettingsScreen
import io.github.lonemoonspace.dayloom.app.settings.ModuleToggle
import io.github.lonemoonspace.dayloom.core.module.FeatureModule
import io.github.lonemoonspace.dayloom.core.network.FakeNetworkStatus
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCoordinator
import io.github.lonemoonspace.dayloom.core.time.FixedClock
import io.github.lonemoonspace.dayloom.core.ui.DateDialog
import io.github.lonemoonspace.dayloom.core.ui.DialogColumn
import io.github.lonemoonspace.dayloom.core.ui.LabeledField
import io.github.lonemoonspace.dayloom.core.ui.TimeDialog
import io.github.lonemoonspace.dayloom.feature.calendar.CalendarModule
import io.github.lonemoonspace.dayloom.feature.calendar.CalendarSettings
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Anniversary
import io.github.lonemoonspace.dayloom.feature.calendar.domain.CalendarSystem
import io.github.lonemoonspace.dayloom.feature.football.FootballModule
import io.github.lonemoonspace.dayloom.feature.football.FootballSettings
import io.github.lonemoonspace.dayloom.feature.football.domain.TeamRef
import io.github.lonemoonspace.dayloom.feature.news.NewsModule
import io.github.lonemoonspace.dayloom.feature.news.NewsSettings
import io.github.lonemoonspace.dayloom.feature.news.domain.Feed
import io.github.lonemoonspace.dayloom.feature.news.domain.NewsSourceKind
import io.github.lonemoonspace.dayloom.feature.reminders.RemindersModule
import io.github.lonemoonspace.dayloom.feature.reminders.RemindersSettings
import io.github.lonemoonspace.dayloom.feature.reminders.domain.ReminderItem
import io.github.lonemoonspace.dayloom.feature.transit.BusModule
import io.github.lonemoonspace.dayloom.feature.transit.CommuteSettings
import io.github.lonemoonspace.dayloom.feature.transit.DepartureSettings
import io.github.lonemoonspace.dayloom.feature.transit.DeparturesModule
import io.github.lonemoonspace.dayloom.feature.transit.domain.CommuteRoute
import io.github.lonemoonspace.dayloom.feature.transit.domain.FavouriteBoard
import io.github.lonemoonspace.dayloom.feature.transit.domain.TransitStop
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * With large text nothing may be lost: what does not fit goes on in the next line. The filled cards are checked in
 * [CardScreenshotTest]; here, every registered module as it is before and after it is set up, and the shared dialogs.
 * 大字号时什么都不能丢：放不下的换到下一行。有内容的卡片在 [CardScreenshotTest] 里检查；这里检查每个登记过的模块设置前后的样子，
 * 以及共用的对话框。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w384dp-h800dp-xhdpi")
class LargeTextTest {
    private val now = ZonedDateTime.of(2026, 10, 20, 8, 20, 0, 0, ZoneId.of("Europe/Oslo"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    /** Settings with something in them, for the modules that list what the user has added. / 有内容的设置，用于会列出用户所加内容的模块。 */
    private val filled = mapOf(
        CalendarModule.id to CalendarSettings(
            showLunar = true,
            anniversaries = listOf(
                Anniversary("day1", "Wedding anniversary", month = 10, day = 20, year = 2022),
                Anniversary("day2", "Mum's birthday", calendar = CalendarSystem.LUNAR, month = 9, day = 16, year = 1965),
            ),
            notifyAnniversaries = true,
        ),
        BusModule.id to CommuteSettings(route = CommuteRoute(origin = TransitStop("stop:1", "Lindvik"), destination = TransitStop("stop:2", "Nordby"), notify = true)),
        DeparturesModule.id to DepartureSettings(
            boards = listOf(FavouriteBoard("board1", TransitStop("stop:3", "Sentrum", "Nordby"), lines = listOf("250", "31E"), destinations = listOf("Nordby terminal"))),
        ),
        RemindersModule.id to RemindersSettings(items = listOf(ReminderItem("item1", "Monthly ticket for the train and the bus", "2026-10-21")), notify = true),
        FootballModule.id to FootballSettings(competition = "PD", team = TeamRef(1, "Racing de Lindvik", "Racing de Lindvik", "RAC"), notifyKickoff = true),
        NewsModule.id to NewsSettings(source = NewsSourceKind.RSS, feeds = listOf(Feed("https://example.org/feed.xml", "Example Daily News and Weekly Magazine"))),
    )

    private fun cut(module: FeatureModule, stored: Any?): List<String> {
        val clock = FixedClock(now)
        val coordinator = RefreshCoordinator(FakeNetworkStatus(), clock, scope, watchInputs = false)
        val instance = module.create(FakeModuleContext(module.id, clock, coordinator, scope, stored))
        val name = module.id + if (stored != null) " with settings" else ""
        val page = largeTextProblems(name, now) {
            Column {
                instance.homeCards.forEach { it.content() }
                ModuleSettingsScreen(ModuleToggle(module, enabled = true, sections = instance.settingsSections), onToggle = { _, _ -> })
            }
        }
        return page + instance.tab?.let { tab -> largeTextProblems("$name, tab", now) { tab.content() } }.orEmpty()
    }

    @Test
    fun `every module before it is set up`() {
        assertEquals(emptyList<String>(), ModuleRegistry.modules.flatMap { cut(it, stored = null) })
    }

    @Test
    fun `modules with what the user has added`() {
        assertEquals(emptyList<String>(), ModuleRegistry.modules.filter { it.id in filled }.flatMap { cut(it, filled[it.id]) })
    }

    @Test
    fun `dialogs for a time, a day and a text`() {
        val time = largeTextProblems("time", now) { TimeDialog(initialMinute = 23 * 60 + 59, onDismiss = {}, onConfirm = {}) }
        val day = largeTextProblems("day", now) { DateDialog(LocalDate.of(2026, 12, 30), onDismiss = {}, onConfirm = {}) }
        // Material's own label on the border would have this dialog laid out again in every frame. / 换成 Material 自己写在边框上的标签，这个对话框每一帧都会重新布局。
        val text = largeTextProblems("text", now) {
            AlertDialog(
                onDismissRequest = {},
                text = { DialogColumn { LabeledField("", onValueChange = {}, label = "Name or address of the place, or its coordinates") } },
                confirmButton = { Text("Save") },
            )
        }
        assertEquals(emptyList<String>(), time + day + text)
    }

    /** So that a check that finds nothing means there is nothing. / 这样「什么都没查到」才说明真的没有。 */
    @Test
    fun `the check notices each way a text can be cut`() {
        val cut = largeTextProblems("test", now) {
            Column(Modifier.width(60.dp)) {
                Text("Departures", maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("To work and back", maxLines = 2)
                Text("M", Modifier.width(8.dp))
                Text("Anniversaries")
                Box(Modifier.height(10.dp).clipToBounds()) { Text("Now", Modifier.wrapContentHeight(unbounded = true)) }
                Text("日历和纪念日")
                Text("All is well")
            }
        }
        assertEquals(
            listOf("shortened: Departures", "lines missing: To work and back", "too wide: M", "broken inside a word: Anniversaries", "covered: Now"),
            cut.filter { "en 2.0x" in it }.map { it.substringAfterLast("x, ") },
        )
    }
}
