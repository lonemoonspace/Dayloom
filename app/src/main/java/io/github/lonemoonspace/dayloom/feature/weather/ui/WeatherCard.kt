package io.github.lonemoonspace.dayloom.feature.weather.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.i18n.asString
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import io.github.lonemoonspace.dayloom.core.ui.ErrorLine
import io.github.lonemoonspace.dayloom.core.ui.FittingRow
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.SetupPage
import io.github.lonemoonspace.dayloom.core.ui.SkeletonLines
import io.github.lonemoonspace.dayloom.core.ui.keepUnits
import io.github.lonemoonspace.dayloom.core.ui.largeText
import io.github.lonemoonspace.dayloom.core.ui.line
import io.github.lonemoonspace.dayloom.core.ui.linesOrAll
import io.github.lonemoonspace.dayloom.core.ui.pillShape
import io.github.lonemoonspace.dayloom.core.ui.rememberHourFormatter
import io.github.lonemoonspace.dayloom.core.ui.rememberMinuteTick
import io.github.lonemoonspace.dayloom.core.ui.rememberPatternFormatter
import io.github.lonemoonspace.dayloom.core.ui.rememberTimeFormatter
import io.github.lonemoonspace.dayloom.core.ui.theme.CARD_BORDER_WIDTH
import io.github.lonemoonspace.dayloom.core.ui.theme.appSurfaces
import io.github.lonemoonspace.dayloom.core.ui.userMessage
import io.github.lonemoonspace.dayloom.core.ui.withText
import io.github.lonemoonspace.dayloom.feature.weather.data.WeatherParams
import io.github.lonemoonspace.dayloom.feature.weather.domain.DailyForecast
import io.github.lonemoonspace.dayloom.feature.weather.domain.DailyForecastBuilder
import io.github.lonemoonspace.dayloom.feature.weather.domain.DayOutlook
import io.github.lonemoonspace.dayloom.feature.weather.domain.DayOutlookPolicy
import io.github.lonemoonspace.dayloom.feature.weather.domain.Daylight
import io.github.lonemoonspace.dayloom.feature.weather.domain.Forecast
import io.github.lonemoonspace.dayloom.feature.weather.domain.ForecastPoint
import io.github.lonemoonspace.dayloom.feature.weather.domain.OutlookDay
import io.github.lonemoonspace.dayloom.feature.weather.domain.PrecipKind
import io.github.lonemoonspace.dayloom.feature.weather.domain.SkyTone
import io.github.lonemoonspace.dayloom.feature.weather.domain.SunDay
import io.github.lonemoonspace.dayloom.feature.weather.domain.SunPolicy
import io.github.lonemoonspace.dayloom.feature.weather.domain.WarningLevel
import io.github.lonemoonspace.dayloom.feature.weather.domain.WarningPolicy
import io.github.lonemoonspace.dayloom.feature.weather.domain.WarningText
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherCondition
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherIcon
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherPointPicker
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherSymbolPolicy
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherTip
import io.github.lonemoonspace.dayloom.feature.weather.domain.WeatherWarning
import io.github.lonemoonspace.dayloom.feature.weather.domain.WetSpell
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The weather card for Home, a card like the others whose top is tinted by the sky right now (clear day, night, overcast,
 * rain, snow): the weather now, the day's temperature curve with bars for rain and snow (today, or tomorrow from the evening
 * on), one row of advice pills for rain, snow and tips, and the next four days.
 * 家所在地的天气卡，和其他卡片一样，只是顶部按此刻的天空染色（晴天、夜里、阴天、雨天、雪天）：现在的天气、这一天（今天；
 * 入夜后为明天）的温度曲线与降水柱、一行雨雪与提示的建议胶囊，以及之后四天。
 */
