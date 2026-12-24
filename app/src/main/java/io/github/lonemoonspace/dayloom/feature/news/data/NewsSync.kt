package io.github.lonemoonspace.dayloom.feature.news.data

import io.github.lonemoonspace.dayloom.R
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.i18n.uiText
import io.github.lonemoonspace.dayloom.core.refresh.CachedSource
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCadence
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.refresh.SourceInput
import io.github.lonemoonspace.dayloom.core.secret.SecretState
import io.github.lonemoonspace.dayloom.core.storage.Snapshot
import io.github.lonemoonspace.dayloom.core.storage.SnapshotStore
import io.github.lonemoonspace.dayloom.core.time.AppClock
import io.github.lonemoonspace.dayloom.feature.news.domain.ArticleOwner
import io.github.lonemoonspace.dayloom.feature.news.domain.ArticleStore
import io.github.lonemoonspace.dayloom.feature.news.domain.Feed
import io.github.lonemoonspace.dayloom.feature.news.domain.FeedPolicy
import io.github.lonemoonspace.dayloom.feature.news.domain.NewsSourceKind
import io.github.lonemoonspace.dayloom.feature.news.domain.NewsSyncPolicy
import io.github.lonemoonspace.dayloom.feature.news.domain.PushPlan
import io.github.lonemoonspace.dayloom.feature.news.domain.SyncSummary
import java.time.Duration
import java.time.ZonedDateTime
import java.util.Objects
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Two-way sync with Miniflux. Network calls run outside the lock, so a tap is never held up by a slow server; every read
 * and write of the stored articles runs inside it, and the merge only clears a pending change whose value was the one sent.
 * The stored articles belong to one server ([owner]); a sync with another one drops them once that server has answered, and
 * nothing stored is ever sent to a server it did not come from.
 * 与 Miniflux 的双向同步。网络调用在锁外进行，服务器慢时点按也不会卡住；对本地文章的每次读写都在锁内，合并时只清除值与已发送值
 * 相同的待发送修改。本地文章属于一台服务器（[owner]）；与另一台同步时，等那台服务器成功应答后才清空，本地的东西绝不会发给它不是来自的服务器。
 */
