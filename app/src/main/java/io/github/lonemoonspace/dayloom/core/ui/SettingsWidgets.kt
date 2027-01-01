package io.github.lonemoonspace.dayloom.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Equal segments with one of them chosen. With large text a label without room wraps, and every segment is as tall as the
 * tallest.
 * 一排等宽的分段按钮，选中其中一个。大字号时放不下的文字换行，所有分段都和最高的那个一样高。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Segments(
    labels: List<String>,
    selected: Int,
    /** A tick in the chosen one, as long as the text leaves room for it. / 在选中的那个里打勾，前提是文字留得出位置。 */
    tick: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    val large = largeText()
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().then(if (large) Modifier.height(IntrinsicSize.Min) else Modifier)) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = selected == index,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                contentPadding = if (large) PaddingValues(horizontal = 6.dp, vertical = 8.dp) else SegmentedButtonDefaults.ContentPadding,
                icon = { if (tick && !large) SegmentedButtonDefaults.Icon(selected == index) },
                modifier = if (large) Modifier.fillMaxHeight() else Modifier,
            ) {
                // Lines of about the same length, as for a heading; a last line of one character looks like a mistake. / 像标题那样各行长短相近；最后一行只剩一个字会像是出错了。
                val style = LocalTextStyle.current.let { if (large) it.copy(lineBreak = LineBreak.Heading) else it }
                Text(label, style = style, maxLines = linesOrAll(), textAlign = if (large) TextAlign.Center else null)
            }
        }
    }
}

/** A whole-row switch: tapping the label toggles too, and TalkBack reads it as one control. / 整行开关：点文字也能切换，读屏把它当作一个控件。 */
@Composable
fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, summary: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (summary != null) {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}
