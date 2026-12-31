package uz.lokmago.restaurant.ui.courier

import uz.lokmago.restaurant.courier.CActiveDto
import uz.lokmago.restaurant.courier.CLoc

/*
 * KURYER EKRANI MANTIG'I — Compose'siz (JVM'da tools/kotlin-check bilan tekshiriladi):
 *  • bosqich banneri matni (taom tayyorlanmoqda → tayyor → mijozga),
 *  • telefon / Telegram havolasi,
 *  • xarita proyeksiyasi (Web Mercator) va masshtabni avtomatik tanlash.
 */

/** Bannerdagi bosqich. Rang va matn UI'da, qaror — shu yerda. */
enum class CStage { COOKING, READY, TO_CUSTOMER }

/**
 * Server `status`: accepted | preparing | ready | delivering. Havola oqimida status yo'q, lekin pickedUp = true.
 * Taom olinmagan va restoran «Tayyor» bosgan bo'lsa — READY («tez olib keling»), aks holda COOKING.
 */
fun stageOf(a: CActiveDto): CStage = when {
    a.pickedUp || a.stage == "to_customer" -> CStage.TO_CUSTOMER
    a.status == "ready" -> CStage.READY
    else -> CStage.COOKING
}

/** Bannerning sarlavhasi (mijozga yo'lda bo'lsa — qolgan daqiqa bilan). */
fun stageTitle(s: CStage, etaMin: Int?): String = when (s) {
    CStage.COOKING -> "Taom tayyorlanmoqda"
    CStage.READY -> "Tayyor — tez taomni olib keling!"
    CStage.TO_CUSTOMER -> if (etaMin != null && etaMin > 0) "Mijozga yetkazing · ~$etaMin daq" else "Mijozga yetkazing"
}

fun stageHint(s: CStage): String = when (s) {
    CStage.COOKING -> "Restoran tayyorlayapti. Hozirdan restoranga yo'l oling"
    CStage.READY -> "Restoran taomni tayyorladi. Kechikmang — taom sovib qoladi"
    CStage.TO_CUSTOMER -> "Taom qo'lingizda. Mijoz manzili va aloqa pastda"
}

/** Qisqa oyna sarlavhasi (bir nechta buyurtma o'rtasida almashish tugmasi): «#12 · Oqtepa lavash». */
fun windowLabel(a: CActiveDto): String {
    val code = a.orderCode.takeIf { it.isNotBlank() }?.let { "#$it" } ?: "Buyurtma"
    val name = a.restaurantName.trim().let { if (it.length > 16) it.take(15) + "…" else it }
    return if (name.isBlank()) code else "$code · $name"
}

/** Raqamlardan iborat xalqaro ko'rinish: «90 123 45 67» → «998901234567». Bo'sh bo'lsa — "". */
fun phoneDigits(raw: String): String {
    val d = raw.filter { it.isDigit() }
    return when {
        d.isEmpty() -> ""
        d.length == 9 -> "998$d"                       // mahalliy 9 xonali (90 123 45 67)
        d.length == 10 && d.startsWith("0") -> "998" + d.drop(1)
        else -> d
    }
}

/** Telegram'da yozish: avval ilovaning o'z havolasi, bo'lmasa t.me. Telefon yo'q bo'lsa — bo'sh ro'yxat. */
fun telegramLinks(phone: String): List<String> {
    val d = phoneDigits(phone)
    return if (d.isEmpty()) emptyList() else listOf("tg://resolve?phone=$d", "https://t.me/+$d")
}

/** Mijozning to'liq manzili: manzil matni + izoh (podyezd, qavat, mo'ljal). */
/** «40.87000, 71.11000» — koordinata matni (kuryer ko'rib, nusxalab, boshqa xaritaga qo'ya olishi uchun). Yo'q bo'lsa — bo'sh. */
fun coordText(lat: Double?, lng: Double?): String =
    if (lat == null || lng == null || !lat.isFinite() || !lng.isFinite()) "" else String.format(java.util.Locale.US, "%.5f, %.5f", lat, lng)

/** Ikki nuqta orasi, km (to'g'ri chiziq). */
fun distKm(a: CLoc, b: CLoc): Double {
    val r = Math.PI / 180
    val h = Math.pow(Math.sin((b.lat - a.lat) * r / 2), 2.0) + Math.cos(a.lat * r) * Math.cos(b.lat * r) * Math.pow(Math.sin((b.lng - a.lng) * r / 2), 2.0)
    return 2 * 6371 * Math.asin(Math.sqrt(h.coerceIn(0.0, 1.0)))
}

