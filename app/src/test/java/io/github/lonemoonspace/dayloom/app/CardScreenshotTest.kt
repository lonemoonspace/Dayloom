package io.github.lonemoonspace.dayloom.app

import android.Manifest
import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.luminance
import io.github.lonemoonspace.dayloom.core.ui.LocalSetupLinks
import io.github.lonemoonspace.dayloom.core.ui.SetupPage
import io.github.lonemoonspace.dayloom.core.ui.theme.LocalAppSurfaces
import io.github.lonemoonspace.dayloom.core.ui.theme.appSurfaces
import io.github.lonemoonspace.dayloom.core.ui.theme.overWeave
import io.github.lonemoonspace.dayloom.core.ui.theme.weaveBackground
import io.github.lonemoonspace.dayloom.core.ui.theme.weaveColor
import io.github.lonemoonspace.dayloom.feature.calendar.data.LunarJavaProvider
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Anniversary
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryKind
import io.github.lonemoonspace.dayloom.feature.calendar.domain.CalendarSystem
import io.github.lonemoonspace.dayloom.feature.calendar.domain.HolidayCountry
import io.github.lonemoonspace.dayloom.feature.calendar.ui.CalendarHeader
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.app.settings.ModuleSettingsScreen
import io.github.lonemoonspace.dayloom.app.settings.ModuleStatus
import io.github.lonemoonspace.dayloom.app.settings.ModuleToggle
import io.github.lonemoonspace.dayloom.app.settings.SettingsPage
import io.github.lonemoonspace.dayloom.app.settings.SettingsPageScreen
import io.github.lonemoonspace.dayloom.app.settings.SettingsScreen
import io.github.lonemoonspace.dayloom.app.settings.SettingsState
import io.github.lonemoonspace.dayloom.app.settings.StorageHomeCard
import io.github.lonemoonspace.dayloom.app.settings.StorageNoticeCard
import io.github.lonemoonspace.dayloom.app.settings.StorageTexts
import io.github.lonemoonspace.dayloom.app.update.UpdateCard
import io.github.lonemoonspace.dayloom.app.update.UpdateDetails
import io.github.lonemoonspace.dayloom.app.update.UpdateSection
import io.github.lonemoonspace.dayloom.app.work.BackgroundGap
import io.github.lonemoonspace.dayloom.app.work.BackgroundHealth
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.i18n.uiText
import io.github.lonemoonspace.dayloom.core.location.Place
import io.github.lonemoonspace.dayloom.core.module.SettingsSection
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import io.github.lonemoonspace.dayloom.core.storage.StorageProblem
import io.github.lonemoonspace.dayloom.core.storage.StoredItem
import io.github.lonemoonspace.dayloom.core.ui.LocalBackgroundStop
import io.github.lonemoonspace.dayloom.core.ui.theme.ThemePreset
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.update.Release
import io.github.lonemoonspace.dayloom.core.update.UpdateState
import io.github.lonemoonspace.dayloom.feature.blanket.domain.YearTemps
import io.github.lonemoonspace.dayloom.feature.blanket.ui.BlanketCard
import io.github.lonemoonspace.dayloom.feature.blanket.ui.BlanketYear
import io.github.lonemoonspace.dayloom.feature.calendar.CalendarModule
import io.github.lonemoonspace.dayloom.feature.football.FootballModule
import io.github.lonemoonspace.dayloom.feature.football.domain.Match
import io.github.lonemoonspace.dayloom.feature.football.domain.MatchStatus
import io.github.lonemoonspace.dayloom.feature.football.domain.TeamRef
import io.github.lonemoonspace.dayloom.feature.football.ui.CrestLoader
import io.github.lonemoonspace.dayloom.feature.football.ui.FootballTab
import io.github.lonemoonspace.dayloom.feature.football.ui.FootballTabData
import io.github.lonemoonspace.dayloom.feature.news.NewsModule
import io.github.lonemoonspace.dayloom.feature.news.domain.ArticleFilter
import io.github.lonemoonspace.dayloom.feature.news.domain.Headline
import io.github.lonemoonspace.dayloom.feature.reminders.RemindersModule
import io.github.lonemoonspace.dayloom.feature.traffic.TrafficModule
import io.github.lonemoonspace.dayloom.feature.transit.BusModule
import io.github.lonemoonspace.dayloom.feature.transit.DeparturesModule
import io.github.lonemoonspace.dayloom.feature.transit.TrainModule
import io.github.lonemoonspace.dayloom.feature.weather.WeatherModule
import io.github.lonemoonspace.dayloom.feature.weather.data.WeatherParams
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherWarning
import io.github.lonemoonspace.dayloom.feature.news.domain.SyncSummary
import io.github.lonemoonspace.dayloom.feature.news.domain.StoredArticle
import io.github.lonemoonspace.dayloom.feature.news.ui.NewsActions
import io.github.lonemoonspace.dayloom.feature.news.ui.NewsCard
import io.github.lonemoonspace.dayloom.feature.news.ui.NewsTab
import io.github.lonemoonspace.dayloom.feature.reminders.RemindersSettings
import io.github.lonemoonspace.dayloom.feature.reminders.domain.ReminderItem
import io.github.lonemoonspace.dayloom.feature.reminders.ui.RemindersCard
import io.github.lonemoonspace.dayloom.feature.todo.TodoModule
import io.github.lonemoonspace.dayloom.feature.todo.TodoSettings
import io.github.lonemoonspace.dayloom.feature.todo.domain.TodoItem
import io.github.lonemoonspace.dayloom.feature.todo.ui.TodoCard
import io.github.lonemoonspace.dayloom.feature.traffic.domain.Direction
import io.github.lonemoonspace.dayloom.feature.traffic.domain.TrafficLevel
import io.github.lonemoonspace.dayloom.feature.traffic.domain.TrafficStatus
import io.github.lonemoonspace.dayloom.feature.traffic.ui.TrafficCard
import io.github.lonemoonspace.dayloom.feature.transit.domain.BoardDeparture
import io.github.lonemoonspace.dayloom.feature.transit.domain.BoardResult
import io.github.lonemoonspace.dayloom.feature.transit.domain.Boards
import io.github.lonemoonspace.dayloom.feature.transit.domain.CommuteKind
import io.github.lonemoonspace.dayloom.feature.transit.domain.CommuteMode
import io.github.lonemoonspace.dayloom.feature.transit.domain.CommuteRoute
import io.github.lonemoonspace.dayloom.feature.transit.domain.CommuteTrips
import io.github.lonemoonspace.dayloom.feature.transit.domain.DayWindow
import io.github.lonemoonspace.dayloom.feature.transit.domain.FavouriteBoard
import io.github.lonemoonspace.dayloom.feature.transit.domain.TransitLeg
import io.github.lonemoonspace.dayloom.feature.transit.domain.TransitProvider
import io.github.lonemoonspace.dayloom.feature.transit.domain.TransitStop
import io.github.lonemoonspace.dayloom.feature.transit.domain.TripOption
import io.github.lonemoonspace.dayloom.feature.transit.ui.BoardsCard
import io.github.lonemoonspace.dayloom.feature.transit.ui.CommuteCard
import io.github.lonemoonspace.dayloom.feature.transit.ui.RouteSettingsSection
import io.github.lonemoonspace.dayloom.feature.weather.domain.Forecast
import io.github.lonemoonspace.dayloom.feature.weather.domain.ForecastPoint
import io.github.lonemoonspace.dayloom.feature.weather.ui.WeatherCard
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import io.github.lonemoonspace.dayloom.app.nav.HomeBar
import io.github.lonemoonspace.dayloom.core.ui.CompactTopBar
import io.github.lonemoonspace.dayloom.feature.football.domain.FootballPolicy
import io.github.lonemoonspace.dayloom.feature.football.domain.Scorer
import io.github.lonemoonspace.dayloom.feature.football.domain.Scorers
import io.github.lonemoonspace.dayloom.feature.football.domain.TableGroup
import io.github.lonemoonspace.dayloom.feature.football.domain.TableRow
import io.github.lonemoonspace.dayloom.feature.football.ui.TableContent
import io.github.lonemoonspace.dayloom.feature.football.ui.leagueTable
import io.github.lonemoonspace.dayloom.feature.football.ui.scorerTable
import io.github.lonemoonspace.dayloom.feature.football.ui.tableColumns
import io.github.lonemoonspace.dayloom.feature.football.ui.tableLines
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the home cards with made-up data, at the 384 dp width of a common phone, in both languages, in the dark and, for the
 * cards full of text, in the font sizes of [LARGE_TEXT]; the pictures in `src/test/screenshots/` double as mock-ups of the
 * current look. `-Pscreenshots=record` rewrites the pictures, and `-Pscreenshots=compare` leaves them alone and writes
 * `build/outputs/roborazzi/<name>_compare.png` for each card that no longer looks like its picture, which CI uploads. Record
 * on Linux, where CI runs: another OS rasterises text slightly differently. A plain test run draws nothing. In every run each
 * card must come through [largeTextProblems], so that no text is cut in large text.
 * 用虚构数据画出首页卡片：宽度取常见手机的 384 dp，中英文各一份，外加深色；文字多的卡片还画 [LARGE_TEXT] 里的各档字号。
 * `src/test/screenshots/` 里的图片同时也是当前样子的效果图。`-Pscreenshots=record` 重写这些图片；`-Pscreenshots=compare` 不动
 * 它们，只给每张与图片不再一致的卡片写一张 `build/outputs/roborazzi/<名字>_compare.png`，由 CI 上传。请在 Linux（CI 所在的系统）上
 * 录制：其他系统的文字渲染略有差别。普通的测试运行不画图。无论哪种运行，每张卡片都要通过 [largeTextProblems]：大字号下没有文字
 * 看不全。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w384dp-h800dp-xhdpi")
