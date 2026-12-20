package io.github.lonemoonspace.dayloom.app.update

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.i18n.asString
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.LocalAppClock
import io.github.lonemoonspace.dayloom.core.ui.SwitchRow
import io.github.lonemoonspace.dayloom.core.ui.currentLocale
import io.github.lonemoonspace.dayloom.core.ui.rememberPatternFormatter
import io.github.lonemoonspace.dayloom.core.ui.rememberTimeFormatter
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors
import io.github.lonemoonspace.dayloom.core.ui.userMessage
import io.github.lonemoonspace.dayloom.core.update.Release
import io.github.lonemoonspace.dayloom.core.update.UpdatePolicy
import io.github.lonemoonspace.dayloom.core.update.UpdateState
import java.time.Instant

/**
 * The Home card for a new version: tapping it opens the details, × closes it for this version.
 * 首页上的新版本卡片：点它打开详情，点 × 后这个版本不再提示。
 */
@Composable
fun UpdateCard(release: Release, onOpen: () -> Unit, onDismiss: () -> Unit) {
    InfoCard(
        title = null,
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.update_card_open), role = Role.Button, onClick = onOpen),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_update),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.update_card_title, release.version), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.update_card_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.update_card_dismiss), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The details of a new version in a bottom sheet. / 底部面板里的新版本详情。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(release: Release, currentVersion: String, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp)
                .navigationBarsPadding(),
        ) {
            UpdateDetails(release, currentVersion, onDismiss)
        }
    }
}

/**
 * The sheet's content, apart from the sheet so it can be drawn on its own. The download goes to the browser: it saves the
 * APK and offers to open it, exactly as on the first install, so the app needs no permission to install packages.
 * 面板的内容，与面板本身分开，便于单独绘制。下载交给浏览器：它保存 APK 并提示打开，和第一次安装时一样，所以 App 不需要安装应用的权限。
 */
@Composable
internal fun ColumnScope.UpdateDetails(release: Release, currentVersion: String, onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    val chinese = currentLocale().language == "zh"
    val notes = remember(release.notes, chinese) { UpdatePolicy.notes(release.notes, chinese) }
    Text(stringResource(R.string.update_sheet_title, release.version), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(
        listOfNotNull(
            release.publishedAt.takeIf { it > 0 }?.let { stringResource(R.string.update_released, date(it)) },
            release.apkBytes.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(LocalContext.current, it) },
            stringResource(R.string.update_sheet_current, currentVersion),
        ).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (notes.isNotEmpty()) {
        Text(
            stringResource(R.string.update_sheet_whats_new),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
        )
        notes.forEach { item ->
            Row(Modifier.padding(bottom = 6.dp)) {
                Text("•", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(14.dp))
                Text(item, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
    }
    if (release.pageUrl.isNotEmpty()) {
        // No side padding, so the link lines up with the notes above it. / 不留左右内边距，链接与上面的说明左对齐。
        TextButton(onClick = { uri.openSafely(release.pageUrl) }, contentPadding = PaddingValues(vertical = 8.dp)) {
            Text(stringResource(R.string.update_sheet_github))
        }
    }
    Text(
        stringResource(if (release.apkUrl.isNotEmpty()) R.string.update_sheet_hint else R.string.update_sheet_hint_page),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_sheet_later)) }
        Button(onClick = { uri.openSafely(release.apkUrl.ifEmpty { release.pageUrl }) }) {
            Icon(painterResource(R.drawable.ic_update), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (release.apkUrl.isNotEmpty()) {
                    stringResource(R.string.update_sheet_download, release.version)
                } else {
                    stringResource(R.string.update_sheet_open_page)
                },
            )
        }
    }
}

/**
 * The update part of the About card: what the last check found, the button to check now, and the automatic-check switch.
 * 「关于」卡片里的更新部分：上次检查的结果、立即检查的按钮，以及自动检查的开关。
 */
@Composable
fun UpdateSection(
    state: UpdateState,
    autoCheck: Boolean,
    currentVersion: String,
    onCheck: () -> Unit,
    onAutoCheck: (Boolean) -> Unit,
) {
    var showing by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (state) {
            UpdateState.Checking -> {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.update_checking), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
            is UpdateState.Available -> {
                StatusLines(
                    title = stringResource(R.string.update_available, state.release.version),
                    detail = state.release.publishedAt.takeIf { it > 0 }?.let { stringResource(R.string.update_released, date(it)) },
                    highlight = true,
                )
                FilledTonalButton(onClick = { showing = true }) { Text(stringResource(R.string.update_view)) }
            }
            is UpdateState.UpToDate -> {
                StatusLines(title = stringResource(R.string.update_latest), detail = checkedAt(state.checkedAt))
                TextButton(onClick = onCheck) { Text(stringResource(R.string.update_check)) }
            }
            is UpdateState.Failed -> {
                StatusLines(title = stringResource(R.string.update_failed), detail = failure(state.error), failed = true)
                TextButton(onClick = onCheck) { Text(stringResource(R.string.update_retry)) }
            }
            UpdateState.Unchecked -> {
                StatusLines(title = stringResource(R.string.update_unchecked), detail = null)
                TextButton(onClick = onCheck) { Text(stringResource(R.string.update_check)) }
            }
        }
    }
    SwitchRow(
        label = stringResource(R.string.update_auto),
        checked = autoCheck,
        onCheckedChange = onAutoCheck,
        summary = stringResource(R.string.update_auto_summary),
    )
    if (showing && state is UpdateState.Available) UpdateSheet(state.release, currentVersion) { showing = false }
}