@Composable
internal fun WeatherCard(
    snapshot: Snapshot<Forecast>?,
    error: AppError?,
    isStale: (Snapshot<Forecast>, Instant) -> Boolean,
    /** Named in front of the condition when the weather is not Home's. / 天气不是家的时，写在天气状况前面。 */
    placeLabel: String? = null,
    /** MET warnings for the place; those already over are left out here. / 该地点的 MET 预警；已结束的在这里过滤掉。 */
    warnings: List<WeatherWarning> = emptyList(),
    /** Where the sun times are worked out for; null leaves the daylight row out. / 日出日落按这个位置计算；为 null 时不显示日照一行。 */
    coordinates: WeatherParams? = null,
) {
    val now = rememberMinuteTick()
    val forecast = snapshot?.value
    val current = forecast?.let { f -> WeatherPointPicker.pick(f.points, now) { Instant.ofEpochMilli(it.time).atZone(now.zone) } }
    val active = remember(warnings, now) { WarningPolicy.active(warnings, now) }
    if (snapshot == null || forecast == null || current == null) {
        InfoCard(title = stringResource(R.string.weather_title), icon = R.drawable.ic_wx_partly_day) {
            // Warnings come from their own source: a forecast that failed or has not arrived yet must not hide them.
            // 预警来自独立的来源：预报抓取失败或还没到，不能把预警一起藏掉。
            if (active.isNotEmpty()) {
                WarningBars(active, now)
                Spacer(Modifier.height(8.dp))
            }
            if (error == null) SkeletonLines() else ErrorLine(error, SetupPage.PLACES)
        }
        return
    }
    val outlook = remember(forecast, now) { DayOutlookPolicy.outlook(forecast.points, now) }
    // The strip starts the day after the one the hero describes (tomorrow in the evening), so it stays full whichever that is.
    // 横排从上方所显示那天的次日起算（傍晚时上方是明天），无论上方是哪天，横排都排满。
    val stripStart = (outlook?.date ?: now.toLocalDate()).plusDays(1)
    val strip = remember(forecast, stripStart, now.zone) {
        DailyForecastBuilder.build(forecast.points, stripStart, now.zone, days = STRIP_DAYS)
    }
    val tint = skyTint(WeatherSymbolPolicy.sky(current.symbol), isSystemInDarkTheme())
    val surfaces = MaterialTheme.appSurfaces
    val shape = MaterialTheme.shapes.medium
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                // The sky at the top fades into the same fill as every other card. / 顶部的天色渐渐过渡成与其他卡片相同的底色。
                .background(Brush.verticalGradient(listOf(tint.copy(alpha = SKY_ALPHA), surfaces.card)))
                .then(if (surfaces.cardBorder != Color.Transparent) Modifier.border(CARD_BORDER_WIDTH, surfaces.cardBorder, shape) else Modifier)
                .animateContentSize()
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
        ) {
            NowRow(current, outlook, stale = isStale(snapshot, now.toInstant()), placeLabel = placeLabel)
            if (active.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                WarningBars(active, now)
            }
            val chart = outlook?.takeIf { o -> o.hours.count { it.temperature != null } >= MIN_CHART_HOURS }
            if (chart != null) {
                Spacer(Modifier.height(6.dp))
                DayChart(chart)
            }
            outlook?.let { AdvicePills(it, amountsInChart = chart != null) }
            if (coordinates != null) {
                // The same day as the hero above: tomorrow's sun once the card has moved on to tomorrow.
                // 与上方显示的是同一天：卡片转到明天后，日出日落也是明天的。
                val day = outlook?.date ?: now.toLocalDate()
                val daylight = remember(coordinates, day, now.zone) { SunPolicy.daylight(day, coordinates.lat, coordinates.lon, now.zone) }
                DaylightRow(daylight)
            }
            if (error != null) {
                Spacer(Modifier.height(6.dp))
                HeroPill(error.userMessage().asString(), strong = true)
            }
            if (strip.isNotEmpty()) {
                Divider()
                // If the series runs short, the days that remain still share the full width rather than leaving a gap on the right.
                // 数据不足时，剩下的几天仍平分整行，而不是在右侧留空。
                // The chance line is there for every day or none; a day MET gave no chance for leaves it blank, so the cells keep
                // one height. A real 0 % is shown: it is an answer, not missing data.
                // 降水概率这一行要么每天都有、要么都没有；MET 没给概率的那天留空，格子高度一致。真实的 0% 照样显示：那是答案，不是缺数据。
                DayStrip(strip, withChance = strip.any { it.precipChance != null })
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = stringResource(R.string.weather_attribution),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * The card is tinted by the sky it describes rather than by the theme, kept pale in light mode and deep in dark mode so it
 * sits among the other cards instead of outshining them; the temperature curve carries the theme colour.
 * 卡片按所描述的天空着色，而不是按主题色；浅色时压得很淡、深色时压得很深，和其他卡片站在一起而不是盖过它们；温度曲线用主题色。
 */
internal fun skyTint(sky: SkyTone, dark: Boolean): Color = when (sky) {
    SkyTone.DAY -> if (dark) Color(0xFF15334F) else Color(0xFFCDE4F8)
    SkyTone.NIGHT -> if (dark) Color(0xFF181F3D) else Color(0xFFD6DAEE)
    SkyTone.OVERCAST -> if (dark) Color(0xFF1D242D) else Color(0xFFDDE3EA)
    SkyTone.RAIN -> if (dark) Color(0xFF17232F) else Color(0xFFD3DDE8)
    SkyTone.SNOW -> if (dark) Color(0xFF1B2634) else Color(0xFFE4ECF5)
}

@Composable
private fun NowRow(current: ForecastPoint, outlook: DayOutlook?, stale: Boolean, placeLabel: String?) {
    val content = LocalContentColor.current
    val conditionStyle = MaterialTheme.typography.titleSmall
    val detailStyle = MaterialTheme.typography.bodySmall
    // A condition and two lines of details, and not yet another line; Chinese lines are a little taller than these.
    // 天气状况一行加两行细节，还不到再多一行；中文的行比这里算的稍高一点。
    val usualHeight = with(LocalDensity.current) { (conditionStyle.line() + detailStyle.line() * 2.5f).roundToPx() }
    FittingRow(
        gap = 6.dp,
        start = {
            WeatherIconImage(current.symbol, size = 40.dp)
            Spacer(Modifier.width(8.dp))
            current.temperature?.let { Text("${it.roundToInt()}°", fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.width(4.dp))
        },
        middle = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val condition = stringResource(conditionText(WeatherSymbolPolicy.condition(current.symbol)))
                    Text(
                        text = if (placeLabel == null) condition else "$placeLabel · $condition",
                        style = conditionStyle,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = linesOrAll(),
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (stale) {
                        Spacer(Modifier.width(6.dp))
                        HeroPill(stringResource(R.string.common_cached))
                    }
                }
                val feels = current.apparentTemperature ?: current.temperature
                val wind = (current.windSpeed ?: 0.0).roundToInt()
                val gust = current.windGust?.roundToInt()
                val details = listOfNotNull(
                    feels?.let { stringResource(R.string.weather_feels_like, it.roundToInt()) },
                    if (gust != null && gust > wind) stringResource(R.string.weather_wind_gusts, wind, gust) else stringResource(R.string.weather_wind_speed, wind),
                ).joinToString(" · ")
                Text(
                    text = details.keepUnits(),
                    style = detailStyle,
                    color = content.copy(alpha = 0.85f),
                    maxLines = linesOrAll(2),
                    modifier = Modifier.semantics { contentDescription = details },
                )
            }
        },
        end = {
            outlook?.let {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        stringResource(R.string.weather_range, it.minTemp.roundToInt(), it.maxTemp.roundToInt()),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        stringResource(if (it.day == OutlookDay.TODAY) R.string.common_today else R.string.common_tomorrow),
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.85f),
                    )
                }
            }
        },
        // Beside the temperature as long as it takes no more lines than at the usual text size. / 行数不比平时多就留在温度旁边。
        fits = { text, room -> text.minIntrinsicWidth(Constraints.Infinity) <= room && text.minIntrinsicHeight(room) <= usualHeight },
    )
}

