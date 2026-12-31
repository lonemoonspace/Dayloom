package io.github.lonemoonspace.dayloom.core.storage

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer

/**
 * Creates the JSON-document stores (`app_settings`, `shared_data`, `background_runs`). Each file must be opened only once per
 * process.
 * 创建 JSON 文档类存储（`app_settings`、`shared_data`、`background_runs`）。每个文件在进程内只能打开一次。
 */
object AppStores {
    /**
     * A store for [item] that keeps a document it cannot decode: [onUnreadable] gets its bytes to copy aside, [fallback]
     * stands in, and saving is refused until the user starts it over (see [GuardedStore]).
     * [item] 的存储，解不出来的文档会保留下来：[onUnreadable] 拿到它的字节去另存一份，[fallback] 顶替，用户选择重新开始之前
     * 拒绝保存（见 [GuardedStore]）。
     */
    fun <T> guardedJsonStore(
        item: StoredItem,
        serializer: KSerializer<T>,
        default: T,
        scope: CoroutineScope,
        onUnreadable: (ByteArray, Throwable) -> Unit,
        /** What stands in while the file cannot be read, and what starting over saves. / 文件读不出来时顶替的值，也是重新开始时存下的值。 */
        fallback: T = default,
        /**
         * Keeps a copy before starting over replaces the document; false when it could not. Without one, starting over is refused.
         * 重新开始替换文档之前另存一份；存不成时返回 false。没有它就拒绝重新开始。
         */
        keepCopy: (ByteArray) -> Boolean = { false },
        produceFile: () -> File,
    ): GuardedStore<T> = GuardedValueStore(
        guardedJsonFileDataStore(serializer, default, fallback, scope, onUnreadable, produceFile),
        item,
        fallback,
        keepCopy,
    )

    /**
     * A store for what the app can do without: a document it cannot decode simply starts over, with [onUnreadable] told why.
     * 存放丢了也无妨的内容：解不出来的文档直接重新开始，原因告诉 [onUnreadable]。
     */
    fun <T> jsonStore(
        serializer: KSerializer<T>,
        default: T,
        scope: CoroutineScope,
        onUnreadable: (Throwable) -> Unit,
        produceFile: () -> File,
    ): ValueStore<T> {
        val dataStore = jsonFileDataStore(serializer, default, scope, onUnreadable, produceFile)
        return object : ValueStore<T> {
            override val flow: Flow<T> = dataStore.data.retryOnReadError()

            override suspend fun update(transform: (T) -> T) {
                dataStore.updateData { transform(it) }
            }
        }
    }

    const val APP_SETTINGS_FILE = "app_settings"
    const val SHARED_DATA_FILE = "shared_data"
    const val BACKGROUND_RUNS_FILE = "background_runs"
}
