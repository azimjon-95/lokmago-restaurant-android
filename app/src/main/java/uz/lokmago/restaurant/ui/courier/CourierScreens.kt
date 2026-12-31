package uz.lokmago.restaurant.ui.courier

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.courier.*
import uz.lokmago.restaurant.ui.components.LgIcon
import uz.lokmago.restaurant.util.som

private fun km(m: Int?) = when { m == null -> ""; m < 950 -> "${(m / 10) * 10} m"; else -> String.format(java.util.Locale.US, "%.1f km", m / 1000.0) }
private fun minutes(n: Int) = if (n >= 60) "${n / 60} soat ${n % 60} daq" else "$n daq"
private fun initials(name: String) = name.trim().split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "K" }

/** Kuryer tomonining ildizi (yorug' dizayn): Bosh sahifa · Buyurtmalar · Daromad · Profil + yangi buyurtma modali. */
@Composable
fun CourierRoot(vm: CourierViewModel = hiltViewModel()) {
    LightSystemBars()
    var tab by rememberSaveable { mutableStateOf(0) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val skipped: SnapshotStateList<String> = remember { mutableStateListOf() }        // «Rad etish» — faqat shu telefonda ko'rsatmaslik (boshqa kuryerlarga ta'sir qilmaydi)
    val ring by vm.ring.collectAsStateWithLifecycle()
    val liveLoc by CourierLiveState.loc.collectAsStateWithLifecycle()
    val pushed by vm.queue.collectAsStateWithLifecycle()                                   // takliflar navbati (push darhol + server har 5 s)
    LaunchedEffect(tab) { if (tab == 1) vm.loadHistory(); if (tab == 2) { vm.loadStats(); vm.loadHistory() } }
    LaunchedEffect(Unit) { vm.loadStats() }
    // Ruxsatlar FAQAT BIR MARTA (birinchi kirishda) o'zi so'raladi; keyin hech qachon majburlanmaydi — yetishmasa Bosh sahifada kichik eslatma
    val ctx = LocalContext.current
    var missing by remember { mutableIntStateOf(CourierPerms.missing(ctx)) }
    var gate by rememberSaveable { mutableStateOf(!vm.permFlowDone && CourierPerms.missing(ctx) > 0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { missing = CourierPerms.missing(ctx) }
    if (gate) { CourierPermissionGate(onClose = { gate = false; vm.markPermFlowDone(); missing = CourierPerms.missing(ctx) }); return }

    Box(Modifier.fillMaxSize().background(Cr.Surface)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (ui.offline) OfflineBanner(hasOrders = ui.actives.isNotEmpty())
            Box(Modifier.weight(1f)) {
              androidx.compose.runtime.CompositionLocalProvider(LocalShowEarnings provides !ui.earningsHidden, LocalShowCollect provides !ui.collectHidden) {
                when (tab) { 0 -> HomeTab(vm, ui, onOpenEarnings = { tab = 2 }, missingPerms = missing, onPerms = { gate = true }, onAccepted = { tab = 1 }); 1 -> OrdersTab(vm, ui); 2 -> EarningsTab(ui); else -> ProfileTab(vm, ui) }
              }
            }
            BottomBar(tab, ui.offers.size + ui.actives.size) { tab = it }
        }
        // NAVBAT: bir vaqtda bir nechta taklif kelsa — birinchisi oynada, qolganlari «yana N ta»; qabul/rad etilgach keyingisi chiqadi
        val queue = pushed.filter { it.id !in skipped }
        val offer = queue.firstOrNull()
        if (ui.onShift && ui.hasRoom && offer != null) {
            OfferModal(offer, ui.busy, waiting = queue.size - 1, error = ui.offerError?.takeIf { it.first == offer.id }?.second,
                me = liveLoc ?: ui.myLoc, ring = ring, onMute = vm::muteRing,
                onAccept = { vm.accept(offer.id) { tab = 1 } }, onReject = { skipped += offer.id; vm.reject(offer.id) })
        }
    }
}

/** Internet yo'q/zaif: kuryer nima bo'layotganini va buyurtmalar yo'qolmasligini biladi. Ulanish tiklanishi bilan o'zi yo'qoladi. */
@Composable
private fun OfflineBanner(hasOrders: Boolean) {
    Column(Modifier.fillMaxWidth().background(Cr.Dark).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("Internet yo'q yoki zaif", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        Text(if (hasOrders) "Oxirgi ma'lumot ko'rsatilmoqda. Ulanish tiklanishi bilan yangilanadi; «Taomni oldim»/«Topshirdim» internet bilan ishlaydi."
             else "Yangi buyurtmalar ulanish tiklanishi bilan o'zi keladi — ilovani yopmang.", color = Color(0xFFB8BDC6), fontSize = 12.sp)
    }
}

@Composable
private fun BottomBar(selected: Int, badge: Int, onSelect: (Int) -> Unit) {
    val items = listOf(Triple(R.drawable.ic_home, "Bosh sahifa", 0), Triple(R.drawable.ic_orders, "Buyurtmalar", badge), Triple(R.drawable.ic_report, "Daromad", 0), Triple(R.drawable.ic_profile, "Profil", 0))
    Row(Modifier.fillMaxWidth().background(Color.White).border(1.dp, Cr.Line).navigationBarsPadding().padding(vertical = 8.dp)) {
        items.forEachIndexed { i, (icon, label, count) ->
            val on = i == selected
            Column(Modifier.weight(1f).clickable { onSelect(i) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    LgIcon(icon, if (on) Cr.Orange else Cr.Muted, 26.dp)
                    if (count > 0) Text("$count", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp).clip(CircleShape).background(Cr.Red).padding(horizontal = 5.dp, vertical = 1.dp))
                }
                Text(label, color = if (on) Cr.Orange else Cr.Muted, fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

/**
 * Yangi buyurtma — telefon qo'ng'irog'iga o'xshash to'liq ekran oyna. Kuryer «Qabul qilish» yoki «Rad etish» ni bosmaguncha turadi
 * (avval 30 s dan keyin o'zi yopilib, ovoz esa davom etardi). Boshqa kuryer olsa — o'zi yo'qoladi. Xato bo'lsa — shu oynada yoziladi.
 */
@Composable
private fun OfferModal(o: COfferDto, busy: Boolean, waiting: Int, error: String?, me: CLoc?, ring: RingUi, onMute: () -> Unit, onAccept: () -> Unit, onReject: () -> Unit) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)) {
        OfferPanel(o, busy, waiting = waiting, error = error, me = me, ring = ring, onMute = onMute, onAccept = onAccept, onReject = onReject)
    }
}

/**
 * Taklif ekrani (ilova ichidagi oyna ham, ilovadan tashqaridagi qo'ng'iroq oynasi ham shuni ishlatadi).
 * [waiting] — navbatda yana nechta taklif bor; [error] — oxirgi «Qabul qilish» nima uchun o'tmagani (serverning o'z matni).
 */
@Composable
internal fun OfferPanel(o: COfferDto, busy: Boolean, waiting: Int, error: String?, me: CLoc?, ring: RingUi, onMute: () -> Unit, onAccept: () -> Unit, onReject: () -> Unit) {
    run {
        Column(Modifier.fillMaxSize().background(Cr.Dark).statusBarsPadding().navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(4.dp))
            Text("Yangi buyurtma!", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            if (waiting > 0) Text("Yana $waiting ta buyurtma kutmoqda", color = Color(0xFFFFB27A), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White).padding(18.dp)) {
                if (o.isStub) {
                    // Push keldi, to'liq ma'lumot yo'lda (odatda 1–2 soniya; zaif internetda ko'proq). Push matni restoran nomi o'rniga qo'yilmaydi
                    Text("Manzil va xarita yuklanmoqda…", color = Cr.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Cr.Orange, trackColor = Cr.OrangeSoft)
                } else {
                    Text(o.restaurantName.ifBlank { "Restoran" }, color = Cr.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(12.dp))
                    val rest = if (o.restaurantLat != null && o.restaurantLng != null) CLoc(o.restaurantLat, o.restaurantLng) else null
                    val cust = if (o.dropLat != null && o.dropLng != null) CLoc(o.dropLat, o.dropLng) else null
                    if (rest != null || cust != null) {
                        CourierMap(nearbyMe(me, rest ?: cust), rest, cust, emptyList(), toRestaurant = true, height = 190.dp, showAll = true)
                        Spacer(Modifier.height(14.dp))
                    }
                    PlaceBlock(Cr.Green, "Olish — restoran", o.restaurantAddress.ifBlank { o.restaurantName }, "", o.restaurantLat, o.restaurantLng, trailing = km(o.distanceM))
                    Spacer(Modifier.height(14.dp))
                    DropBlock("Yetkazish — mijoz manzili", o.dropAddress, o.addressLabel, o.dropLat, o.dropLng, note = "Ism va telefon taomni olgandan keyin ochiladi")
                }
                if (o.itemsSummary.isNotBlank()) { Spacer(Modifier.height(10.dp)); Text(o.itemsSummary, color = Cr.Muted, fontSize = 13.sp) }
                // Ma'lumot yuklanmaguncha pul qatori yo'q: to'langan buyurtmada ham «naqd olinadi» deb noto'g'ri yozilardi
                if (!o.isStub) Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(14.dp)).background(Cr.OrangeSoft).padding(14.dp)) {
                    // 0 so'm — admin haqni yashirgan (kunlik/oylik haq): «daromadingiz 0» yozilmaydi
                    if (LocalShowEarnings.current && (o.deliveryFee > 0 || o.freeDelivery)) {
                        Text("Sizning daromadingiz", color = Cr.Muted, fontSize = 12.sp)
                        Text(o.deliveryFee.som(), color = Cr.Orange, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        if (o.freeDelivery) Text("Mijozga yetkazish tekin (LokmaGo to'laydi)", color = Cr.Muted, fontSize = 12.sp)
                    }
                    restaurantCashLine(o.payRestaurantSom, given = false)?.let { Text(it, color = Cr.Green, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    Text(collectLine(o.isPaid, o.collectAmount, LocalShowCollect.current), color = Cr.Text, fontSize = 13.sp)
                }
            }
            }
            Spacer(Modifier.height(12.dp))
            if (error != null) Text(error, color = Color(0xFFFFB4A8), fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
            if (ring.ringing) { MuteButton(ring.muteUntil, onMute); Spacer(Modifier.height(12.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF2A2F37)).clickable(onClick = onReject), contentAlignment = Alignment.Center) {
                    Text("Rad etish", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.weight(1.4f)) { CrButton("Qabul qilish", loading = busy, onClick = onAccept) }
            }
        }
    }
}

/** Ovozni 10 soniyaga o'chirish: 10 dan 1 gacha sanaydi, keyin ovoz yana kuchayadi. Tebranish qoladi, taklif kutib turadi. */
@Composable
private fun MuteButton(muteUntil: Long, onMute: () -> Unit) {
    var left by remember(muteUntil) { mutableIntStateOf(RingLevel.muteSecondsLeft(muteUntil, android.os.SystemClock.elapsedRealtime())) }
    LaunchedEffect(muteUntil) {
        while (left > 0) { kotlinx.coroutines.delay(100); left = RingLevel.muteSecondsLeft(muteUntil, android.os.SystemClock.elapsedRealtime()) }
    }
    val muted = left > 0
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF2A2F37)).clickable(enabled = !muted, onClick = onMute).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        LgIcon(if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume, Color(0xFFFFB27A), 22.dp)
        Spacer(Modifier.width(10.dp))
        if (muted) {
            Text("Ovoz qaytadi:", color = Color(0xFFB8BDC6), fontSize = 15.sp)
            Spacer(Modifier.width(8.dp))
            Text("$left", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        } else Text("Ovozni 10 soniyaga o'chirish", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun HomeTab(vm: CourierViewModel, ui: CourierUi, onOpenEarnings: () -> Unit, missingPerms: Int = 0, onPerms: () -> Unit = {}, onAccepted: () -> Unit = {}) {
    val me by vm.me.collectAsStateWithLifecycle()
    val accuracy by CourierLiveState.accuracyM.collectAsStateWithLifecycle()
    val linked by CourierLiveState.connected.collectAsStateWithLifecycle()
    var denied by remember { mutableStateOf(false) }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        denied = r[Manifest.permission.ACCESS_FINE_LOCATION] != true && r[Manifest.permission.ACCESS_COARSE_LOCATION] != true
        vm.startShift()
    }
    val ctx = LocalContext.current
    // Joylashuv bor — darhol; yo'q bo'lsa bir marta so'raladi; rad etsa ham smena OCHILADI (takliflar keladi), faqat ogohlantirish
    fun begin() = if (CourierLocationService.hasLocation(ctx)) vm.startShift()
        else perms.launch(buildList { add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION); if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }.toTypedArray())
    ui.message?.let { msg -> LaunchedEffect(msg) { kotlinx.coroutines.delay(4000); vm.clearMessage() } }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Assalomu alaykum,", color = Cr.Muted, fontSize = 13.sp)
                    Text("${me?.name ?: "Kuryer"}!", color = Cr.Text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
                Box(Modifier.size(44.dp).clip(CircleShape).background(Cr.OrangeSoft), contentAlignment = Alignment.Center) { Text(initials(me?.name.orEmpty()), color = Cr.Orange, fontWeight = FontWeight.ExtraBold) }
            }
        }
        if (missingPerms > 0) item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Cr.OrangeSoft).clickable(onClick = onPerms).padding(14.dp)) {
                Text("Ruxsatlar to'liq emas ($missingPerms ta)", color = Cr.OrangeDark, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text("Telefon bloklangan paytda buyurtma baland ovoz bilan kelmasligi mumkin. Bosing — sozlaymiz.", color = Cr.Muted, fontSize = 12.sp)
            }
        }
        ui.message?.let { m -> item { Text(m, color = Cr.OrangeDark, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Cr.OrangeSoft).padding(12.dp)) } }
        // Onlayn / Oflayn = smena (har kuni «Ishni boshladim / yakunladim»)
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (ui.onShift) Cr.GreenSoft else Color.White).border(1.dp, if (ui.onShift) Cr.Green.copy(alpha = 0.4f) else Cr.Line, RoundedCornerShape(20.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(if (ui.onShift) Cr.Green else Cr.Muted))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (ui.onShift) "Onlayn" else "Oflayn", color = Cr.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (ui.onShift) "Buyurtmalar qabul qilinmoqda" else "Smena yopiq. Yoqing — buyurtma olasiz", color = Cr.Muted, fontSize = 12.sp)
                }
                Switch(ui.onShift, { on -> if (on) begin() else if (ui.actives.isEmpty()) vm.endShift() },
                    enabled = !ui.busy && !(ui.onShift && ui.actives.isNotEmpty()),
                    colors = SwitchDefaults.colors(checkedTrackColor = Cr.Green, checkedThumbColor = Color.White, uncheckedTrackColor = Color(0xFFD1D5DB), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent))
            }
            if (ui.onShift && ui.actives.isNotEmpty()) Text("Smenani yakunlash uchun avval buyurtmalarni topshiring", color = Cr.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp, top = 6.dp))
            if (denied) Text("Joylashuv ruxsatisiz smena boshlab bo'lmaydi: buyurtma sizga yaqinlik bo'yicha beriladi. Sozlamalar → Ilovalar → Joylashuv → «Ilova ishlatilayotganda».", color = Cr.Red, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp, top = 6.dp))
        }
        if (ui.districts.isNotEmpty()) item { DistrictsCard(ui.districts, ui.workDistricts, ui.busy, onSave = vm::saveDistricts) }
        item {
            CrCard(Modifier.clickable(onClick = onOpenEarnings)) {
                Text(if (LocalShowEarnings.current) "Bugungi daromad" else "Bugungi ish", color = Cr.Muted, fontSize = 13.sp)
                if (LocalShowEarnings.current) Text((ui.stats?.today?.deliveryFees ?: 0L).som(), color = Cr.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                else Text("${ui.stats?.today?.deliveries ?: 0} ta yetkazish", color = Cr.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Text("${ui.stats?.today?.deliveries ?: 0} ta yetkazish • ${km(((ui.stats?.today?.distanceKm ?: 0.0) * 1000).toInt())}", color = Cr.Muted, fontSize = 12.sp)
            }
        }
        item {
            CrCard {
                val q = accuracy
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (!ui.onShift) "GPS: smena yopiq" else if (q == null) "GPS aniqligi: aniqlanmoqda…" else "GPS aniqligi: ±$q m", color = Cr.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (!ui.onShift || q == null) "Joylashuv smena davomida har 5 soniyada yuboriladi" else if (q <= 15) "Joylashuv aniq" else if (q <= 50) "Joylashuv yaxshi" else "Joylashuv past aniqlikda — ochiq joyga chiqing", color = if (q != null && q > 50) Cr.Red else Cr.Green, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (!ui.onShift) Cr.Muted else if (linked == false) Cr.Red else Cr.Green))
                    Spacer(Modifier.width(8.dp))
                    Text("Ulanish: ${if (!ui.onShift) "—" else if (linked == false) "Uzilgan (qayta uriniladi)" else "Barqaror"}", color = Cr.Muted, fontSize = 12.sp)
                }
            }
        }
        if (ui.actives.isNotEmpty()) {
            item { BoardSummary(ui.actives.size, ui.maxActive, ui.totalEarningSom, ui.totalCollectSom) }
            item(key = "board") { ActiveBoard(ui.activeList, ui.routes, ui.myLoc, ui.busy, onPickup = { vm.pickup(orderKey(it)) }, onDeliver = { vm.deliver(orderKey(it)) }, onRelease = { vm.release(orderKey(it)) }) }
        }
        if (ui.onShift && ui.hasRoom) {
            item { Text(if (ui.actives.isEmpty()) "Yaqin atrofdagi buyurtmalar" else "Yana buyurtma olish mumkin (${ui.maxActive - ui.actives.size} ta joy)", color = Cr.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            if (ui.freeOffers.isEmpty()) item { Empty("Hozircha buyurtma yo'q", "Restoran qabul qilgan buyurtma shu yerda chiqadi — bildirishnoma va ovoz bilan xabar beramiz") }
            // Bir kalit ikki marta bo'lsa LazyColumn ILOVANI YIQITADI: qabul qilingan buyurtma faollarda va eski takliflar ro'yxatida bir onda bo'lishi mumkin
            items(ui.freeOffers, key = { "o-" + it.id }) { o -> OfferCard(o, ui.busy) { vm.accept(o.id, onAccepted) } }
        } else if (!ui.onShift) item { Empty("Ish boshlang", "«Onlayn»ni yoqing — yaqin atrofdagi buyurtmalar shu yerda chiqadi") }
    }
}