/**
 * Rain and snow first (when and how much, or that it stays dry), then the tips; safety tips are bold.
 * 先说雨雪（什么时候、多少，或者不会下），然后是提示；与安全有关的提示加粗。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdvicePills(outlook: DayOutlook, amountsInChart: Boolean) {
    val time = rememberTimeFormatter()
    // Icon and text of the first pill go together, so both speak only for the spells it names; what a later one brings
    // stays a tip of its own below.
    // 第一颗胶囊的图标和文字说的是同一件事，都只针对它写出来的几段；更晚的一段带来的变化，在下面单独成一颗提示。
    val spells = outlook.wetSpells.take(MAX_SPELLS)
    val umbrella = spells.any { it.kind != PrecipKind.SNOW }
    val snow = spells.any { it.kind != PrecipKind.RAIN }
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (spells.isNotEmpty()) {
            val texts = spells.map { spellText(it, time) }
            // The chart already labels amount and chance. / 图表上已经标了降水量与概率。
            val amounts = if (amountsInChart) emptyList() else precipAmounts(outlook)
            HeroPill(
                (texts + amounts).joinToString(" · "),
                icon = if (umbrella) R.drawable.ic_status_umbrella else R.drawable.ic_status_snow,
                strong = true,
            )
        } else if (WeatherTip.SNOW !in outlook.tips) {
            // A few flakes make no spell, but "no rain expected" next to "snow or sleet" would contradict itself.
            // 零星小雪算不上一段降水，但「预计无雨」和「有雨雪」并排会自相矛盾。
            HeroPill(stringResource(R.string.weather_no_rain))
        }
        // The first pill's icon already says to take an umbrella, and its text that it snows. / 第一颗胶囊的图标已经说了要带伞，文字已经说了下雪。
        val said = setOfNotNull(WeatherTip.UMBRELLA.takeIf { umbrella }, WeatherTip.SNOW.takeIf { snow })
        outlook.tips.filterNot { it in said }.forEach { tip ->
            HeroPill(stringResource(tipText(tip)), strong = tip in WARNING_TIPS)
        }
    }
}

@Composable
private fun HeroPill(text: String, @DrawableRes icon: Int? = null, strong: Boolean = false) {
    val content = LocalContentColor.current
    val style = MaterialTheme.typography.labelMedium
    Row(
        modifier = Modifier
            .background(content.copy(alpha = if (strong) 0.26f else 0.16f), pillShape(style, 3.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = content, modifier = Modifier.size(12.dp.withText()))
            Spacer(Modifier.width(4.dp))
        }
        Text(text.keepUnits(), style = style, fontWeight = if (strong) FontWeight.SemiBold else null)
    }
}

/**
 * The most severe warnings as bars. Any more would push the forecast down, so they wait behind a line saying how many
 * there are; tap it to see them.
 * 最严重的几条预警各占一条。再多就会把预报挤下去，所以其余的收在一行里，写明还有几条，点一下就显示。
 */
@Composable
private fun WarningBars(warnings: List<WeatherWarning>, now: ZonedDateTime) {
    var all by rememberSaveable { mutableStateOf(false) }
    val shown = if (all) warnings else warnings.take(MAX_WARNINGS)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { WarningBar(it, now) }
        val more = warnings.size - shown.size
        if (more > 0) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WARNING_CORNER))
                    .background(LocalContentColor.current.copy(alpha = 0.1f))
                    .clickable(role = Role.Button) { all = true }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(pluralStringResource(R.plurals.weather_warning_more, more, more), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Chevron(open = false)
            }
        }
    }
}

