package io.github.lonemoonspace.dayloom.core.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/**
 * Everything stored that the user should know about, for the notices in Settings and on Home, and the way out of each.
 * 用户应该知道的存储问题（给设置页和首页的提示用），以及各自的出路。
 */
class StorageProblems(
    private val app: GuardedStore<*>,
    private val places: GuardedStore<*>,
    private val modules: ModuleSettingsStore,
    private val backups: Backups,
    /** Module ids in registry order, so the notices keep their order. / 按注册表顺序的模块 id，提示的顺序保持不变。 */
    moduleOrder: List<String>,
) {
    val current: Flow<List<StorageProblem>> =
        combine(app.unreadable, places.unreadable, modules.unreadable, backups.startedOver) { appUnreadable, placesUnreadable, moduleIds, startedOver ->
            buildList {
                if (appUnreadable) add(StorageProblem.Unreadable(StoredItem.App))
                if (placesUnreadable) add(StorageProblem.Unreadable(StoredItem.Places))
                moduleIds.sortedBy { id -> moduleOrder.indexOf(id).takeIf { it >= 0 } ?: Int.MAX_VALUE }
                    .forEach { add(StorageProblem.Unreadable(StoredItem.Module(it))) }
                startedOver[PreferenceFiles.MODULE_SETTINGS]?.let { add(StorageProblem.StartedOver(StoredItem.AllModules, copied = it)) }
                startedOver[PreferenceFiles.SECRETS]?.let { add(StorageProblem.StartedOver(StoredItem.Keys, copied = it)) }
            }
        }.distinctUntilChanged()

    /**
     * Replaces the unreadable [item] with its defaults, so saving works again; the copy in [Backups] stays.
     * 用默认值换掉读不出来的 [item]，之后照常保存；[Backups] 里的副本还在。
     */
    suspend fun startOver(item: StoredItem) {
        when (item) {
            StoredItem.App -> app.startOver()
            StoredItem.Places -> places.startOver()
            is StoredItem.Module -> modules.startOver(item.id)
            StoredItem.AllModules, StoredItem.Keys -> Unit
        }
    }

    /** The user has seen that [item] was started over. / 用户已经看到 [item] 被清空重来了。 */
    suspend fun acknowledge(item: StoredItem) {
        val name = when (item) {
            StoredItem.AllModules -> PreferenceFiles.MODULE_SETTINGS
            StoredItem.Keys -> PreferenceFiles.SECRETS
            else -> return
        }
        withContext(Dispatchers.IO) { backups.acknowledge(name) }
    }
}
