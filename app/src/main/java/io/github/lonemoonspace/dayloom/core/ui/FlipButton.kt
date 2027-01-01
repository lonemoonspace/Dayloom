package io.github.lonemoonspace.dayloom.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R

/**
 * Turns a commute card round, for an [InfoCard]'s title row. Only the icon takes room in the row, so the row keeps its
 * height; the round area that can be tapped reaches well beyond it. A screen reader also hears the [direction] shown now.
 * Tinted while the card looks the other way than the clock says.
 * 把通勤卡片掉头的按钮，放在 [InfoCard] 的标题行里。只有图标占位置，标题行不会被撑高；能点按的圆形范围比图标大得多。读屏还会念出
 * 现在显示的方向 [direction]。卡片方向与时钟给出的相反时着色。
 */
@Composable
fun FlipButton(flipped: Boolean, direction: String?, onFlip: () -> Unit) {
    val label = stringResource(R.string.common_flip_direction)
    val icon = 18.dp.withText()
    Box(Modifier.padding(start = 6.dp).size(icon), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .requiredSize(maxOf(TOUCH_SIZE, icon))
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onFlip)
                .semantics {
                    contentDescription = label
                    if (direction != null) stateDescription = direction
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_swap),
                contentDescription = null,
                tint = if (flipped) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(icon),
            )
        }
    }
}

/** The smallest comfortable touch target. / 手指点得准的最小尺寸。 */
private val TOUCH_SIZE = 48.dp
