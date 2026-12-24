package io.github.lonemoonspace.dayloom.app

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.datastore.dataStoreFile
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import io.github.lonemoonspace.dayloom.BuildConfig
import io.github.lonemoonspace.dayloom.app.update.Updates
import io.github.lonemoonspace.dayloom.app.work.BackgroundRecord
import io.github.lonemoonspace.dayloom.app.work.BackgroundRound
import io.github.lonemoonspace.dayloom.app.work.BackgroundRuns
import io.github.lonemoonspace.dayloom.core.i18n.AppLanguage
import io.github.lonemoonspace.dayloom.core.i18n.SystemAppLanguage
import io.github.lonemoonspace.dayloom.core.location.EnturGeocoder
import io.github.lonemoonspace.dayloom.core.location.FallbackSearch
import io.github.lonemoonspace.dayloom.core.location.GooglePlacesSearch
import io.github.lonemoonspace.dayloom.core.location.NominatimSearch
import io.github.lonemoonspace.dayloom.core.location.PlaceBook
import io.github.lonemoonspace.dayloom.core.location.PlaceFinder
import io.github.lonemoonspace.dayloom.core.location.PlaceSearch
import io.github.lonemoonspace.dayloom.core.module.FeatureModule
import io.github.lonemoonspace.dayloom.core.network.ConnectivityMonitor
import io.github.lonemoonspace.dayloom.core.network.SharedHttpClient
import io.github.lonemoonspace.dayloom.core.notify.CoreNotifications
import io.github.lonemoonspace.dayloom.core.notify.LocalDateStateCodec
import io.github.lonemoonspace.dayloom.core.notify.NotificationEngine
import io.github.lonemoonspace.dayloom.core.notify.NotificationSender
import io.github.lonemoonspace.dayloom.core.notify.PrefsNotificationStateStore
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCoordinator
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.secret.DataStoreSecretStore
import io.github.lonemoonspace.dayloom.core.secret.SecretBox
import io.github.lonemoonspace.dayloom.core.secret.SecretStore
import io.github.lonemoonspace.dayloom.core.secret.SharedSecrets
import io.github.lonemoonspace.dayloom.core.storage.AppSettings
import io.github.lonemoonspace.dayloom.core.storage.AppStores
import io.github.lonemoonspace.dayloom.core.storage.Backups
import io.github.lonemoonspace.dayloom.core.storage.DataStoreSnapshotStore
import io.github.lonemoonspace.dayloom.core.storage.GuardedStore
import io.github.lonemoonspace.dayloom.core.storage.ModuleSettingsStore
import io.github.lonemoonspace.dayloom.core.storage.PreferenceFiles
import io.github.lonemoonspace.dayloom.core.storage.Saves
import io.github.lonemoonspace.dayloom.core.storage.SharedData
import io.github.lonemoonspace.dayloom.core.storage.SnapshotStore
import io.github.lonemoonspace.dayloom.core.storage.StorageProblems
import io.github.lonemoonspace.dayloom.core.storage.StoredItem
import io.github.lonemoonspace.dayloom.core.time.AppClock
import io.github.lonemoonspace.dayloom.core.time.SystemAppClock
import io.github.lonemoonspace.dayloom.core.time.ZonePolicy
import io.github.lonemoonspace.dayloom.core.time.currentDeviceZone
import io.github.lonemoonspace.dayloom.core.time.deviceZoneFlow
import io.github.lonemoonspace.dayloom.core.update.GitHubReleaseApi
import io.github.lonemoonspace.dayloom.core.update.Release
import io.github.lonemoonspace.dayloom.core.update.UpdateSource
import java.io.File
import java.time.Duration
import java.time.ZoneId
import kotlin.reflect.KClass
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer

/**
 * The hand-written dependency graph, created once in [io.github.lonemoonspace.dayloom.DayloomApp].
 * 手写的依赖图，在 [io.github.lonemoonspace.dayloom.DayloomApp] 里创建一次。
 */
class AppGraph(context: Context, modules: List<FeatureModule> = ModuleRegistry.modules) {
    private val appContext = context.applicationContext

