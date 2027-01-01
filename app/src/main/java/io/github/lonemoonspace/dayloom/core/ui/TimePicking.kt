package io.github.lonemoonspace.dayloom.core.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * A time of day, in minutes after midnight, on a button as wide as the widest time needs, with tabular digits, so times
 * line up whatever they are. [description] is what a screen reader says for it, given the time as shown.
 * 一天里的某个时刻（零点后的分钟数）；按钮宽度取最宽的时间所需，数字等宽，无论时间是多少都能对齐。[description] 用显示的时间拼出读屏文字。
 */
@Composable
fun TimeButton(minute: Int, description: (@Composable (time: String) -> String)? = null, onClick: () -> Unit) {
    val formatter = rememberTimeFormatter()
    val text = LocalTime.MIDNIGHT.plusMinutes(minute.toLong()).format(formatter)
    val spoken = description?.invoke(text)
    val style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum")
    val widest = style.widest(WIDEST_TIMES.map { it.format(formatter) })
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .width(maxOf(TIME_BUTTON_WIDTH, widest + TIME_BUTTON_PADDING * 2))
            .semantics { if (spoken != null) contentDescription = spoken },
        contentPadding = PaddingValues(horizontal = TIME_BUTTON_PADDING),
    ) {
        Text(text, style = style, textAlign = TextAlign.Center)
    }
}

/** The width at the usual text size. / 平时字号下的宽度。 */
private val TIME_BUTTON_WIDTH = 96.dp
private val TIME_BUTTON_PADDING = 4.dp

/** Two-digit hours in both halves of the day, for a 12-hour clock. / 上下午各取一个两位数的小时，用于 12 小时制。 */
private val WIDEST_TIMES = listOf(LocalTime.of(0, 30), LocalTime.of(12, 30))

/** Picks a time of day, in minutes after midnight. / 选一天里的某个时刻，以零点后的分钟数计。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(initialMinute: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val state = rememberTimePickerState(
        initialHour = initialMinute / 60 % 24,
        initialMinute = initialMinute % 60,
        is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, CLOCK_FONT_SCALE))) { TimePicker(state) }
        },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.common_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/**
 * The clock face does not grow with the text. Beyond this the hours of a 24-hour clock cover each other; the chosen time
 * stands above it in much larger numbers anyway.
 * 表盘不会随字号变大。超过这个倍数，24 小时制的数字就会互相盖住；而选中的时间本来就用大得多的数字显示在上方。
 */
private const val CLOCK_FONT_SCALE = 1.3f

/** Picks a calendar day; without [initial] none is chosen at first. / 选一个日历日；没有 [initial] 时一开始什么都没选。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(initial: LocalDate?, onDismiss: () -> Unit, onConfirm: (LocalDate) -> Unit) {
    // The picker works in UTC midnights; converting through UTC keeps the chosen calendar day. / 日期选择器以 UTC 零点计；经 UTC 换算才能保持所选的日历日。
    val state = rememberDatePickerState(initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val picked = state.selectedDateMillis
                if (picked == null) onDismiss() else onConfirm(Instant.ofEpochMilli(picked).atZone(ZoneOffset.UTC).toLocalDate())
            }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    ) {
        if (largeText()) {
            val formatter = remember { DatePickerDefaults.dateFormatter() }
            DatePicker(
                state = state,
                dateFormatter = formatter,
                // Material keeps the chosen date on one line and cuts what does not fit; in a smaller style all of it does. / Material 把选中的日期限制在一行，放不下就截断；换小一级的样式就放得下。
                headline = {
                    ProvideTextStyle(MaterialTheme.typography.titleLarge) {
                        DatePickerDefaults.DatePickerHeadline(state.selectedDateMillis, state.displayMode, formatter, Modifier.padding(HEADLINE_PADDING))
                    }
                },
            )
        } else {
            DatePicker(state)
        }
    }
}

/** What Material leaves around its own headline. / Material 自己的标题周围留的空白。 */
private val HEADLINE_PADDING = PaddingValues(start = 24.dp, end = 12.dp, bottom = 12.dp)
