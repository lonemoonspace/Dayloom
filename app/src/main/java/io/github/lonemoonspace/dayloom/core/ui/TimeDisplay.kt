package io.github.lonemoonspace.dayloom.core.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import java.time.Instant
import io.github.lonemoonspace.dayloom.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lonemoonspace.dayloom.core.i18n.textLocale
import io.github.lonemoonspace.dayloom.core.time.minuteTicks
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.flow.map

/**
 * The current time from [LocalAppClock], updated at every minute boundary so clocks and "in N minutes" text stay current
 * while the screen is shown. It stops in the background and starts afresh on return: timers stand still while the phone
 * sleeps, so a wait for the next minute that went on would leave the old time on screen for most of a minute after waking.
 * 来自 [LocalAppClock] 的当前时刻，每到整分钟更新一次，屏幕显示期间时钟与「N 分钟后」之类的文字保持最新。切到后台就停，回来时
 * 重新开始：手机睡着时计时器也停着，如果让「等到下一分钟」接着等，醒来后大半分钟里屏幕上还是旧时间。
 */
@Composable
fun rememberMinuteTick(): ZonedDateTime {
    val clock = LocalAppClock.current
    val now by remember(clock) { clock.minuteTicks().map { it.truncatedTo(ChronoUnit.MINUTES) } }
        .collectAsStateWithLifecycle(initialValue = clock.now().truncatedTo(ChronoUnit.MINUTES))
    return now
}

/** The language of the texts on screen; dates and times are written in it. / 屏幕上文字的语言，日期和时间按它书写。 */
@Composable
fun currentLocale(): Locale = LocalResources.current.textLocale()

/**
 * The first language the user asks for (the per-app one when set), even one the app has no texts in: for content that comes
 * in many languages, such as place names and suggested feeds.
 * 用户首选的语言（设置了按应用语言时就是它），哪怕 App 没有这种语言的文字：用于本来就有多种语言的内容，比如地名和推荐的订阅源。
 */
@Composable
fun preferredLocale(): Locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT

/**
 * Hours and minutes in the user's 12/24-hour preference and language, e.g. "14:05" or "2:05 PM".
 * 按用户的 12/24 小时制偏好与语言显示时分，如「14:05」或「下午2:05」。
 */
@Composable
fun rememberTimeFormatter(): DateTimeFormatter = rememberPatternFormatter(timeSkeleton())

@Composable
private fun timeSkeleton(): String = if (is24Hour()) "Hm" else "hm"

/** A full hour as a time, "08:00" or "8:00 AM". / 整点时刻，「08:00」或「上午8:00」。 */
@Composable
fun hourText(hour: Int): String = LocalTime.of(hour, 0).format(rememberTimeFormatter())

/** Hour only, for compact hourly strips: "14" or "2 PM". / 只显示小时，用于紧凑的逐小时条：「14」或「下午2时」。 */
@Composable
fun rememberHourFormatter(): DateTimeFormatter = rememberPatternFormatter(if (is24Hour()) "H" else "ha")

@Composable
private fun is24Hour(): Boolean = DateFormat.is24HourFormat(LocalContext.current)

/** A localized pattern from a CLDR skeleton, e.g. "MMMEd". / 由 CLDR skeleton（如「MMMEd」）生成的本地化格式。 */
@Composable
fun rememberPatternFormatter(skeleton: String): DateTimeFormatter {
    val locale = currentLocale()
    return remember(locale, skeleton) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    }
}

/** Month and day; the year only when it is not this year's. / 月和日；不是今年时才加年份。 */
@Composable
fun dateText(date: LocalDate, today: LocalDate): String = date.format(rememberPatternFormatter(dateSkeleton(date, today)))

/**
 * A moment as short as it stays clear: today only the time (unless [dateToday]), on any other day with the date.
 * 一个时刻，在说得清的前提下尽量短：今天只写时间（[dateToday] 时除外），别的日子加上日期。
 */
@Composable
fun momentText(millis: Long, now: ZonedDateTime, dateToday: Boolean = false): String {
    val at = Instant.ofEpochMilli(millis).atZone(now.zone)
    return at.format(rememberPatternFormatter(dateSkeleton(at.toLocalDate(), now.toLocalDate(), dateToday) + timeSkeleton()))
}

/** The parts of [date] worth writing: none for today unless [evenToday], the year only when it is not this year's. / [date] 里值得写的部分：今天不写（[evenToday] 时除外），不是今年时才写年份。 */
internal fun dateSkeleton(date: LocalDate, today: LocalDate, evenToday: Boolean = true): String = when {
    date == today && !evenToday -> ""
    date.year == today.year -> "MMMd"
    else -> "yMMMd"
}

/**
 * When data was fetched: "Just now", "3 min ago" within the hour, the moment itself after that ([momentText]).
 * 数据抓取的时间：「刚刚」，一小时内「3 分钟前」，再久写出那个时刻（[momentText]）。
 */
@Composable
fun updatedAgo(fetchedAt: Long, now: ZonedDateTime): String {
    val minutes = Duration.between(Instant.ofEpochMilli(fetchedAt), now.toInstant()).toMinutes().toInt()
    return when {
        minutes < 1 -> stringResource(R.string.common_updated_now)
        minutes < 60 -> pluralStringResource(R.plurals.common_updated_minutes, minutes, minutes)
        else -> momentText(fetchedAt, now)
    }
}
