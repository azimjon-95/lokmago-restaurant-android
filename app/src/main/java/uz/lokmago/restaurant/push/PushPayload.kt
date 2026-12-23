package uz.lokmago.restaurant.push

/**
 * What an FCM data message means for the app — parsed and VALIDATED in one pure place (no Android / Firebase types, unit-tested).
 * The server (services/mobilePush.js) is the only sender, but a push is still input: an `orderId` ends up in an API path
 * (`panel/orders/{id}`), so anything that is not a 24-hex Mongo id is dropped instead of being passed on.
 */
sealed interface PushMessage {
    /** [attempt]: 1 = first push, 2.. = reminders. [sound]/[vibration]: the admin panel's policy for this restaurant. */
    data class NewOrder(val orderId: String, val title: String, val body: String, val attempt: Int = 1, val sound: Boolean = true, val vibration: Boolean = true) : PushMessage
    /** order_updated / order_cancelled: stop ringing for it (re-read the order from the API; the push carries no details). */
    data class OrderChanged(val orderId: String, val cancelled: Boolean) : PushMessage
    data class DeliveryReminder(val orderId: String, val count: Int, val title: String?, val body: String?) : PushMessage
    /** Kuryer: yaqin atrofda yangi yetkazish (assignmentId — taklif; mijoz ma'lumoti push'da YO'Q). */
    data class CourierOffer(val assignmentId: String, val title: String, val body: String) : PushMessage
    /** Kuryer: taklif boshqa kuryer tomonidan olindi / yopildi — bildirishnoma va signal to'xtasin. */
    data class CourierOfferClosed(val assignmentId: String) : PushMessage
    /** Kuryer: oddiy xabar — «Taom tayyor» (courier_ready: oddiy SMS ovozi + bir marta tebranish), buyurtma bekor / qaytarildi. */
    data class CourierNotice(val type: String, val orderId: String, val title: String, val body: String) : PushMessage
    /** Admin «Ilova versiyalari»dan: yangi versiya chiqdi. [url] — Google Play sahifasi (faqat xavfsiz havola o'tadi). */
    data class AppUpdate(val title: String, val body: String, val url: String, val versionCode: Long, val mandatory: Boolean) : PushMessage
    /** Mijoz stol bron qildi: ovozli bildirishnoma. Telefon raqami pushda YO'Q — to'liq ma'lumot ilova ichida (autentifikatsiyali API). */
    data class ReservationNew(val reservationId: String, val title: String, val body: String) : PushMessage
    /** Bron qabul/rad/bekor qilindi (boshqa telefon yoki mijoz): signal to'xtasin. */
    data class ReservationClosed(val reservationId: String) : PushMessage
    /** Ish kuni boshidagi «Eslatma» (matn serverdan; [reminder] = soatlik takror). */
    data class MorningCheck(val title: String, val body: String, val reminder: Boolean) : PushMessage
    /** "Push tekshiruvi": no orderId, plain notification. */
    data class Test(val title: String?, val body: String?) : PushMessage
    data object Ignored : PushMessage
}

object PushPayload {
    private val OBJECT_ID = Regex("^[0-9a-fA-F]{24}$")
    private val COURIER_NOTICES = setOf("courier_ready", "courier_cancelled", "courier_released", "courier_notice")
    private const val MAX_TITLE = 120
    private const val MAX_BODY = 300
    private const val MAX_MORNING_BODY = 800      // to'rt qatorli eslatma