/**
 * One MET warning in MET's own colour for its level, so it reads like the warnings on yr.no and the news. Tapping it opens
 * MET's description and advice, which MET writes in English or Norwegian only.
 * 一条 MET 预警，用 MET 对应级别的颜色，与 yr.no 和新闻里的预警看起来一样。点开显示 MET 的说明与建议，MET 只提供英文或挪威文。
 */
@Composable
private fun WarningBar(warning: WeatherWarning, now: ZonedDateTime) {
    var open by rememberSaveable(warning.id) { mutableStateOf(false) }
    val (background, content) = warningColors(warning.severity)
    val details = listOf(warning.description, warning.instruction).filter { it.isNotBlank() }
    val title = WarningText.title(warning).asString()
    val span = WarningText.span(WarningPolicy.window(warning, now), now).asString()
    val expandedState = stringResource(if (open) R.string.weather_warning_open else R.string.weather_warning_closed)
    CompositionLocalProvider(LocalContentColor provides content) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WARNING_CORNER))
                .background(background)
                .then(
                    if (details.isEmpty()) {
                        Modifier
                    } else {
                        Modifier
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.weather_warning_details)) { open = !open }
                            .semantics { stateDescription = expandedState }
                    },
                )
                .padding(horizontal = 12.dp, vertical = 7.dp)
                .animateContentSize(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(span, style = MaterialTheme.typography.labelLarge)
                }
                if (details.isNotEmpty()) Chevron(open)
            }
            if (open) {
                details.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
                Text(
                    stringResource(R.string.weather_warning_source),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Decoration only: the bar's own state already says whether it is open. / 仅作装饰：预警条自身的状态已说明是否展开。 */
@Composable
private fun Chevron(open: Boolean) = Text(
    "›",
    style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.padding(start = 6.dp).rotate(if (open) 90f else 0f).clearAndSetSemantics {},
)

/**
 * MET's warning colours, with dark text on yellow and orange and white on red, as MET prints them.
 * MET 的预警颜色；黄与橙上用深色字，红上用白字，与 MET 自己的样式一致。
 */
internal fun warningColors(level: WarningLevel?): Pair<Color, Color> = when (level) {
    WarningLevel.RED -> Color(0xFFD7302A) to Color.White
    WarningLevel.ORANGE -> Color(0xFFF28C28) to Color(0xFF2B1A05)
    WarningLevel.YELLOW, null -> Color(0xFFF7CB3C) to Color(0xFF2B2205)
}

/**
 * Sunrise and sunset on the left, the day's length and how it changed since yesterday on the right; on a narrow screen
 * or with 12-hour times the right part wraps under the left.
 * 左边日出日落，右边白天时长及比昨天长短多少；屏幕窄或用 12 小时制时，右边整段换到下一行。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DaylightRow(daylight: Daylight) {
    val time = rememberTimeFormatter()
    val date = rememberPatternFormatter("MMMd")
    val content = LocalContentColor.current
    val (left, right) = when (val day = daylight.day) {
        is SunDay.Rises -> {
            val minutes = SunPolicy.minutes(day.length)
            val length = stringResource(R.string.weather_day_length, minutes / 60, minutes % 60)
            val change = daylight.changeMinutes
            stringResource(R.string.weather_sunrise_sunset, day.sunrise.format(time), day.sunset.format(time)) to when {
                change == null || change == 0 -> length
                change < 0 -> stringResource(R.string.weather_day_shorter, length, -change)
                else -> stringResource(R.string.weather_day_longer, length, change)
            }
        }
        SunDay.Down -> stringResource(R.string.weather_polar_night) to
            daylight.until?.let { stringResource(R.string.weather_polar_night_until, it.format(date)) }
        SunDay.Up -> stringResource(R.string.weather_midnight_sun) to
            daylight.until?.let { stringResource(R.string.weather_midnight_sun_until, it.format(date)) }
    }
    Spacer(Modifier.height(10.dp))
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SunIcon(Modifier.size(width = 16.dp.withText(), height = 10.dp.withText()))
            Spacer(Modifier.width(6.dp))
            // Sunrise and sunset each stay whole when the two need a line each. / 日出和日落一行放不下时各占一行，不从中间断开。
            FlowRow(Modifier.semantics(mergeDescendants = true) {}) {
                val parts = left.split(SEPARATOR)
                parts.forEachIndexed { i, part ->
                    Text(if (i < parts.lastIndex) part + SEPARATOR else part, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        right?.let { Text(it.keepUnits(), style = MaterialTheme.typography.labelMedium, color = content.copy(alpha = 0.85f)) }
    }
}

/** Between two facts on one line, in every language. / 一行里两项内容之间的分隔，各种语言都一样。 */
private const val SEPARATOR = " · "

/** A half sun on the horizon, in the card's text colour with a warm tint. / 地平线上的半个太阳，卡片文字色偏暖。 */
@Composable
private fun SunIcon(modifier: Modifier) {
    val content = LocalContentColor.current
    val sun = lerp(content, SUN_TINT, SUN_TINT_AMOUNT)
    Canvas(modifier) {
        val horizon = size.height * 0.85f
        val radius = size.height * 0.62f
        drawArc(
            color = sun,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(size.width / 2 - radius, horizon - radius),
            size = Size(radius * 2, radius * 2),
        )
        drawLine(content.copy(alpha = 0.8f), Offset(0f, horizon), Offset(size.width, horizon), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
    }
}

@Composable
private fun Divider() {
    Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalContentColor.current.copy(alpha = 0.18f)))
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun spellText(spell: WetSpell, time: DateTimeFormatter): String = stringResource(
    when (spell.kind) {
        PrecipKind.RAIN -> R.string.weather_rain_spell
        PrecipKind.SNOW -> R.string.weather_snow_spell
        PrecipKind.MIXED -> R.string.weather_mixed_spell
    },
    spell.start.format(time),
    spell.end.format(time),
)

@Composable
private fun precipAmounts(outlook: DayOutlook): List<String> = listOfNotNull(
    stringResource(R.string.weather_rain_total, millimetres(outlook.precipMm)),
    outlook.precipChance?.let { stringResource(R.string.weather_rain_chance, it) },
)

/**
 * The day at a glance: a temperature curve with its high and low marked, bars for rain and snow on their own scale
 * underneath, the wet spells shaded, and the hour every three hours. Drawn rather than laid out in columns, so the curve
 * and the bars share one time axis whatever the screen width.
 * 一眼看全天：标出最高与最低的温度曲线，下方是按自己比例画的降水柱，有雨雪的时段加底色，每三小时标一个钟点。用画的而不是
 * 按列排布，曲线与降水柱在任何屏幕宽度下都共用同一条时间轴。
 */
@Composable
private fun DayChart(outlook: DayOutlook) {
    val hours = outlook.hours.filter { it.temperature != null }
    val content = LocalContentColor.current
    val accent = MaterialTheme.colorScheme.primary
    val measurer = rememberTextMeasurer()
    val hourFormat = rememberHourFormatter()
    val time = rememberTimeFormatter()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = content.copy(alpha = QUIET_ALPHA))
    val valueStyle = MaterialTheme.typography.labelMedium.copy(color = content, fontWeight = FontWeight.SemiBold)
    val rainStyle = MaterialTheme.typography.labelSmall.copy(color = content.copy(alpha = 0.9f), fontWeight = FontWeight.SemiBold)
    val rainLabel = precipAmounts(outlook).joinToString(" · ").takeIf { outlook.wetSpells.isNotEmpty() }
    val ticks = DayOutlookPolicy.ticks(hours).map { it.time to it.time.format(hourFormat) }
    val description = (
        listOf(stringResource(R.string.weather_range, outlook.minTemp.roundToInt(), outlook.maxTemp.roundToInt())) +
            outlook.wetSpells.map { spellText(it, time) }
        ).joinToString(", ")
    val labelLine = measurer.measure("0", labelStyle).size.height
    val valueLine = measurer.measure("0", valueStyle).size.height
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(with(LocalDensity.current) { chartHeight(wet = rainLabel != null, valueLine = valueLine.toDp(), labelLine = labelLine.toDp()) })
            .semantics { contentDescription = description },
    ) {
        val labelHeight = labelLine.toFloat()
        val valueHeight = valueLine.toFloat()
        val side = 10.dp.toPx()
        val first = hours.first().time.toEpochSecond().toFloat()
        val span = (hours.last().time.toEpochSecond() - hours.first().time.toEpochSecond()).toFloat().coerceAtLeast(1f)
        val step = (size.width - 2 * side) / (hours.size - 1).coerceAtLeast(1)
        fun x(at: java.time.ZonedDateTime) = side + (at.toEpochSecond() - first) / span * (size.width - 2 * side)

        // Bottom up: hour labels, rain bars, the rain label, then the curve in what is left.
        // 自下而上：钟点、雨量柱、雨量标注，剩下的空间画曲线。
        val tickTop = size.height - labelHeight
        val rainBottom = tickTop - 3.dp.toPx()
        val rainTop = rainBottom - RAIN_BAND.toPx()
        val rainLabelTop = rainTop - labelHeight - 1.dp.toPx()
        val tempBottom = (if (rainLabel != null) rainLabelTop else rainTop) - 6.dp.toPx()
        val tempTop = valueHeight + 4.dp.toPx()

        val temps = hours.map { it.temperature!! }
        val low = temps.min()
        val high = temps.max()
        // At least a few degrees of range, or a flat day would be drawn as a wild curve. / 至少几度的范围，否则平稳的一天会被画成剧烈起伏。
        val pad = ((MIN_RANGE_C - (high - low)) / 2).coerceAtLeast(0.0)
        val lo = low - pad
        val hi = high + pad
        fun y(t: Double) = (tempBottom - (t - lo) / (hi - lo) * (tempBottom - tempTop)).toFloat()

        outlook.wetSpells.forEach { spell ->
            val left = x(spell.start) - step / 2
            val right = x(spell.end.minusHours(1)) + step / 2
            drawRoundRect(
                color = content.copy(alpha = 0.08f),
                topLeft = Offset(left.coerceAtLeast(0f), tempTop - 4.dp.toPx()),
                size = Size((right - left).coerceAtMost(size.width), rainBottom - tempTop + 4.dp.toPx()),
                cornerRadius = CornerRadius(8.dp.toPx()),
            )
        }

        // Smooth through every hour without overshooting it; see MonotoneCurve. / 平滑穿过每个整点且不冲过实际温度，见 MonotoneCurve。
        val xs = FloatArray(hours.size) { x(hours[it].time) }
        val ys = FloatArray(hours.size) { y(temps[it]) }
        val line = Path()
        val area = Path()
        line.moveTo(xs[0], ys[0])
        area.moveTo(xs[0], tempBottom)
        area.lineTo(xs[0], ys[0])
        MonotoneCurve.segments(xs, ys).forEach { s ->
            line.cubicTo(s.c1x, s.c1y, s.c2x, s.c2y, s.x, s.y)
            area.cubicTo(s.c1x, s.c1y, s.c2x, s.c2y, s.x, s.y)
        }
        area.lineTo(xs.last(), tempBottom)
        area.close()

        // Fades towards the bottom, so the fill reads as the curve's shadow rather than a solid block. / 向下渐淡，填充看起来像曲线的影子，而不是一整块色块。
        drawPath(
            area,
            Brush.verticalGradient(
                listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.02f)),
                startY = tempTop,
                endY = tempBottom,
            ),
        )
        drawPath(line, accent, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        // High above its point; low too, unless it sits right next to the high. / 最高温标在点上方；最低温同样，除非紧挨着最高温。
        val highHour = hours[temps.indexOf(high)]
        val lowHour = hours[temps.indexOf(low)]
        drawCircle(accent, radius = 3.dp.toPx(), center = Offset(x(highHour.time), y(high)))
        fun label(text: String, at: Offset, style: androidx.compose.ui.text.TextStyle, above: Boolean = true) {
            val layout = measurer.measure(text, style)
            val left = (at.x - layout.size.width / 2).coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
            val top = if (above) at.y - layout.size.height - 2.dp.toPx() else at.y + 2.dp.toPx()
            drawText(layout, topLeft = Offset(left, top.coerceAtLeast(0f)))
        }
        val highText = "${high.roundToInt()}°"
        val lowText = "${low.roundToInt()}°"
        val lowStyle = labelStyle.copy(color = content.copy(alpha = 0.85f))
        label(highText, Offset(x(highHour.time), y(high)), valueStyle)
        val apart = (measurer.measure(highText, valueStyle).size.width + measurer.measure(lowText, lowStyle).size.width) / 2f + 2.dp.toPx()
        if (high - low >= 1 && kotlin.math.abs(x(lowHour.time) - x(highHour.time)) > maxOf(2.5f * step, apart)) {
            label(lowText, Offset(x(lowHour.time), y(low)), lowStyle)
        }

        val barWidth = (step * 0.6f).coerceAtMost(12.dp.toPx())
        val maxRain = maxOf(RAIN_SCALE_MM, hours.maxOf { it.precipMm })
        hours.filter { it.precipMm >= DayOutlookPolicy.UMBRELLA_MM }.forEach { h ->
            val height = (h.precipMm / maxRain * (rainBottom - rainTop)).toFloat().coerceAtLeast(2.dp.toPx())
            drawRoundRect(
                color = RAIN_COLOR,
                topLeft = Offset(x(h.time) - barWidth / 2, rainBottom - height),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
        if (rainLabel != null) {
            val wettest = outlook.wetSpells.maxBy { spell -> hours.filter { !it.time.isBefore(spell.start) && it.time.isBefore(spell.end) }.sumOf { it.precipMm } }
            val centre = (x(wettest.start) + x(wettest.end.minusHours(1))) / 2
            label(rainLabel, Offset(centre, rainLabelTop), rainStyle, above = false)
        }

        val tickLabels = ticks.map { (at, text) ->
            val layout = measurer.measure(text, labelStyle)
            layout to (x(at) - layout.size.width / 2).coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
        }
        val every = labelEvery(tickLabels.map { (layout, left) -> left..left + layout.size.width }, TICK_GAP.toPx())
        tickLabels.filterIndexed { i, _ -> i % every == 0 }.forEach { (layout, left) -> drawText(layout, topLeft = Offset(left, tickTop)) }
    }
}

/**
 * The next days in equal columns. With large text, when one day's two temperatures no longer fit its column, every day
 * stacks them: the high above the low.
 * 之后几天，各占一列、宽度相等。大字号下只要有一天的两个温度在一列里放不下，每天都上下排：最高在上，最低在下。
 */
@Composable
private fun DayStrip(days: List<DailyForecast>, withChance: Boolean) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
    BoxWithConstraints {
        val column = constraints.maxWidth / days.size
        val gap = with(LocalDensity.current) { TICK_GAP.toPx() }
        val stacked = largeText() && days.any { measurer.measure(temperatures(it, stacked = false), style).size.width + gap > column }
        Row { days.forEach { DayCell(it, withChance, stacked, Modifier.weight(1f)) } }
    }
}

