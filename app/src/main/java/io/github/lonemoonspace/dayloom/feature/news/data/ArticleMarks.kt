package io.github.lonemoonspace.dayloom.feature.news.data

import io.github.lonemoonspace.dayloom.core.time.AppClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The user's Miniflux server, ready to be called; not a data class, whose text would show the token. / 用户的 Miniflux 服务器，地址与令牌齐全；不用 data class，免得转成文字时带出令牌。 */
class MinifluxServer(val baseUrl: String, val token: String)

/**
 * What the user marks on an article: read or unread, starred or not. Only writing the mark down is a save. The app does its
 * saves one at a time, so a request inside one would make every other change wait until a server that does not answer times
 * out; the server is therefore told afterwards, outside the save.
 * 用户给文章做的标记：已读或未读、收藏或不收藏。只有把标记记下来才算保存。整个 App 的保存一次只做一个，在里面发请求的话，
 * 服务器不应答时，其他所有改动都要等到它超时；所以存好之后再另外告诉服务器，不放在保存里。
 */
class ArticleMarks(
    private val sync: NewsSync,
    private val clock: AppClock,
    private val scope: CoroutineScope,
    /** `ModuleContext.save`. */
    private val save: (suspend () -> Unit) -> Unit,
    /** The server in use; null when there is none to tell. / 正在使用的服务器；没有可告诉的服务器时为 null。 */
    private val server: suspend () -> MinifluxServer?,
) {
    fun setRead(id: Long, read: Boolean) = save {
        sync.markRead(id, read, clock.now().toInstant().toEpochMilli())
        scope.launch { pushReadStates() }
    }

    fun setStarred(id: Long, starred: Boolean) = save { sync.markStarred(id, starred) }

    /** Best effort: whatever fails here goes out with the next sync. / 尽力而为：这里失败的会随下一次同步发出。 */
    private suspend fun pushReadStates() {
        try {
            val target = server() ?: return
            sync.pushReadStates(target.baseUrl, target.token)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Still pending; the next sync retries. / 仍是待发送，下一次同步会重试。
        }
    }
}
