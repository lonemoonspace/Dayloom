package io.github.lonemoonspace.dayloom.core.notify

import io.github.lonemoonspace.dayloom.core.i18n.UiText
import io.github.lonemoonspace.dayloom.core.refresh.RefreshReport
import java.time.Instant
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow

/**
 * Persists a rule's state as a string. [decode] must fall back to the initial state on corrupt input.
 * 把规则状态存成字符串。[decode] 遇到损坏内容必须回退为初始状态。
 */
interface StateCodec<S> {
    fun decode(raw: String?): S
    fun encode(state: S): String
}

/**
 * A notification rule owned by a module. It reads only its own module's sources and settings (the module passes them in
 * when it creates the rule); there is no global view of other modules' data.
 * 某个模块拥有的通知规则。它只读本模块的来源与设置（模块创建规则时传入），没有其他模块数据的全局视图。
 */
interface NotificationRule<S> {
    /** Local state name; stored as `<moduleId>.<name>`. Frozen from v1.0.0. / 本地状态名，存为 `<模块id>.<名称>`。从 v1.0.0 起冻结。 */
    val name: String
    val codec: StateCodec<S>

    /**
     * Usually the module's opt-in setting. When it turns false, what the rule has shown is taken down at once
     * ([NotificationEngine.watch]).
     * 通常是模块里的「选择加入」开关。变成 false 时，这条规则已显示的通知马上撤下（[NotificationEngine.watch]）。
     */
    val enabled: Flow<Boolean>

    suspend fun evaluate(input: RuleInput, previous: S): RuleDecision<S>
}

/**
 * The refresh round that just finished. A rule should only use sources that succeeded in [report].
 * 刚结束的这一轮刷新。规则只应使用在 [report] 里成功的来源。
 */
data class RuleInput(val report: RefreshReport, val now: ZonedDateTime)

/**
 * [cancel] lists ids whose notification no longer holds (the delay is over), taken down before [notifications] go out.
 * [cancel] 列出不再成立的通知 id（延误已经结束），在发送 [notifications] 之前撤下。
 */
data class RuleDecision<S>(
    val newState: S,
    val notifications: List<AppNotification> = emptyList(),
    val cancel: List<Int> = emptyList(),
)

/**
 * How a notification arrives. The system's own "alert only once" cannot stand in for this: it takes a notification that was
 * swiped away for gone, so the next update about the same thing would ring again.
 * 通知怎么到达。系统自带的「只提醒一次」代替不了它：通知被划掉后系统就当它不存在，同一件事的下一次更新又会响铃。
 */
enum class Delivery {
    /** News: rings, also when an earlier one is still shown under the same id. / 新消息：响铃，同一 id 的上一条还在时也响。 */
    RING,

    /** Belongs in the shade but is not worth a sound. / 该出现在通知栏里，但不值得出声。 */
    QUIET,

    /** Rewrites the one still shown, without a sound; one that was swiped away stays away. / 改写还显示着的那条，不出声；已经划掉的不再出现。 */
    UPDATE,
}

/**
 * A notification ready to send. Text is [UiText] and resolved in the app language at send time.
 * 待发送的通知。文字是 [UiText]，发送时按应用语言解析。
 */
data class AppNotification(
    val id: Int,
    val channelId: String,
    val title: UiText,
    val body: UiText,
    val deepLink: String,
    val delivery: Delivery = Delivery.RING,
    /**
     * When it is about the past (the train has left): the system takes it down then, even if no background round runs. An id
     * that gets one must get one every time, because older Android versions let the timer of the notification before it run on.
     * 从这个时刻起它说的就是过去的事了（车已经开走）：到时由系统撤下，哪怕后台没有运行。一个 id 只要用过它，之后每次都得给：
     * 旧版 Android 会让上一条通知的计时继续走。
     */
    val until: Instant? = null,
)

/** Rule state storage; keys are `<moduleId>.<rule>`. / 规则状态存储；键为 `<模块id>.<规则>`。 */
interface NotificationStateStore {
    suspend fun read(key: String): String?
    suspend fun write(key: String, value: String)
}

interface Notifier {
    /** [rule] is the state key of the rule it comes from, which [withdraw] finds it by. / [rule] 是发出它的规则的状态键，[withdraw] 靠它找到这条通知。 */
    fun send(notification: AppNotification, rule: String)

    /**
     * Removes a shown notification, e.g. when the thing it is about was deleted. No-op when nothing is shown under [id].
     * 撤下已显示的通知，比如它所说的东西已被删除。[id] 下没有通知时什么也不做。
     */
    fun cancel(id: Int)

    /** Removes everything [rule] has shown. / 撤下 [rule] 已显示的所有通知。 */
    fun withdraw(rule: String)
}
