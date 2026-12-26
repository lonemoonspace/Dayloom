package io.github.lonemoonspace.dayloom.core.notify

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class DeliveryPolicyTest {

    private val now = Instant.parse("2026-12-28T07:20:00Z")
    private val late = ShownNotification("Disruption", "L1 is 10 minutes late", until = now.plus(Duration.ofMinutes(11)))
    private val later = late.copy(body = "L1 is 12 minutes late", until = now.plus(Duration.ofMinutes(13)))

    private fun posting(delivery: Delivery, wanted: ShownNotification, shown: ShownNotification?) = DeliveryPolicy.posting(delivery, wanted, shown, now)

    @Test
    fun `news rings, whatever is shown`() {
        assertEquals(Posting.ALOUD, posting(Delivery.RING, late, shown = null))
        assertEquals(Posting.ALOUD, posting(Delivery.RING, later, shown = late))
        assertEquals("the same words can be news again", Posting.ALOUD, posting(Delivery.RING, late, shown = late))
    }

    @Test
    fun `a quiet one appears without a sound`() {
        assertEquals(Posting.SILENTLY, posting(Delivery.QUIET, late, shown = null))
        assertEquals(Posting.SILENTLY, posting(Delivery.QUIET, later, shown = late))
    }

    @Test
    fun `an update rewrites what is shown and does not bring back what was swiped away`() {
        assertEquals(Posting.SILENTLY, posting(Delivery.UPDATE, later, shown = late))
        assertEquals(Posting.LEAVE, posting(Delivery.UPDATE, later, shown = null))
    }

    @Test
    fun `one that says the same is not posted again, but a new end counts`() {
        assertEquals(Posting.LEAVE, posting(Delivery.UPDATE, late, shown = late))
        assertEquals(Posting.LEAVE, posting(Delivery.QUIET, late, shown = late))
        assertEquals(Posting.SILENTLY, posting(Delivery.UPDATE, late.copy(until = now.plusSeconds(900)), shown = late))
    }

    @Test
    fun `one about the past is not sent, and what is shown goes`() {
        for (delivery in Delivery.entries) {
            assertEquals(Posting.TAKE_DOWN, posting(delivery, late.copy(until = now), shown = late))
        }
        assertEquals("no end, no past", Posting.ALOUD, posting(Delivery.RING, late.copy(until = null), shown = null))
    }
}
