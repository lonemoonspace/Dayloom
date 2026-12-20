package io.github.lonemoonspace.dayloom.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.error.readingStorage
import io.github.lonemoonspace.dayloom.core.json.AppJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.KSerializer

/**
 * The `module_settings` file: one key per module (the module id), holding that module's settings as JSON.
 * Modules never see each other's keys, except a split-out module reading its [Former] one until it saves its own. An entry
 * that cannot be decoded stays as it is: the module runs on its defaults, its saves are refused until [startOver], and
 * [onUnreadable] gets the text so it can be copied aside.
 * `module_settings` 文件：每个模块一个键（模块 id），值是该模块设置的 JSON。
 * 模块之间看不到彼此的键，只有拆分出来的模块在保存自己的设置之前会读原模块（[Former]）的键。解不出来的条目原样保留：模块按
 * 默认设置运行，[startOver] 之前拒绝保存，[onUnreadable] 拿到原文去另存一份。
 */
class ModuleSettingsStore(
    private val dataStore: DataStore<Preferences>,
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
     * Ids of the modules whose own entry cannot be read, among those whose settings were opened.
     * 自己的条目读不出来的模块 id（只看已经打开过设置的模块）。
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

        /** The last text decoded and its result, so an unchanged entry is not decoded again. / 上次解码的原文及结果，条目没变就不重复解码。 */
        @Volatile
        private var last: Pair<String, Result<T>>? = null

        override val flow: Flow<T> = dataStore.data
            .retryOnReadError()
            .map { it[key] to formerKey?.let(it::get) }
            // Decode only when this module's entry changed, not on every write to another module.
            // 只在本模块的条目变化时解码，其他模块写入时不重复解码。
            .distinctUntilChanged()
            .map { (raw, formerRaw) -> read(raw, formerRaw) }

        override val unreadable: Flow<Boolean> = dataStore.data.retryOnReadError().map { isUnreadable(it) }.distinctUntilChanged()

        // A one-off read fails instead of waiting out a broken file; only observers wait. / 单次读取直接失败，不去等坏掉的文件；只有观察者等待。
        override suspend fun get(): T = readingStorage { dataStore.data.first() }.let { read(it[key], formerKey?.let(it::get)) }

        override suspend fun update(transform: (T) -> T) {
            dataStore.edit { prefs ->
                val raw = prefs[key]
                val current = if (raw.isNullOrBlank()) {
                    fromFormer(formerKey?.let(prefs::get))
                } else {
                    decode(raw).getOrElse { throw AppError.Unreadable(StoredItem.Module(moduleId)) }
                }
                prefs[key] = AppJson.standard.encodeToString(serializer, transform(current))
            }
        }

        override suspend fun startOver() {
            dataStore.edit { prefs ->
                if (isUnreadable(prefs)) prefs[key] = AppJson.standard.encodeToString(serializer, default)
            }
        }

        fun isUnreadable(prefs: Preferences): Boolean = prefs[key]?.takeIf { it.isNotBlank() }?.let { decode(it).isFailure } ?: false

        private fun read(raw: String?, formerRaw: String?): T =
            if (raw.isNullOrBlank()) fromFormer(formerRaw) else decode(raw).getOrDefault(default)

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

        /**
         * The former module's entry, or the defaults. A broken former entry only costs the carried-over settings: this module
         * saves under its own key, so it is never overwritten.
         * 原模块的条目，否则是默认设置。原模块的条目坏了只是少带过来一些设置：这个模块存在自己的键下，不会覆盖它。
         */
        private fun fromFormer(formerRaw: String?): T {
            if (former == null || formerRaw.isNullOrBlank()) return default
            return try {
                former.read(formerRaw)
            } catch (e: IllegalArgumentException) {
                onUnreadable(former.moduleId, formerRaw, e)
                default
            }
        }
    }
}
