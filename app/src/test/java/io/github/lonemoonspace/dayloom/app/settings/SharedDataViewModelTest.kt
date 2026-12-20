package io.github.lonemoonspace.dayloom.app.settings

import io.github.lonemoonspace.dayloom.core.error.AppError
import io.github.lonemoonspace.dayloom.core.location.PlaceBook
import io.github.lonemoonspace.dayloom.core.location.PlaceCandidate
import io.github.lonemoonspace.dayloom.core.location.PlaceSearch
import io.github.lonemoonspace.dayloom.core.secret.SecretState
import io.github.lonemoonspace.dayloom.core.secret.SecretStore
import io.github.lonemoonspace.dayloom.core.storage.InMemoryValueStore
import io.github.lonemoonspace.dayloom.core.storage.Saves
import io.github.lonemoonspace.dayloom.core.storage.SharedData
import io.github.lonemoonspace.dayloom.core.storage.ValueStore
import java.io.IOException
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The place dialog closes only once the place is stored; when storing fails it stays open with the reason and the label typed.
 * 地点对话框存好了才关；存不进去时对话框留着，写明原因，输入的名字也还在。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedDataViewModelTest {

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** `shared_data` whose writes fail while [failure] is set, like a full disk. / [failure] 不为空时写入失败的 `shared_data`，就像磁盘满了。 */
    private class FlakyStore : ValueStore<SharedData> {
        val inner = InMemoryValueStore(SharedData())
        var failure: Exception? = null
        override val flow = inner.flow
        override suspend fun update(transform: (SharedData) -> SharedData) {
            failure?.let { throw it }
            inner.update(transform)
        }
    }

    private object NoSearch : PlaceSearch {
        override suspend fun search(query: String, language: String): List<PlaceCandidate> = emptyList()
    }

    private object NoSecrets : SecretStore {
        override fun observe(id: String) = flowOf(SecretState.EMPTY)
        override suspend fun usable(id: String) = ""
        override suspend fun put(id: String, plain: String) = Unit
    }

    private val store = FlakyStore()
    private val gym = PlaceCandidate(name = "Test street 1", detail = "Test town", lat = 59.9, lon = 10.7, countryCode = "NO")

    private fun viewModel() = SharedDataViewModel(
        places = PlaceBook(store),
        search = NoSearch,
        secrets = NoSecrets,
        saves = Saves(CoroutineScope(Dispatchers.Main)),
        ioContext = EmptyCoroutineContext,
    )

    @Test
    fun `picking a result closes the dialog once the place is stored`() {
        val vm = viewModel()
        vm.edit(null)
        vm.setLabel("Gym")

        vm.choose(gym)

        assertNull(vm.editor.value)
        assertEquals(listOf("Gym"), store.flow.value.places.map { it.label })
    }

    @Test
    fun `when storing fails the dialog stays open with the reason and the label typed`() {
        val vm = viewModel()
        vm.edit(null)
        vm.setLabel("Gym")
        store.failure = IOException("No space left on device")

        vm.choose(gym)

        val editor = checkNotNull(vm.editor.value) { "the dialog must stay open" }
        assertTrue(editor.saveError is AppError.Storage)
        assertEquals("Gym", editor.label)
        assertFalse(editor.busy)
        assertTrue(store.flow.value.places.isEmpty())

        store.failure = null
        vm.choose(gym)

        assertNull("trying again works once there is room", vm.editor.value)
        assertEquals(listOf("Gym"), store.flow.value.places.map { it.label })
    }
}
