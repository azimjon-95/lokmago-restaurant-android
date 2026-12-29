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

    /** «Ovozni o'chirish»: shuncha vaqt jim, keyin ovoz yana kuchayadi. */
    const val MUTE_MS = 10_000L
    /** Ekrandagi sanoq: 10, 9 … 1; tugagach 0. */
    fun muteSecondsLeft(until: Long, now: Long): Int = if (until <= now) 0 else ((until - now + 999) / 1000).toInt()
    /** Jimlikdan keyin to'liq balandlikka ko'tarilish. */
    const val AFTER_MUTE_RAMP_MS = 3_000L

    const val START_LEVEL = 0.8f
    const val ESCALATE_MS = 15_000L
    const val MAX_RING_MS = 180_000L
}
