package io.github.lonemoonspace.dayloom.feature.news.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp

/** An article's paragraphs with space between them; the items of a list stand closer together. / 文章的各个段落，段落之间留出空隙；列表的各项靠得更近。 */
@Composable
internal fun ArticleText(paragraphs: List<AnnotatedString>) {
    // One container around them all, so a selection can run over several paragraphs. / 整篇共用一个选择容器，选中的文字才能跨段落。
    SelectionContainer {
        Column {
            paragraphs.forEachIndexed { i, paragraph ->
                val gap = when {
                    i == 0 -> 0.dp
                    paragraph.isListItem() && paragraphs[i - 1].isListItem() -> 4.dp
                    else -> 12.dp
                }
                // As wide as the page, or a centred line would be centred only within itself. / 与页面同宽，否则居中的一行只在它自己的宽度里居中。
                Text(paragraph, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().padding(top = gap))
            }
        }
    }
}

private fun AnnotatedString.isListItem() = paragraphStyles.any { it.item.textIndent != null }

/**
 * An article's HTML as one text per paragraph: converted whole, paragraphs follow each other without any space, and every
 * picture, which the app does not show, leaves a character that is drawn as a box reading "OBJ".
 * 把文章的 HTML 变成一段一条文字：整篇一起转换时，段落之间没有空隙；App 不显示图片，而每张图片会留下一个字符，画出来是写着「OBJ」的小框。
 */
internal fun articleParagraphs(html: String, onLink: (url: String) -> Unit): List<AnnotatedString> {
    fun convert(html: String) = splitParagraphs(
        AnnotatedString.fromHtml(
            html.replace(BR) { it.value + LINE_BREAK },
            linkInteractionListener = { link -> (link as? LinkAnnotation.Url)?.let { onLink(it.url) } },
        ),
    )
    return try {
        convert(html)
    } catch (_: IllegalArgumentException) {
        // Compose refuses some mixes of alignment and lists, such as a list item that starts with something centred. The
        // article then goes without its alignment; the list bullets alone never clash. Another hyphen is enough for Android
        // not to know the style any more, and an article that is about text-align still reads the same.
        // 有些对齐与列表的组合 Compose 不接受，比如以居中内容开头的列表项。这时整篇不要对齐；只剩列表圆点就不会冲突。换一种连字符，
        // Android 就不再认得这个样式，而正文里本来就在讲 text-align 的文章读起来没有变化。
        convert(html.replace("text-align", "text\u2011align", ignoreCase = true))
    }
}

/**
 * Splits [text] where a paragraph or a list item ends, and leaves out the characters that stand in for pictures and the
 * paragraphs with nothing else in them. A `<br>` stays a line break within its paragraph, two in a row end it. Links and
 * styles keep covering the same words.
 * 在每个段落、每个列表项结束的地方把 [text] 分开，并去掉图片的占位字符，以及除此之外什么都没有的段落。单个 `<br>` 仍是段落里的换行，
 * 连着两个才算一段结束。链接与样式仍然盖着原来那些字。
 */
internal fun splitParagraphs(text: AnnotatedString): List<AnnotatedString> {
    val kept = StringBuilder(text.length)
    // Where each character went, to move the links and styles along. / 每个字符移到了哪里，链接与样式要跟着移。
    val movedTo = IntArray(text.length + 1)
    val paragraphs = mutableListOf<IntRange>()
    var start = 0
    var lineBreak = false

    fun endParagraph() {
        val end = kept.indexOfLast { it != ' ' } + 1
        if (end > start && (start until end).any { !kept[it].isWhitespace() }) paragraphs += start until end
        start = kept.length
        lineBreak = false
    }

    // List items follow each other without a line break; only their styles show where one ends. / 列表项之间没有换行符，只有样式的边界能看出一项在哪里结束。
    val edges = text.paragraphStyles.flatMapTo(HashSet()) { listOf(it.start, it.end) }
    for (i in text.indices) {
        if (i in edges) endParagraph()
        val c = text[i]
        val keep = when (c) {
            PICTURE, LINE_BREAK -> false
            '\n' -> {
                if (text.getOrNull(i + 1) == LINE_BREAK && !lineBreak) lineBreak = true else endParagraph()
                false
            }
            // HTML shows several spaces as one and none at the start of a line; without a picture, that can come up here again.
            // HTML 把连续空格显示成一个，行首的不显示；去掉图片之后，这里可能又出现这种情况。
            ' ' -> kept.length > start && !lineBreak && kept.last() != ' '
            else -> true
        }
        if (keep && lineBreak) {
            if (kept.length > start) kept.append('\n')
            lineBreak = false
        }
        movedTo[i] = kept.length
        if (keep) kept.append(c)
    }
    endParagraph()
    movedTo[text.length] = kept.length

    val all = buildList { text.mapAnnotations { range -> range.also(::add) } }
    return paragraphs.map { paragraph ->
        // Not `subSequence`: every piece it cuts off keeps room for the styles of the whole article, which for an article of
        // thousands of paragraphs is more memory than a phone has.
        // 不用 `subSequence`：它切出的每一段都按整篇文章的样式数量占内存，几千段的文章会超出手机的内存。
        val own = all.mapNotNull { range ->
            val from = maxOf(movedTo[range.start], paragraph.first) - paragraph.first
            val to = minOf(movedTo[range.end], paragraph.last + 1) - paragraph.first
            if (to > from) AnnotatedString.Range(range.item, from, to, range.tag) else null
        }
        AnnotatedString(kept.substring(paragraph), own)
    }
}

private val BR = Regex("(?i)<br\\b[^>]*>")

/**
 * Put after every `<br>`, because the converted text has the same line break for it as for the end of a paragraph. Unicode
 * reserves this code point for internal use, so no article contains it.
 * 加在每个 `<br>` 后面，因为转换后的文字里，它与段落结尾是同一个换行符。Unicode 把这个码位留作内部使用，文章里不会出现。
 */
internal const val LINE_BREAK = '\uFDD0'

/** What the conversion leaves in place of a picture. / 转换后图片原来的位置上留下的字符。 */
internal const val PICTURE = '\uFFFC'
