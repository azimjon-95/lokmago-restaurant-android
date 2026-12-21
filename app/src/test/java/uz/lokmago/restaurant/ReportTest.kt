package uz.lokmago.restaurant

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import uz.lokmago.restaurant.domain.*

class ReportTest {
    private val today = LocalDate.of(2026, 12, 22)

    private fun rep(delivered: Int = 4, revenue: Long = 400_000, cash: Long = 100_000, card: Long = 300_000, cancelled: Int = 1,
                    created: Int = 6, prevCreated: Int? = 4, prevRevenue: Long? = 200_000) = PeriodReport(
        ReportPeriod.TODAY, created, 1, mapOf("pending" to 1), delivered, revenue, 380_000, 20_000, 300_000, 0,
        1, cash, 3, card, 3, 300_000, 1, 100_000, cancelled, false, prevCreated, prevRevenue)

    @Test fun `period ranges are exact tashkent days`() {
        assertEquals(today to today, ReportPeriod.TODAY.range(today))
        assertEquals(today.minusDays(1) to today.minusDays(1), ReportPeriod.YESTERDAY.range(today))
        assertEquals(today.minusDays(6) to today, ReportPeriod.WEEK.range(today))
        assertEquals(today.minusDays(29) to today, ReportPeriod.MONTH.range(today))
    }

    @Test fun `previous period has the same length and ends right before`() {
        val (f, t) = ReportPeriod.WEEK.previous(today)
        assertEquals(today.minusDays(13), f); assertEquals(today.minusDays(7), t)
        assertEquals(today.minusDays(1) to today.minusDays(1), ReportPeriod.TODAY.previous(today))
        assertEquals(today.minusDays(2) to today.minusDays(2), ReportPeriod.YESTERDAY.previous(today))
    }

    @Test fun `only yesterday is closed - the rest include today and must refresh`() {
        assertTrue(ReportPeriod.YESTERDAY.closed)
        assertFalse(ReportPeriod.TODAY.closed); assertFalse(ReportPeriod.WEEK.closed); assertFalse(ReportPeriod.MONTH.closed)
    }

    @Test fun `average check and shares`() {
        val r = rep()
        assertEquals(100_000L, r.avgCheck)
        assertEquals(25, r.cashPct); assertEquals(75, r.cardPct)
        assertEquals(20, r.cancelRatePct)                       // 1 / (4 + 1)
    }

    @Test fun `empty day does not divide by zero`() {
        val r = rep(delivered = 0, revenue = 0, cash = 0, card = 0, cancelled = 0, created = 0, prevCreated = 0, prevRevenue = 0)
        assertEquals(0L, r.avgCheck); assertEquals(0, r.cashPct); assertEquals(0, r.cardPct); assertEquals(0, r.cancelRatePct)
        assertNull(r.revenueDeltaPct)
        assertTrue(r.isEmpty)
    }

    @Test fun `deltas against the previous period`() {
        val r = rep()
        assertEquals(2, r.ordersDelta); assertEquals(100, r.revenueDeltaPct)
        assertNull(rep(prevCreated = null, prevRevenue = null).ordersDelta)
        assertEquals(-50, rep(revenue = 100_000, prevRevenue = 200_000).revenueDeltaPct)
    }

    @Test fun `home stats keep the old contract`() {
        val d = rep().toDayStats()
        assertEquals(6, d.ordersCount); assertEquals(400_000L, d.revenue); assertEquals(1, d.waiting); assertEquals(24, d.hourly.size)
    }
}
