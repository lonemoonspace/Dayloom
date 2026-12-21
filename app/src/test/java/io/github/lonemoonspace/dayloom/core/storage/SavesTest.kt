package io.github.lonemoonspace.dayloom.core.storage

import io.github.lonemoonspace.dayloom.core.error.AppError
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A write the user asked for never crashes the app: a failure is reported once, and the next save still works.
 * 用户要求的写入永远不会让 App 崩溃：失败只报告一次，下一次保存照常进行。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SavesTest {

    /** A store whose writes fail while [failure] is set, like a full disk. / [failure] 不为空时写入失败的存储，就像磁盘满了。 */
    private class FlakyStore(initial: Int) : ValueStore<Int> {
        val inner = InMemoryValueStore(initial)
        var failure: Exception? = null
        override val flow = inner.flow
        override suspend fun update(transform: (Int) -> Int) {
            failure?.let { throw it }
            inner.update(transform)
        }
    }

    @Test
    fun `a failed save is reported once as a storage problem and later saves still go through`() = runTest {
        val logged = mutableListOf<Throwable>()
        val saves = Saves(backgroundScope) { logged += it }
        val reported = mutableListOf<AppError>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { saves.failures.toList(reported) }
        val store = FlakyStore(1)

        store.failure = IOException("No space left on device")
        saves.launch { store.update { it + 1 } }
        runCurrent()
        assertEquals(1, store.flow.value)
        assertEquals(1, reported.size)
        assertTrue("an IOException here is the phone's storage, not the network", reported.single() is AppError.Storage)
        assertEquals(1, logged.size)

        store.failure = null
        saves.launch { store.update { it + 1 } }
        runCurrent()
        assertEquals(2, store.flow.value)
        assertEquals("a save that works says nothing", 1, reported.size)
    }

    @Test
    fun `a waiting dialog gets the error itself, so it is not also shown at the bottom`() = runTest {
        val saves = Saves(backgroundScope)
        val reported = mutableListOf<AppError>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { saves.failures.toList(reported) }
        val store = FlakyStore(1)

        assertNull(saves.await { store.update { it + 1 } })
        store.failure = AppError.SecureStorage(IllegalStateException("keystore"))
        val error = saves.await { store.update { it + 1 } }

        assertTrue(error is AppError.SecureStorage)
        assertEquals(2, store.flow.value)
        assertTrue(reported.isEmpty())
    }

    @Test
    fun `saves run one at a time in the order they were asked for, so the last tap wins`() = runTest {
        val saves = Saves(backgroundScope)
        val store = FlakyStore(1)
        val gate = CompletableDeferred<Unit>()

        saves.launch { gate.await(); store.update { it * 10 } }
        saves.launch { store.update { it + 1 } }
        runCurrent()
        assertEquals("the second waits for the first", 1, store.flow.value)

        gate.complete(Unit)
        runCurrent()
        assertEquals("(1 × 10) + 1, not (1 + 1) × 10", 11, store.flow.value)
    }

    @Test
    fun `a failure nobody waits for any more is shown at the bottom`() = runTest {
        val saves = Saves(backgroundScope)
        val reported = mutableListOf<AppError>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { saves.failures.toList(reported) }
        val store = FlakyStore(1)
        val gate = CompletableDeferred<Unit>()
        val waiting = launch { saves.await { gate.await(); store.update { it + 1 } } }
        runCurrent()

        waiting.cancel()
        store.failure = IOException("No space left on device")
        gate.complete(Unit)
        runCurrent()
        assertTrue(reported.single() is AppError.Storage)
    }

    @Test
    fun `a save goes on when the screen that waits for it goes away`() = runTest {
        val saves = Saves(backgroundScope)
        val store = FlakyStore(1)
        val gate = CompletableDeferred<Unit>()
        val waiting = launch { saves.await { gate.await(); store.update { it + 1 } } }
        runCurrent()

        waiting.cancel()
        gate.complete(Unit)
        runCurrent()
        assertEquals(2, store.flow.value)
    }
}