@Composable
private fun RowScope.StatusLines(title: String, detail: String?, highlight: Boolean = false, failed: Boolean = false) {
    Column(Modifier.weight(1f)) {
        Text(
            title,
            // The size of the switch label below, so the two rows read as one list. / 与下面开关的标题同样大小，两行读起来是同一个列表。
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (highlight) FontWeight.SemiBold else null,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        if (detail != null) {
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.statusColors.red else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * GitHub needs no key, so the general "check the key" text for 403 would mislead: without a key, 403 and 429 mean this
 * network has used up GitHub's hourly allowance. Offline needs no "showing saved data" either.
 * GitHub 不需要 Key，通用的 403「请检查 Key」会误导人：不带 Key 时，403 与 429 表示这个网络用完了 GitHub 每小时的额度。
 * 离线时也不用说「显示的是保存的数据」。
 */
@Composable
private fun failure(error: AppError): String = when {
    error is AppError.Offline -> stringResource(R.string.update_failed_offline)
    error is AppError.Http && (error.code == 403 || error.code == 429) -> stringResource(R.string.update_failed_limited)
    else -> error.userMessage().asString()
}

/** "20 Dec" / 「12月20日」 in the app's zone. / 按 App 时区显示的日期。 */
@Composable
private fun date(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(LocalAppClock.current.now().zone).format(rememberPatternFormatter("MMMd"))

/** Today only the time, otherwise the date too. / 今天只写时间，其他日子加上日期。 */
@Composable
private fun checkedAt(millis: Long): String {
    val now = LocalAppClock.current.now()
    val at = Instant.ofEpochMilli(millis).atZone(now.zone)
    val time = at.format(rememberTimeFormatter())
    return if (at.toLocalDate() == now.toLocalDate()) {
        stringResource(R.string.update_checked_today, time)
    } else {
        stringResource(R.string.update_checked_on, at.format(rememberPatternFormatter("MMMd")) + " " + time)
    }
}

/** Compose rethrows "no app can open this" as IllegalArgumentException; then there is nothing to do. / 没有 App 能打开链接时 Compose 抛出 IllegalArgumentException；此时无事可做。 */
private fun UriHandler.openSafely(url: String) {
    try {
        openUri(url)
    } catch (_: IllegalArgumentException) {
        // Nothing to open with. / 没有可以打开的 App。
    }
}
