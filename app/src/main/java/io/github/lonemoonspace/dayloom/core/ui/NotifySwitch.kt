package io.github.lonemoonspace.dayloom.core.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.notify.NotificationChannels
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors
import java.time.Duration

/**
 * How long the system lately kept the app from working in the background, when that was long enough for alerts to come late;
 * null when it was not, and where the page itself tells more about it. Provided by the app shell, which keeps the record.
 * 系统最近有多久不让 App 在后台工作，久到提醒会迟到；没这么久，或者页面自己写得更清楚时为 null。由记录这件事的应用外壳提供。
 */
val LocalBackgroundStop = compositionLocalOf<Duration?> { null }

/**
 * The one switch for every kind of notification, so the permission flow exists once. The permission is requested only when
 * the user turns a switch on, never at startup: then the system dialog has an obvious reason. If it is refused the switch
 * stays off. When notifications cannot arrive anyway (permission revoked later, or this channel turned off in the system
 * settings) or come late ([LocalBackgroundStop]), the switch says so and offers the way there. Permission and channel are
 * re-checked on every resume, because the user fixes them outside the app.
 * 所有通知共用的开关，权限流程只写这一处。只在用户打开开关时请求权限，从不在启动时请求：这时系统对话框的来由一目了然。
 * 被拒绝时开关保持关闭。通知本来就到不了时（之后撤销了权限，或在系统设置里关掉了这个渠道），或者会迟到时
 * （[LocalBackgroundStop]），开关会说明并给出入口。权限和渠道每次回到前台都重新检查，因为用户是在 App 之外改的。
 */
@Composable
fun NotifySwitch(label: String, summary: String, checked: Boolean, channelId: String, onCheckedChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val stopped = LocalBackgroundStop.current
    var granted by remember { mutableStateOf(hasPermission(context)) }
    var channelOff by remember(channelId) { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    LifecycleResumeEffect(channelId) {
        granted = hasPermission(context)
        // Granted in the system settings after a refusal: the refusal no longer holds. / 拒绝后又在系统设置里授权：拒绝已不成立。
        if (granted) refused = false
        channelOff = NotificationChannels.isChannelDisabled(context, channelId)
        onPauseOrDispose {}
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        refused = !ok
        if (ok) onCheckedChange(true)
    }
    Column {
        SwitchRow(label = label, summary = summary, checked = checked, onCheckedChange = { on ->
            refused = false
            when {
                !on -> onCheckedChange(false)
                hasPermission(context) -> onCheckedChange(true)
                else -> launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        })
        when {
            refused || (checked && !granted) -> Problem(stringResource(R.string.notify_permission_denied)) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            checked && channelOff -> Problem(stringResource(R.string.notify_channel_off)) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            }
            checked && stopped != null -> {
                ProblemText(stringResource(R.string.notify_background_stopped, stopped.toHours()))
                BatterySettingsButton()
            }
        }
    }
}

@Composable
private fun Problem(text: String, intent: () -> Intent) {
    ProblemText(text)
    SystemSettingsButton(stringResource(R.string.notify_open_settings), intent)
}

/** What keeps notifications from arriving, or from arriving in time. / 是什么让通知到不了，或到得晚。 */
@Composable
fun ProblemText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.statusColors.red)
}

/**
 * Opens this app's page in the system settings, one tap away from its battery settings: Android has no documented way
 * straight to those, and every maker names them differently.
 * 打开系统设置里这个 App 的页面，再点一下就是它的电池设置：Android 没有公开的办法直接打开电池设置，各家手机的叫法也不同。
 */
@Composable
fun BatterySettingsButton() {
    val context = LocalContext.current
    SystemSettingsButton(stringResource(R.string.background_open_battery)) {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    }
}

@Composable
private fun SystemSettingsButton(label: String, intent: () -> Intent) {
    val context = LocalContext.current
    FlushTextButton(onClick = { context.startActivity(intent()) }) { Text(label) }
}

private fun hasPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
