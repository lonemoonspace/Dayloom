package io.github.lonemoonspace.dayloom.core.storage

import androidx.datastore.core.DataStore
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.error.readingStorage
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * A [ValueStore] that never saves over data it could not read. While [unreadable], [flow] carries a fallback and [update]
 * throws [AppError.Unreadable], so a fixed version of the app can still read the original; [startOver] replaces it.
 * 不会在读不出来的数据上覆盖保存的 [ValueStore]。[unreadable] 期间，[flow] 给出替补值，[update] 抛 [AppError.Unreadable]，
 * 修好的版本还能读回原来的内容；[startOver] 才把它换掉。
 */
interface GuardedStore<T> : ValueStore<T> {
    val unreadable: Flow<Boolean>

    /**
     * Replaces what could not be read with the fallback, so saving works again; does nothing once it reads fine. Refused
     * with [AppError.Storage] when no copy of the unreadable data can be kept, since the notice promises one stays.
     * 用替补值换掉读不出来的内容，之后就能照常保存；已经读得出来时什么都不做。读不出来的数据存不下副本时以 [AppError.Storage]
     * 拒绝，因为提示里承诺了副本会留着。
     */
    suspend fun startOver()
}

internal class GuardedValueStore<T>(
    private val dataStore: DataStore<Stored<T>>,
    private val item: StoredItem,
    private val fallback: T,
    /** Keeps a copy of unreadable bytes; false when it could not. / 另存读不出来的字节；存不成时返回 false。 */
    private val keepCopy: (ByteArray) -> Boolean,
) : GuardedStore<T> {
    private val data = dataStore.data.retryOnReadError()

    override val flow: Flow<T> = data.map { it.value }.distinctUntilChanged()

    override val unreadable: Flow<Boolean> = data.map { it.unreadable }.distinctUntilChanged()

    // A one-off read fails instead of waiting out a broken file; only observers wait. / 单次读取直接失败，不去等坏掉的文件；只有观察者等待。
    override suspend fun get(): T = readingStorage { dataStore.data.first() }.value

    override suspend fun update(transform: (T) -> T) {
        dataStore.updateData { current ->
            if (current.unreadable) throw AppError.Unreadable(item)
            Stored(transform(current.value))
        }
    }

    override suspend fun startOver() {
        dataStore.updateData { current ->
            val raw = current.raw ?: return@updateData current
            if (!withContext(Dispatchers.IO) { keepCopy(raw) }) throw AppError.Storage(IOException("could not copy $item aside"))
            Stored(fallback)
        }
    }
}
