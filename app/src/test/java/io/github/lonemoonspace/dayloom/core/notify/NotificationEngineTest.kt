package io.github.lonemoonspace.dayloom.core.notify

import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.refresh.RefreshReport
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationEngineTest {

    private object IntCodec : StateCodec<Int> {
        override fun decode(raw: String?): Int = raw?.toIntOrNull() ?: 0
        override fun encode(state: Int): String = state.toString()
    }

    private class FakeRule(
        override val name: String,
        override val enabled: Flow<Boolean> = flowOf(true),
        private val onEvaluate: suspend (previous: Int) -> RuleDecision<Int> = { RuleDecision(it) },
    ) : NotificationRule<Int> {
        override val codec: StateCodec<Int> = IntCodec
        override suspend fun evaluate(input: RuleInput, previous: Int) = onEvaluate(previous)
    }

    private class FakeStateStore(initial: Map<String, String> = emptyMap()) : NotificationStateStore {
        val values = initial.toMutableMap()
        val reads = mutableListOf<String>()
        val writes = mutableListOf<Pair<String, String>>()
        override suspend fun read(key: String): String? = values[key].also { reads += key }
        override suspend fun write(key: String, value: String) {
            writes += key to value
            values[key] = value
        }
    }

    private class RecordingNotifier : Notifier {
        val sent = mutableListOf<AppNotification>()
        val events = mutableListOf<String>()
        override fun send(notification: AppNotification, rule: String) {
            sent += notification
            events += "send ${notification.id} for $rule"
        }

        override fun cancel(id: Int) {
            events += "cancel $id"
        }

        override fun withdraw(rule: String) {
            events += "withdraw $rule"
        }
    }

    private fun note(id: Int) = AppNotification(id, "m.ch", UiText.Raw("t$id"), UiText.Raw("b$id"), "dayloom://home")

    private val input = RuleInput(
        RefreshReport(emptyMap(), Instant.EPOCH),
        ZonedDateTime.of(2026, 10, 9, 8, 0, 0, 0, ZoneId.of("UTC")),
    )

    private fun scoped(rule: FakeRule) = ScopedRule("m.${rule.name}", rule)

    private fun engine(
        vararg rules: FakeRule,
        store: NotificationStateStore = FakeStateStore(),
        notifier: Notifier = RecordingNotifier(),
        onError: (String, Exception) -> Unit = { _, _ -> },
    ) = NotificationEngine(flowOf(rules.map(::scoped)), store, notifier, onError)

    @Test
    fun `a throwing rule does not stop the others and is reported`() = runTest {
        val store = FakeStateStore()
        val notifier = RecordingNotifier()
        val errors = mutableListOf<String>()
        val boom = FakeRule("a") { error("boom") }
        val ok = FakeRule("b") { RuleDecision(it + 1, listOf(note(7))) }

        engine(boom, ok, store = store, notifier = notifier) { rule, _ -> errors += rule }.run(input)

        assertEquals(listOf("m.a"), errors)
        assertEquals(listOf(7), notifier.sent.map { it.id })
        assertEquals(listOf("m.b" to "1"), store.writes)
    }

    @Test
    fun `notifications that no longer hold are taken down before new ones go out`() = runTest {
        val notifier = RecordingNotifier()
        val rule = FakeRule("a") { RuleDecision(1, listOf(note(2)), cancel = listOf(1)) }

        engine(rule, notifier = notifier).run(input)

        assertEquals(listOf("cancel 1", "send 2 for m.a"), notifier.events)
    }

    @Test
    fun `an exception while sending is isolated per rule`() = runTest {
        val sent = mutableListOf<Int>()
        val notifier = object : Notifier {
            override fun send(notification: AppNotification, rule: String) {
                if (notification.id == 1) error("send failed")
                sent += notification.id
            }

            override fun cancel(id: Int) {}

            override fun withdraw(rule: String) {}
        }
        val first = FakeRule("a") { RuleDecision(1, listOf(note(1))) }
        val second = FakeRule("b") { RuleDecision(1, listOf(note(2))) }

        engine(first, second, notifier = notifier).run(input)

        assertEquals(listOf(2), sent)
    }

    @Test
    fun `cancellation is rethrown and not swallowed`() = runTest {
        val store = FakeStateStore()
        val cancelling = FakeRule("a") { throw CancellationException("cancelled") }
        val later = FakeRule("b") { RuleDecision(1) }
        try {
            engine(cancelling, later, store = store).run(input)
            fail("CancellationException expected")
        } catch (_: CancellationException) {
            assertTrue(store.writes.isEmpty())
        }
    }

    @Test
    fun `unchanged state is not written but notifications are still sent`() = runTest {
        val store = FakeStateStore(mapOf("m.a" to "5"))
        val notifier = RecordingNotifier()

        engine(FakeRule("a") { RuleDecision(it, listOf(note(3))) }, store = store, notifier = notifier).run(input)

        assertTrue(store.writes.isEmpty())
        assertEquals(listOf(3), notifier.sent.map { it.id })
    }

    @Test
    fun `changed state is written under the namespaced key`() = runTest {
        val store = FakeStateStore(mapOf("m.a" to "5"))

        engine(FakeRule("a") { RuleDecision(it + 1) }, store = store).run(input)

        assertEquals(listOf("m.a" to "6"), store.writes)
    }

    @Test
    fun `a disabled rule neither reads nor writes state nor sends`() = runTest {
        val store = FakeStateStore(mapOf("m.a" to "5"))
        val notifier = RecordingNotifier()
        var evaluated = false
        val rule = FakeRule("a", enabled = flowOf(false)) { evaluated = true; RuleDecision(9, listOf(note(1))) }

        engine(rule, store = store, notifier = notifier).run(input)

        assertFalse(evaluated)
        assertTrue(store.reads.isEmpty())
        assertTrue(store.writes.isEmpty())
        assertTrue(notifier.sent.isEmpty())
    }

    @Test
    fun `turning a rule off takes down what it has shown, and leaves its state and the others alone`() = runTest {
        val store = FakeStateStore(mapOf("m.a" to "5"))
        val notifier = RecordingNotifier()
        val on = MutableStateFlow(true)
        val engine = engine(FakeRule("a", on), FakeRule("b"), store = store, notifier = notifier)
        backgroundScope.launch { engine.watch() }
        runCurrent()
        assertEquals("nothing on the first look", emptyList<String>(), notifier.events)

        on.value = false
        runCurrent()
        assertEquals(listOf("withdraw m.a"), notifier.events)
        assertEquals("turned on again, it does not repeat what it told before", "5", store.values["m.a"])

        on.value = true
        runCurrent()
        assertEquals("once", listOf("withdraw m.a"), notifier.events)
    }

    @Test
    fun `a rule that was off all along has nothing to take down`() = runTest {
        val notifier = RecordingNotifier()
        val rules = MutableStateFlow(listOf(scoped(FakeRule("a", flowOf(false))), scoped(FakeRule("b"))))
        val engine = NotificationEngine(rules, FakeStateStore(), notifier)
        backgroundScope.launch { engine.watch() }
        runCurrent()

        rules.value = emptyList()
        runCurrent()
        assertEquals("both modules are off now, only one of them had a rule on", listOf("withdraw m.b"), notifier.events)
    }

    @Test
    fun `a switch that cannot be read counts as on`() = runTest {
        val notifier = RecordingNotifier()
        val engine = engine(FakeRule("a", flow { emit(true); throw IOException("broken file") }), notifier = notifier)
        backgroundScope.launch { engine.watch() }
        runCurrent()
        assertEquals(emptyList<String>(), notifier.events)
    }

    @Test
    fun `turned off in the middle of a round, a rule still gets its notification taken down`() = runTest {
        val notifier = RecordingNotifier()
        val on = MutableStateFlow(true)
        val fetched = CompletableDeferred<Unit>()
        val slow = FakeRule("a", on) {
            fetched.await()
            RuleDecision(1, listOf(note(1)))
        }
        val engine = engine(slow, notifier = notifier)
        backgroundScope.launch { engine.watch() }
        backgroundScope.launch { engine.run(input) }
        runCurrent()

        on.value = false
        runCurrent()
        assertEquals("waits for the round", emptyList<String>(), notifier.events)
        fetched.complete(Unit)
        runCurrent()
        assertEquals(listOf("send 1 for m.a", "withdraw m.a"), notifier.events)
    }

    @Test
    fun `turned off and on again in the middle of a round, a rule keeps what it has shown, but one still off does not`() = runTest {
        val notifier = RecordingNotifier()
        val (on, other) = MutableStateFlow(true) to MutableStateFlow(true)
        val fetched = CompletableDeferred<Unit>()
        val slow = FakeRule("a", on) {
            fetched.await()
            RuleDecision(1, listOf(note(1)))
        }
        val engine = engine(slow, FakeRule("b", other), notifier = notifier)
        backgroundScope.launch { engine.watch() }
        backgroundScope.launch { engine.run(input) }
        runCurrent()

        other.value = false
        runCurrent()
        on.value = false
        runCurrent()
        on.value = true
        runCurrent()
        fetched.complete(Unit)
        runCurrent()
        assertEquals(listOf("send 1 for m.a", "withdraw m.b"), notifier.events)
    }

    @Test
    fun `one that cannot be taken down is reported, and the others still are, then and later`() = runTest {
        val withdrawn = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val notifier = object : Notifier {
            override fun send(notification: AppNotification, rule: String) {}

            override fun cancel(id: Int) {}

            override fun withdraw(rule: String) {
                if (rule == "m.a") error("no answer from the system")
                withdrawn += rule
            }
        }
        val on = List(3) { MutableStateFlow(true) }
        val rules = MutableStateFlow(listOf("a", "b", "c").mapIndexed { i, name -> scoped(FakeRule(name, on[i])) })
        val engine = NotificationEngine(rules, FakeStateStore(), notifier) { rule, _ -> errors += rule }
        backgroundScope.launch { engine.watch() }
        runCurrent()

        // Both at once, as when a module is turned off. / 两条同时关掉，就像关掉一个模块。
        rules.value = rules.value.drop(2)
        runCurrent()
        assertEquals(listOf("m.a"), errors)
        assertEquals(listOf("m.b"), withdrawn)

        on[2].value = false
        runCurrent()
        assertEquals(listOf("m.b", "m.c"), withdrawn)
    }

    @Test
    fun `a rule turned off before its turn in the round does not run`() = runTest {
        val notifier = RecordingNotifier()
        val on = MutableStateFlow(true)
        val fetched = CompletableDeferred<Unit>()
        val slow = FakeRule("a") {
            fetched.await()
            RuleDecision(1)
        }
        val engine = engine(slow, FakeRule("b", on) { RuleDecision(1, listOf(note(2))) }, notifier = notifier)
        backgroundScope.launch { engine.run(input) }
        runCurrent()

        on.value = false
        fetched.complete(Unit)
        runCurrent()
        assertEquals(emptyList<String>(), notifier.events)
    }
}
