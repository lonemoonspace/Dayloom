package io.github.lonemoonspace.dayloom.core.storage

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.error.toSaveError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield

/**
 * Saves what the user changed. Each write runs in the app scope, so leaving the screen does not cancel it, and a failed write
 * becomes one entry on [failures] (the app says "Not saved") instead of an exception that would crash the app. Saves run one at
 * a time in the order they were asked for, so when a switch is flipped twice quickly the last flip is what stays stored.
 * Because every save in the app waits for the ones before it, a write only touches the phone's own storage: a request to a
 * server belongs after the save, not in it.
 * Background writes (caches, notification state) do not come here: nobody is waiting for them, so they fail quietly.
 * 保存用户改动的东西。每次写入都在应用级作用域里运行，离开页面不会把它取消；写入失败时变成 [failures] 上的一条（App 显示
 * 「没保存成功」），而不是让 App 崩溃的异常。保存一次只做一个，按要求的先后顺序进行，所以开关连拨两下时，存下的是最后那一下。
 * 整个 App 的每次保存都要等前面的做完，所以写入只碰手机自己的存储：发给服务器的请求放在保存之后，不放在里面。
 * 后台自己写的东西（缓存、通知状态）不走这里：没有人在等它们，失败了就悄悄放下。
 */
class Saves(
    private val scope: CoroutineScope,
    /** For the log. / 用来写日志。 */
    private val onFailure: (Throwable) -> Unit = {},
) {
    private val _failures = MutableSharedFlow<AppError>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Failed saves as they happen; a later collector does not get old ones. / 发生的保存失败；之后才开始收集的不会收到旧的。 */
    val failures: SharedFlow<AppError> = _failures.asSharedFlow()

    /** One save at a time; the lock is fair, so saves keep the order they were asked in. / 一次一个保存；这把锁是公平的，保存按要求的先后进行。 */
    private val queue = Mutex()

    /** Saves without waiting, for switches and lists that show the stored value anyway. / 不等结果的保存，用于本来就显示已存值的开关和列表。 */
    fun launch(write: suspend () -> Unit): Job =
        scope.launch(start = CoroutineStart.UNDISPATCHED) { inTurn(write)?.let { _failures.tryEmit(it) } }

    /**
     * Saves and waits, for a dialog that closes only once its change is stored: null when saved, else what went wrong, for
     * the dialog itself to show (so it is not also put on [failures]). The write still runs in the app scope: if the caller
     * goes away, the write goes on, and a failure then goes on [failures] because nobody is left to show it.
     * 保存并等待结果，用于存好了才关的对话框：存好了返回 null，否则返回出了什么错，由对话框自己显示（所以不再放到 [failures]
     * 上）。写入仍在应用级作用域里运行：调用方走了，写入照样进行；这时的失败放到 [failures] 上，因为已经没人来显示它了。
     */
    suspend fun await(write: suspend () -> Unit): AppError? {
        val save = scope.async(start = CoroutineStart.UNDISPATCHED) { inTurn(write) }
        return try {
            save.await()
        } catch (e: CancellationException) {
            scope.launch { save.await()?.let { _failures.tryEmit(it) } }
            throw e
        }
    }

    /**
     * Takes a place in the queue at once, on the caller's thread (the coroutine starts undispatched, so two quick taps queue
     * in the order they came), then leaves that thread before writing.
     * 立刻在调用方的线程上排进队列（协程不经调度就开始，所以连按两下也按先后排队），然后离开这个线程再写入。
     */
    private suspend fun inTurn(write: suspend () -> Unit): AppError? = queue.withLock {
        yield()
        attempt(write)
    }

    private suspend fun attempt(write: suspend () -> Unit): AppError? = try {
        write()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onFailure(e)
        e.toSaveError()
    }
}
