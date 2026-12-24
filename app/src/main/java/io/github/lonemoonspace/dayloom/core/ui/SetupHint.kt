package io.github.lonemoonspace.dayloom.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.i18n.asString
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors

/** A settings page that a [SetupHint] can open. / [SetupHint] 能打开的设置页。 */
enum class SetupPage {
    /** The settings of the module that shows the hint. / 显示这条提示的模块自己的设置。 */
    MODULE,

    /** The saved places, which several modules share. / 几个模块共用的「地点」。 */
    PLACES,
}

/**
 * What opens each [SetupPage] from here. The app shell provides it around cards, tabs and settings pages, so a module never
 * has to know a route. A page that is missing cannot be opened from here, or is already open.
 * 在这里打开各个 [SetupPage] 的方法。由应用外壳在卡片、标签页和设置页外面提供，模块不必知道路由。没有列出的页面在这里打不开，
 * 或者已经打开着。
 */
val LocalSetupLinks = staticCompositionLocalOf<Map<SetupPage, () -> Unit>> { emptyMap() }

/**
 * What still has to be set up before there is anything to show, with a button straight to the [page] where that is done.
 * 说明还要设置什么才有内容可看，并带一个按钮，直接打开设置它的 [page]。
 */
@Composable
fun SetupHint(text: String, page: SetupPage = SetupPage.MODULE) {
    val open = LocalSetupLinks.current[page]
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (open != null) {
            // Not a TextButton: its 48 dp row would push a one-line hint away from the title. The touch area is 48 dp all the
            // same, because Compose widens that of a small clickable without moving anything.
            // 不用 TextButton：它那一行有 48dp 高，会把一行提示推得离标题很远。能点到的范围照样有 48dp：可点击的东西太小时，
            // Compose 会放大它的触控区，而不移动任何东西。
            Text(
                stringResource(R.string.common_set_up),
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = open)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

/**
 * Why there is nothing new to show. What is only not set up yet is no failure: it becomes a [SetupHint] for [setupPage]
 * instead of red text.
 * 为什么没有新内容。只是还没设置好不算出错：显示成指向 [setupPage] 的 [SetupHint]，不用红字。
 */
@Composable
fun ErrorLine(error: AppError, setupPage: SetupPage = SetupPage.MODULE) {
    val message = error.userMessage().asString()
    if (error is AppError.NotConfigured) {
        SetupHint(message, setupPage)
    } else {
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.statusColors.red)
    }
}
