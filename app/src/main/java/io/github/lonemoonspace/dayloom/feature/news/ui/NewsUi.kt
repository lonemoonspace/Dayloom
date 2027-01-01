package io.github.lonemoonspace.dayloom.feature.news.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.error.toAppError
import io.github.lonemoonspace.dayloom.core.ui.ErrorLine
import io.github.lonemoonspace.dayloom.core.ui.FlushTextButton
import io.github.lonemoonspace.dayloom.core.ui.LocalAppClock
import io.github.lonemoonspace.dayloom.core.ui.InfoCard
import io.github.lonemoonspace.dayloom.core.ui.SetupHint
import io.github.lonemoonspace.dayloom.core.ui.SkeletonLines
import io.github.lonemoonspace.dayloom.core.ui.currentLocale
import io.github.lonemoonspace.dayloom.core.ui.keepUnits
import io.github.lonemoonspace.dayloom.core.ui.largeText
import io.github.lonemoonspace.dayloom.core.ui.line
import io.github.lonemoonspace.dayloom.core.ui.linesOrAll
import io.github.lonemoonspace.dayloom.core.ui.momentText
import io.github.lonemoonspace.dayloom.core.ui.plusBars
import io.github.lonemoonspace.dayloom.core.ui.rememberMinuteTick
import io.github.lonemoonspace.dayloom.core.ui.theme.appSurfaces
import io.github.lonemoonspace.dayloom.core.ui.theme.cardSurface
import io.github.lonemoonspace.dayloom.core.ui.theme.statusColors
import io.github.lonemoonspace.dayloom.core.ui.withText
import io.github.lonemoonspace.dayloom.feature.news.domain.ArticleFilter
import io.github.lonemoonspace.dayloom.feature.news.domain.ArticleItem
import io.github.lonemoonspace.dayloom.feature.news.domain.Headline
import io.github.lonemoonspace.dayloom.feature.news.domain.NewsSyncPolicy
import io.github.lonemoonspace.dayloom.feature.news.domain.StoredArticle
import io.github.lonemoonspace.dayloom.feature.news.domain.SyncSummary
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What the tab needs from the module. / 标签页需要模块提供的东西。 */
internal interface NewsActions {
    /** Opens an article and marks it read if it was not. / 打开文章，未读时标为已读。 */
    fun open(article: StoredArticle)
    fun setRead(id: Long, read: Boolean)
    fun setStarred(id: Long, starred: Boolean)

    /** Throws an [AppError] when the summarizer is not set up or fails. / 摘要未设置或失败时抛出 [AppError]。 */
    suspend fun summarize(article: StoredArticle, language: String)

    /** Fetches and saves the article's full text in the background. / 在后台抓取并保存文章全文。 */
    fun fetchFullText(article: StoredArticle)
}

/**
 * The home card: unread count and the three newest unread headlines. / 首页卡片：未读数与最新的三条未读标题。
 */
@Composable
internal fun NewsCard(summary: SyncSummary?, configured: Boolean, feeds: Boolean, error: AppError?, stale: Boolean, pushRejected: Boolean) {
    val now = rememberMinuteTick()
    InfoCard(
        title = stringResource(R.string.news_title),
        icon = R.drawable.ic_news,
        subtitle = summary?.takeIf { configured }?.let { pluralStringResource(R.plurals.news_unread_count, it.unread, it.unread) },
        stale = stale,
    ) {
        when {
            !configured -> SetupHint(stringResource(setupHint(feeds)))
            summary == null -> if (error == null) SkeletonLines()
            summary.latest.isEmpty() -> Hint(stringResource(R.string.news_all_read))
            else -> summary.latest.forEach { HeadlineRow(it, now) }
        }
        // Without a source to read, the only error is that same "not set up yet". / 没有来源可读时，唯一的错误就是同一句「还没设置」。
        if (error != null && configured) ErrorLine(error)
        if (pushRejected) PushRejectedLine()
    }
}

/** What the source in use still needs. / 正在使用的来源还缺什么。 */
private fun setupHint(feeds: Boolean) = if (feeds) R.string.news_tab_setup_feeds else R.string.news_tab_setup

@Composable
private fun HeadlineRow(headline: Headline, now: ZonedDateTime) {
    Column(Modifier.padding(vertical = 3.dp)) {
        Text(headline.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = linesOrAll(), overflow = TextOverflow.Ellipsis)
        Hint(headline.feed + " · " + ago(headline.publishedAt, now))
    }
}

