package uz.lokmago.restaurant.courier

/** Kuryer signalining balandligi va davomiyligi — TOZA mantiq (Android'ga bog'liq emas, testlangan). */
object RingLevel {
    /** Jiringlash balandligi koeffitsienti: 80% dan boshlanib 15 soniyada 100% ga chiqadi (qabul qilinmasa — tobora balandroq). */
    fun escalation(elapsedMs: Long): Float {
        val t = (elapsedMs.coerceAtLeast(0L).toFloat() / ESCALATE_MS).coerceAtMost(1f)
        return START_LEVEL + (1f - START_LEVEL) * t
    }

    /** Bir taklif uchun ko'pi bilan shuncha jiringlaydi (keyin jim; bildirishnoma qoladi). */
    fun ringExpired(elapsedMs: Long): Boolean = elapsedMs >= MAX_RING_MS

    const val START_LEVEL = 0.8f
    const val ESCALATE_MS = 15_000L
    const val MAX_RING_MS = 180_000L
}