    /**
     * Process-wide scope: shared fetches and watchers live here, not in a screen or worker. The handler is only a last
     * resort: a failure nobody caught is logged instead of ending the process; saves report their own failures ([saves]).
     * 进程级作用域：共享的抓取与监听都在这里，不随某个页面或 Worker 结束。异常处理器只是最后一道兜底：没人接住的失败记进日志，
     * 而不是让进程退出；保存失败由 [saves] 自己报告。
     */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.e(TAG, "uncaught failure in the app scope", e) },
    )
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Copies of whatever could not be read, before anything replaces it. / 读不出来的内容在被替换之前另存的副本。 */
    private val backups = Backups(File(appContext.filesDir, Backups.FOLDER))

    /** Called on the store's IO thread while it reads the file. / 在存储读文件的 IO 线程上调用。 */
    private fun keepUnreadable(name: String): (ByteArray, Throwable) -> Unit = { bytes, e ->
        Log.w(TAG, "$name unreadable, kept as it is", e)
        if (!backups.keep(name, "json", bytes)) Log.w(TAG, "could not copy $name aside")
    }

    /** Settings of a first run would send the user back to the onboarding, so the fallback counts it as done. / 首次运行的设置会把用户送回首次引导，所以替补值算作已经完成。 */
    val appSettings: GuardedStore<AppSettings> = AppStores.guardedJsonStore(
        item = StoredItem.App,
        serializer = AppSettings.serializer(),
        default = AppSettings(),
        scope = ioScope,
        onUnreadable = keepUnreadable(AppStores.APP_SETTINGS_FILE),
        fallback = AppSettings(onboardingDone = true),
        keepCopy = { bytes -> backups.keep(AppStores.APP_SETTINGS_FILE, "json", bytes) },
    ) { appContext.dataStoreFile(AppStores.APP_SETTINGS_FILE) }

    val sharedData: GuardedStore<SharedData> = AppStores.guardedJsonStore(
        item = StoredItem.Places,
        serializer = SharedData.serializer(),
        default = SharedData(),
        scope = ioScope,
        onUnreadable = keepUnreadable(AppStores.SHARED_DATA_FILE),
        keepCopy = { bytes -> backups.keep(AppStores.SHARED_DATA_FILE, "json", bytes) },
    ) { appContext.dataStoreFile(AppStores.SHARED_DATA_FILE) }

    private fun preferenceFile(name: String, notice: Boolean) = PreferenceFiles.open(
        file = appContext.preferencesDataStoreFile(name),
        backups = backups,
        notice = notice,
        onDamaged = { Log.w(TAG, "$name is damaged, started over", it) },
    )

    val places = PlaceBook(sharedData)

    /** Saves the user asked for; the shell shows their failures as "Not saved". / 用户要求的保存；外壳把失败显示成「没保存成功」。 */
    val saves = Saves(appScope) { Log.w(TAG, "a save failed", it) }

    val zone: StateFlow<ZoneId> = combine(
        appSettings.flow.map { it.timeZoneOverride }.distinctUntilChanged(),
        deviceZoneFlow(appContext),
    ) { override, device -> ZonePolicy.resolve(override, device) }
        .stateIn(appScope, SharingStarted.Eagerly, currentDeviceZone())

    val clock: AppClock = SystemAppClock(zoneProvider = { zone.value })

    val language: AppLanguage = SystemAppLanguage(appContext)

    val http = SharedHttpClient.build(BuildConfig.VERSION_NAME, debugLogging = BuildConfig.DEBUG)

    val connectivity = ConnectivityMonitor(appContext)

    val secrets: SecretStore = DataStoreSecretStore(preferenceFile(PreferenceFiles.SECRETS, notice = true), SecretBox)

    val placeSearch: PlaceSearch = PlaceFinder(
        google = GooglePlacesSearch(http),
        fallback = FallbackSearch(EnturGeocoder(http), NominatimSearch(http)),
        googleKey = { secrets.usable(SharedSecrets.GOOGLE_MAPS) },
    )

    private fun keepModuleCopy(moduleId: String, raw: String): Boolean =
        backups.keep("${PreferenceFiles.MODULE_SETTINGS}.$moduleId", "json", raw.encodeToByteArray())

    private val moduleSettings = ModuleSettingsStore(
        dataStore = preferenceFile(PreferenceFiles.MODULE_SETTINGS, notice = true),
        keepCopy = ::keepModuleCopy,
    ) { moduleId, raw, e ->
        Log.w(TAG, "settings of module $moduleId unreadable, kept as they are", e)
        // Decoding can happen on the main thread; the copy is file IO. / 解码可能在主线程上；另存是文件读写。
        ioScope.launch {
            if (!keepModuleCopy(moduleId, raw)) Log.w(TAG, "could not copy the settings of module $moduleId aside")
        }
    }

    val coordinator = RefreshCoordinator(
        connectivity = connectivity,
        clock = clock,
        appScope = appScope,
        watchInputs = true,
        onWatchError = { id, e -> Log.w(TAG, "watching inputs of ${id ?: "sources"} failed, retrying", e) },
        fetchContext = Dispatchers.IO,
    )

    private val notifier = NotificationSender(appContext, clock)

    // Losing it only means a reminder may come again, so no notice. / 丢了它最多是某条提醒再来一次，所以不提示。
    private val notificationState = PrefsNotificationStateStore(preferenceFile(PreferenceFiles.NOTIFY_STATE, notice = false))

    // A file may have only one DataStore instance per process. / 同一文件在进程内只能有一个 DataStore 实例。
    private val snapshotFiles = mutableSetOf<String>()

    private val snapshotFactory = object : DefaultModuleContext.SnapshotFactory {
        override fun <T> create(id: SourceId, serializer: KSerializer<T>): SnapshotStore<T> {
            synchronized(snapshotFiles) {
                check(snapshotFiles.add(id.snapshotFileName)) { "snapshot store for $id created twice" }
            }
            return DataStoreSnapshotStore(serializer, ioScope) { appContext.dataStoreFile(id.snapshotFileName) }
        }
    }

    private var databaseOwner: String? = null

    private val databaseFactory = object : DefaultModuleContext.DatabaseFactory {
        override fun <T : RoomDatabase> create(moduleId: String, type: KClass<T>, migrations: Array<out Migration>): T {
            synchronized(this) {
                val owner = databaseOwner
                check(owner == null || owner == moduleId) { "$DATABASE_FILE is owned by $owner, not $moduleId" }
                databaseOwner = moduleId
            }
            return Room.databaseBuilder(appContext, type.java, DATABASE_FILE).addMigrations(*migrations).build()
        }
    }

    val host = ModuleHost(
        modules = modules,
        settings = appSettings,
        contextFor = { module ->
            DefaultModuleContext(
                module = module,
                http = http,
                clock = clock,
                connectivity = connectivity,
                coordinator = coordinator,
                appScope = appScope,
                saves = saves,
                places = places,
                moduleSettings = moduleSettings,
                secrets = secrets,
                snapshotFactory = snapshotFactory,
                databaseFactory = databaseFactory,
                notifier = notifier,
            )
        },
        coordinator = coordinator,
        scope = appScope,
    )

    val notificationEngine = NotificationEngine(
        rules = ModuleHost.rulesInForce(host.active, appSettings) { Log.w(TAG, "a morning brief line failed", it) },
        stateStore = notificationState,
        notifier = notifier,
        onError = { rule, e -> Log.w(TAG, "notification rule ${rule.stateKey} failed", e) },
    )

    val backgroundRuns = BackgroundRuns(
        store = AppStores.jsonStore(
            serializer = BackgroundRecord.serializer(),
            default = BackgroundRecord(),
            scope = ioScope,
            onUnreadable = { Log.w(TAG, "the record of background rounds is unreadable, started over", it) },
        ) { appContext.dataStoreFile(AppStores.BACKGROUND_RUNS_FILE) },
        clock = clock,
        uptime = { Duration.ofMillis(SystemClock.elapsedRealtime()) },
        onError = { Log.w(TAG, "could not note a background round", it) },
    )

    val backgroundRound = BackgroundRound(
        runs = backgroundRuns,
        active = host.active,
        clock = clock,
        coordinator = coordinator,
        engine = notificationEngine,
        morningBrief = { appSettings.get().morningBrief },
        briefMinute = { appSettings.get().morningBriefMinute },
        briefLastSent = { LocalDateStateCodec.decode(notificationState.read(CoreNotifications.BRIEF_STATE_KEY)) },
    )

    /** The update check belongs to the app, not to a module, so it is registered here. / 检查更新属于 App 而不是某个模块，所以在这里注册。 */
    private val updateSource = UpdateSource(
        store = snapshotFactory.create(UpdateSource.ID, Release.serializer()),
        clock = clock,
        api = GitHubReleaseApi(http),
        onRequest = { at -> appSettings.update { it.copy(updateRequestedAt = at.toEpochMilli()) } },
    ).also { coordinator.register(listOf(it)) }

    val updates = Updates(
        source = updateSource,
        coordinator = coordinator,
        settings = appSettings,
        scope = appScope,
        saves = saves,
        clock = clock,
        currentVersion = BuildConfig.VERSION_NAME,
        onError = { Log.w(TAG, "an update check action failed", it) },
    )

    /** What could not be read, for the notices in Settings and on Home. / 读不出来的内容，给设置页和首页的提示用。 */
    val storage = StorageProblems(appSettings, sharedData, moduleSettings, backups, modules.map { it.id })

    private companion object {
        const val TAG = "AppGraph"

        /** Frozen from v1.0.0 (design §6.1). / 从 v1.0.0 起冻结（设计文档 §6.1）。 */
        const val DATABASE_FILE = "dayloom.db"
    }
}