    fun parse(data: Map<String, String>): PushMessage {
        val type = data["type"] ?: return PushMessage.Ignored
        if (type == "app_update") {
            val url = safePlayUrl(data["url"]) ?: return PushMessage.Ignored
            return PushMessage.AppUpdate(text(data["title"], MAX_TITLE) ?: "🆕 Yangi versiya", text(data["body"], MAX_BODY) ?: "Ilovani yangilang.", url,
                data["versionCode"]?.toLongOrNull() ?: 0L, data["mandatory"] == "1")
        }
        if (type == "test") return PushMessage.Test(text(data["title"], MAX_TITLE), text(data["body"], MAX_BODY))
        if (type == "reservation_new" || type == "reservation_closed") {
            val rid = data["reservationId"]?.takeIf { OBJECT_ID.matches(it) } ?: return PushMessage.Ignored
            return if (type == "reservation_new") PushMessage.ReservationNew(rid, text(data["title"], MAX_TITLE) ?: "🍽 Yangi stol broni", text(data["body"], MAX_BODY) ?: "")
            else PushMessage.ReservationClosed(rid)
        }
        if (type == "morning_check") {
            val body = text(data["body"], MAX_MORNING_BODY) ?: return PushMessage.Ignored
            return PushMessage.MorningCheck(text(data["title"], MAX_TITLE) ?: "🔔 Eslatma", body, data["reminder"] == "1")
        }
        if (type == "courier_offer" || type == "courier_offer_closed") {
            val aid = data["assignmentId"]?.takeIf { OBJECT_ID.matches(it) } ?: return PushMessage.Ignored
            return if (type == "courier_offer") PushMessage.CourierOffer(aid, text(data["title"], MAX_TITLE) ?: "🛵 Yangi yetkazish", text(data["body"], MAX_BODY) ?: "")
            else PushMessage.CourierOfferClosed(aid)
        }
        if (type in COURIER_NOTICES) {
            val oid = data["orderId"]?.takeIf { OBJECT_ID.matches(it) }.orEmpty()
            val title = text(data["title"], MAX_TITLE) ?: return PushMessage.Ignored
            return PushMessage.CourierNotice(type, oid, title, text(data["body"], MAX_BODY) ?: "")
        }
        val id = data["orderId"]?.takeIf { OBJECT_ID.matches(it) } ?: return PushMessage.Ignored
        return when (type) {
            "order_new" -> PushMessage.NewOrder(
                id, text(data["title"], MAX_TITLE) ?: "🔔 Yangi buyurtma", text(data["body"], MAX_BODY) ?: "",
                attempt = (data["attempt"] ?: data["sendNo"])?.toIntOrNull()?.coerceIn(0, 50) ?: 1,
                sound = data["sound"] != "0", vibration = data["vibration"] != "0",          // absent (older server) = on
            )
            "order_updated" -> PushMessage.OrderChanged(id, cancelled = false)
            "order_cancelled" -> PushMessage.OrderChanged(id, cancelled = true)
            "order_delivery_reminder" -> PushMessage.DeliveryReminder(id, (data["reminderCount"]?.toIntOrNull() ?: 1).coerceIn(1, 20), text(data["title"], MAX_TITLE), text(data["body"], MAX_BODY))
            else -> PushMessage.Ignored                          // a newer server may send types this build does not know
        }
    }

    /** Faqat Google Play ilova sahifasi (https) yoki market:// — boshqa havola (push orqali yuborilgan bo'lsa ham) ochilmaydi. */
    fun safePlayUrl(v: String?): String? {
        val u = v?.trim().orEmpty()
        return u.takeIf { it.length <= 300 && (Regex("^https://play\\.google\\.com/store/apps/details\\?id=[\\w.]+(&[\\w=.%-]*)?$").matches(it) || Regex("^market://details\\?id=[\\w.]+(&[\\w=.%-]*)?$").matches(it)) }
    }

    /** APK havolasi: faqat https://host/…/fayl.apk (login@ va bo'sh joysiz). Brauzerda ochiladi — o'rnatishni foydalanuvchi o'zi tasdiqlaydi. */
    fun safeApkUrl(v: String?): String? {
        val u = v?.trim().orEmpty()
        return u.takeIf { it.length <= 300 && Regex("^https://[A-Za-z0-9.-]+(:\\d{1,5})?/[^\\s?#@]*\\.apk(\\?[^\\s#@]*)?$", RegexOption.IGNORE_CASE).matches(it) }
    }

    private fun text(v: String?, max: Int): String? = v?.trim()?.take(max)?.takeIf { it.isNotEmpty() }
}