class CardScreenshotTest {
    private val now = ZonedDateTime.of(2026, 10, 20, 8, 20, 0, 0, ZoneId.of("Europe/Oslo"))
    private val fetchedAt = now.minusMinutes(2).toInstant().toEpochMilli()

    private fun at(hour: Int, minute: Int) = now.withHour(hour).withMinute(minute).toInstant().toEpochMilli()

    private fun <T> snapshot(value: T) = Snapshot(value, fetchedAt = fetchedAt, paramsKey = "", schema = 1)

    private val lindvik = TransitStop("stop:1", "Lindvik")
    private val nordby = TransitStop("stop:2", "Nordby")
    private val route = CommuteRoute(origin = lindvik, destination = nordby, opposingHint = true)

    private fun ride(line: String, departure: Long, late: Int, arrival: Long, from: String, to: String, platform: String, realtime: Boolean = true) = TransitLeg(
        mode = "rail", line = line, fromName = from, toName = to,
        aimedDeparture = departure, expectedDeparture = departure + late * 60_000L,
        aimedArrival = arrival, expectedArrival = arrival + late * 60_000L,
        realtime = realtime, platform = platform,
    )

    /**
     * A late first train held for a late opposing one, with a faster change folded over it; an on-time change; a direct
     * train without live data.
     * 首车晚点、在等晚点的对向车，更快的换乘方案叠在它上面；一班准点换乘；一班没有实时数据的直达。
     */
    private fun trainTrips(): CommuteTrips {
        val outbound = listOf(
            TripOption(listOf(ride("L1", at(8, 24), 6, at(8, 52), "Lindvik stasjon", "Nordby stasjon", "1"))),
            TripOption(
                listOf(
                    ride("L1", at(8, 24), 6, at(8, 36), "Lindvik stasjon", "Sentrum stasjon", "1"),
                    ride("R12", at(8, 44), 0, at(8, 54), "Sentrum stasjon", "Nordby stasjon", "3"),
                ),
                alternative = true,
            ),
            TripOption(
                listOf(
                    ride("L1", at(8, 55), 0, at(9, 7), "Lindvik stasjon", "Sentrum stasjon", "1"),
                    ride("R12", at(9, 20), 0, at(9, 30), "Sentrum stasjon", "Nordby stasjon", "3"),
                ),
            ),
            TripOption(listOf(ride("L1", at(9, 25), 0, at(9, 58), "Lindvik stasjon", "Nordby stasjon", "1", realtime = false))),
        )
        val opposing = listOf(
            BoardDeparture(line = "L1", mode = "rail", frontText = "Vestby", platform = "2", aimed = at(8, 25), expected = at(8, 30), realtime = true),
        )
        return CommuteTrips(CommuteMode.OUTBOUND, outbound = outbound, opposing = opposing)
    }

