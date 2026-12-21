package io.github.lonemoonspace.dayloom.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.okio.OkioSerializer
import androidx.datastore.core.okio.OkioStorage
import io.github.lonemoonspace.dayloom.core.json.AppJson
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.KSerializer
import okio.BufferedSink
import okio.BufferedSource
import okio.FileSystem
import okio.Path.Companion.toOkioPath

/**
 * A DataStore holding one JSON document in its own file. Only one instance may exist per file in a process,
 * so these are created in `AppGraph` (or with a temp file in tests).
 * 一个文件存一份 JSON 的 DataStore。同一文件在进程内只能有一个实例，所以只在 `AppGraph` 里创建（测试用临时文件）。
 *
 * OkioStorage instead of the File-based serializer: the latter cannot replace an existing file on Windows JVMs,
 * which breaks local unit tests.
 * 用 OkioStorage 而不是 File 版序列化器：后者在 Windows JVM 上无法覆盖已有文件，本地单测会失败。
 */
internal fun <T> jsonFileDataStore(
    serializer: KSerializer<T>,
    default: T,
    scope: CoroutineScope,
    onDecodeError: (Throwable) -> Unit,
    produceFile: () -> File,
): DataStore<T> = DataStoreFactory.create(
    storage = OkioStorage(
        fileSystem = FileSystem.SYSTEM,
        serializer = JsonOkioSerializer(serializer, default, onDecodeError),
        producePath = { produceFile().toOkioPath() },
    ),
    scope = scope,
)

private class JsonOkioSerializer<T>(
    private val serializer: KSerializer<T>,
    override val defaultValue: T,
    private val onDecodeError: (Throwable) -> Unit,
) : OkioSerializer<T> {

    // A corrupt or incompatible document falls back to the default instead of throwing CorruptionException:
    // a broken settings file must not lock the user out of the app. SerializationException is an IllegalArgumentException.
    // 损坏或不兼容的文档回退为默认值，而不是抛 CorruptionException：设置文件坏了不能让用户无法使用 App。
    // SerializationException 是 IllegalArgumentException 的子类。
    override suspend fun readFrom(source: BufferedSource): T {
        val text = source.readUtf8()
        if (text.isBlank()) return defaultValue
        return try {
            AppJson.standard.decodeFromString(serializer, text)
        } catch (e: IllegalArgumentException) {
            onDecodeError(e)
            defaultValue
        }
    }

    override suspend fun writeTo(t: T, sink: BufferedSink) {
        sink.writeUtf8(AppJson.standard.encodeToString(serializer, t))
    }
}

/**
 * A stored value; [raw] holds the file's bytes when they could not be read, and [value] is then the fallback.
 * 存着的值；文件读不出来时，[raw] 是文件的原始字节，[value] 是替补值。
 */
internal class Stored<T>(val value: T, val raw: ByteArray? = null) {
    val unreadable: Boolean get() = raw != null

    // DataStore skips a write when the new value equals the old one, so equality is by content. / 新值等于旧值时 DataStore 不写，所以按内容比较相等。
    override fun equals(other: Any?): Boolean = other is Stored<*> && other.value == value && other.raw.contentEquals(raw)

    override fun hashCode(): Int = 31 * (value?.hashCode() ?: 0) + raw.contentHashCode()
}

/**
 * Like [jsonFileDataStore], but a document that cannot be decoded is reported through [onUnreadable] and marked, instead of
 * quietly becoming the default that the next write would save over it. [fallback] stands in meanwhile.
 * 和 [jsonFileDataStore] 一样，只是解不出来的文档会经 [onUnreadable] 报告并做上标记，而不是悄悄变成默认值、下次写入时把它覆盖掉。
 * 这期间由 [fallback] 顶替。
 */
internal fun <T> guardedJsonFileDataStore(
    serializer: KSerializer<T>,
    default: T,
    fallback: T,
    scope: CoroutineScope,
    onUnreadable: (ByteArray, Throwable) -> Unit,
    produceFile: () -> File,
): DataStore<Stored<T>> = DataStoreFactory.create(
    storage = OkioStorage(
        fileSystem = FileSystem.SYSTEM,
        serializer = GuardedJsonSerializer(serializer, default, fallback, onUnreadable),
        producePath = { produceFile().toOkioPath() },
    ),
    scope = scope,
)

private class GuardedJsonSerializer<T>(
    private val serializer: KSerializer<T>,
    default: T,
    private val fallback: T,
    private val onUnreadable: (ByteArray, Throwable) -> Unit,
) : OkioSerializer<Stored<T>> {

    override val defaultValue: Stored<T> = Stored(default)

    // SerializationException is an IllegalArgumentException. / SerializationException 是 IllegalArgumentException 的子类。
    override suspend fun readFrom(source: BufferedSource): Stored<T> {
        val bytes = source.readByteArray()
        val text = bytes.decodeToString()
        if (text.isBlank()) return defaultValue
        return try {
            Stored(AppJson.standard.decodeFromString(serializer, text))
        } catch (e: IllegalArgumentException) {
            onUnreadable(bytes, e)
            Stored(fallback, raw = bytes)
        }
    }

    override suspend fun writeTo(t: Stored<T>, sink: BufferedSink) {
        sink.writeUtf8(AppJson.standard.encodeToString(serializer, t.value))
    }
}
