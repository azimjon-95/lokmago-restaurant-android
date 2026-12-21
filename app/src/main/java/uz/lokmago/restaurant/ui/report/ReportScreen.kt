package uz.lokmago.restaurant.ui.report

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.data.repo.AppError
import uz.lokmago.restaurant.data.repo.OrderRepository
import uz.lokmago.restaurant.domain.Order
import uz.lokmago.restaurant.domain.PeriodReport
import uz.lokmago.restaurant.domain.ReportPeriod
import uz.lokmago.restaurant.realtime.OrderCoordinator
import uz.lokmago.restaurant.ui.components.*
import uz.lokmago.restaurant.ui.theme.Lg
import uz.lokmago.restaurant.util.hhmmDate
import uz.lokmago.restaurant.util.som

data class ReportUi(
    val period: ReportPeriod = ReportPeriod.TODAY, val report: PeriodReport? = null, val cancelled: List<Order> = emptyList(),
    val loading: Boolean = true, val refreshing: Boolean = false, val error: String? = null,
)

/**
 * Hisobot. So'rovlar tejaladi: davr almashganda faqat shu davr (+ oldingi davr, keshdan) so'raladi; real vaqt o'zgarishlari 2 soniya
 * jamlanadi va faqat BUGUNni o'z ichiga olgan davrda yangilanadi (kecha o'zgarmaydi).
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class ReportViewModel @Inject constructor(private val repo: OrderRepository, coordinator: OrderCoordinator) : ViewModel() {
    val ui = MutableStateFlow(ReportUi())
    private var job: Job? = null

    init {
        load()
        viewModelScope.launch { coordinator.changes.debounce(2_000).collect { if (!ui.value.period.closed) load(silent = true) } }
    }

    fun select(p: ReportPeriod) {
        if (p == ui.value.period) return
        ui.value = ui.value.copy(period = p, loading = true, error = null)
        load()
    }

    fun refresh() = load(force = true, pull = true)

    private fun load(force: Boolean = false, silent: Boolean = false, pull: Boolean = false) {
        job?.cancel()                                          // tez almashtirganda eski javob yangisini bosib ketmasin
        val p = ui.value.period
        job = viewModelScope.launch {
            if (pull) ui.value = ui.value.copy(refreshing = true) else if (!silent) ui.value = ui.value.copy(loading = true)
            try {
                val r = repo.report(p, force)
                val cancelled = if (r.cancelled > 0) runCatching { repo.cancelledOrders(p) }.getOrDefault(emptyList()) else emptyList()
                ui.value = ui.value.copy(report = r, cancelled = cancelled, loading = false, refreshing = false, error = null)
            } catch (e: AppError) {
                ui.value = ui.value.copy(loading = false, refreshing = false, error = if (ui.value.report == null) (e.message ?: "Hisobotni yuklab bo'lmadi") else "Yangilab bo'lmadi — oxirgi ma'lumot ko'rsatilmoqda")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(onBack: (() -> Unit)? = null, vm: ReportViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (onBack != null) Box(Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onBack), contentAlignment = Alignment.Center) { LgIcon(R.drawable.ic_arrow_left) }
            Text("Hisobot", color = Lg.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReportPeriod.entries.forEach { p -> PeriodChip(p.label, p == ui.period) { vm.select(p) } }
        }
        if (ui.loading && ui.report != null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = Lg.Green)
        PullToRefreshBox(ui.refreshing, vm::refresh, Modifier.fillMaxSize()) {
            val r = ui.report
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (r == null) {
                    if (ui.loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Lg.Green)
                    else Text(ui.error ?: "Hisobotni yuklab bo'lmadi. Tortib yangilang.", color = Lg.Muted, modifier = Modifier.padding(vertical = 24.dp))
                } else Body(r, ui.cancelled, ui.error)
            }
        }
    }
}

@Composable
private fun PeriodChip(label: String, selected: Boolean, onClick: () -> Unit) =
    Text(label, color = if (selected) Color.White else Lg.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) Lg.Green else Lg.CardHigh).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp))

@Composable
private fun Body(r: PeriodReport, cancelled: List<Order>, notice: String?) {
    notice?.let { Text(it, color = Lg.Orange, fontSize = 13.sp) }
    if (r.truncated) Text("Ma'lumot juda ko'p — hisob qisman. Davrni qisqartiring.", color = Lg.Orange, fontSize = 13.sp)

    // ---- asosiy raqam: savdo ----
    SectionCard(bg = Lg.CardStat) {
        Text("Savdo (${r.period.label.lowercase()})", color = Lg.TextSecondary, fontSize = 13.sp)
        Text(r.revenue.som(), color = Lg.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${r.delivered} ta yetkazilgan", color = Lg.TextSecondary, fontSize = 13.sp)
            r.revenueDeltaPct?.let { Delta(it, "%") }
        }
        if (r.delivered > 0) Text("O'rtacha chek: ${r.avgCheck.som()}", color = Lg.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionCard(Modifier.weight(1f), bg = Lg.CardStat) {
            Text("Kelgan buyurtmalar", color = Lg.TextSecondary, fontSize = 12.sp)
            Text("${r.created}", color = Lg.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            r.ordersDelta?.let { Delta(it, "") }
        }
        SectionCard(Modifier.weight(1f), bg = Lg.CardStat) {
            Text("Bekor qilingan", color = Lg.TextSecondary, fontSize = 12.sp)
            Text("${r.cancelled}", color = if (r.cancelled > 0) Lg.Red else Lg.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            if (r.cancelled > 0) Text("${r.cancelRatePct}% yakunlanganlardan", color = Lg.Muted, fontSize = 12.sp)
        }
    }
    if (r.period.singleDay && r.waiting > 0) Text("Hozir ${r.waiting} ta buyurtma javob kutmoqda", color = Lg.Orange, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

    // ---- hisobingizga tushadigan ----
    if (r.delivered > 0) SectionCard {
        Text("Hisobingizga tushadi", color = Lg.TextSecondary, fontSize = 12.sp)
        if (r.legacyOrders < r.delivered) Text(r.payout.som(), color = Lg.GreenText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        else Text("Hisoblanmagan", color = Lg.Muted, fontSize = 16.sp)
        Text("Taom: ${r.foodTotal.som()}" + if (r.deliveryFee > 0) " • yetkazish: ${r.deliveryFee.som()}" else "", color = Lg.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        if (r.legacyOrders in 1 until r.delivered) Text("${r.legacyOrders} ta eski buyurtma bu summaga kirmagan", color = Lg.Muted, fontSize = 12.sp)
    }

    // ---- naqd / karta ----
    if (r.delivered > 0) {
        Text("To'lov turi", color = Lg.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        SectionCard {
            SplitBar(r.cashPct / 100f)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PayCell(Modifier.weight(1f), R.drawable.ic_cash, Lg.Green, "Naqd", r.cashCount, r.cashRevenue, r.cashPct)
                PayCell(Modifier.weight(1f), R.drawable.ic_card, Lg.Blue, "Karta", r.cardCount, r.cardRevenue, r.cardPct)
            }
        }
        Text("Yetkazish turi", color = Lg.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        SectionCard {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PayCell(Modifier.weight(1f), R.drawable.ic_delivery, Lg.Orange, "Yetkazib berish", r.deliveryCount, r.deliveryRevenue, null)
                PayCell(Modifier.weight(1f), R.drawable.ic_bag, Lg.GreenText, "Olib ketish", r.pickupCount, r.pickupRevenue, null)
            }
        }
    }

    // ---- kelgan buyurtmalar holati ----
    val statuses = listOf("pending" to "Yangi", "accepted" to "Qabul qilingan", "preparing" to "Tayyorlanmoqda", "ready" to "Tayyor", "delivering" to "Yetkazilmoqda", "delivered" to "Yetkazilgan", "cancelled" to "Bekor qilingan")
        .map { (k, label) -> label to (r.byStatus[k] ?: 0) }.filter { it.second > 0 }
    if (statuses.isNotEmpty()) {
        Text("Kelgan buyurtmalar holati", color = Lg.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        SectionCard { statuses.forEach { (label, n) -> Row(Modifier.padding(vertical = 3.dp)) { Text(label, color = Lg.TextSecondary, modifier = Modifier.weight(1f)); Text("$n", color = Lg.Text, fontWeight = FontWeight.Bold) } } }
    }

    // ---- soatlik grafik (bir kunlik davr) ----
    r.hourly?.takeIf { h -> h.any { it > 0 } }?.let { h ->
        Text("Soatlar bo'yicha savdo", color = Lg.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        SectionCard { HourlyChart(h) }
    }

    // ---- bekor qilinganlar ----
    if (r.cancelled > 0) {
        Text("Bekor qilingan buyurtmalar", color = Lg.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (cancelled.isEmpty()) Text("${r.cancelled} ta — ro'yxat yuklanmadi. Tortib yangilang.", color = Lg.Muted, fontSize = 13.sp)
        else SectionCard {
            cancelled.take(20).forEach { o ->
                Column(Modifier.padding(vertical = 6.dp)) {
                    Row { Text("#${o.number}", color = Lg.Text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Text(o.total.som(), color = Lg.TextSecondary, fontSize = 13.sp) }
                    Text((o.cancelledAtMillis ?: o.createdAtMillis).hhmmDate() + (o.cancelReason?.let { " • $it" } ?: ""), color = Lg.Muted, fontSize = 12.sp)
                }
            }
            if (r.cancelled > 20) Text("… va yana ${r.cancelled - 20} ta", color = Lg.Muted, fontSize = 12.sp)
        }
    }
    if (r.isEmpty) Text("Bu davrda buyurtma bo'lmadi.", color = Lg.Muted, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun Delta(v: Int, suffix: String) {
    if (v == 0) return
    Text("${if (v > 0) "↑" else "↓"} ${kotlin.math.abs(v)}$suffix", color = if (v > 0) Lg.GreenText else Lg.Red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun PayCell(modifier: Modifier, icon: Int, tint: Color, label: String, count: Int, sum: Long, pct: Int?) =
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Lg.CardStat).padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { LgIcon(icon, tint, 16.dp); Text(label, color = tint, fontSize = 12.sp) }
        Text(sum.som(), color = Lg.Text, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        Text("$count ta" + (pct?.let { " • $it%" } ?: ""), color = Lg.Muted, fontSize = 12.sp)
    }

@Composable
private fun SplitBar(cashShare: Float) = Canvas(Modifier.fillMaxWidth().height(10.dp)) {
    val r = CornerRadius(size.height / 2)
    drawRoundRect(Lg.Blue, Offset.Zero, size, r)
    if (cashShare > 0f) drawRoundRect(Lg.Green, Offset.Zero, Size(size.width * cashShare, size.height), r)
}

/** Soatlik savdo ustunlari: faqat savdo bo'lgan soatlar oralig'i (kamida 9:00–21:00 emas — restoran ish vaqti turlicha). */
@Composable
private fun HourlyChart(hourly: List<Long>) {
    val first = hourly.indexOfFirst { it > 0 }.coerceAtLeast(0)
    val last = hourly.indexOfLast { it > 0 }.coerceAtLeast(first)
    val from = (first - 1).coerceAtLeast(0); val to = (last + 1).coerceAtMost(23)
    val hours = (from..to).toList()
    val values = hours.map { hourly.getOrElse(it) { 0L } }
    val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Column {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val slot = size.width / values.size
            values.forEachIndexed { i, v ->
                val h = size.height * (v.toFloat() / max)
                drawRoundRect(if (v == max && v > 0) Lg.Green else Lg.Green.copy(alpha = 0.55f), Offset(i * slot + slot * 0.2f, size.height - h), Size(slot * 0.6f, h.coerceAtLeast(2f)), CornerRadius(4.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val step = ((hours.size + 5) / 6).coerceAtLeast(1)
            hours.filterIndexed { i, _ -> i % step == 0 }.forEach { Text("%02d:00".format(it), color = Lg.Muted, fontSize = 10.sp) }
        }
    }
}
