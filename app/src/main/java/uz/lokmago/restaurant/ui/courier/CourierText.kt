package uz.lokmago.restaurant.ui.courier

import uz.lokmago.restaurant.util.som

/**
 * Naqd buyurtma: kuryer taomni olayotganda restoranga TAOM pulini naqd beradi (server 2026-12-18). Har doim ko'rinadi —
 * kuryer qancha berishini bilishi shart. null — karta yoki eski buyurtma (restoranga LokmaGo to'laydi).
 * Compose'siz alohida fayl: JVM testida (tools/kotlin-check) tekshiriladi.
 */
fun restaurantCashLine(amount: Long, given: Boolean): String? =
    if (amount <= 0) null else if (given) "Restoranga berildi: ${amount.som()}" else "Restoranga berasiz: ${amount.som()} naqd (taom puli)"
