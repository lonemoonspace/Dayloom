package io.github.lonemoonspace.dayloom.app.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.app.work.BackgroundGap
import io.github.lonemoonspace.dayloom.app.work.BackgroundHealth
import io.github.lonemoonspace.dayloom.core.ui.BatterySettingsButton
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.ProblemText
import io.github.lonemoonspace.dayloom.core.ui.momentText
import io.github.lonemoonspace.dayloom.core.ui.rememberMinuteTick
import io.github.lonemoonspace.dayloom.core.ui.rememberTimeFormatter
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * How often the app got to look for something to tell in the background, and the longest it had to wait. A phone that stops
 * apps to save power says nothing about it, so this is the only place that explains an alert that came late; when it did
 * happen, the card says when and offers the way to allow it.
 * App 在后台查看有没有要提醒的事一共跑了几次，以及最长等了多久。为了省电停掉 App 的手机什么也不说，所以提醒迟到的原因只有这里能
 * 看到；真的停过时，卡片写明是哪段时间，并给出去允许它的入口。
 */
@Composable
internal fun BackgroundCard(health: BackgroundHealth) {
    val now = rememberMinuteTick()
    val stopped = health.stopped
    InfoCard(title = stringResource(R.string.background_title)) {
        Fact(
            label = health.since?.let { stringResource(R.string.background_since, dayText(it, now)) } ?: stringResource(R.string.background_last_day),
            value = pluralStringResource(R.plurals.background_runs, health.runs, health.runs),
        )
        // With no round yet, the wait so far is not a gap between two. / 一轮都还没有时，等到现在的时间算不上两轮之间的间隔。
        health.longest?.takeIf { health.runs > 0 || stopped != null }?.let {
            Fact(
                label = stringResource(R.string.background_longest),
                value = lengthText(it.length),
                color = if (stopped != null) MaterialTheme.statusColors.red else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (stopped == null) {
            Note(stringResource(R.string.background_note))
        } else {
            ProblemText(stoppedText(stopped, now))
            Note(stringResource(R.string.background_allow))
            BatterySettingsButton()
        }
    }
}

@Composable
private fun Fact(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun stoppedText(gap: BackgroundGap, now: ZonedDateTime): String {
    val from = dayText(gap.from, now)
    val end = gap.to ?: return stringResource(R.string.background_stopped_still, from)
    // The day is written once when both ends share it. / 首尾在同一天时，日子只写一次。
    return if (gap.from.atZone(now.zone).toLocalDate() == end.atZone(now.zone).toLocalDate()) {
        stringResource(R.string.background_stopped_same_day, from, end.atZone(now.zone).format(rememberTimeFormatter()))
    } else {
        stringResource(R.string.background_stopped, from, dayText(end, now))
    }
}

/** "today 14:05", "yesterday 20:40", before that with the date. / 「今天 14:05」「昨天 20:40」，更早的写日期。 */
@Composable
private fun dayText(at: Instant, now: ZonedDateTime): String {
    val local = at.atZone(now.zone)
    val time = local.format(rememberTimeFormatter())
    return when (ChronoUnit.DAYS.between(local.toLocalDate(), now.toLocalDate())) {
        0L -> stringResource(R.string.background_today, time)
        1L -> stringResource(R.string.background_yesterday, time)
        else -> momentText(at.toEpochMilli(), now)
    }
}

/** Hours and minutes, leaving out a part that is zero; a minute at least. / 小时和分钟，为零的部分不写；最少一分钟。 */
@Composable
private fun lengthText(length: Duration): String {
    val hours = length.toHours()
    val minutes = length.toMinutesPart()
    return when {
        hours == 0L -> stringResource(R.string.background_minutes, minutes.coerceAtLeast(1))
        minutes == 0 -> stringResource(R.string.background_hours, hours)
        else -> stringResource(R.string.background_hours_minutes, hours, minutes)
    }
}
