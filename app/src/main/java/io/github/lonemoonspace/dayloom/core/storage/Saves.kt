package io.github.lonemoonspace.dayloom.core.storage

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.error.toSaveError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Saves what the user changed. Each write runs in the app scope, so leaving the screen does not cancel it, and a failed write
 * becomes one entry on [failures] (the app says "Not saved") instead of an exception that would crash the app.
 * Background writes (caches, notification state) do not come here: nobody is waiting for them, so they fail quietly.
 * 保存用户改动的东西。每次写入都在应用级作用域里运行，离开页面不会把它取消；写入失败时变成 [failures] 上的一条（App 显示
 * 「没保存成功」），而不是让 App 崩溃的异常。后台自己写的东西（缓存、通知状态）不走这里：没有人在等它们，失败了就悄悄放下。
 */
class Saves(
    private val scope: CoroutineScope,
    /** For the log. / 用来写日志。 */
    private val onFailure: (Throwable) -> Unit = {},
) {
    private val _failures = MutableSharedFlow<AppError>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Failed saves as they happen; a later collector does not get old ones. / 发生的保存失败；之后才开始收集的不会收到旧的。 */
    val failures: SharedFlow<AppError> = _failures.asSharedFlow()

    /** Saves without waiting, for switches and lists that show the stored value anyway. / 不等结果的保存，用于本来就显示已存值的开关和列表。 */
    fun launch(write: suspend () -> Unit): Job = scope.launch { attempt(write)?.let { _failures.tryEmit(it) } }

    /**
     * Saves and waits, for a dialog that closes only once its change is stored: null when saved, else what went wrong, for
     * the dialog itself to show (so it is not also put on [failures]). The write still runs in the app scope: if the caller
     * goes away, the write goes on.
     * 保存并等待结果，用于存好了才关的对话框：存好了返回 null，否则返回出了什么错，由对话框自己显示（所以不再放到 [failures]
     * 上）。写入仍在应用级作用域里运行：调用方走了，写入照样进行。
     */
    suspend fun await(write: suspend () -> Unit): AppError? = scope.async { attempt(write) }.await()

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
