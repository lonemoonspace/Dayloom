package io.github.lonemoonspace.dayloom.core.storage

/**
 * A piece of stored data that is read and replaced as a whole, named so a notice can say which one could not be read.
 * 作为一个整体读写的一份数据；有了名字，提示里才能说清是哪一份读不出来。
 */
sealed interface StoredItem {
    /** `app_settings`: theme, module switches, card order and the rest of the app's own settings. / `app_settings`：主题、模块开关、卡片顺序等 App 自己的设置。 */
    data object App : StoredItem

    /** `shared_data`: the saved places. / `shared_data`：已保存的地点。 */
    data object Places : StoredItem

    /** One module's entry in `module_settings`. / `module_settings` 里某个模块的那一项。 */
    data class Module(val id: String) : StoredItem

    /** The whole `module_settings` file. / 整个 `module_settings` 文件。 */
    data object AllModules : StoredItem

    /** The whole `secrets` file: every saved key. / 整个 `secrets` 文件：所有已保存的 Key。 */
    data object Keys : StoredItem
}

/**
 * Something the user should know about stored data. / 用户应该知道的存储问题。
 */
sealed interface StorageProblem {
    val item: StoredItem

    /**
     * The data is there but cannot be read, for example after a downgrade or a bug in a new version. It is left untouched
     * and a copy is kept; the app runs on defaults and refuses to save over it until the user starts it over, so a fixed
     * version can still read it back.
     * 数据还在，只是读不出来，比如装回旧版或新版本有 bug。原样不动，另存一份；App 先按默认值运行，在用户选择重新开始之前不往
     * 上面写，这样修好的版本还能把它读回来。
     */
    data class Unreadable(override val item: StoredItem) : StorageProblem

    /**
     * The whole file was damaged beyond reading, so it was copied aside ([copied] false when even that failed) and started
     * over empty; shown until acknowledged.
     * 整个文件坏到读不了，已经另存一份（连另存都失败时 [copied] 为 false）并清空重来；用户确认之前一直显示。
     */
    data class StartedOver(override val item: StoredItem, val copied: Boolean = true) : StorageProblem
}
