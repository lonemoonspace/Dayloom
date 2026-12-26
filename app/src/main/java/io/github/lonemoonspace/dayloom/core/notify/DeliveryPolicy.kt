package io.github.lonemoonspace.dayloom.core.notify

import java.time.Instant

/** What a notification in the shade says and how long it stays. / 通知栏里的一条通知写了什么、留到什么时候。 */
data class ShownNotification(val title: String, val body: String, val until: Instant?)

/** What to do with a notification a rule asks for. / 规则要求发的一条通知该怎么处理。 */
enum class Posting { ALOUD, SILENTLY, TAKE_DOWN, LEAVE }

/**
 * Turns a [Delivery] into what happens in the shade.
 * 把 [Delivery] 变成通知栏里实际发生的事。
 */
object DeliveryPolicy {

    /** [shown] is what the shade has under the same id now, null for nothing. / [shown] 是通知栏里同一 id 现在的内容，没有则为 null。 */
    fun posting(delivery: Delivery, wanted: ShownNotification, shown: ShownNotification?, now: Instant): Posting = when {
        // A slow round can finish after the train has left. / 一轮跑得慢，结束时车可能已经开走了。
        wanted.until != null && !wanted.until.isAfter(now) -> Posting.TAKE_DOWN
        delivery == Delivery.RING -> Posting.ALOUD
        delivery == Delivery.UPDATE && shown == null -> Posting.LEAVE
        // Posting the same again would move it up the shade as if something had happened. / 原样再发一次，它会像有新消息一样往上移。
        wanted == shown -> Posting.LEAVE
        else -> Posting.SILENTLY
    }
}
