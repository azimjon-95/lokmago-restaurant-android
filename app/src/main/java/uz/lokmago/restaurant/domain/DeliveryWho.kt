package uz.lokmago.restaurant.domain

/**
 * Restoran xodimi buyurtmada AYNAN ko'rishi kerak: mijozga kim olib boradi — o'zingizning kuryeringizmi yoki LokmaGo kuryerimi.
 * Bitta joyda hisoblanadi (karta, tafsilot, yangi buyurtma oynasi, bildirishnoma bir xil gapirsin).
 */
enum class DeliveryWho { NONE, RESTAURANT, RESTAURANT_THRESHOLD, LOKMAGO }

fun Order.deliveryWho(): DeliveryWho = when {
    fulfillment != Fulfillment.DELIVERY -> DeliveryWho.NONE
    selfDelivery -> DeliveryWho.RESTAURANT_THRESHOLD
    lokmaDelivers -> DeliveryWho.LOKMAGO
    else -> DeliveryWho.RESTAURANT
}

/** Qisqa sarlavha (null — yetkazish emas). */
fun Order.deliveryWhoTitle(): String? = when (deliveryWho()) {
    DeliveryWho.NONE -> null
    DeliveryWho.RESTAURANT, DeliveryWho.RESTAURANT_THRESHOLD -> "Restoran kuryeri yetkazadi"
    DeliveryWho.LOKMAGO -> "LokmaGo kuryeri yetkazadi"
}

/** Qo'shimcha tushuntirish (null — kerak emas). */
fun Order.deliveryWhoHint(): String? = when (deliveryWho()) {
    DeliveryWho.NONE -> null
    DeliveryWho.RESTAURANT -> "O'zingizning kuryeringiz mijozga olib boradi."
    DeliveryWho.RESTAURANT_THRESHOLD -> "Bepul yetkazish chegarasidan oshdi — LokmaGo kuryeri kelmaydi, o'zingiz yetkazing."
    DeliveryWho.LOKMAGO -> if (courier == null) "Kuryer qidirilmoqda — tayinlangach shu yerda ko'rinadi." else "Kuryer taomni olib ketgani keladi."
}
