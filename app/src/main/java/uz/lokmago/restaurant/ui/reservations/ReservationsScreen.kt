package uz.lokmago.restaurant.ui.reservations

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.alert.ReservationAlerts
import uz.lokmago.restaurant.data.remote.dto.ReservationDto
import uz.lokmago.restaurant.data.repo.AppError
import uz.lokmago.restaurant.data.repo.ReservationRepository
import uz.lokmago.restaurant.ui.components.*
import uz.lokmago.restaurant.ui.theme.Dt
import uz.lokmago.restaurant.ui.theme.Lg

data class ReservationsUi(
    val items: List<ReservationDto> = emptyList(), val loading: Boolean = true, val error: String? = null,
    val busyId: String? = null, val message: String? = null,
)

@HiltViewModel
class ReservationsViewModel @Inject constructor(private val repo: ReservationRepository, private val alerts: ReservationAlerts) : ViewModel() {
    val ui = MutableStateFlow(ReservationsUi())
    init {
        load()
        // yangi bron keldi / boshqa telefon javob berdi — ro'yxat o'zi yangilanadi
        viewModelScope.launch { alerts.pending.map { l -> l.map { it.id } }.distinctUntilChanged().drop(1).collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            try {
                val list = repo.list()
                ui.value = ui.value.copy(items = list, loading = false, error = null)
                alerts.adopt(list)                                   // signal navbati ham shu ro'yxatga mos
            } catch (e: AppError) { ui.value = ui.value.copy(loading = false, error = e.message) }
            catch (e: Exception) { ui.value = ui.value.copy(loading = false, error = "Bronlarni yuklab bo'lmadi") }
        }
    }

    fun accept(id: String) = act(id, "Bron qabul qilindi") { alerts.accept(id) }
    fun reject(id: String, reason: String?) = act(id, "Bron rad etildi") { alerts.reject(id, reason) }
    fun clearMessage() { ui.value = ui.value.copy(message = null) }

    private fun act(id: String, ok: String, block: suspend () -> Unit) {
        if (ui.value.busyId != null) return
        ui.value = ui.value.copy(busyId = id, message = null)
        viewModelScope.launch {
            try { block(); ui.value = ui.value.copy(busyId = null, message = ok); load() }
            catch (e: AppError) { ui.value = ui.value.copy(busyId = null, message = e.message); load() }
            catch (e: Exception) { ui.value = ui.value.copy(busyId = null, message = "Bajarilmadi. Internetni tekshiring.") }
        }
    }
}

