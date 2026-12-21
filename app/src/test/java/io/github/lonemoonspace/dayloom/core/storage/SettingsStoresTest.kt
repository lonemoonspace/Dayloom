package io.github.lonemoonspace.dayloom.core.storage

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsStoresTest {

    @Serializable
    data class WeatherSettings(val place: String = "", val hours: Int = 6)

    @Serializable
    data class OtherSettings(val flag: Boolean = false)

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun tearDown() = scope.cancel()

    private val prefs by lazy { PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "module_settings.preferences_pb") } }

    @Test
    fun `module settings are stored as JSON under the module id and read back`() = runBlocking {
        val errors = mutableListOf<String>()
        val store = ModuleSettingsStore(prefs) { id, _, _ -> errors += id }
        val weather = store.forModule("weather", WeatherSettings.serializer(), WeatherSettings())

        assertEquals(WeatherSettings(), weather.get())
        weather.update { it.copy(place = "Oslo") }

        assertEquals(WeatherSettings(place = "Oslo"), weather.get())
        assertEquals("""{"place":"Oslo","hours":6}""", prefs.data.first()[stringPreferencesKey("weather")])
        assertEquals(emptyList<String>(), errors)
    }

    @Test
    fun `modules do not see each other's settings`() = runBlocking {
        val store = ModuleSettingsStore(prefs)
        val weather = store.forModule("weather", WeatherSettings.serializer(), WeatherSettings())
        val other = store.forModule("other", OtherSettings.serializer(), OtherSettings())

        weather.update { it.copy(hours = 3) }
        other.update { it.copy(flag = true) }

        assertEquals(WeatherSettings(hours = 3), weather.get())
        assertEquals(OtherSettings(flag = true), other.get())
    }

    @Test
    fun `a broken entry falls back to the defaults and is reported`() = runBlocking {
        prefs.edit { it[stringPreferencesKey("weather")] = "{ broken" }
        val errors = mutableListOf<String>()
        val weather = ModuleSettingsStore(prefs) { id, _, _ -> errors += id }
            .forModule("weather", WeatherSettings.serializer(), WeatherSettings())

        assertEquals(WeatherSettings(), weather.get())
        assertEquals(listOf("weather"), errors)
    }

    @Test
    fun `unknown and missing fields decode with defaults`() = runBlocking {
        prefs.edit { it[stringPreferencesKey("weather")] = """{"place":"Bergen","removedField":1}""" }
        val weather = ModuleSettingsStore(prefs).forModule("weather", WeatherSettings.serializer(), WeatherSettings())
        assertEquals(WeatherSettings(place = "Bergen"), weather.get())
    }

    @Serializable
    data class FormerSettings(val train: String = "", val bus: String = "")

    @Test
    fun `a split-out module reads its former module's entry until it saves its own`() = runBlocking {
        prefs.edit { it[stringPreferencesKey("transit")] = """{"train":"Oslo S","bus":"Majorstuen"}""" }
        val store = ModuleSettingsStore(prefs)
        val former = ModuleSettingsStore.Former.of("transit", FormerSettings.serializer()) { WeatherSettings(place = it.bus) }
        val bus = store.forModule("bus", WeatherSettings.serializer(), WeatherSettings(), former)

        assertEquals(WeatherSettings(place = "Majorstuen"), bus.get())
        bus.update { it.copy(hours = 3) }
        prefs.edit { it[stringPreferencesKey("transit")] = """{"bus":"Ignored now"}""" }

        assertEquals(WeatherSettings(place = "Majorstuen", hours = 3), bus.get())
        assertEquals("""{"place":"Majorstuen","hours":3}""", prefs.data.first()[stringPreferencesKey("bus")])
    }

    @Test
    fun `a broken or missing former entry falls back to the defaults`() = runBlocking {
        val errors = mutableListOf<String>()
        val store = ModuleSettingsStore(prefs) { id, _, _ -> errors += id }
        val former = ModuleSettingsStore.Former.of("transit", FormerSettings.serializer()) { WeatherSettings(place = it.bus) }
        val bus = store.forModule("bus", WeatherSettings.serializer(), WeatherSettings(), former)
        assertEquals(WeatherSettings(), bus.get())

        prefs.edit { it[stringPreferencesKey("transit")] = "{ broken" }
        assertEquals(WeatherSettings(), bus.get())
        assertEquals("the broken entry is the former module's", listOf("transit"), errors)
    }

    @Test
    fun `app settings decode from older JSON and fall back to defaults when corrupt`() = runBlocking {
        val good = File(tmp.root, "app_settings").apply { writeText("""{"timeZoneOverride":"Asia/Shanghai"}""") }
        val errors = mutableListOf<Throwable>()
        val store = AppStores.guardedJsonStore(StoredItem.App, AppSettings.serializer(), AppSettings(), scope, { _, e -> errors += e }) { good }
        assertEquals(AppSettings(timeZoneOverride = "Asia/Shanghai"), store.get())

        val bad = File(tmp.root, "app_settings_bad").apply { writeText("not json") }
        val broken = AppStores.guardedJsonStore(StoredItem.App, AppSettings.serializer(), AppSettings(), scope, { _, e -> errors += e }) { bad }
        assertEquals(AppSettings(), broken.get())
        assertEquals(1, errors.size)
    }

    /** A failing read is retried instead of ending the flow, which would crash the app. / 读失败会重试，而不是让流结束、进而让 App 崩溃。 */
    @Test
    fun `observers survive a failing read and get the value once the file can be read`() = runBlocking {
        // A directory at the path makes reads throw IOException; deleting it "recovers". / 路径上放目录让读取抛 IOException，删掉即恢复。
        val f = File(tmp.root, "app_settings_io").also { it.mkdirs() }
        val store = AppStores.guardedJsonStore(StoredItem.App, AppSettings.serializer(), AppSettings(), scope, { _, _ -> }) { f }
        val seen = async(Dispatchers.IO) { store.flow.first() }
        delay(300)
        assertFalse("no default stands in while the file is unreadable", seen.isCompleted)
        assertTrue(f.delete())
        f.writeText("""{"onboardingDone":true}""")
        assertTrue(withTimeout(10_000) { seen.await() }.onboardingDone)
    }
}
