package io.github.lonemoonspace.dayloom.core.update

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.Serializable

/**
 * The newest published release as GitHub describes it, structured only. [notes] is the release text as published (the
 * CHANGELOG section, English first, then Chinese); [UpdatePolicy.notes] picks the reader's half.
 * GitHub 上最新发布的版本，只存结构化字段。[notes] 是原样的发布说明（CHANGELOG 里的那一段，先英文、后中文）；
 * 由 [UpdatePolicy.notes] 取出读者语言的那一半。
 */
@Serializable
data class Release(
    /** Without the leading "v", e.g. "0.3.6". / 不带开头的「v」，如「0.3.6」。 */
    val version: String = "",
    /** Epoch millis; 0 when GitHub gave none. / epoch 毫秒；GitHub 没给时为 0。 */
    val publishedAt: Long = 0,
    val notes: String = "",
    /** The signed APK; empty when the release has none. / 签名 APK 的下载地址；发布里没有 APK 时为空。 */
    val apkUrl: String = "",
    val apkBytes: Long = 0,
    /** The release page on GitHub. / GitHub 上的发布页面。 */
    val pageUrl: String = "",
)

/** What the About page says about updates. / 「关于」页上关于更新的那一行。 */
sealed interface UpdateState {
    data object Unchecked : UpdateState

    data object Checking : UpdateState

    data class UpToDate(val checkedAt: Long) : UpdateState

    data class Available(val release: Release) : UpdateState

    data class Failed(val error: AppError) : UpdateState
}

/**
 * Pure decisions of the update check: comparing versions, what to say, and which half of the release notes to show.
 * 检查更新的纯判定：比较版本、该显示什么，以及发布说明显示哪一半。
 */
object UpdatePolicy {

    /**
     * A semantic version: three numbers and optional pre-release identifiers, so a test build "0.3.6-rc.1" counts as older
     * than the release "0.3.6" and is offered it.
     * 语义化版本：三个数字加可选的预发布标识，所以测试版「0.3.6-rc.1」比正式版「0.3.6」旧，会提示升级。
     */
    data class Version(val numbers: List<Int>, val pre: List<String>) : Comparable<Version> {
        override fun compareTo(other: Version): Int {
            // A missing number counts as 0, so any two values compare. / 缺少的数字按 0 算，任意两个值都能比较。
            for (i in 0 until maxOf(numbers.size, other.numbers.size)) {
                numbers.getOrElse(i) { 0 }.compareTo(other.numbers.getOrElse(i) { 0 }).let { if (it != 0) return it }
            }
            // A release outranks its own pre-releases. / 正式版高于它自己的预发布版。
            if (pre.isEmpty() || other.pre.isEmpty()) return other.pre.size.compareTo(pre.size).coerceIn(-1, 1)
            for (i in 0 until minOf(pre.size, other.pre.size)) comparePart(pre[i], other.pre[i]).let { if (it != 0) return it }
            return pre.size.compareTo(other.pre.size)
        }

        private fun comparePart(a: String, b: String): Int {
            val x = a.toLongOrNull()
            val y = b.toLongOrNull()
            return when {
                x != null && y != null -> x.compareTo(y)
                // Numeric identifiers sort before words, as in SemVer. / 与 SemVer 一致，数字标识排在单词之前。
                x != null -> -1
                y != null -> 1
                else -> a.compareTo(b)
            }
        }
    }

    private val VERSION = Regex("""[vV]?(\d{1,9})\.(\d{1,9})\.(\d{1,9})(?:-([0-9A-Za-z.-]+))?""")

    /** "0.3.6", "v0.3.6" or "0.3.6-rc.1"; null for anything else. / 「0.3.6」「v0.3.6」或「0.3.6-rc.1」；其他返回 null。 */
    fun version(text: String): Version? {
        val match = VERSION.matchEntire(text.trim()) ?: return null
        val numbers = (1..3).map { match.groupValues[it].toInt() }
        val pre = match.groupValues[4].takeIf { it.isNotEmpty() }?.split('.') ?: emptyList()
        return Version(numbers, pre)
    }

    /** False when either side is not a version, so a strange tag never nags. / 任何一边不是版本号时返回 false，奇怪的 tag 不会一直提示。 */
    fun isNewer(latest: String, current: String): Boolean {
        val a = version(latest) ?: return false
        val b = version(current) ?: return false
        return a > b
    }

    /** How often Home may ask GitHub on its own. / 首页自己去问 GitHub 的间隔。 */
    val CHECK_INTERVAL: Duration = Duration.ofDays(1)

