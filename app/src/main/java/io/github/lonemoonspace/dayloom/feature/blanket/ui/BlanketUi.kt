package io.github.lonemoonspace.dayloom.feature.blanket.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import io.github.lonemoonspace.dayloom.core.ui.EndRow
import io.github.lonemoonspace.dayloom.core.ui.ErrorLine
import io.github.lonemoonspace.dayloom.core.ui.FlushTextButton
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.SetupPage
import io.github.lonemoonspace.dayloom.core.ui.SkeletonLines
import io.github.lonemoonspace.dayloom.core.ui.currentLocale
import io.github.lonemoonspace.dayloom.core.ui.keepUnits
import io.github.lonemoonspace.dayloom.core.ui.rememberMinuteTick
import io.github.lonemoonspace.dayloom.core.ui.rememberPatternFormatter
import io.github.lonemoonspace.dayloom.feature.blanket.domain.BlanketPolicy
import io.github.lonemoonspace.dayloom.feature.blanket.domain.BlanketStats
import io.github.lonemoonspace.dayloom.feature.blanket.domain.YearTemps
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.Year
import java.time.format.TextStyle as DateTextStyle

/**
 * One colour per 5 °C band, cold blue to hot red, as on knitters' temperature charts; index = [BlanketPolicy.band].
 * 每 5 °C 一种颜色，从冷蓝到热红，和织毛线的人用的温度色卡一样；下标 = [BlanketPolicy.band]。
 */
private val BAND_COLORS = listOf(
    Color(0xFF24357A),
    Color(0xFF3559A8),
    Color(0xFF6E9AD6),
    Color(0xFFA9CFE8),
    Color(0xFFCFE3C2),
    Color(0xFFF3D77E),
    Color(0xFFF2A557),
    Color(0xFFDE6B3A),
    Color(0xFFB5302B),
)

/** The bare warp of a day not woven yet, faint on a card and on the sheet alike. / 还没织的日子露出的经线，在卡片和面板上都是淡淡的。 */
@Composable
private fun unwovenColor(): Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)

/**
 * The home card, from 20 December to 10 January: the year so far as twelve rows of short floats; tapping it opens the
 * whole year.
 * 首页卡片，12 月 20 日到 1 月 10 日出现：到目前为止的一年，织成十二行短浮线；点一下打开全年。
 */
