package uz.lokmago.restaurant.ui.courier

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
 *  • Mijoz ma'lumoti (ism, telefon, aniq manzil) «Taomni oldim»gacha YOPIQ — server ham yubormaydi (customerHidden).
 *  • Xarita kutubxonasiz: Canvas (restoran · mijoz · siz · yo'l). Haqiqiy navigatsiya — Google Maps / Yandex Navigator'ga o'tkaziladi.
 */

private fun etaText(min: Int?, atPlace: Boolean, place: String) = when { atPlace -> "$place yonida"; min == null -> "$place: …"; else -> "~$min daq" }
fun orderKey(a: CActiveDto) = a.orderId.ifBlank { a.id }

private fun openNav(ctx: android.content.Context, lat: Double?, lng: Double?, label: String, yandex: Boolean = false) {
    if (lat == null || lng == null) return
    val primary = if (yandex) Uri.parse("yandexnavi://build_route_on_map?lat_to=$lat&lon_to=$lng") else Uri.parse("google.navigation:q=$lat,$lng&mode=d")
    val fallback = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})")
    if (runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, primary).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
private fun dial(ctx: android.content.Context, phone: String) { if (phone.isNotBlank()) runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

/** false — admin kuryerga yetkazish haqini ko'rsatmaslikni belgilagan: hamma joyda pul summalari yashiriladi. */
val LocalShowEarnings = androidx.compose.runtime.compositionLocalOf { true }
/** Admin «mijozdan olinadigan summani ko'rsatish»ni o'chirgan bo'lsa false: naqd summa o'rniga faqat «naqd olinadi» yoziladi. */
val LocalShowCollect = androidx.compose.runtime.compositionLocalOf { true }
/** Mijozdan olinadigan JAMI summa (yetkazish puli ajratilmaydi): masalan «120 000 so'm». */
fun collectLine(paid: Boolean, amount: Long, show: Boolean): String =
    if (paid) "To'langan — mijozdan pul olinmaydi" else if (show && amount > 0) "Mijozdan olinadi: ${amount.som()}" else "Mijozdan naqd olinadi"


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
        // 2) mini-xarita
        MiniMap(a, route, me)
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
            val phone = if (toRest) a.restaurantPhone else a.customerPhone
            if (phone.isNotBlank()) Pill("Qo'ng'iroq", R.drawable.ic_phone) { dial(ctx, phone) }
        }
        Spacer(Modifier.height(14.dp))
        // 4) ikki to'xtash joyi
        Stop(Cr.Green, "Restoran", a.restaurantName, a.restaurantAddress, current = toRest, done = !toRest)
        Spacer(Modifier.height(10.dp))
        if (a.customerHidden) {
            Stop(Cr.Orange, "Mijoz", "Tuman: ${a.addressLabel.ifBlank { "—" }}", "Ism, telefon va aniq manzil «Taomni oldim»dan keyin ochiladi" + (a.legToCustomerMin?.let { " • restorandan mijozgacha ~$it daq" } ?: ""), current = false, done = false)
        } else {
            Stop(Cr.Orange, "Mijoz", a.customerName.ifBlank { "Mijoz" }, listOf(a.addressLabel, a.addressNote).filter { it.isNotBlank() }.joinToString(" • "), current = true, done = false)
            if (a.customerPhone.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Cr.GreenSoft).clickable { dial(ctx, a.customerPhone) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    LgIcon(R.drawable.ic_phone, Cr.Green, 22.dp); Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) { Text(a.customerPhone, color = Cr.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold); Text("Bosing — mijozga qo'ng'iroq", color = Cr.Muted, fontSize = 12.sp) }
                }
            }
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

/**
 * Mini-xarita (kutubxonasiz): yo'l chizig'i + nuqtalar. Koordinatalar equirektangulyar proyeksiya (shahar masshtabida aniq yetarli).
 * Mijoz nuqtasi faqat taom olingach (server koordinatani oldin bermaydi).
 */
@Composable
private fun MiniMap(a: CActiveDto, route: CRouteDto?, me: CLoc?) {
    val rest = if (a.restaurantLat != null && a.restaurantLng != null) CLoc(a.restaurantLat, a.restaurantLng) else null
    val cust = if (!a.customerHidden && a.lat != null && a.lng != null) CLoc(a.lat, a.lng) else null
    val line = route?.points?.filter { it.size >= 2 }?.map { CLoc(it[0], it[1]) }.orEmpty()
    val all = listOfNotNull(rest, cust, me) + line
    Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFEEF1F4))) {
        if (all.size < 2) { Text("Xarita: joylashuv aniqlanmoqda…", color = Cr.Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center)); return@Box }
        Canvas(Modifier.fillMaxSize()) {
            val pad = 28.dp.toPx()
            val minLat = all.minOf { it.lat }; val maxLat = all.maxOf { it.lat }; val minLng = all.minOf { it.lng }; val maxLng = all.maxOf { it.lng }
            val cosLat = Math.cos(Math.toRadians((minLat + maxLat) / 2)).coerceAtLeast(0.2)
            val w = ((maxLng - minLng) * cosLat).coerceAtLeast(1e-5); val h = (maxLat - minLat).coerceAtLeast(1e-5)
            val scale = minOf((size.width - 2 * pad) / w, (size.height - 2 * pad) / h).toFloat()
            val ox = (size.width - (w * scale).toFloat()) / 2; val oy = (size.height - (h * scale).toFloat()) / 2
            fun pt(p: CLoc) = Offset(ox + ((p.lng - minLng) * cosLat * scale).toFloat(), oy + ((maxLat - p.lat) * scale).toFloat())
            // tarmoq (ko'cha) hissi uchun yengil to'r
            val grid = Color(0xFFE2E6EB)
            var gx = 0f; while (gx < size.width) { drawLine(grid, Offset(gx, 0f), Offset(gx, size.height), 1.dp.toPx()); gx += 36.dp.toPx() }
            var gy = 0f; while (gy < size.height) { drawLine(grid, Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx()); gy += 36.dp.toPx() }
            val pts = if (line.size >= 2) line else listOfNotNull(me, if (a.canPickup) rest else cust)
            if (pts.size >= 2) {
                val path = Path().apply { pts.forEachIndexed { i, p -> val o = pt(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                drawPath(path, Color.White, style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path, Cr.Orange, style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            fun dot(p: CLoc?, c: Color, r: Float) { if (p == null) return; val o = pt(p); drawCircle(Color.White, r + 3.dp.toPx(), o); drawCircle(c, r, o) }
            dot(rest, Cr.Green, 8.dp.toPx())
            dot(cust, Cr.Red, 8.dp.toPx())
            dot(me, Color(0xFF2563EB), 7.dp.toPx())
        }
        Row(Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.9f)).padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Legend(Color(0xFF2563EB), "Siz"); Legend(Cr.Green, "Restoran"); if (cust != null) Legend(Cr.Red, "Mijoz")
        }
    }
}

@Composable private fun Legend(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(4.dp)); Text(t, color = Cr.Text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
}