/**
 * The tab, laid out like the original app: All / Unread / Starred with their counts, a search over titles, sources and text,
 * and one card per article; or one article with its AI summary. Back from an article returns to the list.
 * 标签页，沿用原 App 的布局：带数量的「全部 / 未读 / 收藏」、搜索标题、来源与正文的搜索框、每篇文章一张卡片；或者一篇文章及其
 * AI 摘要。从文章按返回键回到列表。
 */
@Composable
internal fun NewsTab(
    configured: Boolean,
    /** Articles come from feeds read here: no full text, nothing pushed. / 文章来自本机读取的订阅源：没有全文，也不推送任何东西。 */
    feeds: Boolean,
    failingFeeds: List<String>,
    canSummarize: Boolean,
    filter: ArticleFilter,
    onFilter: (ArticleFilter) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    articles: List<ArticleItem>?,
    open: StoredArticle?,
    onClose: () -> Unit,
    counts: SyncSummary?,
    error: AppError?,
    pushRejected: Boolean,
    actions: NewsActions,
) {
    val now = rememberMinuteTick()
    // Remembered outside the branch below, so closing an article finds the list where it was. / 放在下面的分支之外，关掉文章时列表还在原来的位置。
    val listState = rememberLazyListState()
    if (open != null) {
        BackHandler(onBack = onClose)
        ArticleDetail(open, now, feeds, canSummarize, onClose, actions)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp).plusBars(top = true),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!configured) {
            item { InfoCard(title = stringResource(R.string.news_title), icon = R.drawable.ic_news) { SetupHint(stringResource(setupHint(feeds))) } }
            return@LazyColumn
        }
        item(key = "filters") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterButton(filter == ArticleFilter.ALL, stringResource(R.string.news_filter_all), counts?.total?.coerceAtMost(NewsSyncPolicy.RECENT_LIMIT)) { onFilter(ArticleFilter.ALL) }
                FilterButton(filter == ArticleFilter.UNREAD, stringResource(R.string.news_filter_unread), counts?.unread) { onFilter(ArticleFilter.UNREAD) }
                FilterButton(filter == ArticleFilter.STARRED, stringResource(R.string.news_filter_starred), counts?.starred, star = true) {
                    onFilter(ArticleFilter.STARRED)
                }
            }
        }
        item(key = "search") { SearchField(query, onQuery) }
        if (error != null) item(key = "error") { ErrorLine(error) }
        if (pushRejected) item(key = "push") { PushRejectedLine() }
        if (failingFeeds.isNotEmpty()) item(key = "failing") { FailingFeedsLine(failingFeeds) }
        when {
            articles == null -> item { SkeletonLines(lines = 4) }
            articles.isEmpty() -> item {
                Hint(
                    stringResource(
                        when {
                            query.isNotBlank() -> R.string.news_no_matches
                            filter == ArticleFilter.UNREAD -> R.string.news_all_read
                            else -> R.string.news_none
                        },
                    ),
                )
            }
            else -> items(articles, key = { it.article.id }) { item ->
                ArticleCard(item, now, showFullText = !feeds, onClick = { actions.open(item.article) }) {
                    actions.setStarred(item.article.id, !item.article.starred)
                }
            }
        }
    }
}

/** A filter with its count, filled when chosen. / 带数量的筛选按钮，选中时填充。 */
@Composable
private fun FilterButton(selected: Boolean, label: String, count: Int?, star: Boolean = false, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(if (count != null) "$label $count" else label, style = MaterialTheme.typography.titleSmall) },
        leadingIcon = if (star) {
            { Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
    )
}

/**
 * A compact 44dp search bar, taller only for large text; Material's outlined field with its floating label is too tall above
 * a list.
 * 紧凑的 44dp 搜索条，只有大字号时更高；Material 带浮动标签的输入框放在列表上方太高。
 */
@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val hint = stringResource(R.string.news_search_hint)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .cardSurface(MaterialTheme.appSurfaces, MaterialTheme.shapes.small)
            .padding(start = 12.dp),
    ) {
        Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp.withText()))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = linesOrAll())
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = hint },
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQuery("") }) {
                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.news_search_clear), modifier = Modifier.size(18.dp))
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