private fun temperatures(day: DailyForecast, stacked: Boolean): String =
    "${day.maxTemp.roundToInt()}°${if (stacked) "\n" else "/"}${day.minTemp.roundToInt()}°"

@Composable
private fun DayCell(day: DailyForecast, withChance: Boolean, stacked: Boolean, modifier: Modifier) {
    // Weekday names only: "Tomorrow" is too wide for a quarter of the row in English. / 只用星期：英文的「Tomorrow」在四分之一行里放不下。
    val label = day.date.format(rememberPatternFormatter("EEE"))
    val content = LocalContentColor.current
    val range = stringResource(R.string.weather_range, day.minTemp.roundToInt(), day.maxTemp.roundToInt())
    // One focus stop per day; nothing but the icon says what the weather will be, so here it is read out.
    // 每天一个读屏焦点；天气状况只有图标写着，所以这里的图标要朗读。
    Column(modifier = modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = content.copy(alpha = QUIET_ALPHA), maxLines = 1)
        WeatherIconImage(
            day.symbolCode,
            size = 22.dp.withText(),
            modifier = Modifier.padding(vertical = 1.dp),
            description = stringResource(conditionText(WeatherSymbolPolicy.condition(day.symbolCode))),
        )
        Text(
            temperatures(day, stacked),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (day.precipMm >= HEAVY_PRECIP_MM) FontWeight.Bold else null,
            textAlign = TextAlign.Center.takeIf { stacked },
            maxLines = if (stacked) 2 else 1,
            modifier = Modifier.semantics { contentDescription = range },
        )
        if (withChance) {
            val chance = day.precipChance
            val description = chance?.let { stringResource(R.string.weather_day_rain_chance_description, it) }
            Text(
                text = chance?.let { stringResource(R.string.weather_day_rain_chance, it) }.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                // A low chance is quieter so the wet days stand out at a glance. / 概率低的颜色淡一些，一眼就能看出哪天会下雨。
                color = if ((chance ?: 0) >= LIKELY_RAIN_PERCENT) content.copy(alpha = 0.95f) else MaterialTheme.colorScheme.outline,
                maxLines = 1,
                modifier = if (description == null) Modifier else Modifier.semantics { contentDescription = description },
            )
        }
    }
}