@Composable
internal fun BlanketCard(
    snapshot: Snapshot<YearTemps>?,
    error: AppError?,
    isStale: (Snapshot<YearTemps>, Instant) -> Boolean,
    onOpen: () -> Unit,
) {
    val now = rememberMinuteTick()
    val temps = snapshot?.value
    val stats = remember(temps) { temps?.let(BlanketPolicy::stats) }
    val year = temps?.year ?: BlanketPolicy.yearShown(now.toLocalDate())
    val dayFormat = rememberPatternFormatter("MMMd")
    val meta = stats?.let {
        if (BlanketPolicy.finished(it)) stringResource(R.string.blanket_finished)
        else stringResource(R.string.blanket_woven_to, it.wovenThrough.format(dayFormat))
    }
    val openLabel = stringResource(R.string.blanket_see_year)
    InfoCard(
        title = stringResource(R.string.blanket_card_title, year),
        icon = R.drawable.ic_blanket,
        stale = snapshot != null && isStale(snapshot, now.toInstant()),
        meta = meta,
        modifier = Modifier.clickable(onClickLabel = openLabel, role = Role.Button, onClick = onOpen),
    ) {
        if (temps == null || stats == null) {
            if (error == null) SkeletonLines() else ErrorLine(error, SetupPage.PLACES)
            return@InfoCard
        }
        Spacer(Modifier.height(2.dp))
        WovenYear(temps, Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text("$openLabel ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * The whole year with month and day labels; a tap (or a slide along a row) on a day shows its date and temperature below.
 * Then the colour key, the year's numbers and where the temperatures come from.
 * 带月份和日期标注的全年；点一下某一天（或沿着一行滑动）在下方显示日期和气温。接着是色卡、这一年的几个数字和气温数据的来源。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BlanketSheet(
    snapshot: Snapshot<YearTemps>?,
    error: AppError?,
    /** "Home". / 「家」。 */
    placeLabel: String,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
                .navigationBarsPadding(),
        ) {
            BlanketYear(snapshot, error, placeLabel)
        }
    }
}

/** The sheet's content, apart from the sheet itself so it can be drawn on its own. / 面板的内容，与面板本身分开，便于单独绘制。 */
@Composable
internal fun BlanketYear(snapshot: Snapshot<YearTemps>?, error: AppError?, placeLabel: String) {
    val now = rememberMinuteTick()
    val temps = snapshot?.value
    val stats = remember(temps) { temps?.let(BlanketPolicy::stats) }
    val year = temps?.year ?: BlanketPolicy.yearShown(now.toLocalDate())
    Text(stringResource(R.string.blanket_card_title, year), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
        stringResource(R.string.blanket_sheet_subtitle, placeLabel),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    if (temps == null || stats == null) {
        if (error == null) SkeletonLines(lines = 4) else ErrorLine(error, SetupPage.PLACES)
        return
    }
    var selected by rememberSaveable(temps.year) { mutableStateOf<String?>(null) }
    val day = selected?.let(LocalDate::parse)
    WovenYear(temps, Modifier.fillMaxWidth(), labels = true, selected = day, onSelect = { selected = it.toString() })
    Spacer(Modifier.height(8.dp))
    Text(
        text = day?.let { selectedLine(temps, it, stats) } ?: stringResource(R.string.blanket_tap_hint),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (day != null) FontWeight.Medium else FontWeight.Normal,
        color = if (day != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(14.dp))
    Legend(Modifier.fillMaxWidth())
    Spacer(Modifier.height(10.dp))
    Stats(stats)
    Spacer(Modifier.height(10.dp))
    Text(
        stringResource(R.string.blanket_attribution),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.outline,
    )
}

@Composable
private fun selectedLine(temps: YearTemps, day: LocalDate, stats: BlanketStats): String {
    val date = day.format(rememberPatternFormatter("MMMd"))
    val mean = BlanketPolicy.mean(temps, day)
    return when {
        mean != null -> stringResource(R.string.blanket_day_temperature, date, temperature(mean))
        day.isAfter(stats.wovenThrough) -> stringResource(R.string.blanket_day_unwoven, date)
        else -> stringResource(R.string.blanket_day_missing, date)
    }
}

@Composable
private fun temperature(mean: Double): String = stringResource(R.string.blanket_temperature, mean)

@Composable
private fun Stats(stats: BlanketStats) {
    val dayFormat = rememberPatternFormatter("MMMd")
    val rows = listOf(
        stringResource(if (BlanketPolicy.finished(stats)) R.string.blanket_stat_mean_year else R.string.blanket_stat_mean_so_far) to
            temperature(stats.mean),
        stringResource(R.string.blanket_stat_coldest) to
            stringResource(R.string.blanket_day_temperature, stats.coldest.date.format(dayFormat), temperature(stats.coldest.mean)),
        stringResource(R.string.blanket_stat_warmest) to
            stringResource(R.string.blanket_day_temperature, stats.warmest.date.format(dayFormat), temperature(stats.warmest.mean)),
        stringResource(R.string.blanket_stat_frost) to pluralStringResource(R.plurals.blanket_days, stats.frostDays, stats.frostDays),
    )
    rows.forEachIndexed { i, (label, value) ->
        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        EndRow(
            Modifier.padding(vertical = 8.dp),
            end = { Text(value.keepUnits(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) },
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * The colour key: one bar per band, the band edges written under the gaps between them.
 * 色卡：每档一段色条，档与档之间的分界温度写在空隙下方。
 */
@Composable
private fun Legend(modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val unit = stringResource(R.string.blanket_unit)
    val labelHeight = with(LocalDensity.current) { measurer.measure("0", style).size.height.toDp() }
    val description = stringResource(R.string.blanket_legend_description)
    Canvas(
        modifier
            .height(LEGEND_BAR + 4.dp + labelHeight)
            .semantics { contentDescription = description },
    ) {
        val gap = 3.dp.toPx()
        val bar = LEGEND_BAR.toPx()
        val width = (size.width - gap * (BAND_COLORS.size - 1)) / BAND_COLORS.size
        BAND_COLORS.forEachIndexed { i, color ->
            val left = i * (width + gap)
            drawLine(
                color,
                Offset(left + bar / 2, bar / 2),
                Offset(left + width - bar / 2, bar / 2),
                strokeWidth = bar,
                cap = StrokeCap.Round,
            )
        }
        val top = bar + 4.dp.toPx()
        val unitLayout = measurer.measure(unit, style)
        val unitLeft = size.width - unitLayout.size.width
        BlanketPolicy.BAND_EDGES.forEachIndexed { i, edge ->
            val layout = measurer.measure(edge.toString(), style)
            val centre = (i + 1) * (width + gap) - gap / 2
            // With large text the last number moves over a little, or it would run into the unit. / 大字号时最后一个数字往左让一点，不然会和单位连在一起。
            drawText(layout, topLeft = Offset((centre - layout.size.width / 2f).coerceAtMost(unitLeft - gap - layout.size.width), top))
        }
        drawText(unitLayout, topLeft = Offset(unitLeft, top))
    }
}

/**
 * The woven year: twelve rows (months) of up to 31 short floats (days), crossing over and under like the app's plain-weave
 * background, each float dyed by its day's band. With [labels], odd months (fewer with large text) are named at the left and
 * a few days on top.
 * 织好的一年：十二行（月份），每行最多 31 段短浮线（日子），像 App 背景的平纹一样一横一竖交替，每段按当天的色档染色。
 * [labels] 为 true 时，左边标出单数月份（大字号时更少），上方标出几个日期。
 */
@Composable
private fun WovenYear(
    temps: YearTemps,
    modifier: Modifier = Modifier,
    labels: Boolean = false,
    selected: LocalDate? = null,
    onSelect: ((LocalDate) -> Unit)? = null,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val locale = currentLocale()
    val monthNames = remember(locale) { Month.entries.map { it.getDisplayName(DateTextStyle.SHORT, locale) } }
    val unwoven = unwovenColor()
    val ring = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current
    val labelWidth: Dp = if (labels) with(density) { monthNames.maxOf { measurer.measure(it, labelStyle).size.width }.toDp() } + 6.dp else 0.dp
    val headerHeight: Dp = if (labels) with(density) { measurer.measure("31", labelStyle).size.height.toDp() } + 2.dp else 0.dp
    val description = stringResource(R.string.blanket_card_title, temps.year)

    /** The day under a point, if the point is on a real day of the year. / 某个点下面的日子（如果它落在这一年真实存在的日子上）。 */
    fun dayAt(offset: Offset, width: Float): LocalDate? {
        val left = with(density) { labelWidth.toPx() }
        val top = with(density) { headerHeight.toPx() }
        val cell = (width - left) / DAYS
        val column = ((offset.x - left) / cell).toInt()
        val row = ((offset.y - top) / cell).toInt()
        if (offset.x < left || offset.y < top || column !in 0 until DAYS || row !in 0 until MONTHS) return null
        val month = Month.of(row + 1)
        if (column + 1 > month.length(Year.isLeap(temps.year.toLong()))) return null
        return LocalDate.of(temps.year, month, column + 1)
    }

    BoxWithConstraints(modifier) {
        val widthPx = constraints.maxWidth.toFloat()
        val cellDp = (maxWidth - labelWidth) / DAYS
        val interactive = if (onSelect == null) Modifier else Modifier
            .pointerInput(temps.year, widthPx) { detectTapGestures { offset -> dayAt(offset, widthPx)?.let(onSelect) } }
            .pointerInput(temps.year, widthPx) {
                detectHorizontalDragGestures { change, _ -> dayAt(change.position, widthPx)?.let(onSelect) }
            }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(headerHeight + cellDp * MONTHS)
                .then(interactive)
                .semantics { contentDescription = description },
        ) {
            val left = labelWidth.toPx()
            val top = headerHeight.toPx()
            val cell = (size.width - left) / DAYS
            if (labels) drawLabels(measurer, labelStyle, monthNames, left, top, cell)
            val leap = Year.isLeap(temps.year.toLong())
            for (row in 0 until MONTHS) {
                val month = Month.of(row + 1)
                for (column in 0 until month.length(leap)) {
                    val date = LocalDate.of(temps.year, month, column + 1)
                    val color = BlanketPolicy.mean(temps, date)?.let { BAND_COLORS[BlanketPolicy.band(it)] } ?: unwoven
                    val centre = Offset(left + (column + 0.5f) * cell, top + (row + 0.5f) * cell)
                    drawFloat(color, centre, cell, horizontal = (row + column) % 2 == 0)
                    if (date == selected) drawCircle(ring, radius = cell * 0.62f, center = centre, style = Stroke(1.5.dp.toPx()))
                }
            }
        }
    }
}

private fun DrawScope.drawFloat(color: Color, centre: Offset, cell: Float, horizontal: Boolean) {
    val half = cell * FLOAT_HALF
    val (start, end) = if (horizontal) {
        Offset(centre.x - half, centre.y) to Offset(centre.x + half, centre.y)
    } else {
        Offset(centre.x, centre.y - half) to Offset(centre.x, centre.y + half)
    }
    drawLine(color, start, end, strokeWidth = cell * FLOAT_STROKE, cap = StrokeCap.Round)
}

private fun DrawScope.drawLabels(
    measurer: TextMeasurer,
    style: TextStyle,
    monthNames: List<String>,
    left: Float,
    top: Float,
    cell: Float,
) {
    val names = monthNames.map { measurer.measure(it, style) }
    val step = MONTH_STEPS.firstOrNull { it * cell >= names.maxOf { name -> name.size.height } } ?: MONTHS
    for (row in 0 until MONTHS step step) {
        drawText(names[row], topLeft = Offset(0f, top + (row + 0.5f) * cell - names[row].size.height / 2f))
    }
    for (day in HEADER_DAYS) {
        val layout = measurer.measure(day.toString(), style)
        drawText(layout, topLeft = Offset(left + (day - 0.5f) * cell - layout.size.width / 2f, 0f))
    }
}

private const val DAYS = 31
private const val MONTHS = 12
private val HEADER_DAYS = listOf(1, 5, 10, 15, 20, 25, 31)

/** Every how many months one is named, so the names never touch. / 隔几个月标一个月份，名字之间才不会碰到。 */
private val MONTH_STEPS = listOf(2, 3, 4, 6)
private val LEGEND_BAR = 8.dp

/**
 * A float is 0.46 of a cell thick and, caps included, 0.88 of a cell long, so neighbours just touch without merging.
 * 浮线粗 0.46 格，连同圆头长 0.88 格，相邻的刚好挨着又不连成一片。
 */
private const val FLOAT_STROKE = 0.46f
private const val FLOAT_HALF = 0.21f

/**
 * Settings: what the blanket is, and a button to open it outside its weeks on the home screen.
 * 设置：织毯是什么，以及一个在首页显示期以外也能打开它的按钮。
 */
@Composable
internal fun BlanketSettingsSection(onOpen: () -> Unit) {
    Text(
        stringResource(R.string.blanket_settings_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlushTextButton(onClick = onOpen) { Text(stringResource(R.string.blanket_open)) }
}
