package io.github.lonemoonspace.dayloom.feature.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.module.FeatureModule
import io.github.lonemoonspace.dayloom.core.module.HomeCard
import io.github.lonemoonspace.dayloom.core.module.ModuleContext
import io.github.lonemoonspace.dayloom.core.module.ModuleInstance
import io.github.lonemoonspace.dayloom.core.module.SettingsSection
import io.github.lonemoonspace.dayloom.core.notify.BriefContributor
import io.github.lonemoonspace.dayloom.core.notify.ChannelSpec
import io.github.lonemoonspace.dayloom.core.ui.SwitchRow
import io.github.lonemoonspace.dayloom.feature.calendar.data.LunarJavaProvider
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Anniversary
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryPolicy
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryRule
import io.github.lonemoonspace.dayloom.feature.calendar.domain.HolidayCountry
import io.github.lonemoonspace.dayloom.feature.calendar.domain.briefLine
import io.github.lonemoonspace.dayloom.feature.calendar.ui.AnniversarySettings
import io.github.lonemoonspace.dayloom.feature.calendar.ui.CalendarHeader
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/**
 * The date header at the top of the home screen: clock, date, ISO week, optional Chinese lunar calendar, the holidays of
 * the chosen countries, and the user's own birthdays and anniversaries (solar or lunar) with opt-in reminders. Everything
 * is computed locally, so it has no data source.
 * 首页顶部的日期页头：时钟、日期、ISO 周数、可选的中国农历、所选国家的节日，以及用户自己的生日和纪念日（公历或农历）与可选的提醒。
 * 全部本地计算，所以没有数据来源。
 */
object CalendarModule : FeatureModule {
    override val id = "calendar"
    override val title = R.string.calendar_title
    override val summary = R.string.calendar_summary
    override val icon = R.drawable.ic_calendar
    override val defaultEnabled = true
    override val notificationIds = 5_000..5_999

    override fun create(ctx: ModuleContext): ModuleInstance = CalendarInstance(ctx)
}

@Serializable
data class CalendarSettings(
    /** Reserved for migrations after v1.0.0. / 预留给 v1.0.0 之后的迁移。 */
    val version: Int = 1,
    val showLunar: Boolean = false,
    val holidayCountries: Set<HolidayCountry> = emptySet(),
    val anniversaries: List<Anniversary> = emptyList(),
    /** Opt-in, off by default like every notification (design §7.4). / 选择加入，与所有通知一样默认关闭（设计文档 §7.4）。 */
    val notifyAnniversaries: Boolean = false,
)

private class CalendarInstance(private val ctx: ModuleContext) : ModuleInstance {
    private val settingsStore = ctx.settings(CalendarSettings.serializer(), CalendarSettings())
    private val lunar = LunarJavaProvider()

    private val channel = ChannelSpec("anniversaries", R.string.calendar_anniv_channel, R.string.calendar_anniv_channel_description)

    /** Saved in appScope so leaving the screen right away does not cancel the write. / 在 appScope 里保存，立刻离开页面也不会取消写入。 */
    private fun update(transform: (CalendarSettings) -> CalendarSettings) {
        ctx.appScope.launch { settingsStore.update(transform) }
    }

    init {
        // Withdraws the notification of an entry that was deleted or given another date, whichever screen made the change.
        // 条目被删除或改了日期时撤下它的通知，不管改动来自哪个界面。
        ctx.appScope.launch {
            var before: List<Anniversary>? = null
            settingsStore.flow.map { it.anniversaries }.distinctUntilChanged().collect { entries ->
                before?.let { old -> AnniversaryPolicy.outdated(old, entries).forEach { ctx.cancelNotification(slot(it)) } }
                before = entries
            }
        }
    }

    /** One slot per entry; `day<n>` takes the smallest unused n, so slots only repeat past 1,000 entries. / 每个条目一个位置；`day<n>` 取最小未用的 n，超过 1000 个条目才会重复。 */
    private fun slot(entry: Anniversary) = AnniversaryPolicy.idNumber(entry.id) % NOTIFICATION_SLOTS

    override val settingsStatus: Flow<UiText?> = settingsStore.flow.map { s ->
        s.anniversaries.size.takeIf { it > 0 }?.let { UiText.Plural(R.plurals.calendar_anniv_count, it) }
    }

    // First by default: it is the page header. / 默认排第一：它是页头。
    override val homeCards = listOf(
        HomeCard(key = "header", title = R.string.calendar_title, defaultOrder = 0) {
            val settings by settingsStore.flow.collectAsStateWithLifecycle(initialValue = null)
            settings?.let { CalendarHeader(it.showLunar, it.holidayCountries, it.anniversaries, lunar) }
        },
    )

    override val settingsSections = listOf(
        SettingsSection { Settings() },
        SettingsSection(title = R.string.calendar_anniv_section) {
            AnniversarySettings(settingsStore.flow, lunar, ctx.channelId(channel.name), ::update)
        },
    )

    override val brief = BriefContributor { now -> briefLine(settingsStore.get().anniversaries, now.toLocalDate(), lunar) }

    override val notificationChannels = listOf(channel)

    override val notificationRules = listOf(
        AnniversaryRule(
            enabled = { settingsStore.get().notifyAnniversaries },
            entries = { settingsStore.get().anniversaries },
            lunar = lunar,
            channelId = ctx.channelId(channel.name),
            deepLink = ctx.deepLink,
            notificationId = { ctx.notificationId(slot(it)) },
        ),
    )

    @Composable
    private fun Settings() {
        val saved by settingsStore.flow.collectAsStateWithLifecycle(initialValue = CalendarSettings())
        SwitchRow(
            label = stringResource(R.string.calendar_show_lunar),
            summary = stringResource(R.string.calendar_show_lunar_summary),
            checked = saved.showLunar,
            onCheckedChange = { on -> update { it.copy(showLunar = on) } },
        )
        HolidayCountry.entries.forEach { country ->
            SwitchRow(
                label = stringResource(
                    R.string.calendar_holidays_of,
                    stringResource(
                        when (country) {
                            HolidayCountry.CN -> R.string.calendar_country_china
                            HolidayCountry.NO -> R.string.calendar_country_norway
                        },
                    ),
                ),
                checked = country in saved.holidayCountries,
                onCheckedChange = { on ->
                    update { it.copy(holidayCountries = if (on) it.holidayCountries + country else it.holidayCountries - country) }
                },
            )
        }
    }

    private companion object {
        const val NOTIFICATION_SLOTS = 1_000
    }
}