/** From here a day's chance of rain is shown at full strength. / 降水概率达到这个值时用正常亮度显示。 */
private const val LIKELY_RAIN_PERCENT = 30

/**
 * Weather icon in full colour (not tinted). Only read out when there is a [description]: where a text next to it says the
 * same, there is none.
 * 彩色天气图标（不着色）。有 [description] 时才朗读；旁边已有文字说了同样的内容时不传。
 */
@Composable
private fun WeatherIconImage(symbolCode: String, size: Dp, modifier: Modifier = Modifier, description: String? = null) {
    Image(
        painter = painterResource(WeatherSymbolPolicy.icon(symbolCode).drawable()),
        contentDescription = description,
        modifier = modifier.size(size),
    )
}

/** Precipitation with one decimal and a dot in every language, like the unit it comes with. / 降水量保留一位小数，各语言都用小数点，与单位一致。 */
private fun millimetres(mm: Double): String = String.format(Locale.ROOT, "%.1f", mm)

@DrawableRes
private fun WeatherIcon.drawable(): Int = when (this) {
    WeatherIcon.CLEAR_DAY -> R.drawable.ic_wx_clear_day
    WeatherIcon.CLEAR_NIGHT -> R.drawable.ic_wx_clear_night
    WeatherIcon.PARTLY_DAY -> R.drawable.ic_wx_partly_day
    WeatherIcon.PARTLY_NIGHT -> R.drawable.ic_wx_partly_night
    WeatherIcon.CLOUDY -> R.drawable.ic_wx_cloudy
    WeatherIcon.FOG -> R.drawable.ic_wx_fog
    WeatherIcon.WIND -> R.drawable.ic_wx_wind
    WeatherIcon.LIGHT_RAIN -> R.drawable.ic_wx_light_rain
    WeatherIcon.RAIN -> R.drawable.ic_wx_rain
    WeatherIcon.HEAVY_RAIN -> R.drawable.ic_wx_heavy_rain
    WeatherIcon.SLEET -> R.drawable.ic_wx_sleet
    WeatherIcon.SNOW -> R.drawable.ic_wx_snow
    WeatherIcon.THUNDER -> R.drawable.ic_wx_thunder
}