class NewsSync(
    private val store: ArticleStore,
    private val api: MinifluxApi,
    private val owner: ArticleOwner,
    /** Shared with [FeedSync]: both read and write the same stored articles. / 与 [FeedSync] 共用：两者读写的是同一批本地文章。 */
    private val lock: Mutex = Mutex(),
) {

    /** One immediate push at a time, so a quick read-then-unread reaches the server in that order. / 同一时间只有一次即时推送，快速的已读再未读按这个顺序到达服务器。 */
    private val pushLock = Mutex()

    /** Read states already sent since the last sync, so opening articles does not resend them. / 上次同步以来已发出的已读状态，打开文章时不再重复发送。 */
    private val sentSinceSync = ConcurrentHashMap<Long, Boolean>()

    suspend fun sync(baseUrl: String, token: String, nowMillis: Long): SyncSummary {
        // Download before adopting: a mistyped address, a refused token or a page that is not Miniflux throws here and must
        // not cost the articles of the server before, which could not all be downloaded again.
        // 先下载再接管：地址打错、令牌被拒或对方不是 Miniflux 会在这里抛出，不能因此丢掉上一台服务器的文章，那些文章没法全部重新下载。
        val unread = api.unread(baseUrl, token)
        val starred = api.starred(baseUrl, token)
        val plan = lock.withLock {
            adopt(baseUrl)
            NewsSyncPolicy.pushPlan(store.pending(), unread, starred)
        }
        // A failed push keeps the changes pending for the next sync; the download still lands. / 推送失败时修改保留待发送，下载的内容照样写入。
        val unsent = push(baseUrl, token, plan)
        lock.withLock {
            if (!owns(baseUrl)) return store.summary()
            val result = NewsSyncPolicy.merge(
                local = store.all(),
                unread = unread,
                starred = starred,
                sentRead = if (unsent.read) emptyMap() else plan.sentRead,
                sentStarred = plan.sentStarred - unsent.stars,
                nowMillis = nowMillis,
            )
            store.apply(result)
            sentSinceSync.clear()
        }
        fetchFullTexts(baseUrl, token, nowMillis)
        return lock.withLock { store.summary() }.copy(pushRejected = unsent.read || unsent.stars.isNotEmpty())
    }

    /** What a push did not get to the server: the read states, and the stars of these articles. / 一次推送没能送到服务器的东西：已读状态，以及这些文章的收藏。 */
    private class Unsent(val read: Boolean, val stars: Set<Long>)

    /**
     * Sends [plan]. The stars go one by one and each stands for itself: a refused one does not hold up those after it, and one
     * whose article is gone from the server is let go, or it would be refused with every sync from then on.
     * 发送 [plan]。收藏一个一个发，各算各的：被拒绝的不耽误后面的；文章在服务器上已经没有了的就放下，否则从此每次同步都会被拒绝。
     */
    private suspend fun push(baseUrl: String, token: String, plan: PushPlan): Unsent {
        val stars = plan.toggleStar.toMutableSet()
        try {
            api.setStatus(baseUrl, token, plan.markRead, read = true)
            api.setStatus(baseUrl, token, plan.markUnread, read = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Unsent(read = true, stars)
        }
        for (id in plan.toggleStar) {
            try {
                api.toggleStar(baseUrl, token, id)
                stars -= id
            } catch (e: CancellationException) {
                throw e
            } catch (_: AppError.Http) {
                // This one waits for the next sync. / 这一个等下次同步。
            } catch (_: Exception) {
                // No answer at all: the others would only time out one after another. / 完全没有应答：剩下的也只会一个接一个地超时。
                break
            }
        }
        return Unsent(read = false, stars)
    }

    /**
     * Makes [baseUrl] the owner of the stored articles, dropping those of any other server; called only once [baseUrl] has
     * answered. A blank owner (articles stored before the owner was recorded) is taken to be this server, so an update keeps
     * them. The articles go before the owner changes: dying in between leaves an empty store under the old owner, never old
     * articles under the new one.
     * Caller holds [lock].
     * 让 [baseUrl] 成为本地文章的归属，删除其他服务器的文章；只在 [baseUrl] 已经成功应答后调用。归属为空（记录归属之前存下的文章）时
     * 视为就是这台服务器，升级后不会丢。先删文章再改归属：中途被杀只会留下归属旧服务器的空表，不会让旧文章挂在新服务器名下。
     * 调用方需持有 [lock]。
     */
    private suspend fun adopt(baseUrl: String) {
        val current = owner.get()
        if (current == baseUrl) return
        if (current.isNotBlank()) {
            store.clear()
            sentSinceSync.clear()
        }
        owner.set(baseUrl)
    }

    /**
     * True when the stored articles came from [baseUrl], so their ids mean the same there. Until a sync has recorded the
     * owner nothing is sent: fetch-content rewrites the entry on the server, so a wrong id is not harmless.
     * 本地文章来自 [baseUrl]、id 在那边含义相同时为 true。同步记录归属之前什么都不发：fetch-content 会改写服务器上的条目，
     * id 错了并非无害。
     * Caller holds [lock]. / 调用方需持有 [lock]。
     */
    private suspend fun owns(baseUrl: String) = owner.get() == baseUrl

    /**
     * Fetches the full text of a few excerpt-only articles; one that fails waits before it is tried again, and never fails
     * the sync.
     * 为几篇只有摘要的文章抓取全文；失败的等一段时间再试，也不会让同步失败。
     */
    private suspend fun fetchFullTexts(baseUrl: String, token: String, nowMillis: Long) {
        val due = lock.withLock { NewsSyncPolicy.fullTextDue(store.all(), nowMillis) }
        for (article in due) fetchFullText(baseUrl, token, article.id, nowMillis)
    }

    /**
     * Fetches one article's full text and keeps it when it is more than an excerpt; false when it could not be had. The
     * outcome is stored: a failure waits [NewsSyncPolicy.FULL_TEXT_RETRY], a text that is short on the server too is not
     * asked for again.
     * 抓取一篇文章的全文，比摘要长时保存；拿不到时返回 false。结果会存下来：失败的等 [NewsSyncPolicy.FULL_TEXT_RETRY] 再试，服务器上也
     * 一样短的不再请求。
     */
    suspend fun fetchFullText(baseUrl: String, token: String, id: Long, nowMillis: Long): Boolean {
        if (!lock.withLock { owns(baseUrl) }) return false
        val html = try {
            api.fetchContent(baseUrl, token, id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The excerpt stays; a later sync or opening the article tries again. / 摘要保留；之后的同步或打开文章时再试。
            lock.withLock { if (owns(baseUrl)) store.markFullTextTried(id, nowMillis) }
            return false
        }
        return lock.withLock {
            when {
                !owns(baseUrl) -> false
                NewsSyncPolicy.isStub(html) -> false.also { store.markFullTextTried(id, NewsSyncPolicy.FULL_TEXT_SHORT) }
                else -> true.also { store.saveContent(id, html) }
            }
        }
    }

    suspend fun markRead(id: Long, read: Boolean, nowMillis: Long) = lock.withLock { store.markRead(id, read, if (read) nowMillis else 0) }

    suspend fun markStarred(id: Long, starred: Boolean) = lock.withLock { store.markStarred(id, starred) }

    /**
     * Sends pending read states right away, so another device sees them before the next sync. They stay pending: the next
     * sync sends them once more and clears them, which is harmless because setting a state is idempotent. Stars wait for
     * the sync: Miniflux only toggles them, which is safe only against the server's current state. Nothing is sent to a
     * server the articles did not come from.
     * 立即发送待发送的已读状态，其他设备不用等下一次同步就能看到。它们仍保持待发送：下一次同步会再发一次并清除——设置状态是幂等的，
     * 重复发送无害。收藏等同步时再发：Miniflux 只能切换收藏，只有对照服务器当前状态才安全。文章不是来自的服务器，什么都不发。
     */
    suspend fun pushReadStates(baseUrl: String, token: String) = pushLock.withLock {
        val pending = lock.withLock { if (owns(baseUrl)) store.pending() else emptyList() }
            .mapNotNull { a -> a.pendingRead?.let { a.id to it } }
            .filter { (id, read) -> sentSinceSync[id] != read }
        if (pending.isEmpty()) return@withLock
        api.setStatus(baseUrl, token, pending.filter { it.second }.map { it.first }, read = true)
        api.setStatus(baseUrl, token, pending.filterNot { it.second }.map { it.first }, read = false)
        sentSinceSync.putAll(pending)
    }
}

/** What the sync needs: the Miniflux server, or the feeds to read. / 同步需要的输入：Miniflux 服务器，或要读取的订阅源。 */
sealed interface NewsParams {
    data class Miniflux(val baseUrl: String) : NewsParams

    data class Feeds(val feeds: List<Feed>) : NewsParams
}

/** The settings the source reads. / 来源读取的设置。 */
data class NewsSourceSettings(val kind: NewsSourceKind, val serverUrl: String, val feeds: List<Feed>)

/**
 * `news.sync`: runs the sync in the shared refresh round (every 30 minutes, also in the background) and keeps the home
 * card's numbers as its snapshot; the articles themselves live in Room. Reads Miniflux or the feeds, whichever source the
 * user chose. The feeds share one snapshot key, so adding a feed refreshes without losing the per-feed validators.
 * `news.sync`：在共用的刷新轮次里运行同步（每 30 分钟一次，后台也跑），快照里只存首页卡片要的数字；文章本身在 Room 里。按用户选择的
 * 来源读取 Miniflux 或订阅源。所有订阅源共用一个快照 key，添加订阅源会触发刷新，但不会丢掉各个源的校验值。
 */
class NewsSyncSource(
    id: SourceId,
    store: SnapshotStore<SyncSummary>,
    clock: AppClock,
    settings: Flow<NewsSourceSettings>,
    secret: Flow<SecretState>,
    private val token: suspend () -> String,
    private val sync: NewsSync,
    private val feedSync: FeedSync,
) : CachedSource<NewsParams, SyncSummary>(id, store, clock) {

    override val schemaVersion = 1

    override val maxAge: Duration = Duration.ofHours(3)

    override val cadence = RefreshCadence(interval = Duration.ofMinutes(30))

    override val inputs: Flow<SourceInput<NewsParams>> = combine(settings, secret) { settings, s ->
        when (settings.kind) {
            NewsSourceKind.RSS -> if (settings.feeds.isEmpty()) {
                SourceInput.Missing(uiText(R.string.news_setup_feeds))
            } else {
                SourceInput.Ready(NewsParams.Feeds(settings.feeds), key = FeedPolicy.OWNER, refreshKey = settings.feeds.map { it.url })
            }
            NewsSourceKind.MINIFLUX -> {
                val normalized = NewsSyncPolicy.normalizeBaseUrl(settings.serverUrl)
                when {
                    normalized == null -> SourceInput.Missing(uiText(R.string.news_setup_server))
                    s.display.isBlank() -> SourceInput.Missing(uiText(R.string.news_setup_token))
                    else -> SourceInput.Ready(NewsParams.Miniflux(normalized), key = normalized, refreshKey = normalized to Objects.hash(s.display, s.unreadable))
                }
            }
        }
    }

    override suspend fun fetch(params: NewsParams, now: ZonedDateTime, previous: Snapshot<SyncSummary>?): SyncSummary {
        val nowMillis = now.toInstant().toEpochMilli()
        return when (params) {
            is NewsParams.Feeds -> feedSync.sync(params.feeds, previous?.value?.feeds.orEmpty(), nowMillis)
            is NewsParams.Miniflux -> {
                val key = token().ifBlank { throw AppError.NotConfigured(uiText(R.string.news_setup_token)) }
                sync.sync(params.baseUrl, key, nowMillis)
            }
        }
    }
}