/** Bugungi/yaqin bronlar: avval javob kutayotganlar (eng yaqin vaqt tepada), keyin tasdiqlanganlar. */
internal fun ordered(items: List<ReservationDto>): List<ReservationDto> =
    items.sortedWith(compareBy<ReservationDto> { if (it.status == "pending") 0 else 1 }.thenBy { "${it.date} ${it.time}" })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReservationsScreen(onBack: () -> Unit, vm: ReservationsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() }
    var rejecting by remember { mutableStateOf<ReservationDto?>(null) }
    val shown = remember(ui.items) { ordered(ui.items) }
    val pendingCount = ui.items.count { it.status == "pending" }

    rejecting?.let { r -> RejectDialog(r, onDismiss = { rejecting = null }, onConfirm = { reason -> vm.reject(r.id, reason); rejecting = null }) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) { LgIcon(R.drawable.ic_arrow_left) }
            Column(Modifier.weight(1f)) {
                Text("Stol bronlari", color = Lg.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                if (pendingCount > 0) Text("$pendingCount ta javob kutmoqda", color = Lg.Orange, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        ui.message?.let { m ->
            Text(m, color = Lg.Text, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = Dt.spaceScreen).clip(RoundedCornerShape(12.dp)).background(Lg.CardHigh).clickable { vm.clearMessage() }.padding(12.dp))
            Spacer(Modifier.height(8.dp))
        }
        PullToRefreshBox(false, { vm.load() }, Modifier.fillMaxSize()) {
            LazyColumn(contentPadding = PaddingValues(horizontal = Dt.spaceScreen, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (ui.loading && ui.items.isEmpty()) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Lg.Green) }
                ui.error?.let { e -> item { Text(e, color = Lg.Red, fontSize = 14.sp) } }
                if (!ui.loading && ui.error == null && shown.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LgIcon(R.drawable.ic_calendar, Lg.Muted, 40.dp)
                        Text("Hozircha bron yo'q", color = Lg.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("Yangi bron kelsa, ovozli signal chiqadi.", color = Lg.Muted, fontSize = 14.sp)
                    }
                }
                items(shown, key = { it.id }) { r ->
                    ReservationCard(r, busy = ui.busyId == r.id, anyBusy = ui.busyId != null, onAccept = { vm.accept(r.id) }, onReject = { rejecting = r })
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
internal fun ReservationCard(r: ReservationDto, busy: Boolean, anyBusy: Boolean, onAccept: () -> Unit, onReject: () -> Unit) {
    val ctx = LocalContext.current
    val pending = r.status == "pending"
    val accent = if (pending) Lg.Purple else Lg.Green
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Dt.radiusCard)).background(Lg.Card)
            .border(if (pending) 2.dp else 1.dp, accent.copy(alpha = if (pending) 0.9f else 0.35f), RoundedCornerShape(Dt.radiusCard)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // katta: qachon va nechta kishi — birinchi qarashda ko'rinadi
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) { LgIcon(R.drawable.ic_calendar, accent, 26.dp) }
            Column(Modifier.weight(1f)) {
                Text("${r.date}  ${r.time}", color = Lg.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text("${r.guests} kishi", color = accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Text(statusLabel(r.status), color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(accent.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 4.dp))
        }
        // mijoz
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LgIcon(R.drawable.ic_user, Lg.Muted, 20.dp)
            Text(r.name.ifBlank { "Mijoz" }, color = Lg.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            trustLabel(r.trust)?.let { (text, color) -> Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        }
        if (r.phone.isNotBlank()) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lg.CardHigh)
                .clickable { dial(ctx, r.phone) }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LgIcon(R.drawable.ic_phone, Lg.Green, 20.dp)
            Text(r.phone, color = Lg.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("Qo'ng'iroq", color = Lg.Green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (r.note.isNotBlank()) Text("💬 ${r.note}", color = Lg.TextSecondary, fontSize = 14.sp)
        if (r.preOrder.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Oldindan buyurtma", color = Lg.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            r.preOrder.forEach { Text("• ${it.name} × ${it.quantity}", color = Lg.Text, fontSize = 14.sp) }
        }
        if (pending) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Rad etish", Modifier.weight(1f), icon = R.drawable.ic_close, enabled = !anyBusy, color = Lg.Red, onClick = onReject)
            PrimaryButton("Qabul qilish", Modifier.weight(1f), icon = R.drawable.ic_check, enabled = !anyBusy, loading = busy, color = Lg.Green, onClick = onAccept)
        }
    }
}

@Composable
internal fun RejectDialog(r: ReservationDto, onDismiss: () -> Unit, onConfirm: (String?) -> Unit) {
    val reasons = listOf("Stol band", "Shu vaqtda ishlamaymiz", "Joy yetarli emas")
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Lg.Card,
        title = { Text("Bronni rad etasizmi?", color = Lg.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${r.name} · ${r.date} ${r.time} · ${r.guests} kishi", color = Lg.TextSecondary, fontSize = 14.sp)
                Text("Sababi (mijozga ko'rsatiladi):", color = Lg.Muted, fontSize = 13.sp)
                reasons.forEach { reason ->
                    Text(reason, color = Lg.Text, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Lg.CardHigh).clickable { onConfirm(reason) }.padding(12.dp))
                }
            }
        },
        confirmButton = { TextButton({ onConfirm(null) }) { Text("Sababsiz rad etish", color = Lg.Red) } },
        dismissButton = { TextButton(onDismiss) { Text("Bekor", color = Lg.TextSecondary) } },
    )
}

internal fun statusLabel(s: String) = when (s) {
    "pending" -> "YANGI"; "confirmed" -> "QABUL QILINGAN"; "coming" -> "KELMOQDA"; "on_way" -> "YO'LDA"; "arrived" -> "KELDI"; else -> s.uppercase()
}

private fun trustLabel(t: String): Pair<String, androidx.compose.ui.graphics.Color>? = when (t) {
    "new" -> "Yangi mijoz" to Lg.Blue; "ok" -> "Ishonchli mijoz" to Lg.Green; "risk" -> "Ehtiyot bo'ling" to Lg.Red; else -> null
}

private fun dial(ctx: android.content.Context, phone: String) {
    val clean = phone.filter { it.isDigit() || it == '+' }
    if (clean.length < 5) return
    runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
