package io.github.lonemoonspace.dayloom.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A one-line input over the full width, with its [label] on the border. With large text the label stands above the field
 * instead. On the border a second line has no room and covers the text above it. And Android measures a dialog at two
 * widths: a label that wraps in only one of them makes the field ask for a new layout in every frame, for as long as the
 * dialog is open.
 * 占满整行的单行输入框，[label] 写在边框上。大字号时标签改放在输入框上方：写在边框上，第二行没有地方，会盖住上面的文字；而且 Android
 * 会用两种宽度测量对话框，标签只在其中一种宽度下换行时，输入框每一帧都会要求重新布局，对话框开着多久就重排多久。
 */
@Composable
fun LabeledField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supporting: String? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val above = largeText()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (above) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                // The field says it, as it does with a label on the border. / 由输入框读出来，和标签写在边框上时一样。
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            label = if (above) null else ({ Text(label) }),
            isError = isError,
            supportingText = supporting?.let { { Text(it) } },
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = modifier
                .fillMaxWidth()
                .then(if (above) Modifier.semantics { text = AnnotatedString(label) } else Modifier),
        )
    }
}

/**
 * The content of a dialog. It scrolls when the window is too low for all of it, as with large text or the keyboard open;
 * without that, the last fields would be squeezed until nothing of them is left.
 * 对话框的内容。窗口放不下时可以滚动，比如大字号，或者键盘弹出来的时候；否则最后几项会被压扁，直到什么都看不见。
 */
@Composable
fun DialogColumn(spacing: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
}
