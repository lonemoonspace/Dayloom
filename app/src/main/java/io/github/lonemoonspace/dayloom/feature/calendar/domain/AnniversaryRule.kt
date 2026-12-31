package io.github.lonemoonspace.dayloom.feature.calendar.domain

import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.notify.AppNotification
import io.github.lonemoonspace.dayloom.core.notify.Delivery
import io.github.lonemoonspace.dayloom.core.notify.JsonStateCodec
import io.github.lonemoonspace.dayloom.core.notify.NotificationRule
import io.github.lonemoonspace.dayloom.core.notify.RuleDecision
import io.github.lonemoonspace.dayloom.core.notify.RuleInput
import io.github.lonemoonspace.dayloom.core.notify.StateCodec
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

/**
 * Birthday and anniversary reminders. Reads only the calendar module's own list; needs no data source.
 * 生日与纪念日提醒。只读日历模块自己的列表，不依赖任何数据来源。
 */
class AnniversaryRule(
    override val enabled: Flow<Boolean>,
    private val entries: suspend () -> List<Anniversary>,
    private val lunar: LunarProvider,
    private val channelId: String,
    private val deepLink: String,
    private val notificationId: (Anniversary) -> Int,
) : NotificationRule<AnniversaryPolicy.NotifiedState> {

    override val name = "anniversaries"

    override val codec: StateCodec<AnniversaryPolicy.NotifiedState> =
        JsonStateCodec(AnniversaryPolicy.NotifiedState.serializer(), AnniversaryPolicy.NotifiedState())

    override suspend fun evaluate(
        input: RuleInput,
        previous: AnniversaryPolicy.NotifiedState,
    ): RuleDecision<AnniversaryPolicy.NotifiedState> {
        val decision = AnniversaryPolicy.evaluate(entries(), input.now.toLocalDateTime(), lunar, previous)
        val zone = input.now.zone
        return RuleDecision(
            decision.newState,
            // The day itself is a new reminder under the same id and rings again. / 当天那条是同一 id 下的新提醒，会再响一次。
            decision.reminders.map { notification(it.occurrence, Delivery.RING, zone) } + decision.updates.map { notification(it, Delivery.UPDATE, zone) },
        )
    }

    private fun notification(o: Occurrence, delivery: Delivery, zone: ZoneId) = AppNotification(
        id = notificationId(o.entry),
        channelId = channelId,
        title = headline(o),
        body = details(o),
        deepLink = deepLink,
        delivery = delivery,
        // Over when the day is. / 当天过完就结束。
        until = o.date.plusDays(1).atStartOfDay(zone).toInstant(),
    )
}

/** "Mum's birthday in 3 days"; the notification title and the brief line. / 「妈妈生日还有 3 天」；通知标题与简报的一行。 */
internal fun headline(o: Occurrence): UiText {
    val name = o.entry.name
    return when (o.daysUntil) {
        0 -> UiText.Res(R.string.calendar_anniv_notify_today, listOf(name))
        1 -> UiText.Res(R.string.calendar_anniv_notify_tomorrow, listOf(name))
        else -> UiText.Plural(R.plurals.calendar_anniv_notify_days, o.daysUntil, listOf(name, o.daysUntil))
    }
}

/**
 * "Lunar 11/2 · Thu, Dec 10 · turns 61", with the day actually kept; parts that do not apply are left out.
 * 「农历冬月初二 · 12月10日周四 · 61 岁」，写实际过的那天；不适用的部分省略。
 */
internal fun details(o: Occurrence): UiText {
    val parts = listOfNotNull(
        if (o.entry.calendar == CalendarSystem.LUNAR) lunarDateText(o.entry.month, o.day, o.leapMonth) else null,
        UiText.Day(o.date),
        yearsText(o),
    )
    return parts.reduce { a, b -> UiText.Res(R.string.calendar_anniv_join, listOf(a, b)) }
}

/** "turns 61" or "4 years"; null when the first year is unknown. / 「61 岁」或「4 周年」；不知道起始年份时为 null。 */
fun yearsText(o: Occurrence): UiText? = o.years?.let { n ->
    when (o.entry.kind) {
        AnniversaryKind.BIRTHDAY -> UiText.Plural(R.plurals.calendar_anniv_age, n)
        AnniversaryKind.ANNIVERSARY -> UiText.Plural(R.plurals.calendar_anniv_years, n)
    }
}

/** "农历冬月初二" / "Lunar 11/2", with the leap prefix when it applies. / 「农历冬月初二」，闰月加「闰」。 */
fun lunarDateText(month: Int, day: Int, leap: Boolean): UiText {
    val monthName = UiText.Item(R.array.calendar_lunar_months, month - 1)
    val monthText = if (leap) UiText.Res(R.string.calendar_lunar_leap_month, listOf(monthName)) else monthName
    val date = UiText.Res(R.string.calendar_lunar_date, listOf(monthText, UiText.Item(R.array.calendar_lunar_days, day - 1)))
    return UiText.Res(R.string.calendar_anniv_lunar, listOf(date))
}

/** The brief line: the soonest entry, and how many more there are. / 简报的一行：最近的条目，以及另外还有几个。 */
internal fun briefLine(entries: List<Anniversary>, today: LocalDate, lunar: LunarProvider): UiText? {
    val due = AnniversaryPolicy.briefItems(entries, today, lunar)
    val first = headline(due.firstOrNull() ?: return null)
    val more = due.size - 1
    return if (more == 0) first else UiText.Plural(R.plurals.calendar_anniv_brief_more, more, listOf(first, more))
}
