package io.github.lonemoonspace.dayloom.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.error.readingStorage
import io.github.lonemoonspace.dayloom.core.json.AppJson
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer

/**
 * The `module_settings` file: one key per module (the module id), holding that module's settings as JSON.
 * Modules never see each other's keys, except a split-out module reading its [Former] one until it saves its own. When the
 * entry a module reads (its own, or that former one) cannot be decoded, it stays as it is: the module runs on its defaults,
 * its saves are refused until [startOver], and [onUnreadable] gets the text so it can be copied aside.
 * `module_settings` 文件：每个模块一个键（模块 id），值是该模块设置的 JSON。
 * 模块之间看不到彼此的键，只有拆分出来的模块在保存自己的设置之前会读原模块（[Former]）的键。模块读的那一项（自己的，或者
 * 原模块的）解不出来时原样保留：模块按默认设置运行，[startOver] 之前拒绝保存，[onUnreadable] 拿到原文去另存一份。
 */
class ModuleSettingsStore(
    private val dataStore: DataStore<Preferences>,
    /**
     * Keeps a copy of an entry that is about to be replaced by starting over; false when it could not. Called off the main
     * thread. Without one, starting over is refused, since the notice promises the copy stays on the phone.
     * 在「重新开始」替换某一项之前另存它；存不成时返回 false。不在主线程上调用。没有它就拒绝重新开始，因为提示里承诺了副本
     * 会留在手机里。
     */
    private val keepCopy: (moduleId: String, raw: String) -> Boolean = { _, _ -> false },
    /** An entry that cannot be decoded, with its text; called again only when the text changes. / 解不出来的条目及其原文；原文变了才会再调用。 */
    private val onUnreadable: (moduleId: String, raw: String, Throwable) -> Unit = { _, _, _ -> },
) {
    /**
     * Where a split-out module's settings come from until it saves its own: the entry of [moduleId], read by [read].
     * 拆分出来的模块在保存自己的设置之前，设置从哪里来：[moduleId] 的条目，由 [read] 读出。
     */
    class Former<T> private constructor(val moduleId: String, internal val read: (String) -> T) {
        companion object {
            fun <T, F> of(moduleId: String, serializer: KSerializer<F>, convert: (F) -> T): Former<T> =
                Former(moduleId) { raw -> convert(AppJson.standard.decodeFromString(serializer, raw)) }
        }
    }

    private val stores = MutableStateFlow<List<ModuleValueStore<*>>>(emptyList())

    fun <T> forModule(moduleId: String, serializer: KSerializer<T>, default: T, former: Former<T>? = null): GuardedStore<T> =
        ModuleValueStore(moduleId, serializer, default, former).also { store -> stores.update { it + store } }

    /**
     * Ids of the modules whose settings cannot be read, among those whose settings were opened.
     * 设置读不出来的模块 id（只看已经打开过设置的模块）。
     */
    val unreadable: Flow<Set<String>> = combine(dataStore.data.retryOnReadError(), stores) { prefs, list ->
        list.filter { it.isUnreadable(prefs) }.mapTo(mutableSetOf()) { it.moduleId }
    }.distinctUntilChanged()

    /** Lets [moduleId] save again, on its defaults. / 让 [moduleId] 换成默认设置，之后照常保存。 */
    suspend fun startOver(moduleId: String) {
        stores.value.firstOrNull { it.moduleId == moduleId }?.startOver()
    }

    private inner class ModuleValueStore<T>(
        val moduleId: String,
        private val serializer: KSerializer<T>,
        private val default: T,
        private val former: Former<T>?,
    ) : GuardedStore<T> {
        private val key = stringPreferencesKey(moduleId)
        private val formerKey = former?.let { stringPreferencesKey(it.moduleId) }

        /** The last texts decoded and their results, so an unchanged entry is not decoded or reported again. / 上次解码的原文及结果，条目没变就不重复解码、不重复报告。 */
        @Volatile
        private var last: Pair<String, Result<T>>? = null

        @Volatile
        private var lastFormer: Pair<String, Result<T>>? = null

        override val flow: Flow<T> = dataStore.data
            .retryOnReadError()
            .map { it[key] to formerKey?.let(it::get) }
            // Decode only when this module's entry changed, not on every write to another module.
            // 只在本模块的条目变化时解码，其他模块写入时不重复解码。
            .distinctUntilChanged()
            .map { (raw, formerRaw) -> settings(raw, formerRaw).getOrDefault(default) }

        override val unreadable: Flow<Boolean> = dataStore.data.retryOnReadError().map { isUnreadable(it) }.distinctUntilChanged()

        // A one-off read fails instead of waiting out a broken file; only observers wait. / 单次读取直接失败，不去等坏掉的文件；只有观察者等待。
        override suspend fun get(): T = settings(readingStorage { dataStore.data.first() }).getOrDefault(default)

        override suspend fun update(transform: (T) -> T) {
            dataStore.edit { prefs ->
                val current = settings(prefs).getOrElse { throw AppError.Unreadable(StoredItem.Module(moduleId)) }
                prefs[key] = AppJson.standard.encodeToString(serializer, transform(current))
            }
        }

        override suspend fun startOver() {
            dataStore.edit { prefs ->
                if (!isUnreadable(prefs)) return@edit
                // The module's own entry is replaced only once a copy is kept; a former module's entry is left as it is.
                // 本模块自己的条目要先另存才替换；原模块的条目则原样不动。
                val raw = prefs[key]
                if (!raw.isNullOrBlank() && !withContext(Dispatchers.IO) { keepCopy(moduleId, raw) }) {
                    throw AppError.Storage(IOException("could not copy the settings of $moduleId aside"))
                }
                prefs[key] = AppJson.standard.encodeToString(serializer, default)
            }
        }

        fun isUnreadable(prefs: Preferences): Boolean = settings(prefs).isFailure

        private fun settings(prefs: Preferences): Result<T> = settings(prefs[key], formerKey?.let(prefs::get))

        /**
         * The module's own entry, else the former module's until this one saves its own, else the defaults; a failure when the
         * entry in use cannot be decoded.
         * 本模块自己的条目；没有时，在本模块保存自己的设置之前用原模块的条目；都没有就是默认设置。用到的那一项解不出来时返回失败。
         */
        private fun settings(raw: String?, formerRaw: String?): Result<T> = when {
            !raw.isNullOrBlank() -> decode(raw)
            former != null && !formerRaw.isNullOrBlank() -> decodeFormer(former, formerRaw)
            else -> Result.success(default)
        }

        private fun decode(raw: String): Result<T> {
            last?.let { (text, result) -> if (text == raw) return result }
            val result = try {
                Result.success(AppJson.standard.decodeFromString(serializer, raw))
            } catch (e: IllegalArgumentException) {
                // SerializationException is an IllegalArgumentException. / SerializationException 是 IllegalArgumentException 的子类。
                onUnreadable(moduleId, raw, e)
                Result.failure(e)
            }
            last = raw to result
            return result
        }

        private fun decodeFormer(former: Former<T>, raw: String): Result<T> {
            lastFormer?.let { (text, result) -> if (text == raw) return result }
            val result = try {
                Result.success(former.read(raw))
            } catch (e: IllegalArgumentException) {
                onUnreadable(former.moduleId, raw, e)
                Result.failure(e)
            }
            lastFormer = raw to result
            return result
        }
    }
}
