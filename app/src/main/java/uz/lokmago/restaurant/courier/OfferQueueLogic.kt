package uz.lokmago.restaurant.courier

/**
 * Kuryer taklif navbati va signal balandligi — TOZA mantiq (Android'ga bog'liq emas, testlangan).
 * Qoida: rad etilgan taklif qayta jiringlamaydi; serverda yo'q taklif (boshqa kuryer oldi / yopildi) navbatdan chiqadi.
 */
object OfferQueueLogic {
    /** Server ro'yxati — haqiqat manbai. Rad etilganlar olib tashlanadi. */
    fun merge(server: List<COfferDto>, dismissed: Set<String>): List<COfferDto> = server.filter { it.id !in dismissed }

    /** Push keldi, ma'lumot hali yuklanmagan: vaqtincha «stub» (serverdan to'liq ma'lumot kelgach almashadi). */
    fun withStub(current: List<COfferDto>, id: String, title: String, body: String, dismissed: Set<String>): List<COfferDto> =
        if (id in dismissed || current.any { it.id == id }) current else current + COfferDto(id = id, restaurantName = title, itemsSummary = body)

    /** Rad etilganlar ro'yxati o'smasin: faqat serverda hali turganlari qoladi. */
    fun pruneDismissed(dismissed: Set<String>, server: List<COfferDto>): Set<String> = dismissed.filter { id -> server.any { it.id == id } }.toSet()
}
