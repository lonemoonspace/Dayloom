package io.github.lonemoonspace.dayloom.core.storage

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.lonemoonspace.dayloom.core.error.AppError
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Data the app cannot read is never saved over unasked: it stays as it was, a copy is kept, and saving waits until the user
 * starts it over.
 * App 读不出来的数据不会在用户不知情时被覆盖：原样保留、另存一份，用户选择重新开始之前不往上面保存。
 */
class StorageSafetyTest {

    @Serializable
    data class WeatherSettings(val place: String = "", val hours: Int = 6)

    /** The same settings as a later version might save them, with the hours as text. / 以后的版本可能这样保存同一份设置：小时数是文字。 */
    @Serializable
    data class LaterWeatherSettings(val place: String = "", val hours: String = "")

    @Serializable
    data class OtherSettings(val flag: Boolean = false)

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun tearDown() = scope.cancel()

    private val prefs by lazy { PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "module_settings.preferences_pb") } }

    private val weatherKey = stringPreferencesKey("weather")

    private val laterEntry = """{"place":"Oslo","hours":"six"}"""

    private suspend fun refusal(block: suspend () -> Unit): AppError.Unreadable? =
        runCatching { block() }.exceptionOrNull() as? AppError.Unreadable

    /** Copies module entries the way the app does. / 像 App 那样另存模块条目。 */
    private fun Backups.forModules(): (String, String) -> Boolean = { id, raw -> keep("module_settings.$id", "json", raw.encodeToByteArray()) }

    @Test
    fun `a module entry that cannot be read stays as it was and refuses saves until it is started over`() = runBlocking {
        prefs.edit { it[weatherKey] = laterEntry }
        val seen = mutableListOf<Pair<String, String>>()
        val backups = Backups(File(tmp.root, Backups.FOLDER))
        val store = ModuleSettingsStore(prefs, keepCopy = backups.forModules()) { id, raw, _ -> seen += id to raw }
        val weather = store.forModule("weather", WeatherSettings.serializer(), WeatherSettings())
        val other = store.forModule("other", OtherSettings.serializer(), OtherSettings())

        assertEquals("the module runs on its defaults", WeatherSettings(), weather.get())
        assertEquals(setOf("weather"), store.unreadable.first())
        assertTrue(weather.unreadable.first())
        assertEquals(StoredItem.Module("weather"), refusal { weather.update { it.copy(place = "Bergen") } }?.item)

        other.update { it.copy(flag = true) }
        assertEquals("other modules still save, and the entry is left alone", laterEntry, prefs.data.first()[weatherKey])
        assertEquals(listOf("weather" to laterEntry), seen.distinct())

        store.startOver("weather")
        assertEquals(emptySet<String>(), store.unreadable.first())
        assertEquals("the copy stays after starting over", laterEntry, backups.copies("module_settings.weather", "json").single().readText())
        weather.update { it.copy(place = "Bergen") }
        assertEquals(WeatherSettings(place = "Bergen"), weather.get())
    }

    @Test
    fun `starting over is refused while no copy can be kept, and the entry stays as it was`() = runBlocking {
        prefs.edit { it[weatherKey] = laterEntry }
        var room = false
        val store = ModuleSettingsStore(prefs, keepCopy = { _, _ -> room })
        val weather = store.forModule("weather", WeatherSettings.serializer(), WeatherSettings())

        assertTrue(runCatching { store.startOver("weather") }.exceptionOrNull() is AppError.Storage)
        assertEquals(laterEntry, prefs.data.first()[weatherKey])
        assertTrue(weather.unreadable.first())

        room = true
        store.startOver("weather")
        assertFalse(weather.unreadable.first())
    }

    @Test
    fun `a split-out module whose former entry cannot be read says so, and starting over leaves that entry alone`() = runBlocking {
        val formerKey = stringPreferencesKey("transit")
        prefs.edit { it[formerKey] = "{ broken" }
        val reported = mutableListOf<String>()
        val store = ModuleSettingsStore(prefs) { id, _, _ -> reported += id }
        val former = ModuleSettingsStore.Former.of("transit", OtherSettings.serializer()) { WeatherSettings() }
        val bus = store.forModule("bus", WeatherSettings.serializer(), WeatherSettings(), former)

        assertEquals(WeatherSettings(), bus.get())
        assertEquals("named after the module the user knows", setOf("bus"), store.unreadable.first())
        assertEquals(StoredItem.Module("bus"), refusal { bus.update { it.copy(hours = 3) } }?.item)
        assertEquals("the former entry is what gets copied", listOf("transit"), reported.distinct())

        // Nothing of this module's own is replaced, so no copy is needed. / 没有替换本模块自己的东西，所以不需要副本。
        store.startOver("bus")
        assertEquals(emptySet<String>(), store.unreadable.first())
        assertEquals("{ broken", prefs.data.first()[formerKey])
        bus.update { it.copy(hours = 3) }
        assertEquals(WeatherSettings(hours = 3), bus.get())
    }

    @Test
    fun `a version that can read the entry gets it back unchanged`() = runBlocking {
        prefs.edit { it[weatherKey] = laterEntry }
        val older = ModuleSettingsStore(prefs).forModule("weather", WeatherSettings.serializer(), WeatherSettings())
        refusal { older.update { it.copy(place = "Bergen") } }

        val later = ModuleSettingsStore(prefs).forModule("weather", LaterWeatherSettings.serializer(), LaterWeatherSettings())
        assertEquals(LaterWeatherSettings(place = "Oslo", hours = "six"), later.get())
    }

    @Test
    fun `app settings that cannot be read are kept, and the stand-in does not restart the onboarding`() = runBlocking {
        val cut = """{"themePreset":"nordic_dawn","onboardingDone":tr"""
        val file = File(tmp.root, "app_settings").apply { writeText(cut) }
        val kept = mutableListOf<String>()
        val backups = Backups(File(tmp.root, Backups.FOLDER))
        var room = false
        val store = AppStores.guardedJsonStore(
            item = StoredItem.App,
            serializer = AppSettings.serializer(),
            default = AppSettings(),
            scope = scope,
            onUnreadable = { bytes, _ -> kept += bytes.decodeToString() },
            fallback = AppSettings(onboardingDone = true),
            keepCopy = { bytes -> room && backups.keep("app_settings", "json", bytes) },
        ) { file }

        assertTrue(store.get().onboardingDone)
        assertTrue(store.unreadable.first())
        assertEquals(StoredItem.App, refusal { store.update { it.copy(weaveBackground = false) } }?.item)
        assertEquals(cut, file.readText())
        // Met again whenever the file is read again; the copies are kept once per content. / 每次重读文件都会再遇到；副本按内容只存一份。
        assertEquals(listOf(cut), kept.distinct())

        assertTrue("no copy, no starting over", runCatching { store.startOver() }.exceptionOrNull() is AppError.Storage)
        assertEquals(cut, file.readText())
        room = true
        store.startOver()
        assertFalse(store.unreadable.first())
        assertEquals(cut, backups.copies("app_settings", "json").single().readText())
        store.update { it.copy(weaveBackground = false) }
        assertEquals(AppSettings(onboardingDone = true, weaveBackground = false), store.get())
    }

    @Test
    fun `starting over leaves readable data alone`() = runBlocking {
        val file = File(tmp.root, "shared_data").apply { writeText("""{"lastPlaceNumber":4}""") }
        val store = AppStores.guardedJsonStore(StoredItem.Places, SharedData.serializer(), SharedData(), scope, { _, _ -> }) { file }

        store.startOver()
        assertEquals(SharedData(lastPlaceNumber = 4), store.get())
    }

    @Test
    fun `each content is copied once and only the newest three copies are kept`() {
        val backups = Backups(File(tmp.root, Backups.FOLDER))

        assertTrue(backups.keep("app_settings", "json", "a".toByteArray()))
        assertTrue(backups.keep("app_settings", "json", "a".toByteArray()))
        assertEquals("met again on the next start, not copied again", 1, backups.copies("app_settings", "json").size)

        listOf("b", "c", "d").forEach { backups.keep("app_settings", "json", it.toByteArray()) }
        assertEquals(listOf("b", "c", "d"), backups.copies("app_settings", "json").map { it.readText() })
        assertEquals(emptyList<File>(), backups.copies("shared_data", "json"))

        backups.keep("app_settings", "json", "b".toByteArray())
        backups.keep("app_settings", "json", "e".toByteArray())
        assertEquals("a copy met again counts as new", listOf("d", "b", "e"), backups.copies("app_settings", "json").map { it.readText() })
    }

    @Test
    fun `a damaged preferences file is copied aside, started over, and noticed until seen`() = runBlocking {
        // Says a 127-byte field follows, then ends: not a Preferences file any more. / 说后面跟着 127 字节的字段，接着就结束了：已经不是 Preferences 文件。
        val damaged = byteArrayOf(0x0A, 0x7F)
        val file = File(tmp.root, "module_settings.preferences_pb").apply { writeBytes(damaged) }
        val folder = File(tmp.root, Backups.FOLDER)
        val backups = Backups(folder)
        val store = PreferenceFiles.open(file, backups, notice = true, scope = scope)

        assertTrue(store.data.first().asMap().isEmpty())
        assertEquals(damaged.toList(), backups.copies("module_settings", "preferences_pb").single().readBytes().toList())
        assertEquals(mapOf("module_settings" to true), backups.startedOver.first())
        assertEquals("a restart still shows it", mapOf("module_settings" to true), Backups(folder).startedOver.first())

        backups.acknowledge("module_settings")
        assertEquals(emptyMap<String, Boolean>(), backups.startedOver.first())
        assertEquals(emptyMap<String, Boolean>(), Backups(folder).startedOver.first())
    }

    @Test
    fun `a damaged preferences file that could not be copied says so`() = runBlocking {
        val file = File(tmp.root, "secrets.preferences_pb").apply { writeBytes(byteArrayOf(0x0A, 0x7F)) }
        val folder = File(tmp.root, Backups.FOLDER)
        // A folder where the copy would be written makes the copy fail, like a full disk. / 在副本要写的位置放一个文件夹，副本就写不进去，就像磁盘满了。
        File(folder, "secrets-1.preferences_pb.partial").mkdirs()
        val backups = Backups(folder)
        val store = PreferenceFiles.open(file, backups, notice = true, scope = scope)

        assertTrue("the app still opens", store.data.first().asMap().isEmpty())
        assertEquals(emptyList<File>(), backups.copies("secrets", "preferences_pb"))
        assertEquals(mapOf("secrets" to false), backups.startedOver.first())
        assertEquals(mapOf("secrets" to false), Backups(folder).startedOver.first())
    }

    @Test
    fun `the problems list names what cannot be read, and each goes away when dealt with`() = runBlocking {
        val backups = Backups(File(tmp.root, Backups.FOLDER))
        val app = AppStores.guardedJsonStore(
            StoredItem.App, AppSettings.serializer(), AppSettings(), scope, { _, _ -> },
            keepCopy = { bytes -> backups.keep("app_settings", "json", bytes) },
        ) { File(tmp.root, "app_settings").apply { writeText("not json") } }
        val places = AppStores.guardedJsonStore(StoredItem.Places, SharedData.serializer(), SharedData(), scope, { _, _ -> }) {
            File(tmp.root, "shared_data")
        }
        prefs.edit { it[weatherKey] = laterEntry }
        val modules = ModuleSettingsStore(prefs, keepCopy = backups.forModules())
        modules.forModule("weather", WeatherSettings.serializer(), WeatherSettings())
        backups.markStartedOver(PreferenceFiles.SECRETS, copied = false)
        val problems = StorageProblems(app, places, modules, backups, moduleOrder = listOf("weather"))

        assertEquals(
            listOf(
                StorageProblem.Unreadable(StoredItem.App),
                StorageProblem.Unreadable(StoredItem.Module("weather")),
                StorageProblem.StartedOver(StoredItem.Keys, copied = false),
            ),
            problems.current.first(),
        )

        problems.startOver(StoredItem.App)
        problems.startOver(StoredItem.Module("weather"))
        problems.acknowledge(StoredItem.Keys)
        assertEquals(emptyList<StorageProblem>(), problems.current.first())
    }
}
