package io.github.lonemoonspace.dayloom.core.notify

import android.Manifest
import android.text.format.DateFormat
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.resolve
import io.github.lonemoonspace.dayloom.core.time.AppClock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Posts [AppNotification]s. Tapping opens the deep link, the same path as navigating inside the app.
 * 发出 [AppNotification]。点击打开深链，与在 App 内导航走同一条路径。
 */
class NotificationSender(private val context: Context, private val clock: AppClock) : Notifier {

    private val manager get() = NotificationManagerCompat.from(context)

    override fun send(notification: AppNotification, rule: String) {
        // Without the runtime permission, skip silently: revoking it is the user's choice, not an error.
        // 没有运行时权限时静默跳过：撤销权限是用户的选择，不是错误。
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val resources = context.resources
        val clock24 = DateFormat.is24HourFormat(context)
        val wanted = ShownNotification(
            title = notification.title.resolve(resources, clock24),
            body = notification.body.resolve(resources, clock24),
            // As precise as it is kept in the extras, or it would never equal what is shown. / 与 extras 里存的精度一致，否则永远不等于已显示的那条。
            until = notification.until?.truncatedTo(ChronoUnit.MILLIS),
        )
        val now = clock.instant()
        when (DeliveryPolicy.posting(notification.delivery, wanted, shown(notification.id), now)) {
            Posting.ALOUD -> post(notification, wanted, rule, now, silent = false)
            Posting.SILENTLY -> post(notification, wanted, rule, now, silent = true)
            Posting.TAKE_DOWN -> cancel(notification.id)
            Posting.LEAVE -> Unit
        }
    }

    // Checked by the only caller, [send]. / 唯一的调用者 [send] 已经检查过权限。
    @Suppress("MissingPermission")
    private fun post(notification: AppNotification, text: ShownNotification, rule: String, now: Instant, silent: Boolean) {
        val intent = Intent(Intent.ACTION_VIEW, notification.deepLink.toUri()).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getActivity(
            context,
            notification.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, notification.channelId)
            // Must be a single-colour silhouette; the system only uses its alpha. / 必须是单色剪影，系统只取 alpha 通道。
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(text.title)
            .setContentText(text.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text.body))
            .setSilent(silent)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .addExtras(Bundle().apply { putString(EXTRA_RULE, rule) })
        text.until?.let { until ->
            builder.setTimeoutAfter(Duration.between(now, until).toMillis())
            builder.addExtras(Bundle().apply { putLong(EXTRA_UNTIL, until.toEpochMilli()) })
        }
        manager.notify(notification.id, builder.build())
    }

    private fun shown(id: Int): ShownNotification? = manager.activeNotifications.firstOrNull { it.id == id }?.notification?.extras?.let { extras ->
        ShownNotification(
            title = extras.getCharSequence(NotificationCompat.EXTRA_TITLE)?.toString().orEmpty(),
            body = extras.getCharSequence(NotificationCompat.EXTRA_TEXT)?.toString().orEmpty(),
            until = if (extras.containsKey(EXTRA_UNTIL)) Instant.ofEpochMilli(extras.getLong(EXTRA_UNTIL)) else null,
        )
    }

    override fun cancel(id: Int) = manager.cancel(id)

    override fun withdraw(rule: String) = with(manager) {
        activeNotifications.filter { it.notification.extras.getString(EXTRA_RULE) == rule }.forEach { cancel(it.id) }
    }

    private companion object {
        /** Which rule it came from; ids do not tell, because the rules of one module share its range. / 它来自哪条规则；看 id 看不出来，同一模块的规则共用号段。 */
        const val EXTRA_RULE = "dayloom.rule"

        /** [AppNotification.until] again, since what is shown only knows how long it had to live. / 再记一次 [AppNotification.until]，因为已显示的通知只知道自己当时还能留多久。 */
        const val EXTRA_UNTIL = "dayloom.until"
    }
}
