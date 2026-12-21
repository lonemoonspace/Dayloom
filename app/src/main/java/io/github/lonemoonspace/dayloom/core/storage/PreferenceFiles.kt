package io.github.lonemoonspace.dayloom.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The Preferences files. Names are frozen from v1.0.0; each file may be opened only once per process, which `AppGraph` does.
 * Preferences 文件。文件名从 v1.0.0 起冻结；每个文件在进程内只能打开一次，由 `AppGraph` 负责。
 */
object PreferenceFiles {
    /** Per-module settings, see [ModuleSettingsStore]. / 各模块设置，见 [ModuleSettingsStore]。 */
    const val MODULE_SETTINGS = "module_settings"

    /** Encrypted credentials, see `SecretStore`. / 加密的凭据，见 `SecretStore`。 */
    const val SECRETS = "secrets"

    /** Notification rule state. / 通知规则状态。 */
    const val NOTIFY_STATE = "notify_state"

    /**
     * Opens the Preferences file at [file]. A damaged file is copied to [backups] and starts over empty instead of throwing on
     * every read, which would keep the app from starting at all; with [notice], Settings says so until the user has seen it.
     * Losing settings or saved keys is bad; an app that never opens again is worse.
     * 打开 [file] 处的 Preferences 文件。损坏的文件先复制到 [backups]，再清空重来，而不是每次读取都抛异常——那样 App 再也启动
     * 不了；[notice] 为真时，设置页会提示，直到用户看过。丢设置或已存的 Key 固然不好，再也打不开的 App 更糟。
     */
    fun open(
        file: File,
        backups: Backups,
        notice: Boolean,
        onDamaged: (Throwable) -> Unit = {},
        scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { e ->
            onDamaged(e)
            val name = file.name.removeSuffix(".$EXTENSION")
            val bytes = try {
                file.readBytes()
            } catch (_: IOException) {
                null
            }
            // Starting over is not held back when the copy fails (the app could not open at all), but the notice then says so.
            // 副本存不成也照样清空重来（否则 App 根本打不开），只是提示会如实说明。
            val copied = bytes != null && backups.keep(name, EXTENSION, bytes)
            if (notice) backups.markStartedOver(name, copied)
            emptyPreferences()
        },
        scope = scope,
        produceFile = { file },
    )

    private const val EXTENSION = "preferences_pb"
}
