package io.github.lonemoonspace.dayloom.feature.calendar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.i18n.asString
import io.github.lonemoonspace.dayloom.core.ui.NotifySwitch
import io.github.lonemoonspace.dayloom.core.ui.currentLocale
import io.github.lonemoonspace.dayloom.core.ui.rememberMinuteTick
import io.github.lonemoonspace.dayloom.core.ui.rememberPatternFormatter
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors
import io.github.lonemoonspace.dayloom.feature.calendar.CalendarSettings
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Anniversary
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryKind
import io.github.lonemoonspace.dayloom.feature.calendar.domain.AnniversaryPolicy
import io.github.lonemoonspace.dayloom.feature.calendar.domain.CalendarSystem
import io.github.lonemoonspace.dayloom.feature.calendar.domain.LunarProvider
import io.github.lonemoonspace.dayloom.feature.calendar.domain.Occurrence
import io.github.lonemoonspace.dayloom.feature.calendar.domain.lunarDateText
import io.github.lonemoonspace.dayloom.feature.calendar.domain.yearsText
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import kotlinx.coroutines.flow.Flow

/**
 * One line under the date in the header: name and age on the left, when and how far on the right. The day itself is red.
 * 页头日期下面的一行：左边是名字和岁数，右边是日期和倒计时。当天标红。
 */