@StringRes
private fun tipText(tip: WeatherTip): Int = when (tip) {
    WeatherTip.THUNDER -> R.string.weather_tip_thunder
    WeatherTip.HEAVY_RAIN -> R.string.weather_tip_heavy_rain
    WeatherTip.HEAVY_SNOW -> R.string.weather_tip_heavy_snow
    WeatherTip.UMBRELLA -> R.string.weather_tip_umbrella
    WeatherTip.SNOW -> R.string.weather_tip_snow
    WeatherTip.SLIPPERY -> R.string.weather_tip_slippery
    WeatherTip.STRONG_WIND -> R.string.weather_tip_strong_wind
    WeatherTip.HEAT -> R.string.weather_tip_heat
    WeatherTip.SUNSCREEN -> R.string.weather_tip_sunscreen
    WeatherTip.LAYERS -> R.string.weather_tip_layers
    WeatherTip.PLEASANT -> R.string.weather_tip_pleasant
}

/** Tips about safety get the warning colour. / 与安全有关的提示用警示色。 */
private val WARNING_TIPS = setOf(WeatherTip.THUNDER, WeatherTip.HEAVY_RAIN, WeatherTip.HEAVY_SNOW, WeatherTip.SLIPPERY, WeatherTip.STRONG_WIND, WeatherTip.HEAT)

