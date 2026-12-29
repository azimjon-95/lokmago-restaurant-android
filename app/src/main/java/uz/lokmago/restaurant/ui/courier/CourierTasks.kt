package uz.lokmago.restaurant.ui.courier

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.courier.*
import uz.lokmago.restaurant.ui.components.LgIcon
import uz.lokmago.restaurant.util.som

/*
 * KURYER VAZIFA KARTALARI (1…3 buyurtma bir vaqtda).
 *  • Har karta: bosqich (restoranga / mijozga) + «~N daq» + daromad + mini-xarita (yo'l chizig'i) + navigator + katta tugma.
 *  • Mijoz manzili va koordinatasi doim ko'rinadi; ISM va TELEFON «Taomni oldim»gacha YOPIQ — server ham yubormaydi (customerHidden).
 *  • Xarita: OSM plitkalari + yo'l chizig'i (CourierMap.kt). Burilish-burilish navigatsiya — Google Maps / Yandex Navigator'ga o'tkaziladi.
 */

private fun etaText(min: Int?, atPlace: Boolean, place: String) = when { atPlace -> "$place yonida"; min == null -> "$place: …"; else -> "~$min daq" }
fun orderKey(a: CActiveDto) = a.orderId.ifBlank { a.id }

/**
 * Boshqa ilovani ochish. Telefon QULFLI bo'lsa (taklif oynasi qulf ustida chiqadi) avval qulf ochiladi — aks holda xarita qulf
 * ostida ochilib, kuryer «tugma ishlamadi» deb o'ylardi.
 */
private fun unlocked(ctx: android.content.Context, go: () -> Unit) {
    val act = generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()
    val km = ctx.getSystemService(android.app.KeyguardManager::class.java)
    if (act == null || km == null || !km.isKeyguardLocked) { go(); return }
    km.requestDismissKeyguard(act, object : android.app.KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() { go() } })
}

