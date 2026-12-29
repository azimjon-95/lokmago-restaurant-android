package uz.lokmago.restaurant

import org.junit.Assert.*
import org.junit.Test
import uz.lokmago.restaurant.domain.ReservationRing
import uz.lokmago.restaurant.domain.WeakNetwork

/** Zaif internet: qanchalik tez-tez qayta tekshiriladi, amallar qancha takrorlanadi, bron signali qachon qaytadi. */
class WeakNetworkTest {
    @Test fun heartbeatIsFastWhenTheSocketIsDown() {
        assertEquals(45_000L, WeakNetwork.heartbeatMs(true, 0))
        assertTrue(WeakNetwork.heartbeatMs(false, 0) <= 15_000L)
        assertTrue(WeakNetwork.heartbeatMs(true, 1) <= 15_000L)          // soket "ulangan", lekin so'rov o'tmayapti
        assertTrue(WeakNetwork.heartbeatMs(false, 50) <= 60_000L)        // hech qachon butunlay to'xtamaydi
    }

    @Test fun pushedOrderKeepsRingingForMinutesWhileLoading() { assertTrue(WeakNetwork.PUSH_LOAD_RETRY_MS.sum() >= 180_000L) }

    @Test fun actionsRetryButNotForever() {
        assertTrue(WeakNetwork.canRetryAction(0, 0)); assertTrue(WeakNetwork.canRetryAction(2, 5_000))
        assertFalse(WeakNetwork.canRetryAction(WeakNetwork.ACTION_RETRY_MS.size, 0)); assertFalse(WeakNetwork.canRetryAction(0, 25_000))
    }

    @Test fun reservationRingsAgainUntilAnswered() {
        val t = 1_000_000L
        assertTrue(ReservationRing.dueLocal(0, 0, t)); assertFalse(ReservationRing.dueLocal(1, t, t + 60_000))
        assertTrue(ReservationRing.dueLocal(1, t, t + ReservationRing.REPEAT_MS)); assertFalse(ReservationRing.dueLocal(ReservationRing.LOCAL_MAX, t, t + 9_999_999))
        assertFalse(ReservationRing.duePush(1, t, t + 5_000)); assertTrue(ReservationRing.duePush(9, t, t + ReservationRing.REPEAT_MS))
    }
}
