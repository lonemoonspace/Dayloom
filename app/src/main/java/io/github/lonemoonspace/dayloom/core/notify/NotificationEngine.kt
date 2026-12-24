package io.github.lonemoonspace.dayloom.core.notify

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A rule together with its namespaced state key.
 * 规则及其带命名空间的状态键。
 */
data class ScopedRule(val stateKey: String, val rule: NotificationRule<*>)

class NotificationEngine(
    /** The rules of the modules that are on now. / 现在开着的模块的规则。 */
    private val rules: Flow<List<ScopedRule>>,
    private val stateStore: NotificationStateStore,
    private val notifier: Notifier,
    private val onError: (ScopedRule, Exception) -> Unit = { _, _ -> },
) {
    /**
     * Keeps [run] and [watch] apart: a switch turned off while the rules run waits for them to finish, or a notification sent
     * a moment later would be left behind with nobody to take it down.
     * 让 [run] 与 [watch] 不重叠：规则运行期间关掉的开关要等它们跑完再处理，否则稍后才发出的通知就没人撤了。
     */
    private val turn = Mutex()

    /**
     * Each rule is isolated: one throwing only drops its own result. A disabled rule neither reads nor writes state, so events
     * that happened while it was off are not marked as already notified. State is written before sending: a failed send may lose
     * one notification, but never duplicates it.
     * 每条规则互相隔离：一条抛异常只丢弃它自己的结果。未启用的规则不读也不写状态，关闭期间发生的事件不会被当成「已通知」。
     * 先写状态再发送：发送失败宁可漏一条，也不重复推送。
     */
    suspend fun run(input: RuleInput) = turn.withLock {
        for (scoped in rules.first()) {
            try {
                runRule(scoped.stateKey, scoped.rule, input)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(scoped, e)
            }
        }
    }

    private suspend fun <S> runRule(stateKey: String, rule: NotificationRule<S>, input: RuleInput) {
        if (!rule.enabled.first()) return
        val previous = rule.codec.decode(stateStore.read(stateKey))
        val decision = rule.evaluate(input, previous)
        if (decision.newState != previous) stateStore.write(stateKey, rule.codec.encode(decision.newState))
        decision.cancel.forEach(notifier::cancel)
        decision.notifications.forEach { notifier.send(it, stateKey) }
    }

    /**
     * Takes down what a rule has shown as soon as its switch or its module is turned off: the rule no longer runs then, so
     * nothing else would ever withdraw it. Its state stays, so turning it on again does not repeat what was told before.
     * Never returns.
     * 规则的开关或它的模块一被关掉，就撤下它已显示的通知：规则不再运行，此后再没有别人会撤。状态保留，重新打开时不会把说过的
     * 再说一遍。不会返回。
     */
    suspend fun watch() {
        var before = emptySet<String>()
        rules.switchedOn().collect { on ->
            val off = before - on
            before = on
            if (off.isNotEmpty()) turn.withLock { off.forEach(notifier::withdraw) }
        }
    }

    /** State keys of the rules that are on; one that cannot tell counts as on. / 开着的规则的状态键；说不清自己开没开的按「开」算。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun Flow<List<ScopedRule>>.switchedOn(): Flow<Set<String>> = flatMapLatest { rules ->
        if (rules.isEmpty()) return@flatMapLatest flowOf(emptySet())
        combine(rules.map { scoped -> scoped.rule.enabled.catch { emit(true) }.map { on -> scoped.stateKey.takeIf { on } } }) { keys ->
            keys.filterNotNull().toSet()
        }
    }
}
