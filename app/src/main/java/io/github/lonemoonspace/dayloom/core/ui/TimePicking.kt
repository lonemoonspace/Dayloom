package io.github.lonemoonspace.dayloom.core.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R
import java.time.LocalTime

/**
 * A time of day, in minutes after midnight, on a fixed-width button with tabular digits, so times line up whatever they are.
 * [description] is what a screen reader says for it, given the time as shown.
 * 一天里的某个时刻（零点后的分钟数），定宽、等宽数字的按钮，无论时间是多少都能对齐。[description] 用显示的时间拼出读屏文字。
 */
@Composable
fun TimeButton(minute: Int, description: (@Composable (time: String) -> String)? = null, onClick: () -> Unit) {
    val text = LocalTime.MIDNIGHT.plusMinutes(minute.toLong()).format(rememberTimeFormatter())
    val spoken = description?.invoke(text)
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.width(TIME_BUTTON_WIDTH).semantics { if (spoken != null) contentDescription = spoken },
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), textAlign = TextAlign.Center)
    }
}

/** Wide enough for "12:30 PM" in a 12-hour locale. / 足够放下 12 小时制的「12:30 PM」。 */
private val TIME_BUTTON_WIDTH = 96.dp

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
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.common_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