/**
 * One article: an unread dot and the title, a star to toggle at the top right, a preview, then source, time and whether its
 * full text is saved. Read articles fall back to the secondary text colour rather than fading, so small text keeps its
 * contrast.
 * 一篇文章：未读圆点与标题，右上角可切换的星标，一段预览，然后是来源、时间以及全文是否已缓存。已读文章的文字退成次要色而不是
 * 整体变淡，小字的对比度才够。
 */
@Composable
private fun ArticleCard(item: ArticleItem, now: ZonedDateTime, showFullText: Boolean, onClick: () -> Unit, onToggleStar: () -> Unit) {
    val article = item.article
    val read = article.read
    Box(
        Modifier
            .fillMaxWidth()
            .cardSurface(MaterialTheme.appSurfaces, MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(Modifier.padding(end = 32.dp)) {
                if (!read) {
                    Box(
                        Modifier
                            // Centred on the first line. / 与第一行居中对齐。
                            .padding(top = (MaterialTheme.typography.titleMedium.line() - UNREAD_DOT) / 2, end = 8.dp)
                            .size(UNREAD_DOT)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )
                }
                Text(
                    article.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (read) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = linesOrAll(2),
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.preview.isNotBlank()) {
                Text(
                    item.preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            val meta = @Composable { feedModifier: Modifier ->
                Text(
                    article.feedTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    maxLines = linesOrAll(),
                    overflow = TextOverflow.Ellipsis,
                    modifier = feedModifier,
                )
                Text(momentText(article.publishedAt, now), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = linesOrAll())
                if (showFullText && item.fullText) {
                    Text(stringResource(R.string.news_full_text), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.statusColors.amber, maxLines = linesOrAll())
                }
            }
            // At the usual text size one line, where a long source name shortens. / 平时只占一行，来源名太长就省略。
            val spacing = Arrangement.spacedBy(10.dp)
            if (largeText()) {
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = spacing) { meta(Modifier) }
            } else {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically) { meta(Modifier.weight(1f, fill = false)) }
            }
        }
        // Floats over the corner so its 48dp touch target does not make the title row taller. / 浮在角上，48dp 的触控区不会把标题行撑高。
        IconButton(onClick = onToggleStar, modifier = Modifier.align(Alignment.TopEnd)) {
            Icon(
                Icons.Default.Star,
                contentDescription = stringResource(if (article.starred) R.string.news_unstar else R.string.news_star),
                tint = if (article.starred) MaterialTheme.statusColors.amber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = UNSTARRED_ALPHA),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * Opens a link from a feed in the browser, only if it is http or https ([NewsSyncPolicy.webLink]); a link the system cannot
 * open is dropped instead of crashing the app.
 * 在浏览器里打开订阅源给的链接，只开 http 或 https（[NewsSyncPolicy.webLink]）；系统打不开的链接直接忽略，不让 App 崩溃。
 */
private fun UriHandler.openWebLink(url: String) {
    val link = NewsSyncPolicy.webLink(url) ?: return
    try {
        openUri(link)
    } catch (_: IllegalArgumentException) {
        // Compose rethrows "no app can open this" as IllegalArgumentException; there is nothing to open with.
        // 没有 App 能打开链接时，Compose 会抛出 IllegalArgumentException；此时什么也打不开，忽略即可。
    }
}

@Composable
private fun ArticleDetail(article: StoredArticle, now: ZonedDateTime, feeds: Boolean, canSummarize: Boolean, onClose: () -> Unit, actions: NewsActions) {
    val uri = LocalUriHandler.current
    val language = currentLocale().language
    val scope = rememberCoroutineScope()
    var summarizing by remember(article.id) { mutableStateOf(false) }
    var summaryError by remember(article.id) { mutableStateOf<AppError?>(null) }
    // Links inside the text get the same check as the button. / 正文里的链接与按钮走同样的检查。
    val paragraphs = remember(article.contentHtml, uri) { articleParagraphs(article.contentHtml, onLink = uri::openWebLink) }
    val link = remember(article.url) { NewsSyncPolicy.webLink(article.url) }
    // An excerpt asks for the full text once when opened; the text updates as soon as it is saved. / 只有摘要的文章打开时请求一次全文，保存后正文随即更新。
    val clock = LocalAppClock.current
    LaunchedEffect(article.id) { if (NewsSyncPolicy.fetchOnOpen(article, clock.now().toInstant().toEpochMilli())) actions.fetchFullText(article) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp).plusBars(top = true),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            // The arrow sits 12 dp inside its touch target; moved out, it lines up with the title below. / 箭头在触摸区域里缩进 12dp，往外移后与下面的标题对齐。
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.offset(x = (-12).dp)) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.news_back)) }
                Text(article.feedTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = linesOrAll(), overflow = TextOverflow.Ellipsis)
            }
            Text(article.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Hint(
                listOfNotNull(
                    article.author.takeIf { it.isNotBlank() },
                    momentText(article.publishedAt, now, dateToday = true),
                    article.readingMinutes.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.news_reading_minutes, it, it) },
                ).joinToString(" · ").keepUnits(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                val toggleStar = { actions.setStarred(article.id, !article.starred) }
                val starLabel = stringResource(if (article.starred) R.string.news_unstar else R.string.news_star)
                if (link != null) {
                    Button(onClick = { uri.openWebLink(link) }) { Text(stringResource(R.string.news_open_original)) }
                    TextButton(onClick = toggleStar) { Text(starLabel) }
                } else {
                    FlushTextButton(onClick = toggleStar) { Text(starLabel) }
                }
                TextButton(onClick = { actions.setRead(article.id, !article.read) }) {
                    Text(stringResource(if (article.read) R.string.news_mark_unread else R.string.news_mark_read))
                }
            }
        }
        if (feeds && NewsSyncPolicy.isStub(article.contentHtml)) item(key = "excerpt") { Hint(stringResource(R.string.news_excerpt_only)) }
        // Without a summarizer the card would only offer an error; a summary made earlier is still shown.
        // 没设置摘要服务时这张卡只会报错；以前生成的摘要照样显示。
        if (canSummarize || article.summary.isNotEmpty()) item {
            InfoCard(title = stringResource(R.string.news_summary_title)) {
                when {
                    article.summary.isNotEmpty() && article.summaryLanguage == language -> SelectionContainer {
                        Text(article.summary, style = MaterialTheme.typography.bodyMedium)
                    }
                    summarizing -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Hint(stringResource(R.string.news_summarizing))
                    }
                    else -> {
                        // A summary in another language is still shown until a new one is asked for. / 另一种语言的摘要在重新生成前照样显示。
                        if (article.summary.isNotEmpty()) Text(article.summary, style = MaterialTheme.typography.bodyMedium)
                        if (canSummarize) FilledTonalButton(onClick = {
                            summarizing = true
                            summaryError = null
                            scope.launch {
                                try {
                                    actions.summarize(article, language)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    summaryError = e.toAppError()
                                } finally {
                                    summarizing = false
                                }
                            }
                        }) { Text(stringResource(R.string.news_summarize)) }
                    }
                }
                summaryError?.let { ErrorLine(it) }
            }
        }
        item { ArticleText(paragraphs) }
    }
}

