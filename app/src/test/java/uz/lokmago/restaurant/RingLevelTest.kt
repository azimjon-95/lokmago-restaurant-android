package uz.lokmago.restaurant

import org.junit.Assert.*
import org.junit.Test
import uz.lokmago.restaurant.courier.RingLevel

/** Kuryer signali: qabul qilinmasa tobora balandroq, lekin cheksiz emas. */
class RingLevelTest {
    private fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < 0.001f

    @Test fun `starts loud and reaches full volume within 15 seconds`() {
        assertTrue(near(RingLevel.escalation(0), 0.8f))
        assertTrue(RingLevel.escalation(7_500) > 0.8f && RingLevel.escalation(7_500) < 1f)
        assertTrue(near(RingLevel.escalation(15_000), 1f))
        assertTrue(near(RingLevel.escalation(600_000), 1f))
    }

    @Test fun `never below start level or above full`() {
        assertTrue(near(RingLevel.escalation(-5), 0.8f))
        assertTrue(RingLevel.escalation(1) >= 0.8f && RingLevel.escalation(1) <= 1f)
    }

    @Test fun `stops ringing after three minutes`() {
        assertFalse(RingLevel.ringExpired(179_999)); assertTrue(RingLevel.ringExpired(180_000))
    }
}
