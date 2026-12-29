package uz.lokmago.restaurant.domain

/**
 * ZAIF INTERNET QOIDALARI (sof mantiq, testlangan). Qishloq joyda signal pasayib-ko'tariladi: soket «ulangan» ko'rinib, aslida jim bo'lishi,
 * bitta so'rov yo'qolishi, push kechikishi mumkin. Shuning uchun kutilayotgan buyurtma va bronlar serverdan muntazam qayta o'qiladi.
 */
object WeakNetwork {
    /** Keyingi tekshiruvgacha pauza. Soket ishlab turibdi — siyrak (zaxira); uzilgan — tez-tez; ketma-ket xato — biroz sekinroq (batareya). */
    fun heartbeatMs(connected: Boolean, failures: Int): Long = when {
        connected && failures == 0 -> 45_000L
        failures <= 3 -> 12_000L
        failures <= 10 -> 20_000L
        else -> 40_000L
    }

    /** Push keldi, lekin buyurtma tafsilotini yuklab bo'lmayapti: signal o'chmasin — jami ~4 daqiqa urinib ko'riladi. */
    val PUSH_LOAD_RETRY_MS = longArrayOf(0, 1_500, 3_000, 5_000, 8_000, 12_000) + LongArray(14) { 15_000 }

    /** «Qabul qilish» kabi amal: tarmoq xatosida qayta urinish pauzalari va umumiy chegara. */
    val ACTION_RETRY_MS = longArrayOf(1_200, 2_500, 4_000)
    const val ACTION_BUDGET_MS = 25_000L
    fun canRetryAction(attempt: Int, elapsedMs: Long): Boolean = attempt < ACTION_RETRY_MS.size && elapsedMs + ACTION_RETRY_MS[attempt] < ACTION_BUDGET_MS
}

/** Stol broni signali: javob berilmaguncha qayta-qayta. Server ham push bilan takrorlaydi — ikkalasi ustma-ust chalinmasin. */
object ReservationRing {
    const val REPEAT_MS = 3 * 60_000L
    /** Telefonning o'zi ko'pi bilan shuncha marta takrorlaydi; keyin faqat server (u restoran ish vaqtini biladi, tunda bezovta qilmaydi). */
    const val LOCAL_MAX = 5
    private const val PUSH_GAP_MS = 100_000L

    /** Ro'yxat o'qilganda: birinchi marta ko'rilgan bron — darhol, keyin har 3 daqiqada. */
    fun dueLocal(count: Int, lastAt: Long, now: Long): Boolean = count == 0 || (count < LOCAL_MAX && now - lastAt >= REPEAT_MS)
    /** Push keldi: yaqinda chalingan bo'lsa — takror chalinmaydi. */
    fun duePush(count: Int, lastAt: Long, now: Long): Boolean = count == 0 || now - lastAt >= PUSH_GAP_MS
}