    /**
     * Whether Home may ask again: a day after the last request that went out, answered or not, so a failing check and app
     * restarts never add requests. [lastRequestAt] is epoch millis, 0 for never; a time in the future (the clock was set
     * back) does not block checking.
     * 首页能不能再问：距上一次发出的请求（不论有没有得到回答）满一天，所以检查失败或 App 重启都不会多发请求。[lastRequestAt]
     * 是 epoch 毫秒，从没问过为 0；未来的时间（时钟被往回调过）不会让检查卡住。
     */
    fun autoCheckDue(lastRequestAt: Long, now: Instant): Boolean {
        if (lastRequestAt <= 0) return true
        val last = Instant.ofEpochMilli(lastRequestAt)
        return last.isAfter(now) || Duration.between(last, now) >= CHECK_INTERVAL
    }

    /**
     * The release for the Home card: newer than this build, automatic checks on, and not closed for this version.
     * 首页卡片要显示的版本：比当前版本新、自动检查开着、这个版本的卡片没被关掉。
     */
    fun homeCard(latest: Release?, current: String, autoCheck: Boolean, dismissed: String): Release? =
        latest?.takeIf { autoCheck && it.version != dismissed && isNewer(it.version, current) }

    /**
     * A check under way comes first, then a newer version (still worth showing after a later check failed), then the failure.
     * 正在检查优先；其次是新版本（之后某次检查失败了也照样显示）；再其次才是失败。
     */
    fun state(snapshot: Snapshot<Release>?, refreshing: Boolean, lastError: AppError?, current: String): UpdateState = when {
        refreshing -> UpdateState.Checking
        snapshot != null && isNewer(snapshot.value.version, current) -> UpdateState.Available(snapshot.value)
        lastError != null -> UpdateState.Failed(lastError)
        snapshot != null -> UpdateState.UpToDate(snapshot.fetchedAt)
        else -> UpdateState.Unchecked
    }

    /**
     * The items of the release notes in the reader's language, one string per bullet with its wrapped lines joined. The
     * notes hold an English block and a Chinese one; the checksum line and the build line (library versions) are left out.
     * When the reader's half is missing, the other half is better than nothing.
     * 读者语言的发布说明条目，每个圆点一条，折行接回去。发布说明里有一段英文、一段中文；校验和那一行与构建那一条（依赖版本）不显示。
     * 读者语言的那一半没有时，显示另一半总比什么都没有强。
     */
    fun notes(text: String, chinese: Boolean): List<String> {
        val blocks = text.replace("\r\n", "\n").split(BLANK_LINES)
            .map { block -> bullets(block).filterNot { item -> BUILD.any { item.startsWith(it) } } }
            .filter { it.isNotEmpty() }
        // Told apart once the build line is gone: its library names would make a short Chinese block look English.
        // 去掉构建那一条之后再分中英：那一条里的库名会让很短的中文段落看起来像英文。
        val (zh, en) = blocks.partition { isChinese(it.joinToString("\n")) }
        val wanted = (if (chinese) zh else en).flatten()
        return wanted.ifEmpty { (if (chinese) en else zh).flatten() }
    }

    private val BLANK_LINES = Regex("""\n[ \t]*\n""")

    private val BUILD = listOf("Build:", "构建：")

    /** "- ", "* ", "+ ", "1. " or "1) " at the start of a line. / 行首的「- 」「* 」「+ 」「1. 」或「1) 」。 */
    private val ITEM = Regex("""^(?:[-*+]|\d{1,3}[.)])\s+""")

    private fun bullets(block: String): List<String> {
        val items = mutableListOf<StringBuilder>()
        for (raw in block.lines()) {
            val line = raw.trim()
            val marker = ITEM.find(line)
            when {
                // The checksum and the release workflow's own "> No signed APK…" note are not changes.
                // 校验和与发版 workflow 自己加的「> 尚未附签名 APK…」说明都不是改动。
                line.isEmpty() || line.startsWith("SHA256:") || line.startsWith(">") -> continue
                marker != null -> items += StringBuilder(line.substring(marker.range.last + 1).trim())
                items.isEmpty() -> items += StringBuilder(line)
                else -> items.last().apply {
                    // Chinese wraps between characters, English between words. / 中文在字间折行，英文在词间折行。
                    if (isNotEmpty() && !isCjk(last()) && !isCjk(line.first())) append(' ')
                    append(line)
                }
            }
        }
        return items.map { it.toString() }
    }

    /** Chinese when most of its letters are Chinese, so an English line that quotes a label stays English. / 大部分字是汉字才算中文，英文里引用一个中文标签仍算英文。 */
    private fun isChinese(text: String): Boolean {
        val han = text.count { it in '\u4E00'..'\u9FFF' }
        val latin = text.count { it in 'a'..'z' || it in 'A'..'Z' }
        return han > 0 && han * 3 > latin
    }

    private fun isCjk(c: Char): Boolean =
        c in '\u2E80'..'\u9FFF' || c in '\u3000'..'\u303F' || c in '\uFF00'..'\uFFEF'
}