    @Test
    fun `train card`() {
        shots("train", large = true) { TrainCard() }
    }

    @Composable
    private fun TrainCard() = CommuteCard(CommuteKind.TRAIN, snapshot(trainTrips()), null, { _, _ -> false }, route, 0) {}

    @Test
    fun `train card turned round by hand`() {
        val inbound = listOf(
            TripOption(listOf(ride("L1", at(8, 31), 0, at(8, 59), "Nordby stasjon", "Lindvik stasjon", "2"))),
            TripOption(listOf(ride("L1", at(9, 1), 0, at(9, 29), "Nordby stasjon", "Lindvik stasjon", "2"))),
        )
        val trips = CommuteTrips(CommuteMode.INBOUND, inbound = inbound)
        val flippedAt = now.minusMinutes(1).toInstant().toEpochMilli()
        shots("train-flipped", variants = listOf("zh")) { CommuteCard(CommuteKind.TRAIN, snapshot(trips), null, { _, _ -> false }, route, flippedAt) {} }
    }

    private fun boards(): Boards {
        fun bus(line: String, front: String, platform: String, aimed: Long, late: Int = 0, cancelled: Boolean = false) = BoardDeparture(
            line = line, mode = "bus", frontText = front, platform = platform,
            aimed = aimed, expected = aimed + late * 60_000L, realtime = true, cancelled = cancelled,
        )
        return Boards(
            listOf(
                BoardResult(
                    "board1",
                    "Sentrum",
                    listOf(
                        bus("250", "Nordby terminal", "B", at(8, 23)),
                        bus("31", "Vestby", "A", at(8, 27), late = 4),
                        bus("250", "Nordby terminal", "B", at(8, 38), cancelled = true),
                        bus("31E", "Lindvik via Sentrum", "C", at(8, 41)),
                    ),
                ),
            ),
        )
    }

    @Test
    fun `departure board card`() {
        shots("boards", variants = listOf("en", "zh"), large = true) { BoardsCard() }
        // One stop with nothing to show, one the provider sent nothing for. / 一个站没有班次，另一个站没取到数据。
        val stops = listOf("Lindvik", "Nordby", "Vestby").mapIndexed { i, name -> FavouriteBoard("board$i", TransitStop("stop:$i", name)) }
        val quiet = Boards(
            listOf(
                BoardResult("board0", "Lindvik", boards().boards.single().departures.take(1)),
                BoardResult("board1", "Nordby"),
                BoardResult("board2", "Vestby", answered = false),
            ),
        )
        shots("boards-no-data", variants = listOf("en", "zh")) { BoardsCard(snapshot(quiet), null, { _, _ -> false }, stops) }
    }

    @Composable
    private fun BoardsCard() =
        BoardsCard(snapshot(boards()), null, { _, _ -> false }, listOf(FavouriteBoard("board1", TransitStop("stop:3", "Sentrum"))))

    private fun forecast(snow: Boolean = false): Forecast {
        // Hourly for two and a half days, then every six hours as MET does: a cool morning with rain around noon, or ten
        // degrees colder with [snow].
        // 先逐小时两天半，之后像 MET 那样每 6 小时一个点：凉爽的早晨，中午前后有雨；[snow] 时冷十度，下的是雪。
        val start = now.withMinute(0)
        val shift = if (snow) -10.0 else 0.0
        val hourly = (0 until 60).map { i ->
            val time = start.plusHours(i.toLong())
            val temperature = shift + 7.0 - 4.0 * cos((time.hour - 3) * PI / 12)
            val wet = time.toLocalDate() == now.toLocalDate() && time.hour in 11..14
            val day = time.hour in 7..17
            ForecastPoint(
                time = time.toInstant().toEpochMilli(),
                temperature = temperature,
                windSpeed = 4.0,
                windGust = 9.0,
                symbol1h = if (wet) (if (snow) "snow" else "rain") else if (day) "partlycloudy_day" else "partlycloudy_night",
                precipitation1h = if (wet) 1.4 else 0.0,
                apparentTemperature = temperature - 2.5,
                uvIndex = 1.0,
                precipProbability1h = if (wet) 85.0 else 5.0,
            )
        }
        val later = (0 until 28).map { i ->
            val time = start.withHour(2).plusDays(3).plusHours(i * 6L)
            ForecastPoint(
                time = time.toInstant().toEpochMilli(),
                temperature = shift + 5.0 + (i % 4),
                windSpeed = 3.0,
                symbol6h = if (i % 8 < 4) "cloudy" else "lightsnow",
                precipitation6h = if (i % 8 < 4) 0.0 else 1.2,
                precipProbability6h = if (i % 8 < 4) 10.0 else 70.0,
                temperatureMin6h = shift + 3.0 + (i % 4),
                temperatureMax6h = shift + 8.0 + (i % 4),
            )
        }
        return Forecast(updatedAt = fetchedAt, observedAt = start.toInstant().toEpochMilli(), points = hourly + later)
    }

