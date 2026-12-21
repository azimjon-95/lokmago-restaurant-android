package uz.lokmago.restaurant.domain

import java.time.LocalDate

/** Hisobot davri. Server hisobotlari Toshkent kuni bo'yicha; `range`/`previous` shu kunlar bilan ishlaydi. */
enum class ReportPeriod(val label: String, val days: Int) {
    TODAY("Bugun", 1), YESTERDAY("Kecha", 1), WEEK("7 kun", 7), MONTH("30 kun", 30);

    val singleDay get() = days == 1

    fun range(today: LocalDate): Pair<LocalDate, LocalDate> = when (this) {
        TODAY -> today to today
        YESTERDAY -> today.minusDays(1) to today.minusDays(1)
        WEEK -> today.minusDays(6) to today
        MONTH -> today.minusDays(29) to today
    }

    /** Taqqoslash uchun oldingi teng davr (kecha → undan oldingi kun; 7 kun → oldingi 7 kun). */
    fun previous(today: LocalDate): Pair<LocalDate, LocalDate> {
        val (f, t) = range(today)
        val n = days.toLong()
        return f.minusDays(n) to t.minusDays(n)
    }

    /** Tugagan davr (kecha) o'zgarmaydi — uzoq keshlanadi; qolganlari bugunni o'z ichiga oladi. */
    val closed get() = this == YESTERDAY
}

/** Davr hisoboti: serverdagi bitta `panel/stats` javobidan (+ oldingi davr, + soatlik grafik). Barcha foizlar shu yerda — bitta joyda. */
data class PeriodReport(
    val period: ReportPeriod,
    val created: Int, val waiting: Int, val byStatus: Map<String, Int>,
    val delivered: Int, val revenue: Long, val foodTotal: Long, val deliveryFee: Long, val payout: Long, val legacyOrders: Int,
    val cashCount: Int, val cashRevenue: Long, val cardCount: Int, val cardRevenue: Long,
    val deliveryCount: Int, val deliveryRevenue: Long, val pickupCount: Int, val pickupRevenue: Long,
    val cancelled: Int, val truncated: Boolean,
    val prevCreated: Int?, val prevRevenue: Long?,
    /** Faqat bir kunlik davrda: 24 ta soat bo'yicha yetkazilgan buyurtmalar summasi. */
    val hourly: List<Long>? = null,
) {
    /** O'rtacha chek (so'm): savdo / yetkazilgan buyurtmalar. */
    val avgCheck: Long get() = if (delivered > 0) revenue / delivered else 0L

    /** Bekor qilinganlar ulushi (%): bekor / (yetkazilgan + bekor) — yakunlangan buyurtmalardan. */
    val cancelRatePct: Int get() = pct(cancelled.toLong(), (delivered + cancelled).toLong())

    val cashPct: Int get() = pct(cashRevenue, cashRevenue + cardRevenue)
    val cardPct: Int get() = if (cashRevenue + cardRevenue == 0L) 0 else 100 - cashPct

    val ordersDelta: Int? get() = prevCreated?.let { created - it }
    /** Savdo o'zgarishi (%); oldingi davrda savdo bo'lmasa — ko'rsatilmaydi (null). */
    val revenueDeltaPct: Int? get() = prevRevenue?.takeIf { it > 0 }?.let { Math.round((revenue - it) * 100.0 / it).toInt() }

    val isEmpty get() = created == 0 && delivered == 0 && cancelled == 0

    /** Eski «Bugun» kartalari (bosh sahifa) uchun. */
    fun toDayStats(): DayStats = DayStats(
        ordersCount = created, ordersDelta = ordersDelta ?: 0, revenue = revenue, revenueDeltaPct = revenueDeltaPct ?: 0, waiting = waiting,
        cashCount = cashCount, cardCount = cardCount, cashRevenue = cashRevenue, cardRevenue = cardRevenue, hourly = hourly ?: List(24) { 0L },
    )

    companion object {
        fun pct(part: Long, whole: Long): Int = if (whole <= 0) 0 else Math.round(part * 100.0 / whole).toInt()
    }
}
