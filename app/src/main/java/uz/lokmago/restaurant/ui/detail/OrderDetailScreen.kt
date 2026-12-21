package uz.lokmago.restaurant.ui.detail

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.data.repo.AppError
import uz.lokmago.restaurant.data.repo.MenuStore
import uz.lokmago.restaurant.data.repo.OrderRepository
import uz.lokmago.restaurant.domain.DeliveryWho
import uz.lokmago.restaurant.domain.deliveryWho
import uz.lokmago.restaurant.domain.deliveryWhoHint
import uz.lokmago.restaurant.domain.Order
import uz.lokmago.restaurant.domain.OrderStatus
import uz.lokmago.restaurant.realtime.ActionResult
import uz.lokmago.restaurant.realtime.OrderCoordinator
import uz.lokmago.restaurant.ui.components.*
import uz.lokmago.restaurant.ui.theme.Dt
import uz.lokmago.restaurant.ui.theme.Lg
import uz.lokmago.restaurant.util.hhmmDate
import uz.lokmago.restaurant.util.som

data class DetailUi(val order: Order? = null, val loading: Boolean = true, val error: String? = null, val busy: Boolean = false, val notice: String? = null)

@HiltViewModel
class OrderDetailViewModel @Inject constructor(
    saved: SavedStateHandle, private val repo: OrderRepository, private val coordinator: OrderCoordinator, menu: MenuStore,
) : ViewModel() {
    /** Order items carry only dishId; the photo comes from the live menu. */
    val dishes = menu.dishes
    private val id: String = checkNotNull(saved["id"])
    val ui = MutableStateFlow(DetailUi())

    init {
        load()
        // Another phone accepted / status changed → this screen updates in real time.
        viewModelScope.launch { coordinator.changes.collect { if (it.id == id) ui.value = ui.value.copy(order = it) } }
    }

    /** Always reload from the backend — notification payloads are never trusted as the source of truth. */
    fun load() = viewModelScope.launch {
        ui.value = ui.value.copy(loading = true, error = null)
        ui.value = try { DetailUi(order = repo.order(id), loading = false) }
        catch (e: AppError) { DetailUi(loading = false, error = e.message) }
    }

    fun act() {
        val o = ui.value.order ?: return
        viewModelScope.launch {
            ui.value = ui.value.copy(busy = true, notice = null)
            when (val r = coordinator.advance(o)) {
                is ActionResult.Done -> ui.value = ui.value.copy(order = r.order, busy = false)
                ActionResult.AlreadyHandled -> { load().join(); ui.value = ui.value.copy(busy = false, notice = "Buyurtma allaqachon qabul qilingan") }
                is ActionResult.Failed -> ui.value = ui.value.copy(busy = false, notice = r.message)
            }
        }
    }

    /** "Jarayonda" — the delivery is still in progress. Does not change the order's status; it
     *  only tells the backend to postpone the next reminder (TZ §9/§21). */
    /** Faqat qabul qilinmagan buyurtmani rad etish (tasdiqlash oynasidan keyin). */
    fun reject() {
        val o = ui.value.order ?: return
        viewModelScope.launch {
            ui.value = ui.value.copy(busy = true, notice = null)
            when (val r = coordinator.reject(o.id)) {
                is ActionResult.Done -> ui.value = ui.value.copy(order = r.order, busy = false, notice = "Buyurtma rad etildi")
                ActionResult.AlreadyHandled -> { load().join(); ui.value = ui.value.copy(busy = false, notice = "Buyurtma allaqachon qabul qilingan yoki yakunlangan") }
                is ActionResult.Failed -> ui.value = ui.value.copy(busy = false, notice = r.message)
            }
        }
    }
    val silenced = coordinator.silenced
    val attention = coordinator.attention
    fun silence() = coordinator.silence()

    fun stillInProgress() {
        val o = ui.value.order ?: return
        viewModelScope.launch {
            ui.value = ui.value.copy(busy = true, notice = null)
            when (val r = coordinator.reminderAck(o.id, delivered = false)) {
                is ActionResult.Done -> ui.value = ui.value.copy(order = r.order, busy = false, notice = "Qabul qilindi — keyinroq yana eslatamiz")
                ActionResult.AlreadyHandled -> { load().join(); ui.value = ui.value.copy(busy = false, notice = "Buyurtma allaqachon yakunlangan") }
                is ActionResult.Failed -> ui.value = ui.value.copy(busy = false, notice = r.message)
            }
        }
    }
}

