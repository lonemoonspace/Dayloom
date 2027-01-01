package io.github.lonemoonspace.dayloom.feature.traffic.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.location.Place
import io.github.lonemoonspace.dayloom.core.location.PlacesPolicy
import io.github.lonemoonspace.dayloom.core.routine.RoutinePolicy
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import io.github.lonemoonspace.dayloom.core.ui.ErrorLine
import io.github.lonemoonspace.dayloom.core.ui.rememberMinuteTick
import io.github.lonemoonspace.dayloom.core.ui.FlipButton
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.SkeletonLines
import io.github.lonemoonspace.dayloom.core.ui.StatusChip
import io.github.lonemoonspace.dayloom.core.ui.keepUnits
import io.github.lonemoonspace.dayloom.core.ui.placeTitle
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors
import io.github.lonemoonspace.dayloom.core.ui.updatedAgo
import io.github.lonemoonspace.dayloom.feature.traffic.domain.Direction
import io.github.lonemoonspace.dayloom.feature.traffic.domain.TrafficLevel
import io.github.lonemoonspace.dayloom.feature.traffic.domain.TrafficPolicy
import io.github.lonemoonspace.dayloom.feature.traffic.domain.TrafficStatus
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Driving time with a congestion chip, distance and the delay over free flow; tapping opens the route in a maps app.
 * 驾车时间、拥堵徽标、距离与相对畅通时的延误；点按在地图 App 里打开路线。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrafficCard(
    snapshot: Snapshot<TrafficStatus>?,
    error: AppError?,
    isStale: (Snapshot<TrafficStatus>, Instant) -> Boolean,
    from: Place?,
    to: Place?,
    flippedAtMillis: Long = 0,
    onFlip: (() -> Unit)? = null,
) {
    val status = snapshot?.value
    val context = LocalContext.current
    val now = rememberMinuteTick()
    // The direction comes from the data actually shown; before it arrives, from the clock and the manual flip, so the title
    // does not change once it does. A flip turns at once: the direction is part of the source's key, so the snapshot of
    // the other direction stops being offered the moment the setting changes.
    // 方向以实际显示的数据为准；数据到来之前按时钟与手动掉头定，数据到了标题也不会变。掉头立刻生效：方向是来源 key 的一部分，
    // 设置一变，另一个方向的快照就不再提供。
    val direction = status?.direction ?: TrafficPolicy.direction(now, flippedAtMillis)
    val (origin, destination) = if (direction == Direction.BACK_HOME) Pair(to, from) else Pair(from, to)
    val route = if (origin != null && destination != null) {
        stringResource(R.string.traffic_card_title, placeTitle(origin), placeTitle(destination))
    } else {
        null
    }
    val openLabel = stringResource(R.string.traffic_open_maps)
    InfoCard(
        title = stringResource(R.string.traffic_title),
        icon = R.drawable.ic_traffic,
        subtitle = route,
        stale = snapshot?.let { isStale(it, now.toInstant()) } == true,
        meta = snapshot?.let { updatedAgo(it.fetchedAt, now) },
        titleAction = if (origin != null && destination != null && onFlip != null) {
            { FlipButton(RoutinePolicy.isFlipped(now, flippedAtMillis), route, onFlip) }
        } else {
            null
        },
        modifier = if (status != null && origin != null && destination != null) {
            Modifier.clickable(onClickLabel = openLabel) { openMaps(context, origin, destination) }
        } else {
            Modifier
        },
    ) {
        if (status != null) {
            val color = when (status.level) {
                TrafficLevel.CLEAR -> MaterialTheme.statusColors.green
                TrafficLevel.SLIGHT -> MaterialTheme.statusColors.amber
                TrafficLevel.MODERATE -> MaterialTheme.statusColors.orange
                TrafficLevel.SEVERE -> MaterialTheme.statusColors.red
                TrafficLevel.UNKNOWN -> MaterialTheme.statusColors.gray
            }
            // The distance starts a new line when it does not fit, rather than being squeezed letter by letter.
            // 距离放不下时另起一行，而不是被挤成一个字母一行。
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(minutes(status.durationSec), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    StatusChip(stringResource(levelText(status.level)), color)
                }
                Text(
                    text = String.format(Locale.ROOT, "%.1f km", status.distanceMeters / 1000.0).keepUnits(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (status.level != TrafficLevel.UNKNOWN) {
                val slower = stringResource(R.string.traffic_slower, minutes(status.delaySec)).takeIf { status.delaySec > TrafficPolicy.CLEAR_MAX_SEC }
                val usual = stringResource(R.string.traffic_free_flow, minutes(status.staticDurationSec)) + if (slower != null) " · " else ""
                Text(
                    text = buildAnnotatedString {
                        append(usual.keepUnits())
                        if (slower != null) withStyle(SpanStyle(color = MaterialTheme.statusColors.amber)) { append(slower.keepUnits()) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (error == null) {
            SkeletonLines()
        }
        if (error != null) ErrorLine(error)
    }
}

/** Whole minutes, at least 1, so a short trip never reads "0 min". / 整分钟，至少 1，短途不会显示「0 分钟」。 */
internal fun wholeMinutes(seconds: Long): Int = (seconds / 60.0).roundToInt().coerceAtLeast(1)

@Composable
private fun minutes(seconds: Long): String {
    val value = wholeMinutes(seconds)
    return pluralStringResource(R.plurals.traffic_minutes, value, value)
}

internal fun levelText(level: TrafficLevel): Int = when (level) {
    TrafficLevel.CLEAR -> R.string.traffic_clear
    TrafficLevel.SLIGHT -> R.string.traffic_slight
    TrafficLevel.MODERATE -> R.string.traffic_moderate
    TrafficLevel.SEVERE -> R.string.traffic_severe
    TrafficLevel.UNKNOWN -> R.string.traffic_unknown
}

/** Google Maps directions URL; any maps app or a browser can open it. / Google 地图路线链接；任何地图 App 或浏览器都能打开。 */
private fun openMaps(context: Context, origin: Place, destination: Place) {
    fun point(p: Place) = PlacesPolicy.formatCoordinate(p.lat) + "," + PlacesPolicy.formatCoordinate(p.lon)
    val uri = "https://www.google.com/maps/dir/?api=1&origin=${point(origin)}&destination=${point(destination)}&travelmode=driving".toUri()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
        // No app can open links; nothing sensible to do. / 没有能打开链接的 App；无事可做。
    }
}
