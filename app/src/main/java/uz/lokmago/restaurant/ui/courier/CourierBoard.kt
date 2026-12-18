package uz.lokmago.restaurant.ui.courier

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.courier.CActiveDto
import uz.lokmago.restaurant.courier.CLoc
import uz.lokmago.restaurant.courier.CRouteDto
import uz.lokmago.restaurant.ui.components.LgIcon

/*
 * BIR NECHTA BUYURTMA — «oynalar»: yuqorida har buyurtma uchun tugma (kompyuterdagi oynalar kabi), tanlangani to'liq ko'rinadi.
 * Bir buyurtma bo'lsa — tugmalar qatori ko'rinmaydi.
 */
@Composable
fun ActiveBoard(
    orders: List<CActiveDto>, routes: Map<String, CRouteDto>, me: CLoc?, busy: Boolean,
    onPickup: (CActiveDto) -> Unit, onDeliver: (CActiveDto) -> Unit, onRelease: (CActiveDto) -> Unit,
) {
    if (orders.isEmpty()) return
    var picked by rememberSaveable { mutableStateOf("") }
    // tanlangan buyurtma tugagan/olib qo'yilgan bo'lsa — birinchisiga o'tadi (ekran bo'sh qolmaydi)
    val current = orders.firstOrNull { orderKey(it) == picked } ?: orders.first()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (orders.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            orders.forEach { o -> WindowTab(o, selected = orderKey(o) == orderKey(current)) { picked = orderKey(o) } }
        }
        TaskCard(current, routes[current.id], me, busy, onPickup = { onPickup(current) }, onDeliver = { onDeliver(current) }, onRelease = { onRelease(current) })
    }
}

@Composable
private fun WindowTab(o: CActiveDto, selected: Boolean, onClick: () -> Unit) {
    val stage = stageOf(o)
    val dot = when (stage) { CStage.COOKING -> Cr.Orange; CStage.READY -> Cr.Green; CStage.TO_CUSTOMER -> Cr.Red }
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.clip(shape).background(if (selected) Cr.Dark else Color.White).border(1.dp, if (selected) Cr.Dark else Cr.Line, shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(windowLabel(o), color = if (selected) Color.White else Cr.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(stageTitle(stage, o.etaMin?.toInt()).substringBefore(" —"), color = if (selected) Color(0xFFB8BDC6) else Cr.Muted, fontSize = 10.sp, maxLines = 1)
        }
    }
}

/**
 * BOSQICH BANNERI. Taom olinmaguncha: «Taom tayyorlanmoqda» → restoran «Tayyor» bosganda «Tayyor — tez taomni olib keling!».
 * «Taomni oldim»dan keyin banner KATTALASHADI: mijozga yo'l, ETA va to'liq manzil shu yerda.
 */
@Composable
fun StageBanner(a: CActiveDto, etaMin: Int?) {
    val stage = stageOf(a)
    val (bg, fg) = when (stage) {
        CStage.COOKING -> Cr.OrangeSoft to Cr.OrangeDark
        CStage.READY -> Cr.Green to Color.White
        CStage.TO_CUSTOMER -> Cr.Dark to Color.White
    }
    val big = stage == CStage.TO_CUSTOMER
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(if (big) 22.dp else 16.dp)).background(bg).padding(if (big) 18.dp else 14.dp)) {
        Text(stageTitle(stage, etaMin), color = fg, fontSize = if (big) 22.sp else 17.sp, fontWeight = FontWeight.ExtraBold)
        Text(stageHint(stage), color = fg.copy(alpha = 0.82f), fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
        if (big) {
            val addr = fullAddress(a)
            if (addr.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text("Manzil", color = Color(0xFFB8BDC6), fontSize = 11.sp)
                Text(addr, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Mijoz bilan aloqa: qo'ng'iroq · Telegram · navigator (taom olingach; mijoz ma'lumoti shundan oldin yopiq). */
@Composable
fun ContactBar(a: CActiveDto, onNavigate: () -> Unit) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionTile("Qo'ng'iroq", R.drawable.ic_phone, a.customerPhone.isNotBlank(), Modifier.weight(1f)) { dialPhone(ctx, a.customerPhone) }
        ActionTile("Telegram", R.drawable.ic_message, telegramLinks(a.customerPhone).isNotEmpty(), Modifier.weight(1f)) { openTelegram(ctx, a.customerPhone) }
        ActionTile("Yo'l", R.drawable.ic_map, a.lat != null && a.lng != null, Modifier.weight(1f), onNavigate)
    }
    if (a.customerPhone.isNotBlank()) Text("${a.customerName.ifBlank { "Mijoz" }} · ${a.customerPhone}", color = Cr.Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
}

@Composable
private fun ActionTile(text: String, icon: Int, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).background(if (enabled) Cr.OrangeSoft else Cr.Surface).clickable(enabled = enabled, onClick = onClick).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LgIcon(icon, if (enabled) Cr.Orange else Cr.Muted, 26.dp)
        Spacer(Modifier.height(4.dp))
        Text(text, color = if (enabled) Cr.OrangeDark else Cr.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

internal fun dialPhone(ctx: Context, phone: String) {
    if (phone.isNotBlank()) runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Telegram ilovasi bo'lmasa (yoki raqam Telegram'da topilmasa) brauzerdagi t.me ochiladi; ikkalasi ham bo'lmasa — jim. */
internal fun openTelegram(ctx: Context, phone: String) {
    for (link in telegramLinks(phone)) {
        val ok = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (ok) return
    }
}