@Composable
fun OrderDetailScreen(onBack: () -> Unit, vm: OrderDetailViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val muted by vm.silenced.collectAsStateWithLifecycle()
    // The user is reading this order: the alarm drops to a whisper; leaving without acting lets it rise again (AlertAttention)
    DisposableEffect(Unit) { vm.attention.detailsOpen(true); onDispose { vm.attention.detailsOpen(false) } }
    var confirmReject by remember { mutableStateOf(false) }
    if (confirmReject) AlertDialog(
        onDismissRequest = { confirmReject = false }, containerColor = Lg.Surface,
        title = { Text("Buyurtma rad etilsinmi?", color = Lg.Text) },
        text = { Text("Buyurtma bekor qilinadi va mijozga xabar boradi. Bu amalni qaytarib bo'lmaydi.", color = Lg.Muted) },
        confirmButton = { TextButton({ confirmReject = false; vm.reject() }) { Text("Rad etish", color = Lg.Red, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton({ confirmReject = false }) { Text("Yo'q", color = Lg.Muted) } },
    )
    val dishes by vm.dishes.collectAsStateWithLifecycle()
    var lightbox by remember { mutableStateOf<String?>(null) }
    lightbox?.let { ImageLightbox(it) { lightbox = null } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.clickableNoRipple(onBack)) { LgIcon(R.drawable.ic_arrow_left) }
            Text("Buyurtma #${ui.order?.number ?: ""}", color = Lg.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            ui.order?.let { StatusChip(it.status) }
        }
        val o = ui.order
        when {
            ui.loading -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = Lg.Green)
            o == null -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(ui.error ?: "Buyurtmani yuklab bo'lmadi", color = Lg.Text)
                PrimaryButton("Qayta urinish") { vm.load() }
            }
            else -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(o.createdAtMillis.hhmmDate(), color = Lg.Muted, fontSize = 13.sp)
                    ui.notice?.let { Text(it, color = Lg.Orange, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lg.Orange.copy(alpha = 0.12f)).padding(12.dp)) }

                    o.deliveryWhoHint()?.let { hint ->
                        SectionCard(bg = (if (o.deliveryWho() == DeliveryWho.LOKMAGO) Lg.Blue else Lg.Orange).copy(alpha = 0.10f)) {
                            DeliveryWhoChip(o)
                            Spacer(Modifier.height(6.dp))
                            Text(hint, color = Lg.TextSecondary, fontSize = 13.sp)
                        }
                    }
                    o.cashFromCourier?.let { cash ->
                        SectionCard(bg = Lg.Green.copy(alpha = 0.08f)) {
                            CashFromCourierLine(cash, o.status)
                            Spacer(Modifier.height(6.dp))
                            Text("Mijoz naqd to'laydi: LokmaGo kuryeri taom pulini sizga taomni olayotganda beradi. LokmaGo ulushi balansingizda qarz bo'lib yoziladi.", color = Lg.TextSecondary, fontSize = 13.sp)
                        }
                    }
                    o.courier?.let { c ->
                        SectionCard {
                            Text("LokmaGo kuryeri", color = Lg.TextSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            CourierEtaLine(c)
                            c.phone?.let { p ->
                                Spacer(Modifier.height(10.dp))
                                Row(Modifier.clickableNoRipple { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$p"))) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    LgIcon(R.drawable.ic_phone, Lg.Green); Text("${c.name}: $p", color = Lg.Green, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LgIcon(R.drawable.ic_user, Lg.Muted); Column { Text("Mijoz", color = Lg.TextSecondary, fontSize = 12.sp); Text(o.customerName ?: "—", color = Lg.Text, fontWeight = FontWeight.SemiBold) }
                        }
                        o.customerPhone?.let { p ->
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.clickableNoRipple { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$p"))) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LgIcon(R.drawable.ic_phone, Lg.Green); Text(p, color = Lg.Green, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            KV(R.drawable.ic_card.takeIf { o.payment.name == "CARD" } ?: R.drawable.ic_cash, "To'lov usuli", o.payment.label)
                            KV(R.drawable.ic_delivery, o.fulfillment.label, if (o.deliveryFee > 0) o.deliveryFee.som() else "—")
                        }
                    }

                    Text("Buyurtma tarkibi", color = Lg.Text, fontSize = Dt.fontSection, fontWeight = FontWeight.Bold)
                    SectionCard {
                        o.items.forEachIndexed { i, it ->
                            if (i > 0) HorizontalDivider(color = Lg.Line, modifier = Modifier.padding(vertical = 10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                val img = it.imageUrl ?: dishes.firstOrNull { d -> d.id == it.dishId }?.imageUrl
                                DishThumb(img, 56.dp, onClick = img?.let { u -> { lightbox = u } })
                                Column(Modifier.weight(1f)) { Text(it.name, color = Lg.Text, fontWeight = FontWeight.SemiBold); Text("× ${it.quantity}", color = Lg.TextSecondary, fontSize = 12.sp) }
                                Text(it.lineTotal.som(), color = Lg.Text, fontSize = 14.sp)
                            }
                        }
                        HorizontalDivider(color = Lg.Line, modifier = Modifier.padding(vertical = 12.dp))
                        Sum("Taomlar summasi", o.subtotal.som()); Sum("Yetkazib berish", o.deliveryFee.som())
                        Spacer(Modifier.height(6.dp)); Sum("Jami", o.total.som(), big = true)
                    }

                    if (!o.address.isNullOrBlank()) SectionCard {
                        Text("Mijoz manzili", color = Lg.TextSecondary, fontSize = 12.sp)
                        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { LgIcon(R.drawable.ic_pin, Lg.Green); Text(o.address, color = Lg.Text) }
                        OutlinedButtonLike("Xaritada ko'rish") {
                            val q = if (o.lat != null && o.lng != null) "geo:${o.lat},${o.lng}?q=${o.lat},${o.lng}" else "geo:0,0?q=${Uri.encode(o.address)}"
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(q))) }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                o.nextAction()?.let { a ->
                    Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // A pending order may still be ringing: the mute button is right here too (not only on the alert screen)
                        if (o.status == OrderStatus.NEW && !muted) Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Lg.Red.copy(alpha = 0.14f)).clickableNoRipple { vm.silence() }.padding(14.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                        ) { LgIcon(R.drawable.ic_volume_off, Lg.Red, 22.dp); Spacer(Modifier.width(8.dp)); Text("Ovozni o'chirish", color = Lg.Red, fontWeight = FontWeight.Bold) }
                        if (o.status == OrderStatus.DELIVERING) {
                            // Reminder-driven secondary action — order stays open, just tells the backend
                            // "hali yetkazilmoqda" so the next automatic reminder is postponed (TZ §9/§21).
                            OutlinedActionButton("🟡 Jarayonda", enabled = !ui.busy) { vm.stillInProgress() }
                        }
                        PrimaryButton(a.label, icon = if (o.status == OrderStatus.ACCEPTED) R.drawable.ic_chef_hat else R.drawable.ic_check_circle, loading = ui.busy,
                            color = if (o.status == OrderStatus.ACCEPTED) Lg.Orange else Lg.Green) { vm.act() }
                        // Not accepted yet → it can be rejected from inside (with a confirmation)
                        if (o.status == OrderStatus.NEW) Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.5.dp, Lg.Red, RoundedCornerShape(14.dp))
                                .let { if (!ui.busy) it.clickableNoRipple { confirmReject = true } else it }.padding(14.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                        ) { LgIcon(R.drawable.ic_close, Lg.Red, 20.dp); Spacer(Modifier.width(8.dp)); Text("Buyurtmani rad etish", color = Lg.Red, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

@Composable private fun KV(icon: Int, k: String, v: String) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LgIcon(icon, Lg.Muted); Column { Text(k, color = Lg.TextSecondary, fontSize = 12.sp); Text(v, color = Lg.Text, fontWeight = FontWeight.SemiBold) }
    }

@Composable private fun Sum(k: String, v: String, big: Boolean = false) =
    Row(Modifier.fillMaxWidth()) {
        Text(k, color = if (big) Lg.Text else Lg.Muted, fontSize = if (big) 17.sp else 13.sp, fontWeight = if (big) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
        Text(v, color = Lg.Text, fontSize = if (big) 20.sp else 13.sp, fontWeight = if (big) FontWeight.ExtraBold else FontWeight.Normal)
    }

@Composable private fun OutlinedActionButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lg.Orange.copy(alpha = if (enabled) 0.12f else 0.06f))
        .let { if (enabled) it.clickableNoRipple(onClick) else it }.padding(14.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = if (enabled) Lg.Orange else Lg.Muted, fontWeight = FontWeight.SemiBold)
    }

@Composable private fun OutlinedButtonLike(text: String, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lg.Green.copy(alpha = 0.10f)).clickableNoRipple(onClick).padding(12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        LgIcon(R.drawable.ic_map, Lg.Green, 18.dp); Spacer(Modifier.width(8.dp)); Text(text, color = Lg.Green, fontWeight = FontWeight.SemiBold)
    }
