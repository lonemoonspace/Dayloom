package io.github.lonemoonspace.dayloom.feature.weather.domain

import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.notify.AppNotification
import io.github.lonemoonspace.dayloom.core.notify.Delivery
import io.github.lonemoonspace.dayloom.core.notify.JsonStateCodec
import io.github.lonemoonspace.dayloom.core.notify.NotificationRule
import io.github.lonemoonspace.dayloom.core.notify.RuleDecision
import io.github.lonemoonspace.dayloom.core.notify.RuleInput
import io.github.lonemoonspace.dayloom.core.notify.StateCodec
import io.github.lonemoonspace.dayloom.core.refresh.RefreshReport
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer

/**
 * MET warnings for the weather place; opt-in. A new warning or a raised level rings ([WarningPolicy.toNotify]); a lowered
 * level, a moved period or one of several ending only rewrites the notification, and it goes when the last one is over. Only
 * acts on a snapshot refreshed in this round.
 * 天气地点的 MET 预警；需用户开启。新的预警或级别升高时响铃（[WarningPolicy.toNotify]）；降级、改时间、几条里结束一条都只改写通知，
 * 最后一条结束时通知消失。只在本轮刷新成功的快照上判断。
 */
class WarningRule(
    override val enabled: Flow<Boolean>,
    private val refreshed: (RefreshReport) -> Boolean,
    private val warnings: suspend () -> WeatherWarnings?,
    private val channelId: String,
    private val deepLink: String,
    private val notificationId: Int,
) : NotificationRule<List<ToldWarning>> {

    override val name = "warnings"

    override val codec: StateCodec<List<ToldWarning>> = JsonStateCodec(ListSerializer(ToldWarning.serializer()), emptyList())

    override suspend fun evaluate(input: RuleInput, previous: List<ToldWarning>): RuleDecision<List<ToldWarning>> {
        if (!refreshed(input.report)) return RuleDecision(previous)
        val snapshot = warnings() ?: return RuleDecision(previous)
        val active = WarningPolicy.active(snapshot.warnings, input.now)
        val (news, told) = WarningPolicy.toNotify(active, previous, input.now)
        if (active.isEmpty()) return RuleDecision(told, cancel = if (previous.isEmpty()) emptyList() else listOf(notificationId))
        // All of them, because there is only one notification; the news goes first. / 通知只有一条，所以全部列出，新的在前。
        val listed = news + (active - news.toSet())
        return RuleDecision(told, listOf(notification(listed, input, if (news.isEmpty()) Delivery.UPDATE else Delivery.RING)))
    }

    private fun notification(warnings: List<WeatherWarning>, input: RuleInput, delivery: Delivery) = AppNotification(
        id = notificationId,
        channelId = channelId,
        title = if (warnings.size == 1) WarningText.title(warnings.first()) else UiText.Res(R.string.weather_warning_notify_title),
        body = warnings.singleOrNull()?.let { WarningText.span(WarningPolicy.window(it, input.now), input.now) }
            ?: UiText.Lines(warnings.map { WarningText.line(it, input.now) }),
        deepLink = deepLink,
        delivery = delivery,
        until = Instant.ofEpochMilli(warnings.maxOf { it.end }),
    )
}