    /** A made-up spot in southern Norway for the sun times. / 用来算日出日落的挪威南部虚构地点。 */
    private val sunSpot = WeatherParams(60.0, 10.0)

    /** An orange wind warning for tomorrow, 06:00–18:00. / 明天 06:00–18:00 的橙色大风预警。 */
    private val windWarning = WeatherWarning(
        id = "wind",
        event = "wind",
        level = 3,
        start = now.plusDays(1).withHour(6).withMinute(0).toInstant().toEpochMilli(),
        end = now.plusDays(1).withHour(18).withMinute(0).toInstant().toEpochMilli(),
        description = "Strong gusts.",
    )

    @Test
    fun `weather card`() {
        val forecast = forecast()
        shots("weather", variants = listOf("en", "zh"), large = true) {
            WeatherCard(snapshot(forecast), null, { _, _ -> false }, warnings = listOf(windWarning), coordinates = sunSpot)
        }
        // Any place but Home is named in front of the condition. / 不是家的地点，名字写在天气状况前面。
        shots("weather-place", variants = listOf("zh-night")) {
            WeatherCard(snapshot(forecast), null, { _, _ -> false }, placeLabel = "Nordby", coordinates = sunSpot)
        }
        // A day of snow says so, with a snowflake for the umbrella. / 下雪的日子就写有雪，雨伞换成雪花。
        shots("weather-snow", variants = listOf("en", "zh")) {
            WeatherCard(snapshot(forecast(snow = true)), null, { _, _ -> false }, coordinates = sunSpot)
        }
        // A red warning already in force says only when it ends, and comes before the others; a third waits behind a line.
        // 已经生效的红色预警只说何时结束，排在其他预警前面；第三条收在一行里。
        val red = WeatherWarning(id = "rain", event = "rain", level = 4, start = now.minusHours(2).toInstant().toEpochMilli(), end = now.plusHours(10).toInstant().toEpochMilli())
        val yellow = WeatherWarning(id = "ice", event = "ice", level = 2, start = now.plusDays(2).toInstant().toEpochMilli(), end = now.plusDays(3).toInstant().toEpochMilli())
        shots("weather-warnings", variants = listOf("en", "zh")) {
            WeatherCard(snapshot(forecast), null, { _, _ -> false }, warnings = listOf(yellow, red, windWarning), coordinates = sunSpot)
        }
    }

    @Test
    fun `traffic card`() {
        val status = TrafficStatus(durationSec = 1_560, staticDurationSec = 1_260, delaySec = 300, distanceMeters = 23_400, level = TrafficLevel.SLIGHT, direction = Direction.TO_WORK)
        val home = Place(id = Place.HOME, name = "Lindvik", lat = 60.0, lon = 10.0)
        val work = Place(id = Place.WORK, name = "Nordby", lat = 60.1, lon = 10.2)
        shots("traffic", variants = listOf("en", "zh"), large = true) { TrafficCard(snapshot(status), null, { _, _ -> false }, home, work, 0) {} }
    }

