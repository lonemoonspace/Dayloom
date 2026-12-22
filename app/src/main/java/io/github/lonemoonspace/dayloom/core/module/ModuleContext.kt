package io.github.lonemoonspace.dayloom.core.module

import io.github.lonemoonspace.dayloom.core.location.Places
import io.github.lonemoonspace.dayloom.core.network.NetworkStatus
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCoordinator
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.secret.SecretState
import io.github.lonemoonspace.dayloom.core.storage.SnapshotStore
import io.github.lonemoonspace.dayloom.core.storage.ValueStore
import io.github.lonemoonspace.dayloom.core.time.AppClock
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import kotlin.reflect.KClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import okhttp3.OkHttpClient

/**
 * Everything core offers a module; modules get their dependencies only from here. Every name a module stores under
 * (settings key, snapshot file, secret id, notification channel) is prefixed with the module id here, so modules cannot collide
 * and never build those names by hand.
 * core 提供给模块的全部能力；模块只能从这里拿依赖。模块存储用的每个名字（设置键、快照文件、凭据 id、通知渠道）
 * 都在这里加上模块 id 前缀，模块之间不会撞名，也不需要自己拼这些名字。
 */
interface ModuleContext {
    val moduleId: String
    val http: OkHttpClient
    val clock: AppClock
    val connectivity: NetworkStatus
    val coordinator: RefreshCoordinator
    val appScope: CoroutineScope

    /**
     * Saves a change the user made: [write] runs in the app scope, so leaving the screen does not cancel it, and a failure is
     * shown as "Not saved" instead of crashing the app. Writes nobody asked for (caches, clean-ups) do not belong here.
     * [write] must stay on the phone: the whole app saves one change at a time, so a request to a server in it would hold up
     * every other save.
     * 保存用户做的改动：[write] 在应用级作用域里运行，离开页面不会取消它；失败时显示「没保存成功」，而不是让 App 崩溃。没有人
     * 要求的写入（缓存、清理）不走这里。[write] 只能写手机本地：整个 App 的改动一次只存一个，在里面请求服务器会让其他保存都等着。
     */
    fun save(write: suspend () -> Unit)

    /** Saved places shared by all modules (read-only; edited in settings). / 所有模块共用的已保存地点（只读；在设置页编辑）。 */
    val places: Places

    /** This module's settings; call once per module. / 本模块的设置；每个模块只调用一次。 */
    fun <T> settings(serializer: KSerializer<T>, default: T): ValueStore<T>

    /**
     * Like [settings], for a module with [FeatureModule.splitFrom]: until this module saves its own settings, they are read from
     * the former module's entry (decoded with [formerSerializer], converted by [fromFormer]), so the user's choices carry over.
     * 同 [settings]，用于有 [FeatureModule.splitFrom] 的模块：本模块第一次保存自己的设置之前，从原模块的条目读取
     * （用 [formerSerializer] 解码，经 [fromFormer] 转换），用户原来的选择因此保留下来。
     */
    fun <T, F> settings(serializer: KSerializer<T>, default: T, formerSerializer: KSerializer<F>, fromFormer: (F) -> T): ValueStore<T>

    fun sourceId(name: String): SourceId = SourceId("$moduleId.$name")

    /** Snapshot store for [sourceId]; one per source. / [sourceId] 的快照存储；每个来源一个。 */
    fun <T> snapshots(sourceId: SourceId, serializer: KSerializer<T>): SnapshotStore<T>

    fun secret(name: String): ModuleSecret

    /**
     * The user's Google Maps Platform key, shared with place search so it is entered once (`core.google_maps`).
     * 用户的 Google Maps Platform Key，与地点搜索共用，只需输入一次（`core.google_maps`）。
     */
    val googleMapsKey: ModuleSecret

    /**
     * The app's Room database `dayloom.db` (design §6.1), built for [type]. Only one module may own it; a second caller
     * fails at creation, so a new module needing Room gets its own file instead of sharing tables.
     * App 的 Room 数据库 `dayloom.db`（设计文档 §6.1），按 [type] 构建。只能由一个模块持有；第二个调用者在创建时就会失败，
     * 所以新模块需要 Room 时要用自己的文件，而不是共用表。
     * [migrations] must cover every earlier version still installed; a missing one fails at open rather than wiping data.
     * [migrations] 必须覆盖仍可能装着的每个旧版本；缺了会在打开时失败，而不是清空数据。
     */
    fun <T : RoomDatabase> database(type: KClass<T>, vararg migrations: Migration): T

    fun channelId(name: String): String = "$moduleId.$name"

    /**
     * The [offset]-th id of this module's notification range; throws if outside it.
     * 本模块通知号段中的第 [offset] 个 id；超出号段时抛异常。
     */
    fun notificationId(offset: Int): Int

    /**
     * Removes this module's notification with [notificationId] ([offset]) if it is shown.
     * 撤下本模块 [notificationId]（[offset]）对应的通知（如果正在显示）。
     */
    fun cancelNotification(offset: Int)

    /** `dayloom://<moduleId>`, opens the module's tab, or home when it has none. / `dayloom://<模块id>`，打开模块的标签页，没有时打开首页。 */
    val deepLink: String get() = "dayloom://$moduleId"
}

/**
 * One credential of a module. Requests use [usable]; input fields show [observe]'s `display`.
 * 模块的一个凭据。发请求用 [usable]；输入框显示 [observe] 的 `display`。
 */
interface ModuleSecret {
    fun observe(): Flow<SecretState>
    suspend fun usable(): String
    suspend fun put(plain: String)
}
