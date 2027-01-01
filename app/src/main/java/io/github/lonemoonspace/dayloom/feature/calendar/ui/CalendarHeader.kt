package io.github.lonemoonspace.dayloom.feature.calendar.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.largeText
import io.github.lonemoonspace.dayloom.core.ui.linesOrAll
import io.github.lonemoonspace.dayloom.core.ui.pillShape
import io.github.lonemoonspace.dayloom.core.ui.rememberMinuteTick
import io.github.lonemoonspace.dayloom.core.ui.rememberPatternFormatter
import io.github.lonemoonspace.dayloom.core.ui.rememberTimeFormatter
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Anniversary
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryPolicy
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Greeting
import io.github.lonemoonspace.dayloom.feature.calendar.domain.GreetingPolicy
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Holiday
import io.github.lonemoonspace.dayloom.feature.calendar.domain.HolidayCountry
import io.github.lonemoonspace.dayloom.feature.calendar.domain.HolidayPolicy
import io.github.lonemoonspace.dayloom.feature.calendar.domain.LunarDate
import io.github.lonemoonspace.dayloom.feature.calendar.domain.LunarProvider
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields

/**
 * The clock header: a greeting over the time, with the holiday and the solar term stacked on the right, then a card with
 * the date and week and, on the right, the stem-branch year and lunar date. The card is an [InfoCard], so its edges line up
 * with the cards below. Birthdays and anniversaries coming up follow in the same card, a line each under the date.
 * 时钟页头：问候语在时间上方，右侧上下排列节日和节气；下面一张卡片放日期、周数，右侧是干支年和农历日期。这张卡片就是
 * [InfoCard]，左右边缘与下面的卡片对齐。快到的生日与纪念日在同一张卡片里、日期下面各占一行。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CalendarHeader(
    showLunar: Boolean,
    countries: Set<HolidayCountry>,
    anniversaries: List<Anniversary>,
    lunar: LunarProvider,
) {
    val now = rememberMinuteTick()
    val date = now.toLocalDate()
    val day = remember(date, showLunar) { if (showLunar) lunar.lunarDate(date) else null }
    val coming = remember(date, anniversaries) { AnniversaryPolicy.header(anniversaries, date, lunar) }
    Column(Modifier.fillMaxWidth()) {
        // The pills go under the clock when the two do not fit side by side, so the time is never cut.
        // 时钟和胶囊并排放不下时，胶囊换到时钟下面，时间始终完整。
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.Bottom,
        ) {
            // The header sits on the page, not in a card, so it names its colours instead of inheriting them.
            // 这部分直接放在页面上而不是卡片里，所以明确指定颜色，不依赖继承。
            Column(Modifier.padding(end = 8.dp)) {
                Text(
                    text = stringResource(greetingText(GreetingPolicy.at(now.toLocalTime()))),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = now.format(rememberTimeFormatter()),
                    fontSize = 46.sp,
                    lineHeight = 48.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
            }
            // Sized to the widest pill so the stacked pills share one width and one right edge.
            // 宽度取最宽的胶囊，上下几个胶囊等宽且右侧对齐。
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .padding(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (countries.isNotEmpty()) HolidayPills(date, countries, lunar, solarTermsShown = showLunar)
                if (day != null) SolarTermText(date, lunar)
            }
        }
        Spacer(Modifier.height(8.dp))
        InfoCard(title = null) {
            val today = @Composable { modifier: Modifier ->
                // ISO 8601 weeks (Monday first), as Norwegian calendars count them. / 周数按 ISO 8601（周一为一周开始），与挪威日历一致。
                Text(
                    text = stringResource(
                        R.string.calendar_date_week,
                        date.format(rememberPatternFormatter("MMMMEEEEd")),
                        date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = linesOrAll(),
                    modifier = modifier,
                )
            }
            val lunarToday = @Composable { modifier: Modifier ->
                if (day != null) {
                    Text(
                        text = stringResource(R.string.calendar_lunar_line, lunarYearText(day), lunarDateText(day)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = if (largeText()) TextAlign.Start else TextAlign.End,
                        maxLines = linesOrAll(),
                        overflow = TextOverflow.Ellipsis,
                        modifier = modifier,
                    )
                }
            }
            if (largeText()) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.Bottom) {
                    today(Modifier.padding(end = 12.dp))
                    lunarToday(Modifier)
                }
            } else {
                Row(Modifier.fillMaxWidth()) {
                    // Unweighted, so the date is measured first and the lunar text gives way on a narrow screen.
                    // 不加权重，日期先测量，窄屏上让农历文字让位。
                    today(Modifier.alignByBaseline())
                    Spacer(Modifier.width(12.dp))
                    lunarToday(Modifier.weight(1f).alignByBaseline())
                }
            }
            if (coming.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { coming.forEach { AnniversaryLine(it) } }
            }
        }
    }
}

@StringRes
private fun greetingText(greeting: Greeting): Int = when (greeting) {
    Greeting.MORNING -> R.string.calendar_greeting_morning
    Greeting.AFTERNOON -> R.string.calendar_greeting_afternoon
    Greeting.EVENING -> R.string.calendar_greeting_evening
}

/**
 * Today's solar term, highlighted, or a countdown to the next one.
 * 当天的节气（高亮），否则是下一个节气的倒计时。
 */