@Composable private fun Empty(title: String, hint: String) = Column(Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    LgIcon(R.drawable.ic_delivery, Cr.Muted, 40.dp); Spacer(Modifier.height(8.dp))
    Text(title, color = Cr.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold); Text(hint, color = Cr.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
}

@Composable
private fun OfferCard(o: COfferDto, busy: Boolean, onAccept: () -> Unit) = CrCard {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(o.restaurantName.ifBlank { "Restoran" }, color = Cr.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold); if (o.restaurantAddress.isNotBlank()) Text(o.restaurantAddress, color = Cr.Muted, fontSize = 12.sp) }
        o.distanceM?.let { Text(km(it), color = Cr.Orange, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold) }
    }
    Spacer(Modifier.height(8.dp))
    if (o.restaurantLat != null && o.restaurantLng != null) PlaceBlock(Cr.Green, "Olish — restoran", o.restaurantAddress.ifBlank { o.restaurantName.ifBlank { "Restoran" } }, "", o.restaurantLat, o.restaurantLng)
    Spacer(Modifier.height(8.dp))
    DropBlock("Yetkazish — mijoz manzili", o.dropAddress, o.addressLabel, o.dropLat, o.dropLng)
    if (o.itemsSummary.isNotBlank()) Text(o.itemsSummary, color = Cr.Muted, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    if (LocalShowEarnings.current) Text("Daromad: ${o.deliveryFee.som()}" + if (o.freeDelivery) " • mijozga tekin" else "", color = Cr.Orange, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    Text(if (o.isPaid) "To'langan" else collectLine(false, o.collectAmount, LocalShowCollect.current), color = Cr.Muted, fontSize = 12.sp)
    Spacer(Modifier.height(12.dp))
    CrButton("Qabul qilish", loading = busy, onClick = onAccept)
}

/** «Ish tumanlari»: kuryer qaysi tumanlarda ishlashini o'zi tanlaydi (masalan bugun Chust tumanida). Tanlanmasa buyurtma ko'rinmaydi. */
@Composable
private fun DistrictsCard(all: List<CDistrictDto>, selected: List<String>, busy: Boolean, onSave: (List<String>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    CrCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ish tumanlari", color = Cr.Muted, fontSize = 12.sp)
                Text(
                    if (selected.isEmpty()) "Tanlanmagan — buyurtma ko'rmaysiz" else all.filter { it.id in selected }.joinToString(", ") { it.uz.removeSuffix(" tumani") },
                    color = if (selected.isEmpty()) Cr.Red else Cr.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Text("O'zgartirish", color = Cr.Orange, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { open = true }.padding(8.dp))
        }
    }
    if (open) {
        var pick by remember(selected) { mutableStateOf(selected.toSet()) }
        AlertDialog(
            onDismissRequest = { open = false }, containerColor = Color.White,
            title = { Text("Ish tumanlari", color = Cr.Text) },
            text = {
                LazyColumn {
                    items(all.distinctBy { it.id }, key = { it.id }) { d ->
                        Row(Modifier.fillMaxWidth().clickable { pick = if (d.id in pick) pick - d.id else pick + d.id }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(d.id in pick, { checked -> pick = if (checked) pick + d.id else pick - d.id }, colors = CheckboxDefaults.colors(checkedColor = Cr.Orange, uncheckedColor = Cr.Muted))
                            Text(d.uz, fontSize = 15.sp, color = Cr.Text)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onSave(all.map { it.id }.filter { it in pick }); open = false }, enabled = !busy) { Text("Saqlash", color = Cr.Orange, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Bekor", color = Cr.Muted) } },
        )
    }
}

@Composable
private fun OrdersTab(vm: CourierViewModel, ui: CourierUi) {
    var seg by rememberSaveable { mutableStateOf(0) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Buyurtmalar", color = Cr.Text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold) }
        item { CrSegment(listOf("Faol (${ui.actives.size})", "Tarix"), seg) { seg = it } }
        if (seg == 0) {
            if (ui.actives.isEmpty()) item { Empty("Faol buyurtma yo'q", "Qabul qilgan buyurtmangiz shu yerda ko'rinadi") }
            item(key = "board") { ActiveBoard(ui.activeList, ui.routes, ui.myLoc, ui.busy, onPickup = { vm.pickup(orderKey(it)) }, onDeliver = { vm.deliver(orderKey(it)) }, onRelease = { vm.release(orderKey(it)) }) }
        } else {
            if (ui.history.isEmpty()) item { Empty("Hali yetkazish yo'q", "Topshirgan buyurtmalaringiz shu yerda ko'rinadi") }
            items(ui.history.distinctBy { it.id }, key = { it.id }) { h ->
                CrCard {
                    Row { Text("#${h.orderCode} • ${h.restaurantName}", color = Cr.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f)); if (LocalShowEarnings.current) Text(h.deliveryFee.som(), color = Cr.Orange, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp) }
                    Text(listOf(h.addressLabel, h.minutes?.let { "$it daq" }, h.deliveredAt?.take(16)?.replace('T', ' ')).filterNotNull().filter { it.isNotBlank() }.joinToString(" • "), color = Cr.Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun EarningsTab(ui: CourierUi) {
    var seg by rememberSaveable { mutableStateOf(0) }
    val s = ui.stats
    val p = when (seg) { 0 -> s?.today; 1 -> s?.week; else -> s?.month }
    val showEarn = LocalShowEarnings.current
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Daromad", color = Cr.Text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold) }
        item { CrSegment(listOf("Bugun", "Hafta", "Oy"), seg) { seg = it } }
        if (showEarn) item {
            CrCard(bg = Cr.OrangeSoft, border = false) {
                Text(listOf("Bugungi daromad", "7 kunlik daromad", "30 kunlik daromad")[seg], color = Cr.Muted, fontSize = 13.sp)
                Text((p?.deliveryFees ?: 0L).som(), color = Cr.Orange, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        item {
            val n = p?.deliveries ?: 0
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("Bajarilgan", "$n ta", Modifier.weight(1f)); if (LocalShowEarnings.current) Tile("O'rtacha", if (n > 0) ((p?.deliveryFees ?: 0L) / n).som() else "—", Modifier.weight(1f)); Tile("Yo'l", "${p?.distanceKm ?: 0.0} km", Modifier.weight(1f))
            }
            Text("Ish vaqti: ${minutes(p?.workedMinutes ?: 0)} • ${p?.shifts ?: 0} smena", color = Cr.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
        }
        // Tanlangan davr (Bugun / Hafta / Oy): nechta yetkazildi, yetkazish puli, naqd va karta ALOHIDA (taom puli kirmaydi)
        item {
            val pt = ui.periods?.let { when (seg) { 0 -> it.today; 1 -> it.week; else -> it.month } }
            CrCard {
                Text("Yetkazib berish hisoboti", color = Cr.Muted, fontSize = 12.sp)
                Text("${pt?.deliveries ?: 0} ta buyurtma" + if ((pt?.freeCount ?: 0) > 0) " • ${pt?.freeCount} ta tekin" else "", color = Cr.Text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                if (showEarn) {
                    Text((pt?.deliveryFeeSom ?: 0L).som(), color = Cr.Orange, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Tile("Naqd (${pt?.cashCount ?: 0})", (pt?.cashSom ?: 0L).som(), Modifier.weight(1f))
                        Tile("Karta (${pt?.cardCount ?: 0})", (pt?.cardSom ?: 0L).som(), Modifier.weight(1f))
                    }
                }
            }
        }
        // KUNLAR: har kuni nechta buyurtma yetkazilgani va YETKAZISH pullari (taom puli emas), naqd / karta bo'yicha
        item { Text("Kunlar bo'yicha", color = Cr.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        if (ui.days.isEmpty()) item { Text("Yuklanmoqda…", color = Cr.Muted, fontSize = 13.sp) }
        items(ui.days, key = { "d-" + it.date }) { d -> DayCard(d, showEarn) }
        item { Text("To'lovlar tarixi", color = Cr.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        if (ui.history.isEmpty()) item { Text("Hali yetkazish yo'q", color = Cr.Muted, fontSize = 13.sp) }
        items(ui.history.distinctBy { it.id }.take(20), key = { "p-" + it.id }) { h ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.dp, Cr.Line, RoundedCornerShape(14.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(h.deliveredAt?.take(16)?.replace('T', ' ').orEmpty(), color = Cr.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text("#${h.orderCode}", color = Cr.Muted, fontSize = 11.sp) }
                if (LocalShowEarnings.current) Text(h.deliveryFee.som(), color = Cr.Text, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }
        }
    }
}

/** Bir kunlik hisobot kartasi: sana, buyurtmalar soni; (admin ruxsat bergan bo'lsa) yetkazish puli va naqd / karta. */
@Composable
private fun DayCard(d: CDay, showMoney: Boolean) {
    val today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Tashkent")).toString()
    val title = when (d.date) { today -> "Bugun"; java.time.LocalDate.parse(today).minusDays(1).toString() -> "Kecha"; else -> d.date.takeLast(5).replace('-', '.') }
    CrCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Cr.Text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text("${d.deliveries} ta buyurtma" + if (d.freeCount > 0) " • ${d.freeCount} ta tekin" else "", color = Cr.Muted, fontSize = 12.sp)
            }
            if (showMoney) Text(d.deliveryFeeSom.som(), color = Cr.Orange, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }
        if (showMoney && d.deliveries > 0) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("Naqd (${d.cashCount})", d.cashSom.som(), Modifier.weight(1f))
                Tile("Karta (${d.cardCount})", d.cardSom.som(), Modifier.weight(1f))
            }
        }
    }
}

@Composable private fun Tile(title: String, value: String, modifier: Modifier) = Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Cr.Line, RoundedCornerShape(16.dp)).padding(12.dp)) {
    Text(title, color = Cr.Muted, fontSize = 11.sp); Text(value, color = Cr.Text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
}

@Composable
private fun ProfileTab(vm: CourierViewModel, ui: CourierUi) {
    val me by vm.me.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Profil", color = Cr.Text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold) }
        item {
            CrCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(Cr.OrangeSoft), contentAlignment = Alignment.Center) { Text(initials(me?.name.orEmpty()), color = Cr.Orange, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
                    Spacer(Modifier.width(14.dp))
                    Column { Text(me?.name.orEmpty(), color = Cr.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold); Text("Kuryer • ${me?.login.orEmpty()}", color = Cr.Muted, fontSize = 13.sp) }
                }
            }
        }
        ui.message?.let { m -> item { Text(m, color = Cr.OrangeDark, fontSize = 13.sp) } }
        item { CrButton("Sinov xabarini yuborish", filled = false, loading = ui.busy) { vm.testPush() } }
        item { Text("Test bosgach ilovani yoping va telefonni bloklang — «Push ishlayapti ✓» kelishi kerak.", color = Cr.Muted, fontSize = 11.sp) }
        item { CrButton(if (ui.onShift) "Chiqishdan oldin ishni yakunlang" else "Restoran / Kuryer tanlash", filled = false, enabled = !ui.onShift) { vm.switchSide() } }
        item { CrButton("Chiqish", filled = false, danger = true, enabled = !ui.onShift) { vm.logout() } }
        ui.lastCrash?.let { text -> item { CrashCard(text) } }
    }
}

/** Oxirgi nosozlik: matnni nusxalab dasturchiga yuborish mumkin (serverga ham avtomatik yuboriladi). */
@Composable
private fun CrashCard(text: String) {
    val ctx = LocalContext.current
    CrCard {
        Text("Oxirgi nosozlik (dasturchi uchun)", color = Cr.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(text.lineSequence().take(14).joinToString("\n"), color = Cr.Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        CrButton("Nusxa olish", filled = false) {
            runCatching {
                ctx.getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("LGO nosozlik", text))
            }
        }
    }
}

/** Kuryer kirishi: FAQAT login va parol (telefon raqamni SMS bilan tasdiqlash YO'Q). Akkauntni administrator yaratadi. */
@Composable
fun CourierLoginScreen(lastLogin: String, onSwitchSide: () -> Unit, vm: CourierViewModel = hiltViewModel()) {
    LightSystemBars()
    var login by rememberSaveable { mutableStateOf(lastLogin) }
    var password by rememberSaveable { mutableStateOf(vm.savedPassword) }
    var showPass by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cr.Orange, unfocusedBorderColor = Cr.Line, focusedLabelColor = Cr.Orange, cursorColor = Cr.Orange, focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, focusedTextColor = Cr.Text, unfocusedTextColor = Cr.Text)
    Column(Modifier.fillMaxSize().background(Color.White).statusBarsPadding().navigationBarsPadding().imePadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.logo_lgo), "LGO Business", Modifier.size(88.dp).clip(RoundedCornerShape(22.dp)))
        Spacer(Modifier.height(14.dp))
        Text("Kirish", color = Cr.Text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("Kuryer akkauntingiz login va parolini kiriting", color = Cr.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
        val endReason by vm.endReason.collectAsStateWithLifecycle()
        endReason?.let { Text(it, color = Cr.Orange, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp)) }
        Spacer(Modifier.height(26.dp))
        OutlinedTextField(login, { login = it; error = null }, Modifier.fillMaxWidth(), label = { Text("Login") }, singleLine = true, shape = RoundedCornerShape(16.dp), colors = colors)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(password, { password = it; error = null }, Modifier.fillMaxWidth(), label = { Text("Parol") }, singleLine = true,
            visualTransformation = if (showPass) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { uz.lokmago.restaurant.ui.components.PasswordEye(showPass, Cr.Muted) { showPass = !showPass } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = RoundedCornerShape(16.dp), colors = colors)
        error?.let { Text(it, color = Cr.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
        Spacer(Modifier.height(20.dp))
        CrButton("Davom etish", loading = loading) { loading = true; vm.login(login, password) { e -> loading = false; error = e } }
        Text("Restoran boshqaruviga o'tish", color = Cr.Orange, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onSwitchSide).padding(16.dp))
    }
}
