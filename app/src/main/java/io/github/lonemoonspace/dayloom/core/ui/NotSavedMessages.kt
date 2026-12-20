package io.github.lonemoonspace.dayloom.core.ui

import android.text.format.DateFormat
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.i18n.resolve
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/**
 * Shows each failed save as a message at the bottom of the screen, long enough to read, with a button to close it; a newer
 * failure replaces the one showing.
 * 把每次保存失败显示成屏幕底部的一条提示，停留得够读完，也可以点按钮关掉；新的失败会替换正在显示的那条。
 */
@Composable
fun NotSavedMessages(failures: Flow<AppError>, host: SnackbarHostState) {
    val resources = LocalResources.current
    val clock24 = DateFormat.is24HourFormat(LocalContext.current)
    LaunchedEffect(failures, host, resources, clock24) {
        failures.collectLatest { error ->
            host.showSnackbar(error.notSavedMessage().resolve(resources, clock24), withDismissAction = true, duration = SnackbarDuration.Long)
        }
    }
}