/** Kuryer juda uzoqda (boshqa shahar/mamlakat yoki GPS xatosi): xaritaga qo'shilmaydi — aks holda xarita kichrayib, restoran va mijoz ko'rinmay qoladi. */
fun nearbyMe(me: CLoc?, rest: CLoc?, maxKm: Double = 60.0): CLoc? = me?.takeIf { rest == null || distKm(it, rest) <= maxKm }

/** Mijoz nuqtasi: avval aniq manzil (dropAddress), bo'lmasa tuman. Taom olinmaguncha ism/telefon yo'q — faqat manzil. */
fun dropTitle(address: String, district: String): String = address.trim().ifEmpty { district.trim() }

fun fullAddress(a: CActiveDto): String = listOf(a.addressLabel, a.addressNote).map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

// ───────────── Xarita (Web Mercator, OSM plitkalari) ─────────────

const val TILE_DP = 160f           // bitta plitka ekranda necha dp (256 px plitka, ~1.6× zichlik: aniq va kam trafik)
private const val MAX_LAT = 85.0

/** Dunyo bo'ylab 0…1: x — uzunlik, y — kenglik (Mercator). */
fun worldX(lng: Double): Double = (lng + 180.0) / 360.0
fun worldY(lat: Double): Double {
    val r = Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT))
    return (1.0 - Math.log(Math.tan(r) + 1.0 / Math.cos(r)) / Math.PI) / 2.0
}

/** Xarita ko'rinishi: z — masshtab, (originX, originY) — ko'rinishning chap-yuqori burchagi, dp'da dunyo koordinatasida. */
data class MapView(val z: Int, val originX: Double, val originY: Double, val widthDp: Double, val heightDp: Double) {
    val worldDp: Double get() = TILE_DP.toDouble() * (1L shl z).toDouble()
    /** Nuqtaning ko'rinish ichidagi o'rni (dp). */
    fun xDp(lng: Double): Double = worldX(lng) * worldDp - originX
    fun yDp(lat: Double): Double = worldY(lat) * worldDp - originY
}

/**
 * Berilgan nuqtalar sig'adigan eng katta masshtab. Bitta nuqta bo'lsa — [singleZoom]. [padDp] — chetdan bo'sh joy.
 * Nuqta yo'q bo'lsa null.
 */
fun fitView(points: List<CLoc>, widthDp: Double, heightDp: Double, padDp: Double = 36.0, minZoom: Int = 3, maxZoom: Int = 18, singleZoom: Int = 16): MapView? {
    if (points.isEmpty() || widthDp <= 0 || heightDp <= 0) return null
    val xs = points.map { worldX(it.lng) }; val ys = points.map { worldY(it.lat) }
    val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
    val spanX = maxX - minX; val spanY = maxY - minY
    val availW = (widthDp - 2 * padDp).coerceAtLeast(40.0); val availH = (heightDp - 2 * padDp).coerceAtLeast(40.0)
    var z = minZoom
    if (spanX < 1e-9 && spanY < 1e-9) z = singleZoom.coerceIn(minZoom, maxZoom)
    else for (c in maxZoom downTo minZoom) {
        val world = TILE_DP.toDouble() * (1L shl c).toDouble()
        if (spanX * world <= availW && spanY * world <= availH) { z = c; break }
    }
    val world = TILE_DP.toDouble() * (1L shl z).toDouble()
    val cx = (minX + maxX) / 2 * world; val cy = (minY + maxY) / 2 * world
    return MapView(z, cx - widthDp / 2, cy - heightDp / 2, widthDp, heightDp)
}

/** Ko'rinishni qoplaydigan plitkalar: (tileX, tileY) — tileX dunyo bo'ylab aylanadi (mod n), tileY chegaradan chiqsa tashlanadi. */
data class Tile(val x: Int, val y: Int, val leftDp: Double, val topDp: Double)

fun tilesFor(v: MapView): List<Tile> {
    val n = 1 shl v.z
    val t = TILE_DP.toDouble()
    val x0 = Math.floor(v.originX / t).toInt(); val x1 = Math.floor((v.originX + v.widthDp) / t).toInt()
    val y0 = Math.floor(v.originY / t).toInt(); val y1 = Math.floor((v.originY + v.heightDp) / t).toInt()
    val out = ArrayList<Tile>()
    for (ty in y0..y1) {
        if (ty < 0 || ty >= n) continue
        for (tx in x0..x1) out += Tile(((tx % n) + n) % n, ty, tx * t - v.originX, ty * t - v.originY)
    }
    return out
}

/** OSM raster plitka. Ko'p ishlatilsa pullik provayderga (MapTiler / Stadia / Yandex) almashtiring: faqat shu havola. */
fun tileUrl(z: Int, x: Int, y: Int): String = "https://tile.openstreetmap.org/$z/$x/$y.png"