    /**
     * The cards as a new user finds them, each with a button to where it is set up: a commute, a stop, items, feeds and a place.
     * 新用户看到的卡片，每张都有一个按钮通向设置它的地方：通勤、站点、条目、订阅源和地点。
     */
    @Test
    @Config(qualifiers = "w384dp-h1000dp-xhdpi")
    fun `cards still to be set up`() {
        val noPlace = AppError.NotConfigured(uiText(R.string.weather_setup_place))
        val noKey = AppError.NotConfigured(uiText(R.string.traffic_setup_key))
        shots("setup", variants = listOf("en", "zh")) {
            CompositionLocalProvider(LocalSetupLinks provides SetupPage.entries.associateWith { {} }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeatherCard(null, noPlace, { _, _ -> false })
                    TrafficCard(null, noKey, { _, _ -> false }, null, null, 0) {}
                    CommuteCard(CommuteKind.TRAIN, null, null, { _, _ -> false }, CommuteRoute(), 0) {}
                    CommuteCard(CommuteKind.BUS, null, null, { _, _ -> false }, CommuteRoute(), 0) {}
                    BoardsCard(null, null, { _, _ -> false }, emptyList())
                    RemindersCard(flowOf(RemindersSettings()))
                    NewsCard(null, configured = false, feeds = true, error = AppError.NotConfigured(uiText(R.string.news_setup_feeds)), stale = false, pushRejected = false)
                }
            }
        }
    }

    private val reminders = RemindersSettings(
            items = listOf(
                ReminderItem("item1", "Monthly ticket", "2026-10-21T23:59", warnDays = 3),
                ReminderItem("item2", "Parking permit", "2026-11-30T23:59", warnDays = 7),
                ReminderItem("item3", "Passport", "2031-04-12T23:59", warnDays = 90),
            ),
        )

    @Test
    fun `reminders card`() {
        shots("reminders", variants = listOf("en", "zh"), large = true) { RemindersCard(flowOf(reminders)) }
    }

    /**
     * The date header with today's anniversary and a lunar birthday five days away (2026-10-20 is lunar 9/11).
     * 日期页头：今天的纪念日，以及五天后的农历生日（2026-10-20 是农历九月十一）。
     */
    @Test
    fun `calendar header`() {
        val days = listOf(
            Anniversary(id = "day1", name = "Wedding anniversary", kind = AnniversaryKind.ANNIVERSARY, month = 10, day = 20, year = 2022),
            Anniversary(id = "day2", name = "Mum's birthday", calendar = CalendarSystem.LUNAR, month = 9, day = 16, year = 1965),
        )
        shots("calendar-header", variants = listOf("en", "zh"), large = true) {
            CalendarHeader(showLunar = true, countries = setOf(HolidayCountry.CN), anniversaries = days, lunar = LunarJavaProvider())
        }
    }

    private val todos = TodoSettings(
            items = listOf(
                TodoItem("todo1", "Change to winter tyres", due = "2026-10-18", createdAt = 1),
                TodoItem("todo2", "Pay the rent", due = "2026-10-20", createdAt = 2),
                TodoItem("todo3", "Book the dentist", due = "2026-10-27", createdAt = 3),
                TodoItem("todo4", "Buy coffee beans", createdAt = 4),
                TodoItem("todo5", "Answer the landlord about the heating check and when it suits", createdAt = 5),
                TodoItem("todo6", "Water the plants", createdAt = 6),
                TodoItem("todo7", "Return the library books", createdAt = 7, doneAt = fetchedAt),
            ),
        )

    /**
     * A made-up year: a seasonal swing from about −4 °C in January to 18 °C in July with some day-to-day wobble, woven to
     * 9 December, so every band and the bare warp at the end all show.
     * 虚构的一年：从一月约 −4 °C 到七月 18 °C 的季节起伏，加上一些逐日波动，织到 12 月 9 日，于是每个色档和末尾露出的经线都看得到。
     */
    private val blanketYear = YearTemps(
        year = 2026,
        means = List(LocalDate.of(2026, 12, 9).dayOfYear) { i ->
            val season = 7.0 - 11.0 * cos(2 * PI * (i - 20) / 365.0)
            Math.round((season + 4.0 * sin(i * 1.7) + 2.5 * sin(i * 0.37)) * 10.0) / 10.0
        },
        archivedDays = LocalDate.of(2026, 12, 3).dayOfYear,
    )

    @Test
    fun `blanket card`() {
        shots("blanket", large = true) { BlanketCard(snapshot(blanketYear), null, { _, _ -> false }) {} }
    }

    /** The whole year as the sheet shows it. / 面板里显示的全年。 */
    @Test
    @Config(qualifiers = "w384dp-h760dp-xhdpi")
    fun `blanket year`() {
        shots("blanket-year", variants = listOf("en", "zh")) { BlanketYear(snapshot(blanketYear), null, placeLabel = stringResource(R.string.place_home)) }
    }

    @Test
    fun `todo card`() {
        shots("todo", large = true) { TodoCard(flowOf(todos)) {} }
    }

    /**
     * The whole home page as it opens with the default settings, woven background included, for the README. Taller than the
     * window of the other tests, so the picture is the full page; it is written to `docs/screenshots/`, not next to the cards.
     * 按默认设置打开时的整个首页，包括织纹背景，给 README 用。比其他测试的窗口高，图片就是整页；写到 `docs/screenshots/`，
     * 不和卡片图片放在一起。
     */
    @Test
    @Config(qualifiers = "w384dp-h2400dp-xhdpi")
    fun `home page`() {
        val forecast = forecast()
        for ((variant, file) in listOf("en" to "home-en", "zh" to "home-zh", "zh-night" to "home-zh-dark")) {
            shot(variant, "../docs/screenshots/$file.png") {
                val scheme = MaterialTheme.colorScheme
                val dark = scheme.background.luminance() < 0.5f
                // The app's Scaffold gives the page its text colour; do the same so nothing on the dark page falls back to black.
                // App 里的 Scaffold 会给页面设置文字颜色；这里照做，深色页面上就不会有文字退回成黑色。
                CompositionLocalProvider(
                    LocalAppSurfaces provides MaterialTheme.appSurfaces.overWeave(),
                    LocalContentColor provides scheme.onBackground,
                ) {
                    Column(
                        Modifier
                            .background(scheme.background)
                            .weaveBackground(weaveColor(scheme, dark))
                            .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CalendarHeader(showLunar = true, countries = setOf(HolidayCountry.CN, HolidayCountry.NO), anniversaries = emptyList(), lunar = LunarJavaProvider())
                        WeatherCard(snapshot(forecast), null, { _, _ -> false }, coordinates = sunSpot)
                        TrainCard()
                        BoardsCard()
                        TodoCard(flowOf(todos)) {}
                        RemindersCard(flowOf(reminders))
                    }
                }
            }
        }
    }

    @Test
    fun `news card`() {
        val summary = SyncSummary(
            unread = 12,
            starred = 3,
            total = 40,
            latest = listOf(
                Headline(1, "A long headline that has to be cut short on a phone-sized card, however wide it is", "Example Daily", at(8, 5)),
                Headline(2, "编织的历史：从平纹到提花", "示例周刊", at(7, 40)),
                Headline(3, "Short one", "Example Blog", at(6, 15)),
            ),
        )
        shots("news", variants = listOf("en", "zh"), large = true) { NewsCard(summary, configured = true, feeds = true, error = null, stale = false, pushRejected = false) }
    }

    private val article = StoredArticle(
        id = 1,
        feedTitle = "Example Blog",
        title = "Three weaves to start with",
        url = "https://example.org/weaves",
        author = "A. Writer",
        contentHtml = """
            <p><img src="https://example.org/loom.jpg"/></p>
            <p>Weaving crosses two sets of threads. The <b>warp</b> is held tight on the loom, and the <b>weft</b> goes over and under it.</p>
            <h2>What you need</h2>
            <ul><li>A small table loom</li><li>Cotton yarn for the warp, a little stronger than you think</li><li>Wool, see <a href="https://example.org/yarn">the yarn guide</a></li></ul>
            <h2>The weaves</h2>
            <p><img src="https://example.org/plain.jpg"/>Plain weave: over one thread, under the next.<br/>Twill: the same, moved along by one thread in every row.<br/><br/>Satin hides the crossings, which is why it shines.</p>
            <p style="text-align: center"><img src="https://example.org/cloth.jpg"/><br/><i>The same yarn in all three</i></p>
            <p>Begin with plain weave. Its mistakes are easy to see and easy to undo.</p>
        """,
        publishedAt = at(7, 40),
        readingMinutes = 3,
    )

    private val articleZh = article.copy(
        feedTitle = "示例周刊",
        title = "编织的历史：从平纹到提花",
        author = "",
        contentHtml = """
            <p><img src="https://example.org/loom.jpg"/></p>
            <p>织物由两组线交错而成：<b>经线</b>绷在织机上，<b>纬线</b>在它上下穿过。不同的穿法织出不同的花纹。</p>
            <h2>三种基本组织</h2>
            <ul><li>平纹：一上一下，最结实</li><li>斜纹：每一行错开一根线，牛仔布就是斜纹</li><li>缎纹：把交叉点藏起来，所以有光泽，见<a href="https://example.org/yarn">选线指南</a></li></ul>
            <h2>怎么开始</h2>
            <ul><li><p style="text-align: center"><img src="https://example.org/warp.jpg"/></p><p>先把经线一根根穿过综眼。</p></li><li>再织几行平纹，把边拉直。</li></ul>
            <p><img src="https://example.org/cloth.jpg"/>第一块布不必很大。<br/>织错了可以拆，拆掉重来也很快。</p>
            <p>等手熟了，再试提花。</p>
        """,
    )

    /**
     * An open article with what feeds usually send: pictures (the app shows none), headings, lists and line breaks. In the
     * Chinese one a list item starts with something centred, which Compose cannot convert as it is and used to crash on.
     * 打开的文章，内容是订阅源里常见的：图片（App 不显示）、小标题、列表、换行。中文那篇里有个列表项以居中内容开头，Compose 无法
     * 直接转换，会让 App 崩溃。
     */
    @Test
    @Config(qualifiers = "w384dp-h760dp-xhdpi")
    fun `news article`() {
        val actions = object : NewsActions {
            override fun open(article: StoredArticle) = Unit
            override fun setRead(id: Long, read: Boolean) = Unit
            override fun setStarred(id: Long, starred: Boolean) = Unit
            override suspend fun summarize(article: StoredArticle, language: String) = Unit
            override fun fetchFullText(article: StoredArticle) = Unit
        }
        for ((variant, open) in mapOf("en" to article, "zh" to articleZh)) {
            shots("news-article", variants = listOf(variant), margin = false) {
                NewsTab(
                    configured = true, feeds = true, failingFeeds = emptyList(), canSummarize = false, filter = ArticleFilter.ALL, onFilter = {},
                    query = "", onQuery = {}, articles = emptyList(), open = open, onClose = {}, counts = null, error = null, pushRejected = false,
                    actions = actions,
                )
            }
        }
    }

    /** Teams without a crest, so their letters stand in for it and nothing is loaded. / 没有队徽地址的球队，用字母代替，不加载任何东西。 */
    private val teams = listOf("Nordby", "Racing de Lindvik", "Vestby United", "Sentrum", "Union Saint-Gilloise").mapIndexed { i, name ->
        TeamRef(id = i + 1, name = name, shortName = name, tla = name.take(3).uppercase())
    }

    /**
     * The fixtures: the next match large, with one team's name on two lines, then a coming one and two results.
     * 赛程：下一场用大卡片，其中一队的名字占两行；下面是一场后面的比赛和两场赛果。
     */
    @Test
    @Config(qualifiers = "w384dp-h760dp-xhdpi")
    fun `football fixtures`() {
        fun match(id: Long, days: Long, hour: Int, status: MatchStatus, home: Int, away: Int, goals: Pair<Int, Int>? = null) = Match(
            id = id,
            kickoff = now.plusDays(days).withHour(hour).withMinute(0).toInstant().toEpochMilli(),
            status = status,
            competition = "Example League",
            home = teams[home],
            away = teams[away],
            homeGoals = goals?.first,
            awayGoals = goals?.second,
        )
        val matches = listOf(
            match(1, days = 1, hour = 21, MatchStatus.TIMED, home = 0, away = 1),
            match(2, days = 5, hour = 18, MatchStatus.TIMED, home = 2, away = 0),
            match(3, days = -3, hour = 21, MatchStatus.FINISHED, home = 0, away = 3, goals = 4 to 1),
            match(4, days = -10, hour = 18, MatchStatus.FINISHED, home = 1, away = 0, goals = 2 to 2),
        )
        val data = FootballTabData(
            teamId = 1, league = "", matches = matches, matchesError = null, matchesStale = false,
            standings = null, standingsFetchedAt = null, standingsError = null, standingsStale = false,
            scorers = null, scorersFetchedAt = null, scorersError = null, scorersStale = false,
            tableMaxAge = Duration.ofHours(12),
        )
        shots("football-fixtures", variants = listOf("en", "zh"), margin = false, large = true) { FootballTab(data, now, CrestLoader(OkHttpClient())) }
    }

    /** A league-phase table with its zones, and the top scorers. / 联赛阶段的积分榜（带晋级区色条），以及射手榜。 */
    @Test
    fun `football tables`() {
        val rows = teams.mapIndexed { i, team ->
            TableRow(position = i * 8 + 1, team = team, played = 8, won = 8 - 2 * i, draw = i % 2, lost = 2 * i - i % 2, goalDifference = 17 - 9 * i, points = 24 - 6 * i + i % 2)
        }
        shots("football-table", variants = listOf("en", "zh"), large = true) { Table(leagueTable(FootballPolicy.LEAGUE_STAGE, TableGroup(rows = rows))) }
        val scorers = teams.mapIndexed { i, team ->
            Scorer(player = listOf("K. Nordmann", "Pierre-Emerick Lindvikstad", "A. Example")[i % 3], team = team, playedMatches = 38 - i, goals = 31 - 4 * i, penalties = (10 - i).takeIf { i != 2 })
        }
        shots("football-scorers", variants = listOf("en", "zh"), large = true) { Table(scorerTable(Scorers(scorers = scorers))) }
    }

    @Composable
    private fun Table(content: TableContent) = BoxWithConstraints {
        val columns = tableColumns(content, maxWidth)
        LazyColumn { tableLines(content, columns, teamId = 1, CrestLoader(OkHttpClient())) }
    }

    /**
     * The home page's bar with the slogan, one of a module's tab, and one of a settings page with a long title.
     * 首页带标语的顶栏、模块标签页的顶栏，以及标题很长的设置页的顶栏。
     */
    @Test
    fun `top bars`() {
        shots("top-bars", variants = listOf("en", "zh"), margin = false, large = true) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeBar {
                    IconButton(onClick = {}) { Icon(Icons.Default.Edit, contentDescription = null) }
                    IconButton(onClick = {}) { Icon(Icons.Default.Refresh, contentDescription = null) }
                }
                CompactTopBar(title = stringResource(R.string.football_title)) { IconButton(onClick = {}) { Icon(Icons.Default.Settings, contentDescription = null) } }
                CompactTopBar(title = stringResource(SettingsPage.LANGUAGE.title), onBack = {})
            }
        }
    }

    /** A newer version as GitHub would describe it; the notes follow the CHANGELOG layout. / GitHub 描述的新版本；说明按 CHANGELOG 的格式。 */
    private val update = Release(
        version = "0.3.6",
        publishedAt = now.minusDays(1).withHour(18).withMinute(30).toInstant().toEpochMilli(),
        notes = """
            - Expiry reminders: "Remind this many days ahead" now means what it says: with 3 days the first reminder comes
              three days before the last day.
            - News: links in an article only open web pages.
            - Build: Kotlin 2.5.0, Gradle 9.9.4.

            - 到期提醒：「提前几天提醒」现在名副其实：设 3 天时，第一条提醒在截止日前
              三天到。
            - 新闻：文章里的链接只打开网页。
            - 构建：Kotlin 2.5.0、Gradle 9.9.4。


            SHA256: 0000000000000000000000000000000000000000000000000000000000000000
        """.trimIndent(),
        apkUrl = "https://example.com/Dayloom-v0.3.6.apk",
        apkBytes = 5_449_467,
        pageUrl = "https://example.com/releases/v0.3.6",
    )

    @Test
    fun `update card`() {
        shots("update-card") { UpdateCard(update, onOpen = {}, onDismiss = {}) }
    }

    /**
     * The new version's details as the bottom sheet shows them, drawn without the sheet's own window.
     * 底部面板里的新版本详情，不带面板自己的窗口画出。
     */
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    @Config(qualifiers = "w384dp-h640dp-xhdpi")
    fun `update sheet`() {
        shots("update-sheet", variants = listOf("en", "zh"), margin = false) {
            Surface(color = BottomSheetDefaults.ContainerColor, shape = BottomSheetDefaults.ExpandedShape) {
                Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
                    BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
                    UpdateDetails(update, currentVersion = "0.3.5", onDismiss = {})
                }
            }
        }
    }

    /**
     * The update part of the About card: a newer version, up to date, and a failed check.
     * 「关于」卡片里的更新部分：有新版本、已是最新、检查失败。
     */
    @Test
    @Config(qualifiers = "w384dp-h560dp-xhdpi")
    fun `update about`() {
        val states = listOf(
            UpdateState.Available(update),
            UpdateState.UpToDate(checkedAt = now.withHour(7).withMinute(12).toInstant().toEpochMilli()),
            UpdateState.Failed(AppError.Http("GitHub", 403)),
        )
        shots("update-about", variants = listOf("en", "zh")) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (state in states) {
                    InfoCard(title = null) {
                        UpdateSection(state, autoCheck = true, currentVersion = "0.3.5", onCheck = {}, onAutoCheck = {})
                    }
                }
            }
        }
    }

    /**
     * Stored data that could not be read: the notice at the top of Settings, the one for a file that was started over, and
     * the Home card.
     * 读不出来的存储数据：设置页最上面的说明、文件已经清空重来时的说明，以及首页卡片。
     */
    @Test
    @Config(qualifiers = "w384dp-h760dp-xhdpi")
    fun `storage notices`() {
        val texts = StorageTexts { id -> if (id == RemindersModule.id) RemindersModule.title else null }
        val unreadable = StorageProblem.Unreadable(StoredItem.Module(RemindersModule.id))
        shots("storage-notices", variants = listOf("en", "zh", "en-night")) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StorageNoticeCard(unreadable, texts, onStartOver = {}, onAcknowledge = {})
                StorageNoticeCard(StorageProblem.StartedOver(StoredItem.Keys), texts, onStartOver = {}, onAcknowledge = {})
                StorageHomeCard(unreadable, texts) {}
            }
        }
    }

    /**
     * The settings list, which brings its own margins and is taller than one card, so the picture is the whole list.
     * 设置列表：它自带边距、也比一张卡片高，所以图片是整个列表。
     */
    @Test
    @Config(qualifiers = "w384dp-h1100dp-xhdpi")
    fun `settings list`() {
        fun line(text: UiText?) = ModuleStatus.Line(text)
        val modules = listOf(
            ModuleToggle(CalendarModule, true, status = line(null)),
            ModuleToggle(WeatherModule, true, status = line(UiText.Res(R.string.place_home))),
            ModuleToggle(TrainModule, true, status = line(uiText(R.string.transit_settings_status, UiText.Raw("Lindvik"), UiText.Raw("Nordby")))),
            ModuleToggle(BusModule, false),
            ModuleToggle(DeparturesModule, true, status = line(UiText.Plural(R.plurals.transit_boards_status, 2))),
            ModuleToggle(TrafficModule, true, status = line(uiText(R.string.traffic_card_title, UiText.Res(R.string.place_home), UiText.Res(R.string.place_work)))),
            ModuleToggle(TodoModule, true, status = line(UiText.Plural(R.plurals.todo_open_count, 4))),
            ModuleToggle(RemindersModule, true, status = line(UiText.Plural(R.plurals.reminders_settings_status, 3))),
            ModuleToggle(FootballModule, true, status = ModuleStatus.NeedsSetup(uiText(R.string.football_setup_key))),
            ModuleToggle(NewsModule, true, status = line(UiText.Plural(R.plurals.news_settings_status_feeds, 12))),
        )
        val state = SettingsState(
            effectiveZone = "Europe/Oslo",
            themePreset = ThemePreset.NORDIC_DAWN.id,
            modules = modules,
            morningBrief = true,
        )
        shots("settings-list", margin = false) {
            SettingsScreen(state, listOf(Place(Place.HOME), Place(Place.WORK)), onOpenPage = {}, onOpenModule = {}, onModuleEnabled = { _, _ -> })
        }
    }

    /**
     * The train's settings with its alerts on: the two stretches of the day they may come in, one of them left out.
     * 火车的设置页，异常提醒已打开：两个提醒时段，其中一个设成不提醒。
     */
    @Test
    @Config(qualifiers = "w384dp-h800dp-xhdpi")
    fun `train settings page`() {
        val application = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val provider = object : TransitProvider {
            override suspend fun searchStops(query: String) = emptyList<TransitStop>()
            override suspend fun planTrips(from: TransitStop, to: TransitStop, at: ZonedDateTime, count: Int, kind: CommuteKind) = emptyList<TripOption>()
            override suspend fun departures(stopIds: List<String>, at: ZonedDateTime) = emptyMap<String, List<BoardDeparture>>()
        }
        fun page(route: CommuteRoute) = ModuleToggle(
            TrainModule,
            enabled = true,
            sections = listOf(
                SettingsSection { RouteSettingsSection(CommuteKind.TRAIN, route, provider, outsideNorway = false, channelId = "train.disruption") {} },
            ),
        )
        val alerting = route.copy(notify = true)
        shots("settings-train", variants = listOf("en", "zh"), margin = false) { ModuleSettingsScreen(page(alerting), onToggle = { _, _ -> }) }
        shots("settings-train-one-way", variants = listOf("zh"), margin = false) {
            ModuleSettingsScreen(page(alerting.copy(notifyBackHome = DayWindow(from = 15 * 60, until = 15 * 60))), onToggle = { _, _ -> })
        }
        // The system kept the app from running in the background. / 系统没让 App 在后台运行。
        shots("settings-train-stopped", variants = listOf("en", "zh"), margin = false) {
            CompositionLocalProvider(LocalBackgroundStop provides Duration.ofMinutes(625)) { ModuleSettingsScreen(page(alerting), onToggle = { _, _ -> }) }
        }
    }

    /**
     * The notifications page: the morning brief, and how the background work went, once as usual and once after a night in
     * which the system stopped it.
     * 通知页：早间简报，以及后台运行得怎么样——一次是平常的样子，一次是夜里被系统停掉之后。
     */
    @Test
    @Config(qualifiers = "w384dp-h460dp-xhdpi")
    fun `settings notifications page`() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        fun gap(from: ZonedDateTime, to: ZonedDateTime) = BackgroundGap(from.toInstant(), to.toInstant(), Duration.between(from, to))
        val usual = BackgroundHealth(runs = 71, longest = gap(now.withHour(3).withMinute(10), now.withHour(4).withMinute(15)))
        val stopped = BackgroundHealth(runs = 9, longest = gap(now.minusDays(1).withHour(20).withMinute(40), now.withHour(7).withMinute(5)))
        for ((name, health) in listOf("settings-notifications" to usual, "settings-notifications-stopped" to stopped)) {
            shots(name, variants = listOf("en", "zh"), margin = false) {
                SettingsPage(SettingsPage.NOTIFICATIONS, SettingsState(morningBrief = true, background = health))
            }
        }
    }

    /**
     * The appearance page: the theme list with the woven-background switch, then the home card with the summary switch.
     * 外观页：主题列表和背景织纹开关，下面是带摘要开关的「首页」卡片。
     */
    @Test
    @Config(qualifiers = "w384dp-h560dp-xhdpi")
    fun `settings appearance page`() {
        shots("settings-appearance", variants = listOf("zh"), margin = false) {
            SettingsPage(SettingsPage.APPEARANCE, SettingsState(themePreset = ThemePreset.NORDIC_DAWN.id))
        }
    }

    @Composable
    private fun SettingsPage(page: SettingsPage, state: SettingsState) = SettingsPageScreen(
        page = page,
        state = state,
        onLanguage = {},
        onTimeZone = { true },
        onMorningBrief = {},
        onMorningBriefTime = {},
        onThemePreset = {},
        onWeaveBackground = {},
    )

    /**
     * One picture per variant: Robolectric resource qualifiers joined by `-` (`zh`, `en-night`), which is also the file suffix.
     * With [large], also one per language at each of the [LARGE_TEXT] sizes. Drawn or not, no text may be cut at those sizes.
     * 每个变体一张图：变体是用 `-` 连起来的 Robolectric 资源限定符（`zh`、`en-night`），同时也是文件名后缀。[large] 时，每种语言在
     * [LARGE_TEXT] 的每一档字号下再各画一张。不管画不画，这几档字号下都不许有看不全的文字。
     */
    private fun shots(
        name: String,
        variants: List<String> = listOf("en", "zh", "en-night"),
        margin: Boolean = true,
        large: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        val page = @Composable {
            Surface(color = MaterialTheme.colorScheme.background) { Column(Modifier.padding(if (margin) 12.dp else 0.dp)) { content() } }
        }
        for (variant in variants) shot(variant, "src/test/screenshots/$name-$variant.png", content = page)
        if (large) {
            for (language in listOf("en", "zh")) for (scale in LARGE_TEXT) shot(language, "src/test/screenshots/$name-$language-${scale}x.png", scale, page)
        }
        assertEquals(emptyList<String>(), largeTextProblems(name, now, page))
    }

    private fun shot(variant: String, path: String, fontScale: Float = 1f, content: @Composable () -> Unit) {
        setPhone(variant, fontScale)
        captureRoboImage(path) { TestTheme(now, content) }
    }
}
