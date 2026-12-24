package io.github.lonemoonspace.dayloom.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A text button whose label starts exactly where the texts above and below it do, or ends at the right edge with [atEnd].
 * A plain [TextButton] keeps 12 dp free on both sides, so in a column of texts its label looks indented.
 * 文字按钮，文字正好与上下的文字左对齐；[atEnd] 时与右边缘对齐。普通的 [TextButton] 两侧各留 12dp，和其他文字排成一列时看起来
 * 往里缩了一截。
 */
@Composable
fun FlushTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    atEnd: Boolean = false,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minWidth = MIN_WIDTH),
        enabled = enabled,
        // The usual pill would round off the corners of a letter at its edge. / 平时的胶囊形会把贴边的字切掉一角。
        shape = RoundedCornerShape(8.dp),
        colors = colors,
        contentPadding = if (atEnd) PaddingValues(start = FREE_SIDE, top = 8.dp, bottom = 8.dp) else PaddingValues(end = FREE_SIDE, top = 8.dp, bottom = 8.dp),
    ) {
        // A button centres a label narrower than itself, so a short one would drift away from the edge again.
        // 文字比按钮窄时按钮会把它居中，短的文字就又离开边缘了。
        Row(
            Modifier.widthIn(min = MIN_WIDTH - FREE_SIDE),
            horizontalArrangement = if (atEnd) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** The smallest comfortable touch target. / 手指点得准的最小宽度。 */
private val MIN_WIDTH = 48.dp
private val FREE_SIDE = 12.dp
