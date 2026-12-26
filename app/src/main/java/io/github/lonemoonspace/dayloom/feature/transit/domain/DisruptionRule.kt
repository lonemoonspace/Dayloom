package io.github.lonemoonspace.dayloom.feature.transit.domain

import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.notify.AppNotification
import io.github.lonemoonspace.dayloom.core.notify.JsonStateCodec
import io.github.lonemoonspace.dayloom.core.notify.NotificationRule
import io.github.lonemoonspace.dayloom.core.notify.RuleDecision
import io.github.lonemoonspace.dayloom.core.notify.RuleInput
import io.github.lonemoonspace.dayloom.core.notify.StateCodec
import io.github.lonemoonspace.dayloom.core.refresh.RefreshReport
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Commute disruptions: tells the user when the next option is cancelled or heavily delayed, in the alert windows set on the
 * route and when it leaves soon, and follows that trip until it leaves ([DisruptionPolicy]). Only acts on a commute snapshot
 * refreshed in this round, so stale data never notifies.
 * 通勤异常：下一个方案被取消或严重延误时通知用户，只在路线设定的提醒时段里且它即将发车时，并一直跟到那班车开走（[DisruptionPolicy]）。
 * 只在本轮刷新成功的通勤快照上判断，过期数据绝不触发通知。
 */
class DisruptionRule(
    /** One rule per commute route, e.g. `train_disruption`. / 每条通勤路线一条规则，如 `train_disruption`。 */
    override val name: String,
    private val route: Flow<CommuteRoute>,
    private val refreshed: (RefreshReport) -> Boolean,
    private val trips: suspend () -> CommuteTrips?,
    private val channelId: String,
    private val deepLink: String,
    private val notificationId: Int,
) : NotificationRule<DisruptionState> {

    override val codec: StateCodec<DisruptionState> = JsonStateCodec(DisruptionState.serializer(), DisruptionState())

    override val enabled: Flow<Boolean> = route.map { it.notify }

    override suspend fun evaluate(input: RuleInput, previous: DisruptionState): RuleDecision<DisruptionState> {
        if (!refreshed(input.report)) return RuleDecision(previous)
        val snapshot = trips() ?: return RuleDecision(previous)
        // No fetchedAt: the rule only runs right after this round refreshed the snapshot, so nothing past is unconfirmed
        // beyond the time the round itself took.
        // 不传 fetchedAt：规则只在本轮刷新完快照之后才运行，除了这一轮本身花的时间，不会有过点却未确认的车。
        val upcoming = TransitPolicy.visibleOptions(snapshot.current, input.now, Int.MAX_VALUE)
        val decision = DisruptionPolicy.evaluate(upcoming, input.now, route.first(), previous)
        return RuleDecision(
            decision.state,
            listOfNotNull(decision.alert?.let { notification(it, snapshot.mode, input.now.zone) }),
            cancel = if (decision.takeDown) listOf(notificationId) else emptyList(),
        )
    }

    private fun notification(alert: DisruptionPolicy.Alert, mode: CommuteMode, zone: ZoneId): AppNotification {
        val line = alert.leg.line
        val at = clock(Instant.ofEpochMilli(alert.leg.aimedDeparture), zone)
        val leaves = clock(alert.departure, zone)
        val body = when {
            alert.delay == DisruptionPolicy.CANCELLED -> UiText.Res(R.string.transit_notify_cancelled, listOf(line, at))
            alert.delay == 0 -> UiText.Res(if (alert.tone == AlertTone.RUNNING_AGAIN) R.string.transit_notify_runs else R.string.transit_notify_on_time, listOf(line, at))
            else -> UiText.Plural(
                if (alert.tone == AlertTone.LESS_LATE) R.plurals.transit_notify_less_late else R.plurals.transit_notify_delayed,
                alert.delay,
                listOf(line, at, alert.delay, leaves),
            )
        }
        return AppNotification(
            id = notificationId,
            channelId = channelId,
            title = UiText.Res(title(alert.tone, mode)),
            body = body,
            deepLink = deepLink,
            delivery = alert.delivery,
            until = alert.departure.plus(LINGER),
        )
    }

    private fun title(tone: AlertTone, mode: CommuteMode): Int = when (mode) {
        CommuteMode.OUTBOUND -> when (tone) {
            AlertTone.TROUBLE -> R.string.transit_notify_to_work
            AlertTone.LESS_LATE -> R.string.transit_notify_less_late_to_work
            AlertTone.RUNNING_AGAIN -> R.string.transit_notify_runs_to_work
        }
        CommuteMode.INBOUND -> when (tone) {
            AlertTone.TROUBLE -> R.string.transit_notify_back_home
            AlertTone.LESS_LATE -> R.string.transit_notify_less_late_back_home
            AlertTone.RUNNING_AGAIN -> R.string.transit_notify_runs_back_home
        }
    }

    private fun clock(at: Instant, zone: ZoneId) = UiText.Time(at.atZone(zone).toLocalTime().withSecond(0).withNano(0))

    companion object {
        /**
         * How long an alert outlives the departure it names. A late train often slips by a few minutes more, and an alert the
         * system has already taken down cannot be corrected: putting it up again would also bring back one that was swiped away.
         * 过了文字里的发车时刻，提醒还留这么久。晚点的车常常又拖几分钟，而系统已经撤下的提醒没法再改正：重新放上去的话，被划掉的也会跟着
         * 回来。
         */
        val LINGER: Duration = Duration.ofMinutes(5)
    }
}