@Composable
internal fun AnniversaryLine(o: Occurrence) {
    val today = o.daysUntil == 0
    val accent = if (today) MaterialTheme.statusColors.red else null
    // Same text size on both sides, so centring lines them up; the name gives way first, so the countdown is never cut.
    // 两边字号相同，居中即对齐；名字先让位，倒计时永远完整。
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = o.entry.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = accent ?: MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            yearsText(o)?.let {
                Text(
                    text = it.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = accent ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        Text(
            text = if (today) {
                stringResource(R.string.calendar_anniv_today)
            } else {
                stringResource(R.string.calendar_anniv_when, keptText(o), countdown(o.daysUntil))
            },
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = accent ?: MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
private fun countdown(days: Int): String =
    if (days == 1) stringResource(R.string.calendar_anniv_tomorrow) else pluralStringResource(R.plurals.calendar_anniv_in_days, days, days)

/**
 * The day actually kept this time (28 Feb, a lunar 29th, the ordinary month), so it matches the countdown next to it.
 * 这一次实际过的那天（2 月 28 日、农历廿九、平月），与旁边的倒计时一致。
 */
@Composable
private fun keptText(o: Occurrence): String = when (o.entry.calendar) {
    CalendarSystem.LUNAR -> lunarDateText(o.entry.month, o.day, o.leapMonth).asString()
    CalendarSystem.SOLAR -> o.date.format(rememberPatternFormatter("MMMd"))
}

/**
 * "Dec 7" or "农历冬月初二": the date as the user entered it, for the settings list. Out-of-range values (hand-edited data)
 * are clamped rather than crashing the list.
 * 「12月7日」或「农历冬月初二」：设置列表里按用户录入的写。超出范围的值（手改过的数据）夹到范围内，而不是让列表崩溃。
 */
@Composable
private fun dateText(entry: Anniversary): String {
    val month = entry.month.coerceIn(1, 12)
    return when (entry.calendar) {
        CalendarSystem.LUNAR -> lunarDateText(month, entry.day.coerceIn(1, 30), entry.leapMonth).asString()
        // 2000 is a leap year, so 29 February formats too. / 2000 年是闰年，2 月 29 日也能格式化。
        CalendarSystem.SOLAR -> LocalDate.of(2000, month, entry.day.coerceIn(1, Month.of(month).maxLength())).format(rememberPatternFormatter("MMMd"))
    }
}

/**
 * The settings part: the list, soonest first, an add button and the reminder switch. Tapping an entry opens the editor.
 * 设置部分：按下一次日期排序的列表、添加按钮和提醒开关。点一条打开编辑面板。
 */
@Composable
internal fun AnniversarySettings(
    settings: Flow<CalendarSettings>,
    lunar: LunarProvider,
    channelId: String,
    update: ((CalendarSettings) -> CalendarSettings) -> Unit,
) {
    val saved by settings.collectAsStateWithLifecycle(initialValue = CalendarSettings())
    val today = rememberMinuteTick().toLocalDate()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val entries = saved.anniversaries
    val ordered = remember(entries, today) {
        val upcoming = AnniversaryPolicy.upcoming(entries, today, lunar).map { it.entry }
        upcoming + (entries - upcoming.toSet())
    }
    val editLabel = stringResource(R.string.calendar_anniv_edit)
    ordered.forEach { entry ->
        Column(
            Modifier
                .fillMaxWidth()
                // One button for TalkBack: name and details are read together, and it says the tap opens the editor.
                // 对 TalkBack 是一个按钮：名称与说明一起读，并说明点击会打开编辑。
                .semantics(mergeDescendants = true) {}
                .clickable(role = Role.Button, onClickLabel = editLabel) { editing = entry.id }
                .padding(vertical = 6.dp),
        ) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = listOfNotNull(dateText(entry), sinceText(entry), remindText(entry.remindDays))
                    .reduce { a, b -> stringResource(R.string.calendar_anniv_join, a, b) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    TextButton(onClick = { editing = NEW }) { Text(stringResource(R.string.calendar_anniv_add)) }
    NotifySwitch(
        label = stringResource(R.string.calendar_anniv_notify_switch),
        summary = stringResource(R.string.calendar_anniv_notify_switch_summary),
        checked = saved.notifyAnniversaries,
        channelId = channelId,
    ) { on -> update { it.copy(notifyAnniversaries = on) } }
    editing?.let { id ->
        val existing = entries.firstOrNull { it.id == id }
        // Keyed by entry, so the editor's saved fields never carry over from another one. / 按条目区分，编辑面板保存的字段不会串到另一条。
        key(id) {
            Editor(
                initial = existing,
                today = today,
                lunar = lunar,
                onClose = { editing = null },
                onSave = { edited ->
                    editing = null
                    update { s ->
                        // The first keeps the edited entry's id; a second one ("both") gets a fresh id. / 第一条沿用原 id；「都过」的第二条用新 id。
                        val kept = s.anniversaries.filterNot { it.id == existing?.id }
                        val saved = edited.fold(emptyList<Anniversary>()) { acc, entry ->
                            val id = if (acc.isEmpty() && existing != null) existing.id else AnniversaryPolicy.newId(kept + acc)
                            acc + entry.copy(id = id)
                        }
                        s.copy(anniversaries = kept + saved)
                    }
                },
                onDelete = existing?.let { entry ->
                    {
                        editing = null
                        update { s -> s.copy(anniversaries = s.anniversaries.filterNot { it.id == entry.id }) }
                    }
                },
            )
        }
    }
}

@Composable
private fun sinceText(entry: Anniversary): String? = entry.year.takeIf { it > 0 }?.let {
    stringResource(if (entry.kind == AnniversaryKind.BIRTHDAY) R.string.calendar_anniv_born else R.string.calendar_anniv_since, it)
}

@Composable
private fun remindText(days: Int): String = when {
    days < 0 -> stringResource(R.string.calendar_anniv_remind_never)
    days == 0 -> stringResource(R.string.calendar_anniv_remind_on_day)
    else -> pluralStringResource(R.plurals.calendar_anniv_remind_ahead, days, days)
}

/**
 * The bottom-sheet editor, like the to-do one: name, birthday or anniversary, Gregorian or lunar month and day (with a
 * leap-month chip), an optional first year, and how early to remind. Below the date it says when the next one is, which
 * also confirms a lunar date was entered right.
 * 底部弹出的编辑面板，与待办的一致：名称、生日或纪念日、公历或农历的月和日（农历带「闰月」选项）、可选的起始年份、提前几天提醒。
 * 日期下面写出下一次是哪天，顺便确认农历日期没有填错。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Editor(
    initial: Anniversary?,
    today: LocalDate,
    lunar: LunarProvider,
    onClose: () -> Unit,
    onSave: (List<Anniversary>) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val stored = initial ?: Anniversary(month = today.monthValue, day = today.dayOfMonth)
    // Clamped so hand-edited data cannot crash the editor. / 夹到范围内，手改过的数据不会让编辑面板崩溃。
    val start = stored.copy(month = stored.month.coerceIn(1, 12), day = stored.day.coerceIn(1, 31))
    var name by rememberSaveable { mutableStateOf(start.name) }
    var kind by rememberSaveable { mutableStateOf(start.kind) }
    var calendar by rememberSaveable { mutableStateOf(start.calendar) }
    var month by rememberSaveable { mutableStateOf(start.month) }
    var day by rememberSaveable { mutableStateOf(start.day) }
    var leap by rememberSaveable { mutableStateOf(start.leapMonth) }
    var year by rememberSaveable { mutableStateOf(start.year.takeIf { it > 0 }?.toString().orEmpty()) }
    var remind by rememberSaveable { mutableStateOf(start.remindDays) }

    val maxDay = if (calendar == CalendarSystem.LUNAR) 30 else Month.of(month).maxLength()
    val parsedYear = year.trim().takeIf { it.isNotEmpty() }?.let { raw -> raw.toIntOrNull()?.takeIf { it in 1..today.year } }
    val yearOk = year.isBlank() || parsedYear != null
    val draft = Anniversary(
        name = name.trim(),
        kind = kind,
        calendar = calendar,
        month = month,
        day = day.coerceAtMost(maxDay),
        leapMonth = leap && calendar == CalendarSystem.LUNAR,
        year = parsedYear ?: 0,
        remindDays = remind,
    )
    // Keyed on the date fields only, so typing the name does not redo the lunar conversion. / 只依赖日期字段，输入名称时不重算农历。
    val next = remember(calendar, draft.month, draft.day, draft.leapMonth, today) { AnniversaryPolicy.next(draft, today, lunar) }
    val valid = draft.name.isNotEmpty() && yearOk && next != null
    // Asked only when the first day is new or changed, so saving a rename does not ask again. / 只在起始日期是新的或改过时才问，只改名保存不会再问。
    val dateChanged = initial == null || initial.calendar != draft.calendar || initial.month != draft.month ||
        initial.day != draft.day || initial.leapMonth != draft.leapMonth || initial.year != draft.year
    val other = remember(draft.calendar, draft.month, draft.day, draft.leapMonth, draft.year) { AnniversaryPolicy.convert(draft, lunar) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val save: () -> Unit = {
        if (other != null && dateChanged) {
            asking = true
        } else {
            onSave(listOf(draft))
        }
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // Many fields: scrolls, and keeps clear of the keyboard, so Save stays reachable on a small screen or with large text.
        // 字段多：可滚动并避开键盘，小屏或大字号时也点得到保存。
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(AnniversaryPolicy.NAME_MAX) },
                singleLine = true,
                label = { Text(stringResource(R.string.calendar_anniv_name)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Segments(
                labels = listOf(stringResource(R.string.calendar_anniv_birthday), stringResource(R.string.calendar_anniv_anniversary)),
                selected = kind.ordinal,
                onSelect = { kind = AnniversaryKind.entries[it] },
            )
            Segments(
                labels = listOf(stringResource(R.string.calendar_anniv_solar), stringResource(R.string.calendar_anniv_lunar_calendar)),
                selected = calendar.ordinal,
                onSelect = { calendar = CalendarSystem.entries[it] },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val locale = currentLocale()
                val lunarMonths = stringArrayResource(R.array.calendar_lunar_months)
                val lunarDays = stringArrayResource(R.array.calendar_lunar_days)
                val monthNames = if (calendar == CalendarSystem.LUNAR) {
                    lunarMonths.toList()
                } else {
                    Month.entries.map { it.getDisplayName(TextStyle.FULL_STANDALONE, locale) }
                }
                val dayNames = if (calendar == CalendarSystem.LUNAR) lunarDays.toList() else (1..31).map { it.toString() }
                Choice(monthNames, month - 1, Modifier.weight(1f)) { month = it + 1 }
                Choice(dayNames.take(maxDay), day.coerceAtMost(maxDay) - 1, Modifier.weight(1f)) { day = it + 1 }
                if (calendar == CalendarSystem.LUNAR) {
                    FilterChip(selected = leap, onClick = { leap = !leap }, label = { Text(stringResource(R.string.calendar_anniv_leap)) })
                }
            }
            next?.let {
                Text(
                    text = stringResource(R.string.calendar_anniv_next, it.date.format(rememberPatternFormatter("yMMMEd"))),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = year,
                onValueChange = { year = it.filter(Char::isDigit).take(4) },
                singleLine = true,
                isError = !yearOk,
                label = { Text(stringResource(R.string.calendar_anniv_year)) },
                supportingText = if (calendar == CalendarSystem.LUNAR) {
                    { Text(stringResource(R.string.calendar_anniv_year_lunar_hint)) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.calendar_anniv_remind),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Wraps on a narrow screen or with large text, like the other chip rows. / 窄屏或大字号时换行，与其他按钮行一致。
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnniversaryPolicy.REMIND_CHOICES.forEach { days ->
                    FilterChip(selected = remind == days, onClick = { remind = days }, label = { Text(remindChoice(days)) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text(stringResource(R.string.calendar_anniv_delete), color = MaterialTheme.statusColors.red) }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClose) { Text(stringResource(R.string.common_cancel)) }
                TextButton(onClick = save, enabled = valid) { Text(stringResource(R.string.common_save)) }
            }
        }
    }
    if (asking && other != null) {
        WhichDayDialog(draft, other, today, lunar, onBack = { asking = false }, onSave = onSave)
    }
}

/** Which calendar to keep the day by. / 按哪种历法过。 */
private enum class Keep { SOLAR, LUNAR, BOTH }

/**
 * Asked on save when the first day is known in both calendars: keep it by the Gregorian date, the lunar date, or both (two
 * entries). Starts on the calendar the user typed in.
 * 保存时、起始日期在两种历法里都能换算时询问：按公历过、按农历过，还是都过（存成两条）。默认选中用户输入时用的历法。
 */
@Composable
private fun WhichDayDialog(
    draft: Anniversary,
    other: Anniversary,
    today: LocalDate,
    lunar: LunarProvider,
    onBack: () -> Unit,
    onSave: (List<Anniversary>) -> Unit,
) {
    val solar = if (draft.calendar == CalendarSystem.SOLAR) draft else other
    val lunarEntry = if (draft.calendar == CalendarSystem.LUNAR) draft else other
    var choice by rememberSaveable { mutableStateOf(if (draft.calendar == CalendarSystem.SOLAR) Keep.SOLAR else Keep.LUNAR) }
    val born = AnniversaryPolicy.firstDate(solar, lunar)
    val lunarText = lunarDateText(lunarEntry.month, lunarEntry.day, lunarEntry.leapMonth).asString()
    AlertDialog(
        onDismissRequest = onBack,
        title = {
            Text(stringResource(if (draft.kind == AnniversaryKind.BIRTHDAY) R.string.calendar_anniv_which_birthday else R.string.calendar_anniv_which))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                born?.let {
                    Text(stringResource(R.string.calendar_anniv_same_day, it.format(rememberPatternFormatter("yMMMd")), lunarEntry.year, lunarText))
                }
                KeepOption(choice == Keep.SOLAR, stringResource(R.string.calendar_anniv_keep_solar), everyYear(solar, today, lunar)) { choice = Keep.SOLAR }
                KeepOption(choice == Keep.LUNAR, stringResource(R.string.calendar_anniv_keep_lunar), everyYear(lunarEntry, today, lunar)) { choice = Keep.LUNAR }
                KeepOption(choice == Keep.BOTH, stringResource(R.string.calendar_anniv_keep_both), stringResource(R.string.calendar_anniv_keep_both_hint)) { choice = Keep.BOTH }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    when (choice) {
                        Keep.SOLAR -> listOf(solar)
                        Keep.LUNAR -> listOf(lunarEntry)
                        // The one typed in comes first, so editing keeps its id on that one. / 输入的那条在前，编辑时原 id 留给它。
                        Keep.BOTH -> listOf(draft, other)
                    },
                )
            }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.calendar_anniv_back)) } },
    )
}

/** "Every year on Jan 20 · next Feb 5": the date and, for lunar, where it falls next. / 「每年腊月廿九 · 下一次 2月5日」。 */
@Composable
private fun everyYear(entry: Anniversary, today: LocalDate, lunar: LunarProvider): String {
    val next = AnniversaryPolicy.next(entry, today, lunar)
    val every = stringResource(R.string.calendar_anniv_every_year, dateText(entry))
    return if (entry.calendar == CalendarSystem.LUNAR && next != null) {
        stringResource(R.string.calendar_anniv_join, every, stringResource(R.string.calendar_anniv_next, next.date.format(rememberPatternFormatter("MMMd"))))
    } else {
        every
    }
}

@Composable
private fun KeepOption(selected: Boolean, label: String, detail: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 4.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun remindChoice(days: Int): String = when {
    days < 0 -> stringResource(R.string.calendar_anniv_remind_never)
    days == 0 -> stringResource(R.string.calendar_anniv_choice_on_day)
    else -> pluralStringResource(R.plurals.calendar_anniv_choice_days, days, days)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Segments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = selected == index,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                icon = {},
            ) { Text(label, maxLines = 1) }
        }
    }
}

/** A button that opens a menu of [options]. / 点开是 [options] 菜单的按钮。 */
@Composable
private fun Choice(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(options.getOrElse(selected) { "" }, maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(text = { Text(option) }, onClick = {
                    onSelect(index)
                    open = false
                })
            }
        }
    }
}

private const val NEW = ""
