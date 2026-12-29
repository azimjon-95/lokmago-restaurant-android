package uz.lokmago.restaurant.courier

/**
 * Kuryer taklif navbati va signal balandligi — TOZA mantiq (Android'ga bog'liq emas, testlangan).
 * Qoida: rad etilgan taklif qayta jiringlamaydi; serverda yo'q taklif (boshqa kuryer oldi / yopildi) navbatdan chiqadi.
 */
object OfferQueueLogic {
    /** Server ro'yxati — haqiqat manbai. Rad etilganlar olib tashlanadi. */
    fun merge(server: List<COfferDto>, dismissed: Set<String>, current: List<COfferDto> = emptyList(), now: Long = 0): List<COfferDto> {
        val fresh = server.filter { it.id !in dismissed }
        // Push so'rov yo'lda turganda kelgan bo'lishi mumkin: endigina kelgan taklif eskiroq javob bilan yo'qolib, oyna yopilib qolmasin
        return fresh + current.filter { c -> c.isStub && now - c.stubAt < STUB_KEEP_MS && c.id !in dismissed && fresh.none { it.id == c.id } }
    }
    const val STUB_KEEP_MS = 8_000L

    /** Push keldi, ma'lumot hali yuklanmagan: vaqtincha «stub» (serverdan to'liq ma'lumot kelgach almashadi). */
    fun withStub(current: List<COfferDto>, id: String, title: String, body: String, dismissed: Set<String>, now: Long): List<COfferDto> =
        if (id in dismissed || current.any { it.id == id }) current else current + COfferDto(id = id, restaurantName = title, itemsSummary = body, stubAt = now.coerceAtLeast(1))

    /** Rad etilganlar ro'yxati o'smasin: faqat serverda hali turganlari qoladi. */
    fun pruneDismissed(dismissed: Set<String>, server: List<COfferDto>): Set<String> = dismissed.filter { id -> server.any { it.id == id } }.toSet()
}
