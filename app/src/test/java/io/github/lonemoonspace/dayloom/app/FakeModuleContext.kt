package io.github.lonemoonspace.dayloom.app

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import io.github.lonemoonspace.dayloom.core.location.PlaceBook
import io.github.lonemoonspace.dayloom.core.module.ModuleContext
import io.github.lonemoonspace.dayloom.core.module.ModuleSecret
import io.github.lonemoonspace.dayloom.core.network.FakeNetworkStatus
import io.github.lonemoonspace.dayloom.core.refresh.RefreshCoordinator
import io.github.lonemoonspace.dayloom.core.refresh.SourceId
import io.github.lonemoonspace.dayloom.core.secret.SecretState
import io.github.lonemoonspace.dayloom.core.storage.InMemorySnapshotStore
import io.github.lonemoonspace.dayloom.core.storage.InMemoryValueStore
import io.github.lonemoonspace.dayloom.core.storage.Saves
import io.github.lonemoonspace.dayloom.core.storage.SharedData
import io.github.lonemoonspace.dayloom.core.storage.SnapshotStore
import io.github.lonemoonspace.dayloom.core.storage.ValueStore
import io.github.lonemoonspace.dayloom.core.time.AppClock
import kotlin.reflect.KClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.KSerializer
import okhttp3.OkHttpClient
import org.robolectric.RuntimeEnvironment

/**
 * What a module gets in a test: everything in memory and nothing saved yet, unless [stored] gives its settings.
 * 测试里交给模块的东西：全部在内存里，什么都还没保存过，除非用 [stored] 给出它的设置。
 */
internal class FakeModuleContext(
    override val moduleId: String,
    override val clock: AppClock,
    override val coordinator: RefreshCoordinator,
    override val appScope: CoroutineScope,
    private val stored: Any? = null,
) : ModuleContext {
    override val http = OkHttpClient()
    override val connectivity = FakeNetworkStatus()
    override val places = PlaceBook(InMemoryValueStore(SharedData()))

    @Suppress("UNCHECKED_CAST")
    override fun <T> settings(serializer: KSerializer<T>, default: T): ValueStore<T> = InMemoryValueStore(stored as T? ?: default)
    override fun <T, F> settings(serializer: KSerializer<T>, default: T, formerSerializer: KSerializer<F>, fromFormer: (F) -> T): ValueStore<T> =
        settings(serializer, default)
    override fun <T> snapshots(sourceId: SourceId, serializer: KSerializer<T>): SnapshotStore<T> = InMemorySnapshotStore()
    override fun secret(name: String) = object : ModuleSecret {
        override fun observe() = flowOf(SecretState.EMPTY)
        override suspend fun usable() = ""
        override suspend fun put(plain: String) {}
    }
    override val googleMapsKey = secret("google_maps")
    override fun save(write: suspend () -> Unit) {
        Saves(appScope).launch(write)
    }

    /** Needs Robolectric. / 需要 Robolectric。 */
    override fun <T : RoomDatabase> database(type: KClass<T>, vararg migrations: Migration): T =
        Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), type.java).build()
    override fun notificationId(offset: Int) = offset
    override fun cancelNotification(offset: Int) {}
}