internal fun openNav(ctx: android.content.Context, lat: Double?, lng: Double?, label: String, yandex: Boolean = false) {
    if (lat == null || lng == null) return
    val primary = if (yandex) Uri.parse("yandexnavi://build_route_on_map?lat_to=$lat&lon_to=$lng") else Uri.parse("google.navigation:q=$lat,$lng&mode=d")
    val fallback = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})")
    unlocked(ctx) {
        if (runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, primary).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
/** Nuqtani xaritada ko'rsatish (marshrutsiz). Koordinata yo'q bo'lsa — manzil matni bo'yicha qidiriladi. Xarita ilovasi bo'lmasa — brauzerda. */
internal fun openOnMap(ctx: android.content.Context, lat: Double?, lng: Double?, label: String) {
    val point = lat != null && lng != null
    if (!point && label.isBlank()) return
    val geo = if (point) "geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})" else "geo:0,0?q=${Uri.encode(label)}"
    val web = "https://www.google.com/maps/search/?api=1&query=" + if (point) "$lat,$lng" else Uri.encode(label)
    unlocked(ctx) {
        if (runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(geo)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/**
 * Bitta nuqta: nom, manzil, KOORDINATA va «Xaritada» / «Yo'l» tugmalari. Taklifda (qabul qilishdan oldin) ham, faol buyurtmada ham
 * ishlatiladi — kuryer yo'lda bo'lsa ham yangi buyurtmaning ikkala nuqtasini oldindan ko'rib, rejalashtiradi.
 */
@Composable
internal fun PlaceBlock(color: Color, tag: String, title: String, address: String, lat: Double?, lng: Double?, trailing: String = "", note: String = "", search: String = "") {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.padding(top = 4.dp).size(12.dp).clip(CircleShape).background(color))
            Column(Modifier.weight(1f)) {
                Text(tag.uppercase(), color = color, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                Text(title, color = Cr.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (address.isNotBlank() && address != title) Text(address, color = Cr.Muted, fontSize = 13.sp)
                coordText(lat, lng).takeIf { it.isNotEmpty() }?.let { Text(it, color = Cr.Muted, fontSize = 12.sp) }
                if (note.isNotBlank()) Text(note, color = Cr.Muted, fontSize = 12.sp)
            }
            if (trailing.isNotBlank()) Text(trailing, color = Cr.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (lat != null && lng != null) Row(Modifier.padding(start = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Xaritada", R.drawable.ic_map) { openOnMap(ctx, lat, lng, title) }
            Pill("Yo'l", R.drawable.ic_map) { openNav(ctx, lat, lng, title) }
        } else if (search.isNotBlank()) Row(Modifier.padding(start = 24.dp)) {
            Pill("Xaritada qidirish", R.drawable.ic_map) { openOnMap(ctx, null, null, search) }
        }
    }
}

private fun dial(ctx: android.content.Context, phone: String) { if (phone.isNotBlank()) runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

/** false — admin kuryerga yetkazish haqini ko'rsatmaslikni belgilagan: hamma joyda pul summalari yashiriladi. */
val LocalShowEarnings = androidx.compose.runtime.compositionLocalOf { true }
/** Admin «mijozdan olinadigan summani ko'rsatish»ni o'chirgan bo'lsa false: naqd summa o'rniga faqat «naqd olinadi» yoziladi. */
val LocalShowCollect = androidx.compose.runtime.compositionLocalOf { true }
/** Mijozdan olinadigan JAMI summa (yetkazish puli ajratilmaydi): masalan «120 000 so'm». */
fun collectLine(paid: Boolean, amount: Long, show: Boolean): String =
    if (paid) "To'langan — mijozdan pul olinmaydi" else if (show && amount > 0) "Mijozdan olinadi: ${amount.som()}" else "Mijozdan naqd olinadi"


/** Mijoz nuqtasi: aniq manzil + koordinata; faqat tuman ma'lum bo'lsa — tuman; hech narsa bo'lmasa — ochiq yoziladi. */
@Composable
internal fun DropBlock(tag: String, dropAddress: String, district: String, lat: Double?, lng: Double?, note: String = "") =
    PlaceBlock(Cr.Orange, tag, dropTitle(dropAddress, district).ifBlank { if (lat != null) "Xaritadagi nuqta" else "Manzil ko'rsatilmagan" },
        if (dropAddress.isBlank()) "" else district, lat, lng, note = note, search = dropAddress)

/** Yuqori panel: nechta buyurtma, jami daromad, naqd. */
@Composable
fun BoardSummary(count: Int, max: Int, earning: Long, collect: Long) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Cr.Dark).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Qo'lingizda", color = Color(0xFFB8BDC6), fontSize = 12.sp)
            Text("$count / $max buyurtma", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            if (collect > 0) Text("Mijozlardan olinadi: ${collect.som()}", color = Color(0xFFFFB27A), fontSize = 12.sp)
        }
        if (LocalShowEarnings.current) Column(horizontalAlignment = Alignment.End) {
            Text("Daromadingiz", color = Color(0xFFB8BDC6), fontSize = 12.sp)
            Text(earning.som(), color = Cr.Orange, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
fun TaskCard(a: CActiveDto, route: CRouteDto?, me: CLoc?, busy: Boolean, onPickup: () -> Unit, onDeliver: () -> Unit, onRelease: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val toRest = a.canPickup
    val earning = if (a.earningSom > 0) a.earningSom else a.deliveryFee
    CrCard(border = true) {
        // 0) BOSQICH BANNERI: taom tayyorlanmoqda → tayyor, tez olib keling → (taom olingach, kattalashadi) mijozga yo'l + manzil
        StageBanner(a, a.etaMin ?: route?.durationMin)
        Spacer(Modifier.height(12.dp))
        // Taom hali olinmagan: mijoz manzili, koordinatasi va xarita tugmalari ENG TEPADA (yo'lni oldindan rejalash). Ism/telefon — keyin
        if (a.customerHidden) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Cr.Surface).padding(14.dp)) {
                DropBlock("Mijoz manzili", a.dropAddress, a.addressLabel, a.dropLat, a.dropLng,
                    note = "Ism va telefon «Taomni oldim»dan keyin ochiladi" + (a.legToCustomerMin?.let { " • restorandan ~$it daq" } ?: ""))
            }
            Spacer(Modifier.height(12.dp))
        }
        // 1) sarlavha: kod · bosqich · ETA · daromad
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("#${a.orderCode}  ${a.restaurantName}", color = Cr.Text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Chip(if (toRest) "Restoranga" else "Mijozga", if (toRest) Cr.Orange else Cr.Green)
                    Spacer(Modifier.width(8.dp))
                    val min = a.etaMin ?: route?.durationMin
                    Text(etaText(min, atPlace = if (toRest) a.atRestaurant else a.nearCustomer, place = if (toRest) "Restoran" else "Mijoz"), color = Cr.Text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    (a.distanceM ?: route?.distanceKm?.let { (it * 1000).toInt() })?.let { Text("  •  ${distText(it)}", color = Cr.Muted, fontSize = 13.sp) }
                }
            }
            if (LocalShowEarnings.current) Column(horizontalAlignment = Alignment.End) {
                Text(earning.som(), color = Cr.Orange, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("sizning haq", color = Cr.Muted, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        // 2) xarita: haqiqiy ko'cha xaritasi + navigator yo'l chizig'i (taom olingach kattaroq)
        val rest = if (a.restaurantLat != null && a.restaurantLng != null) CLoc(a.restaurantLat, a.restaurantLng) else null
        val cLat = if (a.customerHidden) a.dropLat else a.lat
        val cLng = if (a.customerHidden) a.dropLng else a.lng
        val cust = if (cLat != null && cLng != null) CLoc(cLat, cLng) else null
        val line = route?.points?.filter { it.size >= 2 }?.map { CLoc(it[0], it[1]) }.orEmpty()
        CourierMap(me, rest, cust, line, toRestaurant = toRest, height = if (toRest) 200.dp else 260.dp, showAll = toRest)
        Spacer(Modifier.height(10.dp))
        // 3) navigator (joriy to'xtash joyiga)
        val tLat = if (toRest) a.restaurantLat else a.lat
        val tLng = if (toRest) a.restaurantLng else a.lng
        val tLabel = if (toRest) a.restaurantName else a.customerName.ifBlank { "Mijoz" }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tLat != null && tLng != null) {
                Pill("Navigator", R.drawable.ic_map) { openNav(ctx, tLat, tLng, tLabel) }
                Pill("Yandex", R.drawable.ic_map) { openNav(ctx, tLat, tLng, tLabel, yandex = true) }
            }
            if (toRest && a.restaurantPhone.isNotBlank()) Pill("Restoran", R.drawable.ic_phone) { dial(ctx, a.restaurantPhone) }
        }
        Spacer(Modifier.height(14.dp))
        // 4) ikki to'xtash joyi
        Stop(Cr.Green, "Restoran", a.restaurantName, a.restaurantAddress, current = toRest, done = !toRest)
        Spacer(Modifier.height(10.dp))
        if (!a.customerHidden) {
            Stop(Cr.Orange, "Mijoz", a.customerName.ifBlank { "Mijoz" }, fullAddress(a), current = true, done = false)
            Spacer(Modifier.height(12.dp))
            // Pastki boshqaruv: qo'ng'iroq · Telegram · yo'l
            ContactBar(a, onNavigate = { openNav(ctx, a.lat, a.lng, a.customerName.ifBlank { "Mijoz" }) })
        }
        // 5) taom + pul
        Spacer(Modifier.height(12.dp))
        a.items.forEach { Text("• ${it.quantity}× ${it.name}", color = Cr.Text, fontSize = 14.sp) }
        if (a.note.isNotBlank()) Text("Izoh: ${a.note}", color = Cr.OrangeDark, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Cr.OrangeSoft).padding(12.dp)) {
            restaurantCashLine(a.payRestaurantSom, given = a.pickedUp)?.let {
                Text(it, color = if (a.pickedUp) Cr.Muted else Cr.Green, fontSize = if (a.pickedUp) 13.sp else 15.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(collectLine(a.isPaid, a.collectAmount, LocalShowCollect.current), color = Cr.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            if (a.freeDelivery && LocalShowEarnings.current) Text("Mijozga yetkazish tekin — haqingizni LokmaGo to'laydi", color = Cr.Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        if (toRest && a.payRestaurantSom > 0) {
            Text("Taomni olayotganda restoranga ${a.payRestaurantSom.som()} naqd bering, keyin «Taomni oldim»ni bosing", color = Cr.Text, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (toRest) CrButton("Taomni oldim", loading = busy, onClick = onPickup)
        else CrButton("Topshirdim", loading = busy, enabled = a.canDeliver, onClick = onDeliver)
        // Taom hali olinmagan bo'lsa buyurtmadan voz kechish mumkin (masalan, mashina buzildi) — buyurtma boshqa kuryerga o'tadi
        if (toRest && !a.pickedUp && onRelease != null) {
            var confirm by remember(a.id) { mutableStateOf(false) }
            Spacer(Modifier.height(8.dp))
            if (!confirm) Text("Buyurtmadan voz kechish", color = Cr.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { confirm = true }.padding(10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Aniq voz kechasizmi?", color = Cr.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("Yo'q", color = Cr.Muted, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { confirm = false }.padding(10.dp))
                Text("Ha, qaytaraman", color = Cr.Red, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(enabled = !busy) { confirm = false; onRelease() }.padding(10.dp))
            }
        }
    }
}

private fun distText(m: Int) = if (m < 950) "${(m / 10) * 10} m" else String.format(java.util.Locale.US, "%.1f km", m / 1000.0)

@Composable private fun Chip(text: String, color: Color) =
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp))

@Composable private fun Stop(color: Color, tag: String, title: String, sub: String, current: Boolean, done: Boolean) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(top = 3.dp).size(18.dp).clip(CircleShape).background(if (done) Cr.Green else if (current) color else Cr.Line), contentAlignment = Alignment.Center) {
            if (done) Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(tag.uppercase(), color = if (current) color else Cr.Muted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            Text(title, color = Cr.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (sub.isNotBlank()) Text(sub, color = Cr.Muted, fontSize = 13.sp)
        }
    }
}

@Composable fun Pill(text: String, icon: Int, onClick: () -> Unit) =
    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Cr.OrangeSoft).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        LgIcon(icon, Cr.Orange, 18.dp); Spacer(Modifier.width(6.dp)); Text(text, color = Cr.Orange, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
