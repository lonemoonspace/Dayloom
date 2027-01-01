package io.github.lonemoonspace.dayloom.core.ui

// A 44dp glass top bar (taller only when large text needs it) and a 56dp floating glass bottom bar instead of the Material 3
// components, whose 64dp + 80dp minimum heights take about a sixth of a phone screen. Content scrolls under both bars.
// 44dp 玻璃顶栏（只在大字号需要时变高）与 56dp 悬浮玻璃底栏，代替 Material 3 自带组件：后者 64dp + 80dp 的最小高度会占掉手机屏幕约
// 六分之一。内容从两条栏下面滚过。

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.lonemoonspace.dayloom.R

@Composable
fun CompactTopBar(
    title: String,
    /**
     * Optional muted line after the title, baseline-aligned. It is decoration: where it has no room at its own size it is
     * drawn smaller, so it is always there in full and the title is never cut.
     * 标题后可选的一行浅色小字，与标题基线对齐。它是装饰：按原来的大小放不下时就画小一点，所以总是完整的，标题也不会被截断。
     */
    subtitle: String? = null,
    subtitleStyle: TextStyle = MaterialTheme.typography.labelMedium,
    /**
     * Shows a back arrow before the title (a settings sub-page); the title then starts where the arrow's touch target ends.
     * 在标题前显示返回箭头（设置的子页面）；标题紧接在箭头的触摸区域之后。
     */
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val edge = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .glass()
                // A hairline so the bar stays distinct when light cards scroll beneath it. / 一道细线，浅色卡片滚过时栏与内容仍有分界。
                .drawWithContent {
                    drawContent()
                    val y = size.height - 0.5.dp.toPx()
                    drawLine(edge, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.5.dp.toPx())
                }
                .windowInsetsPadding(WindowInsets.statusBars)
                .then(if (largeText()) Modifier.heightIn(min = BAR_HEIGHT) else Modifier.height(BAR_HEIGHT))
                .padding(start = if (onBack == null) 20.dp else 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
            }
            // The two texts share a baseline and, as a pair, are centred on the icons. Aligned by baseline straight in the bar,
            // they would sit at its top.
            // 两段文字共用一条基线，并作为整体与图标居中对齐；若直接在栏里按基线对齐，它们会贴在顶部。
            Row(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = linesOrAll(),
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline(),
                )
                if (subtitle != null) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = subtitle,
                        // A line height that shrinks with the text: taller than the title, it would push the title off centre.
                        // 行高跟着文字一起缩小：如果比标题还高，标题就会被挤得偏离中线。
                        style = subtitleStyle.copy(lineHeight = (subtitleStyle.lineHeight.value / subtitleStyle.fontSize.value).em),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = with(LocalDensity.current) { SUBTITLE_MIN.toSp() },
                            maxFontSize = subtitleStyle.fontSize,
                            stepSize = 0.5.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).alignByBaseline(),
                    )
                }
            }
            actions()
            Spacer(Modifier.width(4.dp))
        }
    }
}

private val BAR_HEIGHT = 44.dp

/** In dp: how small it may get is about what can be read on the screen, whatever the text size. / 用 dp：能小到什么程度取决于屏幕上还看不看得清，与字号设置无关。 */
private val SUBTITLE_MIN = 11.dp

class NavTab(
    val selected: Boolean,
    /** Accessible name; the tabs show icons only. / 无障碍名称；标签只显示图标。 */
    val label: String,
    val onClick: () -> Unit,
    val icon: @Composable (tint: Color) -> Unit,
)

private val PillShape = RoundedCornerShape(50)

/**
 * A floating glass pill 12dp above the gesture area; width is capped so it does not stretch across a tablet.
 * 悬浮的玻璃胶囊，距手势区 12dp；宽度封顶，平板上不会拉成一整条。
 */
@Composable
fun CompactNavBar(tabs: List<NavTab>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .height(56.dp)
                // A faint accent-tinted shadow lifts the pill off busy content. / 很淡的主色阴影，让胶囊从内容上浮起来。
                .shadow(elevation = 6.dp, shape = PillShape, spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                .clip(PillShape)
                .glass()
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), PillShape)
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            tabs.forEach { tab -> NavTabItem(tab, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun NavTabItem(tab: NavTab, modifier: Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val tint = if (tab.selected) primary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .fillMaxHeight()
            .selectable(
                selected = tab.selected,
                onClick = tab.onClick,
                role = Role.Tab,
                interactionSource = null,
                indication = ripple(bounded = false, radius = 24.dp),
            )
            .semantics { contentDescription = tab.label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(if (tab.selected) primary.copy(alpha = 0.18f) else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            tab.icon(tint)
        }
    }
}