private val UNREAD_DOT = 8.dp

/** An icon may be fainter than text: this is at least 3:1 on a card in every theme. / 图标可以比文字淡：这样在每个主题的卡片上都至少有 3:1。 */
internal const val UNSTARRED_ALPHA = 0.75f

/** "5 min", "3 h", "2 d" ago. / 「5 分钟前」「3 小时前」「2 天前」。 */
@Composable
internal fun ago(millis: Long, now: ZonedDateTime): String {
    val age = Duration.between(Instant.ofEpochMilli(millis), now.toInstant())
    return when {
        age.toMinutes() < 60 -> pluralStringResource(R.plurals.news_ago_minutes, age.toMinutes().toInt().coerceAtLeast(1), age.toMinutes().toInt().coerceAtLeast(1))
        age.toHours() < 24 -> pluralStringResource(R.plurals.news_ago_hours, age.toHours().toInt(), age.toHours().toInt())
        else -> pluralStringResource(R.plurals.news_ago_days, age.toDays().toInt(), age.toDays().toInt())
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * The server refused the changes made here; they stay pending and go out with a later sync.
 * 服务器拒收了本机的修改；修改仍待发送，会随之后的同步发出。
 */
@Composable
internal fun PushRejectedLine() {
    Text(stringResource(R.string.news_push_rejected), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.statusColors.red)
}

/** Feeds the last sync could not read; the rest of the list is current. / 上一次同步读不到的订阅源；列表其余部分是最新的。 */
@Composable
internal fun FailingFeedsLine(titles: List<String>) {
    Text(
        pluralStringResource(R.plurals.news_feeds_failing, titles.size, titles.size, titles.joinToString(", ")),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.statusColors.red,
    )
}