@Composable
private fun SolarTermText(date: LocalDate, lunar: LunarProvider) {
    val termToday = remember(date) { lunar.solarTermOn(date) }
    val next = remember(date) { if (termToday == null) lunar.nextSolarTerm(date) else null }
    val terms = stringArrayResource(R.array.calendar_solar_terms)
    val text = termToday?.let { stringResource(R.string.calendar_solar_term_today, terms[it.ordinal]) }
        ?: next?.let { countdown(terms[it.term.ordinal], ChronoUnit.DAYS.between(date, it.date).toInt()) }
        ?: return
    // Today's term is highlighted. / 当天的节气高亮。
    if (termToday != null) HeaderPill(text, MaterialTheme.statusColors.green) else HeaderPill(text, MaterialTheme.colorScheme.onSurfaceVariant, COUNTDOWN_TINT)
}

/**
 * Holidays and solar terms share one pill style and size, so the two countdowns read as a pair.
 * 节日与节气用同一种胶囊样式和字号，两个倒计时看起来是一组。
 */
@Composable
private fun HeaderPill(text: String, color: Color, tint: Float = HIGHLIGHT_TINT) {
    val style = MaterialTheme.typography.labelMedium
    Text(
        text = text,
        style = style,
        color = color,
        fontWeight = FontWeight.SemiBold,
        maxLines = linesOrAll(),
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .background(color.copy(alpha = tint), pillShape(style, 2.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

internal const val HIGHLIGHT_TINT = 0.12f

/** How much of the muted text colour a countdown pill takes; any more and its own text no longer stands out enough (FeatureContrastTest). / 倒计时胶囊的底色取多少浅色文字的颜色；再多，上面的字就不够清楚了（FeatureContrastTest）。 */
internal const val COUNTDOWN_TINT = 0.08f

/**
 * Today's holidays as a red chip; the next one as a countdown when it is within [HolidayPolicy.COUNTDOWN_DAYS]. Takes no
 * space when there is neither.
 * 当天的节日显示为红色标签；下一个节日在 [HolidayPolicy.COUNTDOWN_DAYS] 天以内时显示倒计时。两者都没有时不占位。
 */
@Composable
private fun HolidayPills(date: LocalDate, countries: Set<HolidayCountry>, lunar: LunarProvider, solarTermsShown: Boolean) {
    val today = remember(date, countries, solarTermsShown) { HolidayPolicy.on(date, countries, lunar, solarTermsShown) }
    val upcoming = remember(date, countries, solarTermsShown) { HolidayPolicy.upcoming(date, countries, lunar, solarTermsShown) }
    if (today.isNotEmpty()) HeaderPill(today.map { stringResource(it.nameRes()) }.joinToString(" · "), MaterialTheme.statusColors.red)
    upcoming?.let { next ->
        HeaderPill(
            countdown(next.holidays.map { stringResource(it.nameRes()) }.joinToString(" · "), next.daysUntil),
            MaterialTheme.colorScheme.onSurfaceVariant,
            COUNTDOWN_TINT,
        )
    }
}

@Composable
private fun lunarDateText(day: LunarDate): String {
    val month = stringArrayResource(R.array.calendar_lunar_months)[day.month - 1]
    val monthText = if (day.isLeapMonth) stringResource(R.string.calendar_lunar_leap_month, month) else month
    return stringResource(R.string.calendar_lunar_date, monthText, stringArrayResource(R.array.calendar_lunar_days)[day.day - 1])
}

@Composable
private fun lunarYearText(day: LunarDate): String = stringResource(
    R.string.calendar_lunar_year,
    stringArrayResource(R.array.calendar_heavenly_stems)[day.stem],
    stringArrayResource(R.array.calendar_earthly_branches)[day.branch],
    stringArrayResource(R.array.calendar_zodiac)[day.branch],
)

/** Shared by holidays and solar terms: "tomorrow" for one day, "in N days" otherwise. / 节日与节气共用：1 天写「明天」，其余写「还有 N 天」。 */
@Composable
private fun countdown(name: String, days: Int): String =
    if (days == 1) stringResource(R.string.calendar_countdown_tomorrow, name) else pluralStringResource(R.plurals.calendar_countdown_days, days, name, days)

@StringRes
private fun Holiday.nameRes(): Int = when (this) {
    Holiday.NEW_YEAR -> R.string.holiday_new_year
    Holiday.LABOUR_DAY -> R.string.holiday_labour_day
    Holiday.NEW_YEARS_EVE -> R.string.holiday_new_years_eve
    Holiday.SPRING_FESTIVAL -> R.string.holiday_spring_festival
    Holiday.LANTERN -> R.string.holiday_lantern
    Holiday.DRAGON_HEAD -> R.string.holiday_dragon_head
    Holiday.QINGMING -> R.string.holiday_qingming
    Holiday.DRAGON_BOAT -> R.string.holiday_dragon_boat
    Holiday.QIXI -> R.string.holiday_qixi
    Holiday.GHOST -> R.string.holiday_ghost
    Holiday.MID_AUTUMN -> R.string.holiday_mid_autumn
    Holiday.DOUBLE_NINTH -> R.string.holiday_double_ninth
    Holiday.NATIONAL_DAY -> R.string.holiday_national_day
    Holiday.LABA -> R.string.holiday_laba
    Holiday.MAUNDY_THURSDAY -> R.string.holiday_maundy_thursday
    Holiday.GOOD_FRIDAY -> R.string.holiday_good_friday
    Holiday.EASTER_SUNDAY -> R.string.holiday_easter_sunday
    Holiday.EASTER_MONDAY -> R.string.holiday_easter_monday
    Holiday.CONSTITUTION_DAY -> R.string.holiday_constitution_day
    Holiday.ASCENSION_DAY -> R.string.holiday_ascension_day
    Holiday.WHIT_SUNDAY -> R.string.holiday_whit_sunday
    Holiday.WHIT_MONDAY -> R.string.holiday_whit_monday
    Holiday.CHRISTMAS_DAY -> R.string.holiday_christmas_day
    Holiday.BOXING_DAY -> R.string.holiday_boxing_day
}
