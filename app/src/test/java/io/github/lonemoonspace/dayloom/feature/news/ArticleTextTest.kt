package io.github.lonemoonspace.dayloom.feature.news

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import io.github.lonemoonspace.dayloom.feature.news.ui.LINE_BREAK
import io.github.lonemoonspace.dayloom.feature.news.ui.PICTURE
import io.github.lonemoonspace.dayloom.feature.news.ui.splitParagraphs
import org.junit.Assert.assertEquals
import org.junit.Test

/** The input is what the HTML conversion hands over: `\n` after a paragraph and for a `<br>`, [PICTURE] for an image. / 输入就是 HTML 转换的结果：段落结尾与 `<br>` 都是 `\n`，图片是 [PICTURE]。 */
class ArticleTextTest {

    private val br = "\n$LINE_BREAK"

    private fun split(text: String) = splitParagraphs(AnnotatedString(text)).map { it.text }

    @Test
    fun `a picture leaves neither a box nor an empty line nor a second space`() {
        assertEquals(listOf("One", "Two"), split("One\n$PICTURE\nTwo\n"))
        assertEquals("a picture at the start of a paragraph", listOf("One", "Two"), split("One\n$PICTURE Two"))
        assertEquals("a picture between two words", listOf("a small picture"), split("a small $PICTURE picture"))
        assertEquals("a space on one side only stays", listOf("a small picture"), split("a small$PICTURE picture"))
        assertEquals("nothing but pictures and spacers", emptyList<String>(), split("$PICTURE\n \u00A0\n$PICTURE $PICTURE"))
    }

    @Test
    fun `a br breaks the line, two in a row end the paragraph`() {
        assertEquals(listOf("Line one\nline two", "Next"), split("Line one${br}line two$br${br}Next"))
        assertEquals("one before the end of a paragraph adds nothing", listOf("One", "Two"), split("One$br\nTwo"))
        assertEquals("nor does one at its start", listOf("One", "Two"), split("One\n${br}Two"))
        assertEquals("a picture on a line of its own", listOf("One\nTwo"), split("$PICTURE${br}One${br}Two$br$PICTURE"))
    }

    @Test
    fun `list items are told apart by their styles, and a link keeps its words`() {
        val item = ParagraphStyle(textIndent = TextIndent(8.sp))
        val text = buildAnnotatedString {
            append("$PICTURE\nSee ")
            withLink(LinkAnnotation.Url("https://example.org/looms")) { append("the $PICTURE looms") }
            append(":\n")
            withStyle(item) { append("Table loom") }
            // The blank between two items in the source. / 源文件里两个列表项之间的空白。
            append(" ")
            withStyle(item) { append("\nFloor $PICTURE loom\n") }
            append("Done")
        }
        val paragraphs = splitParagraphs(text)
        assertEquals(listOf("See the looms:", "Table loom", "Floor loom", "Done"), paragraphs.map { it.text })
        assertEquals(listOf(0, 1, 1, 0), paragraphs.map { it.paragraphStyles.size })
        val link = paragraphs[0].getLinkAnnotations(0, paragraphs[0].length).single()
        assertEquals("the looms", paragraphs[0].text.substring(link.start, link.end))
        assertEquals("https://example.org/looms", (link.item as LinkAnnotation.Url).url)
    }
}
