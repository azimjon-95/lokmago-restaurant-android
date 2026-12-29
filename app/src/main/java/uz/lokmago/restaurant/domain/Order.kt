package uz.lokmago.restaurant.domain

enum class OrderStatus(val api: String, val label: String) {
    NEW("pending", "Yangi"),
    ACCEPTED("accepted", "Qabul qilingan"),
    PREPARING("preparing", "Tayyorlanmoqda"),
    READY("ready", "Tayyor"),
    DELIVERING("delivering", "Yetkazilmoqda"),
    DELIVERED("delivered", "Yetkazildi"),
    CANCELLED("cancelled", "Bekor qilingan"),
    UNKNOWN("unknown", "—");

    val isFinal get() = this == DELIVERED || this == CANCELLED

    companion object {
        // Unknown statuses must NEVER map to NEW — that would trigger the alarm.
        fun from(v: String?) = entries.firstOrNull { it.api.equals(v, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class Fulfillment(val api: String, val label: String) {
    DELIVERY("delivery", "Yetkazib berish"),
    PICKUP("pickup", "Olib ketish"),
    DINE_IN("dinein", "Zalda");

    companion object {
        fun from(v: String?) = entries.firstOrNull { it.api.equals(v, true) } ?: DELIVERY
    }
}

enum class Payment(val api: String, val label: String) {
    CASH("cash", "Naqd"), CARD("card", "Karta");

    companion object {
        fun from(v: String?) = entries.firstOrNull { it.api.equals(v, true) } ?: CASH
    }
}

data class OrderItem(
    val name: String,
    val quantity: Int,
    val price: Long,
    val imageUrl: String? = null,
    val dishId: String? = null,
    /** Shu taomga mijoz izohi («achchiqsiz»). */
    val note: String? = null,
) {
    val lineTotal get() = price * quantity
}

/** LokmaGo sovg'asi (masalan 1 l Coca-Cola): restoran taomga qo'shib BEPUL beradi, [reimburse] so'mni LokmaGo qoplaydi (bitta dona uchun). */
data class Gift(val name: String, val quantity: Int, val reimburse: Long)

data class Order(
    val id: String,
    val number: String,
    val status: OrderStatus,
    val createdAtMillis: Long,
    val fulfillment: Fulfillment,
    val payment: Payment,
    val itemsCount: Int,
    val subtotal: Long,
    val deliveryFee: Long,
    val total: Long,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val address: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val items: List<OrderItem> = emptyList(),
    /** LokmaGo kuryeri biriktirilgan bo'lsa: kim va restoranga necha daqiqada yetib keladi (jonli). */
    val courier: CourierInfo? = null,
    /** LokmaGo kuryeri yetkazadi (biriktirilgan yoki qutida): «Yo'lda»/«Yetkazildi» ni kuryer o'zi belgilaydi — restoranda bu tugmalar yo'q. */
    val lokmaDelivers: Boolean = false,
    /** Bepul yetkazish chegarasidan oshdi: buyurtmani restoranning o'zi yetkazadi (LokmaGo kuryeri kelmaydi). */
    val selfDelivery: Boolean = false,
    /** Naqd, LokmaGo kuryeri: kuryer taomni olganda restoranga beradigan taom puli (so'm). LokmaGo ulushi restoran balansida qarz. */
    val cashFromCourier: Long? = null,
    /** Bekor qilingan buyurtma: sabab va bekor qilingan vaqt (serverda bo'lsa). */
    val cancelReason: String? = null,
    val cancelledAtMillis: Long? = null,
    /** LokmaGo aksiyasi bo'yicha qo'shib beriladigan sovg'alar. */
    val gifts: List<Gift> = emptyList(),
    /** LokmaGo «tekin yetkazish» aksiyasi: mijozdan yetkazish puli so'ralmaydi. */
    val freeDelivery: Boolean = false,
    /** Mijozning buyurtmaga izohi. */
    val customerNote: String? = null,
) {
    /** «1× 1 l Coca-Cola, 2× Non» yoki null. */
    val giftText: String? get() = gifts.takeIf { it.isNotEmpty() }?.joinToString(", ") { "${it.quantity}× ${it.name}" }

    /** Next action the restaurant can take, or null when nothing is left to do. */
    fun nextAction(): NextAction? = if (lokmaDelivers && fulfillment == Fulfillment.DELIVERY &&
        (status == OrderStatus.READY || status == OrderStatus.DELIVERING)) null else when (status) {
        OrderStatus.NEW -> NextAction(OrderStatus.ACCEPTED, "Qabul qilish")
        OrderStatus.ACCEPTED -> NextAction(OrderStatus.PREPARING, "Tayyorlashni boshlash")
        OrderStatus.PREPARING -> NextAction(OrderStatus.READY, "Tayyor deb belgilash")
        OrderStatus.READY -> when (fulfillment) {
            Fulfillment.DELIVERY -> NextAction(OrderStatus.DELIVERING, "Yetkazishga berish")
            else -> NextAction(OrderStatus.DELIVERED, "Mijozga topshirildi")
        }
        OrderStatus.DELIVERING -> NextAction(OrderStatus.DELIVERED, "Yetkazildi")
        else -> null
    }
}

/** `etaMin`: null = hali noma'lum; 0 = restoranda. `pickedUp` bo'lsa ETA kerak emas (taom olingan). */
data class CourierInfo(val name: String, val phone: String?, val etaMin: Int?, val atRestaurant: Boolean, val pickedUp: Boolean) {
    val label: String get() = when {
        pickedUp -> "$name taomni oldi — mijozga yo'lda"
        atRestaurant || etaMin == 0 -> "$name restoranda"
        etaMin != null -> "$name ~$etaMin daqiqada yetib keladi"
        else -> "$name restoranga yo'lda"
    }
}

data class NextAction(val target: OrderStatus, val label: String)

data class DayStats(
    val ordersCount: Int, val ordersDelta: Int,
    val revenue: Long, val revenueDeltaPct: Int,
    val waiting: Int, val cashCount: Int, val cardCount: Int,
    val cashRevenue: Long, val cardRevenue: Long,
    val hourly: List<Long>, // 24 buckets
)
