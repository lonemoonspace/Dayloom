package io.github.lonemoonspace.dayloom.app

import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import io.github.lonemoonspace.dayloom.core.time.FixedClock
import io.github.lonemoonspace.dayloom.core.ui.LocalAppClock
import io.github.lonemoonspace.dayloom.core.ui.theme.DayloomTheme
import io.github.lonemoonspace.dayloom.core.ui.theme.ThemePreset
import java.time.Duration
import java.time.ZonedDateTime
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowChoreographer

/** Times the usual text size: what many people set, and the largest Android offers. / 平时字号的倍数：很多人会设的一档，以及 Android 最大的一档。 */
internal val LARGE_TEXT = listOf(1.3f, 2f)

/**
 * Sets the language, with what else [variant] names (`zh`, `en-night`), and the text size. English goes with a 12-hour clock
 * and Chinese with a 24-hour one, set explicitly: left unset, Android asks the JDK what the language prefers, and JDK versions
 * disagree about Chinese.
 * 设定语言和 [variant] 里写的其他限定符（`zh`、`en-night`），以及字号。英文用 12 小时制、中文用 24 小时制，并且显式设定：不设的话
 * Android 会去问 JDK 这种语言习惯用哪种，而不同版本的 JDK 对中文的回答不一样。
 */
internal fun setPhone(variant: String, fontScale: Float = 1f) {
    // Qualifiers add up, so a night picture would leave the ones after it dark. / 限定符是累加的，画过一张深色之后，后面的图也会跟着变深。
    RuntimeEnvironment.setQualifiers("+notnight")
    RuntimeEnvironment.setQualifiers("+$variant")
    RuntimeEnvironment.setFontScale(fontScale)
    val clock = if (variant.startsWith("en")) "12" else "24"
    Settings.System.putString(RuntimeEnvironment.getApplication().contentResolver, Settings.System.TIME_12_24, clock)
}

/**
 * The app's theme at a fixed moment, [now]. The preset is fixed too: the default follows the wallpaper, which a test has none of.
 * App 的主题，时间固定在 [now]。配色也固定：默认配色跟随壁纸，而测试里没有壁纸。
 */
@Composable
internal fun TestTheme(now: ZonedDateTime, content: @Composable () -> Unit) = CompositionLocalProvider(LocalAppClock provides FixedClock(now)) {
    DayloomTheme(preset = ThemePreset.NORDIC_DAWN.id, content = content)
}

/**
 * What goes wrong in [content] with large text. It is laid out, without being drawn, in both languages at each of the
 * [LARGE_TEXT] sizes; listed is every text that cannot be read in full, and a layout that never comes to rest. Text on a
 * canvas, such as the hours in the weather chart, does not show up here.
 * [content] 在大字号下的问题。用两种语言、在 [LARGE_TEXT] 的每一档字号下布局（不画出来）；列出每一处看不全的文字，以及永远停不下来的
 * 布局。画在画布上的文字（比如天气曲线下面的钟点）这里查不到。
 */
internal fun largeTextProblems(name: String, now: ZonedDateTime, content: @Composable () -> Unit): List<String> {
    val window = RuntimeEnvironment.getQualifiers()
    return listOf("en", "zh").flatMap { language ->
        LARGE_TEXT.flatMap { scale ->
            setPhone(language, scale)
            // High enough for a whole page, so nothing is out of sight for want of room. / 高到放得下整个页面，就不会有东西因为窗口不够高而看不见。
            RuntimeEnvironment.setQualifiers("+h4000dp")
            val problems = problemsIn { TestTheme(now, content) }
            RuntimeEnvironment.setQualifiers(window)
            problems.map { "$name, $language ${scale}x, $it" }
        }
    }
}

private fun problemsIn(content: @Composable () -> Unit): List<String> {
    // Frames come as the clock moves on; otherwise the first endless animation would keep the looper busy for ever.
    // 时钟往前走才有下一帧；否则只要有一个不停的动画，消息循环就永远忙不完。
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(FRAME)
    return Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
        controller.get().setContent(content = content)
        var places = emptyList<Rect>()
        var still = 0
        var frames = 0
        while (still < STILL && frames++ < MAX_FRAMES) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(FRAME)
            // On a phone, changes are announced and laid out when a frame is drawn, and nothing is drawn here.
            // 在手机上，状态变化是在画每一帧时通知和重新布局的，而这里什么都不画。
            Snapshot.sendApplyNotifications()
            val pending = compositions().any { it.hasPendingMeasureOrLayout }
            compositions().forEach { it.measureAndLayoutForTest() }
            val before = places
            places = nodes().map { it.boundsInRoot }
            still = if (pending || places != before) 0 else still + 1
        }
        val texts = nodes().mapNotNull { node -> node.text()?.let { node to it } }
        check(texts.isNotEmpty()) { "there is no text at all" }
        listOfNotNull("laid out again in every frame".takeIf { still < STILL }) +
            texts.mapNotNull { (node, layout) -> whyCut(node, layout)?.let { "$it: ${layout.layoutInput.text.text}" } }
    }.also {
        // A frame that has been asked for must still come, or no later one ever will. / 已经请求的那一帧必须等到，否则以后再也不会有新的一帧。
        ShadowChoreographer.setPaused(false)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(FRAME)
    }
}

/** One for each window: a dialog has a window of its own. / 每个窗口一个：对话框有自己的窗口。 */
private fun compositions(): List<ViewRootForTest> = WindowInspector.getGlobalWindowViews().flatMap { it.compositions() }

private fun View.compositions(): List<ViewRootForTest> = when (this) {
    is ViewRootForTest -> listOf(this)
    is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).compositions() }
    else -> emptyList()
}

private fun nodes(): List<SemanticsNode> = compositions().flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }

private fun SemanticsNode.text(): TextLayoutResult? {
    val results = mutableListOf<TextLayoutResult>()
    val found = config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results) == true
    return if (found) results.singleOrNull() else null
}

private fun whyCut(node: SemanticsNode, layout: TextLayoutResult): String? {
    val text = layout.layoutInput.text.text
    val lines = 0 until layout.lineCount
    val visible = node.boundsInRoot
    val scrolls = generateSequence(node.parent) { it.parent }
        .any { SemanticsProperties.VerticalScrollAxisRange in it.config || SemanticsProperties.HorizontalScrollAxisRange in it.config }
    return when {
        lines.any(layout::isLineEllipsized) -> "shortened"
        layout.didOverflowHeight -> "lines missing"
        lines.any { layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 1 } -> "too wide"
        lines.drop(1).map(layout::getLineStart).any { text[it - 1].isPartOfWord() && text[it].isPartOfWord() } -> "broken inside a word"
        !scrolls && (visible.width < node.size.width - 1 || visible.height < node.size.height - 1) -> "covered"
        else -> null
    }
}

/** Chinese may break between any two characters. / 中文在任意两个字之间都可以换行。 */
private fun Char.isPartOfWord(): Boolean = isLetterOrDigit() && !Character.isIdeographic(code)

private val FRAME = Duration.ofMillis(16)

/** After this many frames in which nothing moved, it has come to rest. / 连续这么多帧什么都没动，就算停下来了。 */
private const val STILL = 10

/** Two seconds, longer than any animation that ends. / 两秒，比任何会结束的动画都长。 */
private const val MAX_FRAMES = 125