@StringRes
internal fun conditionText(condition: WeatherCondition): Int = when (condition) {
    WeatherCondition.CLEAR -> R.string.weather_clear
    WeatherCondition.FAIR -> R.string.weather_fair
    WeatherCondition.PARTLY_CLOUDY -> R.string.weather_partly_cloudy
    WeatherCondition.CLOUDY -> R.string.weather_cloudy
    WeatherCondition.FOG -> R.string.weather_fog
    WeatherCondition.WIND -> R.string.weather_wind
    WeatherCondition.LIGHT_RAIN -> R.string.weather_light_rain
    WeatherCondition.RAIN -> R.string.weather_rain
    WeatherCondition.HEAVY_RAIN -> R.string.weather_heavy_rain
    WeatherCondition.LIGHT_RAIN_SHOWERS -> R.string.weather_light_rain_showers
    WeatherCondition.RAIN_SHOWERS -> R.string.weather_rain_showers
    WeatherCondition.HEAVY_RAIN_SHOWERS -> R.string.weather_heavy_rain_showers
    WeatherCondition.LIGHT_SLEET -> R.string.weather_light_sleet
    WeatherCondition.SLEET -> R.string.weather_sleet
    WeatherCondition.HEAVY_SLEET -> R.string.weather_heavy_sleet
    WeatherCondition.SLEET_SHOWERS -> R.string.weather_sleet_showers
    WeatherCondition.LIGHT_SNOW -> R.string.weather_light_snow
    WeatherCondition.SNOW -> R.string.weather_snow
    WeatherCondition.HEAVY_SNOW -> R.string.weather_heavy_snow
    WeatherCondition.SNOW_SHOWERS -> R.string.weather_snow_showers
    WeatherCondition.THUNDER -> R.string.weather_thunder
    WeatherCondition.UNKNOWN -> R.string.weather_unknown
}

/**
 * The sky colour at the top edge; a little of the weave still shows through, as on the other cards.
 * 顶边的天色不透明度；和其他卡片一样，仍能透出一点织纹。
 */
internal const val SKY_ALPHA = 0.95f

/** Fewer hours than this (late in the evening window) make no curve worth drawing. / 少于这么多小时（时间窗快结束时）画不出有意义的曲线。 */
private const val MIN_CHART_HOURS = 3

private val RAIN_BAND = 20.dp

/** Between two hour labels, and between the temperatures of two days. / 两个钟点标注之间，以及两天的温度之间。 */
private val TICK_GAP = 8.dp

/**
 * Hours and weekdays, quieter than the values next to them and still readable on every sky (FeatureContrastTest).
 * 钟点与星期，比旁边的数值淡一些，在各种天色上仍看得清（FeatureContrastTest）。
 */
internal const val QUIET_ALPHA = 0.8f

/** The curve spans at least this many degrees. / 曲线至少覆盖这么多度。 */
private const val MIN_RANGE_C = 6.0

/** An hour this wet fills the rain band; heavier hours rescale it. / 一小时达到这个降水量就占满柱区；更大的会重新按比例缩放。 */
private const val RAIN_SCALE_MM = 1.5

/** One mid blue for the rain and snow bars, readable on every sky tint in light and dark. / 雨雪柱统一用中蓝色，在浅色和深色的各种天色上都看得清。 */
private val RAIN_COLOR = Color(0xFF5B9BE8)

/** More wet spells than this do not fit one line. / 降水时段超过这个数一行放不下。 */
private const val MAX_SPELLS = 2

/** Four columns still fit an icon and two temperatures on a narrow phone. / 四列在窄屏上还放得下图标和两个温度。 */
private const val STRIP_DAYS = 4

/** A day with at least this much precipitation is shown bold. / 当天累计降水达到该值时加粗显示。 */
private const val HEAVY_PRECIP_MM = 5.0

/** Warnings shown without a tap; more than two at once is rare. / 不用点就显示的预警条数；同时超过两条很少见。 */
private const val MAX_WARNINGS = 2

private val WARNING_CORNER = 14.dp

/** The sun is the card's text colour pulled towards amber. / 太阳是卡片文字色向琥珀色偏移。 */
private val SUN_TINT = Color(0xFFFFC14D)
private const val SUN_TINT_AMOUNT = 0.8f
